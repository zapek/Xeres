/*
 * Copyright (c) 2023-2026 by David Gerber - https://zapek.com
 *
 * This file is part of Xeres.
 *
 * Xeres is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Xeres is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Xeres.  If not, see <http://www.gnu.org/licenses/>.
 */

package io.xeres.app.service.backup;

import io.xeres.app.crypto.pgp.PGP;
import io.xeres.app.crypto.rsa.RSA;
import io.xeres.app.crypto.rsid.RSId;
import io.xeres.app.service.identity.IdentityService;
import io.xeres.app.service.location.LocationService;
import io.xeres.app.service.profile.ProfileService;
import io.xeres.app.service.settings.SettingsService;
import io.xeres.app.util.XmlUtils;
import io.xeres.app.xrs.service.identity.IdentityRsService;
import io.xeres.common.annotation.VisibleForTesting;
import io.xeres.common.i18n.I18nUtils;
import io.xeres.common.id.ProfileFingerprint;
import io.xeres.common.pgp.Trust;
import io.xeres.common.rest.config.ImportRsFriendsResponse;
import io.xeres.common.rsid.Type;
import io.xeres.common.util.ByteUnitUtils;
import io.xeres.common.util.ScrambledString;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Marshaller;
import jakarta.xml.bind.helpers.DefaultValidationEventHandler;
import org.apache.commons.collections4.ListUtils;
import org.apache.commons.lang3.StringUtils;
import org.bouncycastle.openpgp.PGPException;
import org.bouncycastle.openpgp.PGPKeyPair;
import org.bouncycastle.openpgp.PGPUtil;
import org.bouncycastle.openpgp.jcajce.JcaPGPSecretKeyRingCollection;
import org.bouncycastle.openpgp.operator.jcajce.JcaPGPDigestCalculatorProviderBuilder;
import org.bouncycastle.openpgp.operator.jcajce.JcePBESecretKeyDecryptorBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import javax.xml.stream.XMLStreamException;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.InvalidKeyException;
import java.security.KeyPair;
import java.security.NoSuchAlgorithmException;
import java.security.SignatureException;
import java.security.cert.CertificateException;
import java.security.spec.InvalidKeySpecException;
import java.text.MessageFormat;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/// Handles exporting and importing of profiles and friends, including importing from Retroshare.
@Service
public class BackupService
{
	private static final Logger log = LoggerFactory.getLogger(BackupService.class);

	private static final long BACKUP_MAX_SIZE = ByteUnitUtils.fromMegabytes(100);
	private static final long RS_PROFILE_MAX_SIZE = ByteUnitUtils.fromMegabytes(1);
	private static final long RS_FRIENDS_MAX_SIZE = ByteUnitUtils.fromMegabytes(10);

	private final ProfileService profileService;
	private final LocationService locationService;
	private final IdentityService identityService;
	private final IdentityRsService identityRsService;
	private final SettingsService settingsService;

	public BackupService(ProfileService profileService, LocationService locationService, IdentityService identityService, IdentityRsService identityRsService, SettingsService settingsService)
	{
		this.profileService = profileService;
		this.locationService = locationService;
		this.identityService = identityService;
		this.identityRsService = identityRsService;
		this.settingsService = settingsService;
	}

	public byte[] backup() throws JAXBException
	{
		var out = new ByteArrayOutputStream();

		var export = new Export();
		var local = new Local();
		local.setProfile(new Profile(profileService.getSecretProfileKey()));
		local.setLocation(new Location(locationService.findOwnLocation().orElseThrow().getLocationIdentifier(),
				settingsService.getLocationPrivateKeyData(),
				settingsService.getLocationPublicKeyData(),
				settingsService.getLocationCertificate(),
				settingsService.getLocalPort()));

		var identityGroupItem = identityService.getOwnIdentity().orElseThrow();
		local.setIdentity(new Identity(identityGroupItem.getName(), identityGroupItem.getAdminPrivateKey().getEncoded(), identityGroupItem.getAdminPublicKey().getEncoded()));

		export.setProfiles(profileService.getAllDiscoverableProfiles());
		export.setLocal(local);

		JAXBContext context;
		context = JAXBContext.newInstance(Export.class);

		var marshaller = context.createMarshaller();
		marshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);

