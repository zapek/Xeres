/*
 * Copyright (c) 2019-2026 by David Gerber - https://zapek.com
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

package io.xeres.app.api.controller.config;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.xeres.app.api.exception.InternalServerErrorException;
import io.xeres.app.application.environment.DatabaseEncryptor;
import io.xeres.app.database.model.connection.Connection;
import io.xeres.app.service.backup.BackupService;
import io.xeres.app.service.capability.CapabilityService;
import io.xeres.app.service.location.LocationService;
import io.xeres.app.service.network.NetworkService;
import io.xeres.app.service.profile.ProfileService;
import io.xeres.app.xrs.service.identity.IdentityRsService;
import io.xeres.app.xrs.service.status.StatusRsService;
import io.xeres.common.location.Availability;
import io.xeres.common.rest.config.*;
import io.xeres.common.util.ScrambledString;
import jakarta.validation.Valid;
import jakarta.xml.bind.JAXBException;
import org.bouncycastle.openpgp.PGPException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.net.UnknownHostException;
import java.nio.file.Paths;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.security.spec.InvalidKeySpecException;
import java.util.Optional;
import java.util.Set;

import static io.xeres.app.service.ResourceCreationState.ALREADY_EXISTS;
import static io.xeres.app.service.ResourceCreationState.FAILED;
import static io.xeres.common.protocol.rest.CustomHeaders.X_AUTH_PASSPHRASE;
import static io.xeres.common.rest.PathConfig.*;

@Tag(name = "Configuration", description = "Runtime general configuration")
@RestController
@RequestMapping(value = CONFIG_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
public class ConfigController
{
	private static final Logger log = LoggerFactory.getLogger(ConfigController.class);

	private final ProfileService profileService;
	private final LocationService locationService;
	private final IdentityRsService identityRsService;
	private final CapabilityService capabilityService;
	private final BackupService backupService;
	private final NetworkService networkService;
	private final StatusRsService statusRsService;

	public ConfigController(ProfileService profileService, LocationService locationService, IdentityRsService identityRsService, CapabilityService capabilityService, BackupService backupService, NetworkService networkService, StatusRsService statusRsService)
	{
		this.profileService = profileService;
		this.locationService = locationService;
		this.identityRsService = identityRsService;
		this.capabilityService = capabilityService;
		this.backupService = backupService;
		this.networkService = networkService;
		this.statusRsService = statusRsService;
	}

	@PostMapping("/profile")
	@Operation(summary = "Creates own profile")
	@ApiResponse(responseCode = "200", description = "Profile already exists")
	@ApiResponse(responseCode = "201", description = "Profile created successfully", headers = @Header(name = "Location", description = "The location of the created profile", schema = @Schema(type = "string")))
	@ApiResponse(responseCode = "422", description = "Profile entity cannot be processed", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "Serious error", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	public ResponseEntity<Void> createOwnProfile(@Valid @RequestBody OwnProfileRequest ownProfileRequest, @RequestHeader(X_AUTH_PASSPHRASE) String passphrase)
	{
		var name = ownProfileRequest.name();
		var securePassPhrase = new ScrambledString(passphrase);
		log.debug("Processing creation of Profile {}", name);

		var status = profileService.generateProfileKeys(name, securePassPhrase, ownProfileRequest.passwordHint());
		securePassPhrase.dispose();

		if (status == FAILED)
		{
			throw new InternalServerErrorException("Failed to generate profile keys");
		}
		networkService.checkReadiness();

		var location = ServletUriComponentsBuilder.fromCurrentRequest().replacePath(PROFILES_PATH + "/{id}").buildAndExpand(1L).toUri();
		return status == ALREADY_EXISTS ? ResponseEntity.ok().build() : ResponseEntity.created(location).build();
	}

	@PostMapping("/location")
	@Operation(summary = "Creates own location")
	@ApiResponse(responseCode = "200", description = "Location already exists")
	@ApiResponse(responseCode = "201", description = "Location created successfully", headers = @Header(name = "Location", description = "The location of the created location", schema = @Schema(type = "string")))
	@ApiResponse(responseCode = "500", description = "Serious error", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	public ResponseEntity<Void> createOwnLocation(@Valid @RequestBody OwnLocationRequest ownLocationRequest, @RequestHeader(X_AUTH_PASSPHRASE) String passphrase)
	{
		var name = ownLocationRequest.name();
		var securePassPhrase = new ScrambledString(passphrase);
		log.debug("Processing creation of Location {}", name);

		var status = locationService.generateOwnLocation(name, securePassPhrase);
		securePassPhrase.dispose();

		if (status == FAILED)
		{
			throw new InternalServerErrorException("Failed to generate location");
		}
		networkService.checkReadiness();

		var location = ServletUriComponentsBuilder.fromCurrentRequest().replacePath(LOCATIONS_PATH + "/{id}").buildAndExpand(1L).toUri();
		return status == ALREADY_EXISTS ? ResponseEntity.ok().build() : ResponseEntity.created(location).build();
	}

	@PutMapping("/location/availability")
	@Operation(summary = "Changes our own availability")
	@ApiResponse(responseCode = "200", description = "Availability changed successfully")
	@ApiResponse(responseCode = "400", description = "Location does not exist", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	public ResponseEntity<Void> changeAvailability(@RequestBody Availability availability)
	{
		if (!locationService.hasOwnLocation())
		{
			throw new IllegalArgumentException("Location does not exist");
		}

		statusRsService.changeAvailability(availability);

		return ResponseEntity.ok().build();
	}

	@PostMapping("/identity")
	@Operation(summary = "Creates own identity")
	@ApiResponse(responseCode = "200", description = "Identity already exists")
	@ApiResponse(responseCode = "201", description = "Identity created successfully")
	@ApiResponse(responseCode = "500", description = "Serious error", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	public ResponseEntity<Void> createOwnIdentity(@Valid @RequestBody OwnIdentityRequest ownIdentityRequest, @RequestHeader(X_AUTH_PASSPHRASE) String passphrase)
	{
		var name = ownIdentityRequest.name();
		var securePassPhrase = new ScrambledString(passphrase);
		log.debug("Creating identity {}", name);

		var status = identityRsService.generateOwnIdentity(name, !ownIdentityRequest.anonymous(), securePassPhrase);
		securePassPhrase.dispose();

		if (status == FAILED)
		{
			throw new InternalServerErrorException("Failed to generate identity");
		}
		networkService.checkReadiness();

		var location = ServletUriComponentsBuilder.fromCurrentRequest().replacePath(IDENTITIES_PATH + "/{id}").buildAndExpand(1L).toUri();
		return status == ALREADY_EXISTS ? ResponseEntity.ok().build() : ResponseEntity.created(location).build();
	}

	@GetMapping("/external-ip")
	@Operation(summary = "Gets the external IP address and port", description = "Note that an external IP address is not strictly required if for example the host is on a public IP already.")
	@ApiResponse(responseCode = "200", description = "Request successful")
	@ApiResponse(responseCode = "404", description = "No location or no external IP address", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	public IpAddressResponse getExternalIpAddress()
	{
		var connection = locationService.findOwnLocation().orElseThrow()
				.getConnections()
				.stream()
				.filter(Connection::isExternal)
				.findFirst().orElseThrow();

		return new IpAddressResponse(connection.getIp(), connection.getPort());
	}

	@GetMapping("/internal-ip")
	@Operation(summary = "Gets the internal IP address and port")
	@ApiResponse(responseCode = "200", description = "Request successful")
	@ApiResponse(responseCode = "404", description = "No location or no internal IP address", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	public IpAddressResponse getInternalIpAddress()
	{
		return new IpAddressResponse(Optional.ofNullable(networkService.getLocalIpAddress()).orElseThrow(), networkService.getPort());
	}

	@GetMapping("/hostname")
	@Operation(summary = "Gets the machine's hostname")
	@ApiResponse(responseCode = "200", description = "Request successful")
	@ApiResponse(responseCode = "404", description = "No hostname (host configuration problem)", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	public HostnameResponse getHostname() throws UnknownHostException
	{
		return new HostnameResponse(locationService.getHostname());
	}

	@GetMapping("/username")
	@Operation(summary = "Gets the OS session's username")
	@ApiResponse(responseCode = "200", description = "Request successful")
	@ApiResponse(responseCode = "404", description = "No username (no user session)", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	public UsernameResponse getUsername()
	{
		return new UsernameResponse(locationService.getUsername());
	}

	@GetMapping("/capabilities")
	@Operation(summary = "Gets the system's capabilities")
	@ApiResponse(responseCode = "200", description = "Request successful")
	public Set<String> getCapabilities()
	{
		return capabilityService.getCapabilities();
	}

	@GetMapping(value = "/export", produces = MediaType.APPLICATION_XML_VALUE)
	@Operation(summary = "Exports a minimal configuration")
	@ApiResponse(responseCode = "200", description = "Request successful")
	public ResponseEntity<byte[]> getBackup() throws JAXBException
	{
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"xeres_backup.xml\"")
				.body(backupService.backup());
	}

	@PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@Operation(summary = "Imports a minimal configuration")
	@ApiResponse(responseCode = "200", description = "Request successful")
	public ResponseEntity<Void> restoreFromBackup(@RequestBody MultipartFile file, @RequestParam(value = "locationName", required = false) String locationName, @RequestHeader(X_AUTH_PASSPHRASE) String passphrase) throws JAXBException, IOException, InvalidKeyException, CertificateException, NoSuchAlgorithmException, InvalidKeySpecException, PGPException, XMLStreamException
	{
		var scrambledString = new ScrambledString(passphrase);
		backupService.restore(file, locationName, scrambledString);
		scrambledString.dispose();
		networkService.checkReadiness();

		return ResponseEntity.ok().build();
	}

	@PostMapping(value = "/import-profile-from-rs", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@Operation(summary = "Imports a RS keyring")
	@ApiResponse(responseCode = "200", description = "Request successful")
	public ResponseEntity<Void> importProfileFromRs(@RequestBody MultipartFile file, @RequestParam(value = "locationName") String locationName, @RequestHeader(X_AUTH_PASSPHRASE) String passphrase)
	{
		var scrambledString = new ScrambledString(passphrase);
		backupService.importProfileFromRs(file, locationName, scrambledString);
		scrambledString.dispose();
		networkService.checkReadiness();

		return ResponseEntity.ok().build();
	}

	@PostMapping(value = "/import-friends-from-rs", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@Operation(summary = "Imports RS friends")
	@ApiResponse(responseCode = "200", description = "Request successful")
	public ResponseEntity<ImportRsFriendsResponse> importFriendsFromRs(@RequestBody MultipartFile file) throws JAXBException, IOException, XMLStreamException
	{
		var response = backupService.importFriendsFromRs(file);

		return ResponseEntity.status(response.errors() > 0 ? HttpStatus.MULTI_STATUS : HttpStatus.OK)
				.body(response);
	}

	@PostMapping("/verify-update")
	@Operation(summary = "Verify an update file")
	@ApiResponse(responseCode = "200", description = "File verified successfully")
	public boolean verifyUpdate(@Valid @RequestBody VerifyUpdateRequest request)
	{
		var path = Paths.get(request.filePath());

		return backupService.verifyUpdate(path, request.signature());
	}

	@PostMapping("/change-passphrase")
	@Operation(summary = "Changes the profile's passphrase")
	@ApiResponse(responseCode = "200", description = "Passphrase changed successfully")
	@ResponseStatus(HttpStatus.OK)
	public void changePassphrase(@Valid @RequestBody ChangePassphraseRequest request, @RequestHeader(X_AUTH_PASSPHRASE) String passphrase)
	{
		var scrambledOldPassphrase = new ScrambledString(passphrase);
		var scrambledNewPassphrase = new ScrambledString(request.passphrase());
		profileService.changeProfilePassphrase(scrambledOldPassphrase, scrambledNewPassphrase, request.passwordHint());
		scrambledOldPassphrase.dispose();
		scrambledNewPassphrase.dispose();
		DatabaseEncryptor.getInstance().setNeedsNewPassphrase(false);
	}

	@GetMapping("/needs-passphrase")
	@Operation(summary = "Checks whether to need a new passphrase")
	@ApiResponse(responseCode = "200", description = "If a new passphrase is needed")
	public boolean needsNewPassphrase()
	{
		return DatabaseEncryptor.getInstance().isNewPassphraseNeeded();
	}

	@PostMapping("/authenticate")
	@Operation(summary = "Authenticates briefly with the passphrase")
	@ApiResponse(responseCode = "200", description = "Authentication successful")
	@ApiResponse(responseCode = "401", description = "Authentication failed")
	public ResponseEntity<Void> authenticate(@RequestHeader(X_AUTH_PASSPHRASE) String passphrase)
	{
		var scrambledPassphrase = new ScrambledString(passphrase);
		if (profileService.checkProfilePassphrase(scrambledPassphrase))
		{
			DatabaseEncryptor.getInstance().setPassphrase(scrambledPassphrase);
			return ResponseEntity.noContent().build();
		}
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
	}
}