		marshaller.marshal(export, out);
		return out.toByteArray();
	}

	@Transactional
	public void restore(MultipartFile file, String locationName, ScrambledString passphrase) throws JAXBException, IOException, InvalidKeyException, NoSuchAlgorithmException, InvalidKeySpecException, CertificateException, PGPException, XMLStreamException
	{
		var bundle = I18nUtils.getBundle();

		if (file == null)
		{
			throw new IllegalArgumentException(bundle.getString("account.import.xml.empty"));
		}

		if (file.getSize() >= BACKUP_MAX_SIZE)
		{
			throw new IllegalArgumentException(MessageFormat.format(bundle.getString("account.import.xml.file-too-big"), BACKUP_MAX_SIZE));
		}

		JAXBContext context;
		context = JAXBContext.newInstance(Export.class);
		var xmlInputFactory = XmlUtils.getSecureXMLInputFactory();

		var unmarshaller = context.createUnmarshaller();
		var input = xmlInputFactory.createXMLStreamReader(file.getInputStream());

		var export = (Export) unmarshaller.unmarshal(input);

		var localProfile = export.getProfiles().stream()
				.filter(profile -> profile.getTrust() == Trust.ULTIMATE)
				.findFirst().orElseThrow(() -> new IllegalArgumentException(bundle.getString("account.import.xml.no-local-profile")));

		var localLocationIdentifier = export.getLocal().getLocation().getLocationIdentifier();
		var localLocation = localProfile.getLocations().stream()
				.filter(location -> location.getLocationIdentifier().equals(localLocationIdentifier))
				.findFirst().orElseThrow();

		var wantNewLocation = StringUtils.isNotBlank(locationName);

		if (wantNewLocation)
		{
			if (locationName.equalsIgnoreCase(localLocation.getName()))
			{
				throw new IllegalArgumentException(bundle.getString("account.import.xml.location-name-clash"));
			}
		}

		createOwnProfile(localProfile.getName(), export.getLocal().getProfile().getPgpPrivateKey(), localProfile.getPgpPublicKeyData());
		if (wantNewLocation)
		{
			locationService.generateOwnLocation(locationName, passphrase);
			identityRsService.generateOwnIdentity(localProfile.getName(), true, passphrase);
		}
		else
		{
			createOwnLocation(localLocation.getName(), export.getLocal().getLocation().getPrivateKey(), export.getLocal().getLocation().getPublicKey(), export.getLocal().getLocation().getX509Certificate());
			createOwnIdentity(export.getLocal().getIdentity().getName(), export.getLocal().getIdentity().getPrivateKey(), passphrase, export.getLocal().getIdentity().getPublicKey());
		}
		createProfiles(export.getProfiles());
	}

	@Transactional
	public void importProfileFromRs(MultipartFile file, String locationName, ScrambledString passphrase)
	{
		var bundle = I18nUtils.getBundle();

		if (file == null)
		{
			throw new IllegalArgumentException(bundle.getString("account.import.rs.empty-keyring"));
		}

		if (file.getSize() >= RS_PROFILE_MAX_SIZE)
		{
			throw new IllegalArgumentException(bundle.getString("account.import.rs.keyring-too-big"));
		}

		if (StringUtils.isEmpty(locationName))
		{
			throw new IllegalArgumentException(bundle.getString("account.import.rs.location-name-empty"));
		}

		if (passphrase == null)
		{
			throw new IllegalArgumentException(bundle.getString("account.import.rs.passphrase-missing"));
		}

		String profileName;

		try (var inputStream = getInputStream(file))
		{
			var secretRingCollection = new JcaPGPSecretKeyRingCollection(inputStream);
			var secretRing = secretRingCollection.getKeyRings().next();
			var secretKey = secretRing.getSecretKey();

			var digestCalculator = new JcaPGPDigestCalculatorProviderBuilder().build();
			var keyDecryptor = new JcePBESecretKeyDecryptorBuilder(digestCalculator);

			var id = secretKey.getPublicKey().getUserIDs().next();
			profileName = cleanupProfileName(id);

			PGPKeyPair keyPair;

			// Decrypt
			char[] password = null;
			try
			{
				password = passphrase.getAsCharArrayToClear();
				keyPair = secretKey.extractKeyPair(keyDecryptor.build(password));
			}
			catch (PGPException e)
			{
				throw new IllegalArgumentException(bundle.getString("account.import.rs.wrong-password"), e);
			}
			finally
			{
				ScrambledString.clear(password);
			}

			var newSecretKey = PGP.encryptKeyPair(keyPair, id, passphrase);

			createOwnProfile(profileName,
					newSecretKey.getEncoded(),
					newSecretKey.getPublicKey().getEncoded());
		}
		catch (PGPException | InvalidKeyException | IOException e)
		{
			log.error("Error while parsing PGP data", e);
			throw new IllegalArgumentException(e);
		}

		locationService.generateOwnLocation(locationName, passphrase);
		identityRsService.generateOwnIdentity(profileName, true, passphrase);
	}

	@Transactional
	public ImportRsFriendsResponse importFriendsFromRs(MultipartFile file) throws JAXBException, IOException, XMLStreamException
	{
		var bundle = I18nUtils.getBundle();

		if (file == null)
		{
			throw new IllegalArgumentException(bundle.getString("main.friends-import-empty"));
		}

		if (file.getSize() >= RS_FRIENDS_MAX_SIZE)
		{
			throw new IllegalArgumentException(bundle.getString("main.friends-import-too-large"));
		}

		JAXBContext context;
		context = JAXBContext.newInstance(Root.class);

		var unmarshaller = context.createUnmarshaller();
		unmarshaller.setEventHandler(new DefaultValidationEventHandler()); // Display better error messages

		var xmlInputFactory = XmlUtils.getSecureXMLInputFactory();

		var input = xmlInputFactory.createXMLStreamReader(file.getInputStream());

		var root = (Root) unmarshaller.unmarshal(input);

		var certificates = ListUtils.emptyIfNull(root.getPgpIDs()).stream()
				.map(PgpId::getSslIDs)
				.flatMap(Collection::stream)
				.map(SslId::getCertificate)
				.filter(Objects::nonNull)
				.toList();

		var success = 0;
		var errors = 0;

		for (var certificate : certificates)
		{
			try
			{
				RSId.parse(certificate, Type.CERTIFICATE).ifPresent(rsId -> {
					var profileFromRSId = profileService.getProfileFromRSId(rsId);
					profileFromRSId.setAccepted(true);
					profileService.createOrUpdateProfile(profileFromRSId);
				});
				success++;
			}
			catch (Exception e)
			{
				log.error("Error while adding friend {}", certificate, e);
				errors++;
			}
		}
		return new ImportRsFriendsResponse(success, errors);
	}

	public boolean verifyUpdate(Path updateFile, byte[] signature)
	{
		try (var in = Files.newInputStream(updateFile))
		{
			PGP.verify(PGP.getUpdateSigningKey(), signature, in);
			return true;
		}
		catch (PGPException | IOException | SignatureException | InvalidKeyException e)
		{
			log.error("Error while verifying update {}", e.getMessage());
			return false;
		}
	}

	private static InputStream getInputStream(MultipartFile file) throws IOException
	{

		if (Objects.requireNonNull(file.getOriginalFilename()).endsWith(".asc"))
		{
			// Skip the PGP public key block because we don't need it, and
			// it gives problems for Bouncy Castle which can't read it for some reason
			try (var in = new BufferedReader(new InputStreamReader(file.getInputStream())))
			{
				String line;
				while ((line = readRsLine(in)) != null)
				{
					if (line.equals("-----END PGP PUBLIC KEY BLOCK-----"))
					{
						readRsLine(in); // Skip the empty line before the next private key block
						try (var out = new ByteArrayOutputStream();
						     var writer = new OutputStreamWriter(out))
						{
							while ((line = readRsLine(in)) != null)
							{
								writer.write(line + "\r\n");
							}
							writer.flush();
							return PGPUtil.getDecoderStream(new ByteArrayInputStream(out.toByteArray()));
						}
					}
				}
			}
		}
		else
		{
			return PGPUtil.getDecoderStream(file.getInputStream());
		}
		return null;
	}

	/// Retroshare uses `\r\r\n`, `\r\n\n` or `\r\n` for line endings. This makes `readLine()` read
	/// an extra line. This method fixes it by returning only one line ending.
	///
	/// @param reader the BufferedReader
	/// @return one line
	/// @throws IOException when there's an I/O error
	@VisibleForTesting
	static String readRsLine(BufferedReader reader) throws IOException
	{
		var line = reader.readLine();
		reader.mark(512);
		if (line == null)
		{
			return null;
		}

		var lineToSkip = reader.readLine();
		if (lineToSkip == null || !lineToSkip.isEmpty())
		{
			reader.reset();
		}
		return line;
	}

	private String cleanupProfileName(String profileName)
	{
		return profileName.replace(" (Generated by RetroShare) <>", "");
	}

	private void createOwnProfile(String name, byte[] privateKey, byte[] publicKey) throws InvalidKeyException, IOException, PGPException
	{
		var pgpSecretKey = PGP.getPGPSecretKey(privateKey);
		var pgpPublicKey = PGP.getPGPPublicKey(publicKey);
		profileService.createOwnProfile(name, pgpSecretKey, pgpPublicKey, null);
	}

	private void createOwnLocation(String name, byte[] privateKey, byte[] publicKey, byte[] x509Certificate) throws NoSuchAlgorithmException, InvalidKeySpecException, CertificateException
	{
		var keyPair = new KeyPair(RSA.getPublicKey(publicKey), RSA.getPrivateKey(privateKey));
		locationService.createOwnLocation(name, keyPair, x509Certificate);
	}

	private void createOwnIdentity(String name, byte[] privateKey, ScrambledString passphrase, byte[] publicKey) throws NoSuchAlgorithmException, InvalidKeySpecException, PGPException, IOException, InvalidKeyException
	{
		var keyPair = new KeyPair(RSA.getPublicKey(publicKey), RSA.getPrivateKey(privateKey));
		identityRsService.createOwnIdentity(name, keyPair, passphrase);
	}

	private void createProfiles(List<io.xeres.app.database.model.profile.Profile> profiles) throws InvalidKeyException
	{
		for (io.xeres.app.database.model.profile.Profile profile : profiles)
		{
			if (profile.getTrust() != Trust.ULTIMATE)
			{
				var pgpPublicKey = PGP.getPGPPublicKey(profile.getPgpPublicKeyData());
				var createdProfile = io.xeres.app.database.model.profile.Profile.createProfile(
						profile.getName(), profile.getPgpIdentifier(), pgpPublicKey.getCreationTime().toInstant(), new ProfileFingerprint(pgpPublicKey.getFingerprint()), pgpPublicKey);
				profile.getLocations().forEach(createdProfile::addLocation);
				createdProfile.setAccepted(true);
				createdProfile.setTrust(profile.getTrust());
				profileService.createOrUpdateProfile(createdProfile);
			}
		}
	}
}
