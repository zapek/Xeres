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

import io.xeres.app.api.controller.AbstractControllerTest;
import io.xeres.app.application.environment.DatabaseEncryptor;
import io.xeres.app.database.model.connection.Connection;
import io.xeres.app.database.model.identity.IdentityFakes;
import io.xeres.app.database.model.location.Location;
import io.xeres.app.net.protocol.PeerAddress;
import io.xeres.app.service.ResourceCreationState;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Optional;
import java.util.Set;

import static io.xeres.common.protocol.rest.CustomHeaders.X_AUTH_PASSPHRASE;
import static io.xeres.common.rest.PathConfig.*;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ConfigController.class)
@AutoConfigureMockMvc(addFilters = false)
class ConfigControllerTest extends AbstractControllerTest
{
	private static final String BASE_URL = CONFIG_PATH;

	@MockitoBean
	private ProfileService profileService;

	@MockitoBean
	private LocationService locationService;

	@MockitoBean
	private IdentityRsService identityRsService;

	@MockitoBean
	private CapabilityService capabilityService;

	@MockitoBean
	private BackupService backupService;

	@MockitoBean
	private NetworkService networkService;

	@MockitoBean
	private StatusRsService statusRsService;

	@Test
	void CreateProfile_Success() throws Exception
	{
		var profileRequest = new OwnProfileRequest("test node", null);

		when(profileService.generateProfileKeys(eq(profileRequest.name()), any(), any())).thenReturn(ResourceCreationState.CREATED);

		mvc.perform(postJson(BASE_URL + "/profile", "", profileRequest))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "http://localhost" + PROFILES_PATH + "/" + 1L));

		verify(profileService).generateProfileKeys(eq(profileRequest.name()), any(), any());
	}

	@Test
	void CreateProfile_Failure() throws Exception
	{
		var ownProfileRequest = new OwnProfileRequest("test node", null);

		when(profileService.generateProfileKeys(eq(ownProfileRequest.name()), any(), any())).thenReturn(ResourceCreationState.FAILED);

		mvc.perform(postJson(BASE_URL + "/profile", "", ownProfileRequest))
				.andExpect(status().isInternalServerError());

		verify(profileService).generateProfileKeys(eq(ownProfileRequest.name()), any(), any());
	}

	@Test
	void CreateProfile_AlreadyExists_Failure() throws Exception
	{
		var profileRequest = new OwnProfileRequest("test node", null);

		when(profileService.generateProfileKeys(eq(profileRequest.name()), any(), any())).thenReturn(ResourceCreationState.ALREADY_EXISTS);

		mvc.perform(postJson(BASE_URL + "/profile", "", profileRequest))
				.andExpect(status().isOk());

		verify(profileService).generateProfileKeys(eq(profileRequest.name()), any(), any());
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {
			"This name is way too long and there's no chance it ever gets created as a profile"
	})
	void CreateProfile_BadName_Failure(String name) throws Exception
	{
		var ownProfileRequest = new OwnProfileRequest(name, null);

		mvc.perform(postJson(BASE_URL + "/profile", ownProfileRequest))
				.andExpect(status().isBadRequest());

		verifyNoInteractions(profileService);
	}

	@Test
	void CreateLocation_Success() throws Exception
	{
		var ownLocationRequest = new OwnLocationRequest("test location");

		mvc.perform(postJson(BASE_URL + "/location", "", ownLocationRequest))
				.andExpect(status().isCreated());

		verify(locationService).generateOwnLocation(anyString(), any());
	}

	@Test
	void CreateLocation_AlreadyExists_Success() throws Exception
	{
		var ownLocationRequest = new OwnLocationRequest("test location");

		when(locationService.generateOwnLocation(anyString(), any())).thenReturn(ResourceCreationState.ALREADY_EXISTS);

		mvc.perform(postJson(BASE_URL + "/location", "", ownLocationRequest))
				.andExpect(status().isOk());

		verify(locationService).generateOwnLocation(anyString(), any());
	}

	@Test
	void CreateLocation_Failure() throws Exception
	{
		var ownLocationRequest = new OwnLocationRequest("test location");

		when(locationService.generateOwnLocation(anyString(), any())).thenReturn(ResourceCreationState.FAILED);

		mvc.perform(postJson(BASE_URL + "/location", "", ownLocationRequest))
				.andExpect(status().isInternalServerError());
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {
			"This name is way too long and there's no chance it ever gets created as a location"
	})
	void CreateLocation_BadName_Failure(String name) throws Exception
	{
		var ownLocationRequest = new OwnLocationRequest(name);

		mvc.perform(postJson(BASE_URL + "/location", ownLocationRequest))
				.andExpect(status().isBadRequest());

		verifyNoInteractions(locationService);
	}

	@Test
	void GetExternalIpAddress_Success() throws Exception
	{
		var ip = "1.1.1.1";
		var port = 6667;

		var location = Location.createLocation("test");
		var connection = Connection.from(PeerAddress.from(ip, port));
		location.addConnection(connection);

		when(locationService.findOwnLocation()).thenReturn(Optional.of(location));

		mvc.perform(getJson(BASE_URL + "/external-ip"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ip", is(ip)))
				.andExpect(jsonPath("$.port", is(port)));
	}

	@Test
	void GetExternalIpAddress_NoLocationOrIpAddress_Success() throws Exception
	{
		when(locationService.findOwnLocation()).thenReturn(Optional.empty());

		mvc.perform(getJson(BASE_URL + "/external-ip"))
				.andExpect(status().isNotFound());
	}

	@Test
	void GetInternalIpAddress_Success() throws Exception
	{
		var ip = "192.168.1.25";
		var port = 1234;

		var location = Location.createLocation("test");
		var connection = Connection.from(PeerAddress.from(ip, port));
		location.addConnection(connection);

		when(networkService.getLocalIpAddress()).thenReturn(ip);
		when(networkService.getPort()).thenReturn(port);

		mvc.perform(getJson(BASE_URL + "/internal-ip"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ip", is(ip)))
				.andExpect(jsonPath("$.port", is(port)));
	}

	@Test
	void GetInternalIpAddress_NoLocationOrIpAddress_Success() throws Exception
	{
		when(locationService.findOwnLocation()).thenReturn(Optional.empty());

		mvc.perform(getJson(BASE_URL + "/internalIp"))
				.andExpect(status().isNotFound());
	}

	@Test
	void GetHostname_Success() throws Exception
	{
		var hostname = "foo.bar.com";

		when(locationService.getHostname()).thenReturn(hostname);

		mvc.perform(getJson(BASE_URL + "/hostname"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.hostname", is(hostname)));
	}

	@Test
	void GetUsername_Success() throws Exception
	{
		var username = "foobar";
		when(locationService.getUsername()).thenReturn(username);

		mvc.perform(getJson(BASE_URL + "/username"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.username", is(username)));
	}

	@Test
	void CreateIdentity_Signed_Success() throws Exception
	{
		var identity = IdentityFakes.createOwn();
		var identityRequest = new OwnIdentityRequest(identity.getName(), false);

		when(identityRsService.generateOwnIdentity(eq(identityRequest.name()), eq(true), any())).thenReturn(ResourceCreationState.CREATED);

		mvc.perform(postJson(BASE_URL + "/identity", "", identityRequest))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "http://localhost" + IDENTITIES_PATH + "/" + identity.getId()));

		verify(identityRsService).generateOwnIdentity(eq(identityRequest.name()), eq(true), any());
	}

	@Test
	void CreateIdentity_Anonymous_Success() throws Exception
	{
		var identity = IdentityFakes.createOwn();
		var identityRequest = new OwnIdentityRequest(identity.getName(), true);

		when(identityRsService.generateOwnIdentity(eq(identityRequest.name()), eq(false), any())).thenReturn(ResourceCreationState.CREATED);

		mvc.perform(postJson(BASE_URL + "/identity", "", identityRequest))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "http://localhost" + IDENTITIES_PATH + "/" + identity.getId()));

		verify(identityRsService).generateOwnIdentity(eq(identityRequest.name()), eq(false), any());
	}

	@Test
	void GetCapabilities_Success() throws Exception
	{
		var capability = "autostart";
		when(capabilityService.getCapabilities()).thenReturn(Set.of(capability));

		mvc.perform(getJson(BASE_URL + "/capabilities"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0]", is(capability)));

		verify(capabilityService).getCapabilities();
	}

	@Test
	void CreateIdentity_Failure() throws Exception
	{
		var identityRequest = new OwnIdentityRequest("test identity", false);

		when(identityRsService.generateOwnIdentity(eq(identityRequest.name()), eq(true), any())).thenReturn(ResourceCreationState.FAILED);

		mvc.perform(postJson(BASE_URL + "/identity", "", identityRequest))
				.andExpect(status().isInternalServerError());

		verify(identityRsService).generateOwnIdentity(eq(identityRequest.name()), eq(true), any());
	}

	@Test
	void CreateIdentity_AlreadyExists() throws Exception
	{
		var identityRequest = new OwnIdentityRequest("test identity", false);

		when(identityRsService.generateOwnIdentity(eq(identityRequest.name()), eq(true), any())).thenReturn(ResourceCreationState.ALREADY_EXISTS);

		mvc.perform(postJson(BASE_URL + "/identity", "", identityRequest))
				.andExpect(status().isOk());

		verify(identityRsService).generateOwnIdentity(eq(identityRequest.name()), eq(true), any());
	}

	@Test
	void ChangeAvailability_Success() throws Exception
	{
		var availability = Availability.AVAILABLE;
		when(locationService.hasOwnLocation()).thenReturn(true);

		mvc.perform(putJson(BASE_URL + "/location/availability", availability))
				.andExpect(status().isOk());

		verify(statusRsService).changeAvailability(availability);
	}

	@Test
	void ChangeAvailability_NoLocation_Failure() throws Exception
	{
		var availability = Availability.AVAILABLE;
		when(locationService.hasOwnLocation()).thenReturn(false);

		mvc.perform(putJson(BASE_URL + "/location/availability", availability))
				.andExpect(status().isBadRequest());

		verifyNoInteractions(statusRsService);
	}

	@Test
	void GetExport_Success() throws Exception
	{
		var backupData = "backup data".getBytes();
		when(backupService.backup()).thenReturn(backupData);

		mvc.perform(get(BASE_URL + "/export", MediaType.APPLICATION_XML))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"xeres_backup.xml\""))
				.andExpect(content().bytes(backupData));

		verify(backupService).backup();
	}

	@Test
	void ImportBackup_Full_Success() throws Exception
	{
		var file = new MockMultipartFile("file", "xeres_backup.xml", MediaType.APPLICATION_XML_VALUE, "backup data".getBytes());

		mvc.perform(multipart(BASE_URL + "/import")
						.header(X_AUTH_PASSPHRASE, "")
						.file(file))
				.andExpect(status().isOk());

		verify(backupService).restore(any(), eq(null), any());
		verify(networkService).checkReadiness();
	}

	@Test
	void ImportBackup_NewLocation_Success() throws Exception
	{
		var file = new MockMultipartFile("file", "xeres_backup.xml", MediaType.APPLICATION_XML_VALUE, "backup data".getBytes());

		mvc.perform(multipart(BASE_URL + "/import?locationName=newLocation")
						.file(file)
						.header(X_AUTH_PASSPHRASE, ""))
				.andExpect(status().isOk());

		verify(backupService).restore(any(), eq("newLocation"), any());
		verify(networkService).checkReadiness();
	}

	@Test
	void ImportProfileFromRs_Success() throws Exception
	{
		var file = new MockMultipartFile("file", "retroshare_secret_keyring.gpg", MediaType.APPLICATION_OCTET_STREAM_VALUE, "data".getBytes());
		var locationName = "test location";
		var password = "secret";

		mvc.perform(multipart(BASE_URL + "/import-profile-from-rs")
						.file(file)
						.header(X_AUTH_PASSPHRASE, password)
						.param("locationName", locationName)
						.param("password", password))
				.andExpect(status().isOk());

		verify(backupService).importProfileFromRs(eq(file), eq(locationName), any(ScrambledString.class));
		verify(networkService).checkReadiness();
	}

	@Test
	void ImportFriendsFromRs_Success() throws Exception
	{
		var file = new MockMultipartFile("file", "friends.xml", MediaType.APPLICATION_XML_VALUE, "data".getBytes());

		when(backupService.importFriendsFromRs(file)).thenReturn(new ImportRsFriendsResponse(1, 0));

		mvc.perform(multipart(BASE_URL + "/import-friends-from-rs")
						.file(file))
				.andExpect(status().isOk());

		verify(backupService).importFriendsFromRs(file);
	}

	@Test
	void ImportFriendsFromRs_Errors() throws Exception
	{
		var file = new MockMultipartFile("file", "friends.xml", MediaType.APPLICATION_XML_VALUE, "data".getBytes());

		when(backupService.importFriendsFromRs(file)).thenReturn(new ImportRsFriendsResponse(1, 1));

		mvc.perform(multipart(BASE_URL + "/import-friends-from-rs")
						.file(file))
				.andExpect(status().is(HttpStatus.MULTI_STATUS.value()));

		verify(backupService).importFriendsFromRs(file);
	}

	@Test
	void VerifyUpdate_Success() throws Exception
	{
		var request = new VerifyUpdateRequest("Xeres.msi", "signature".getBytes());
		when(backupService.verifyUpdate(any(), eq(request.signature()))).thenReturn(true);

		mvc.perform(postJson(BASE_URL + "/verify-update", request))
				.andExpect(status().isOk())
				.andExpect(content().string("true"));

		verify(backupService).verifyUpdate(any(), eq(request.signature()));
	}

	@Test
	void ChangePassphrase_Success() throws Exception
	{
		var request = new ChangePassphraseRequest("new-passphrase", "hint");

		try (var databaseEncryptorMockedStatic = mockStatic(DatabaseEncryptor.class))
		{
			var databaseEncryptorMock = mock(DatabaseEncryptor.class);
			databaseEncryptorMockedStatic.when(DatabaseEncryptor::getInstance).thenReturn(databaseEncryptorMock);

			mvc.perform(postJson(BASE_URL + "/change-passphrase", "old-passphrase", request))
					.andExpect(status().isOk());

			verify(profileService).changeProfilePassphrase(any(ScrambledString.class), any(ScrambledString.class), eq("hint"));
			verify(databaseEncryptorMock).setNeedsNewPassphrase(false);
		}
	}

	@Test
	void NeedsNewPassphrase_Needed_True() throws Exception
	{
		try (var databaseEncryptorMockedStatic = mockStatic(DatabaseEncryptor.class))
		{
			var databaseEncryptorMock = mock(DatabaseEncryptor.class);
			when(databaseEncryptorMock.isNewPassphraseNeeded()).thenReturn(true);
			databaseEncryptorMockedStatic.when(DatabaseEncryptor::getInstance).thenReturn(databaseEncryptorMock);

			mvc.perform(getJson(BASE_URL + "/needs-passphrase"))
					.andExpect(status().isOk())
					.andExpect(content().string("true"));
		}
	}

	@Test
	void NeedsNewPassphrase_NotNeeded_False() throws Exception
	{
		try (var databaseEncryptorMockedStatic = mockStatic(DatabaseEncryptor.class))
		{
			var databaseEncryptorMock = mock(DatabaseEncryptor.class);
			when(databaseEncryptorMock.isNewPassphraseNeeded()).thenReturn(false);
			databaseEncryptorMockedStatic.when(DatabaseEncryptor::getInstance).thenReturn(databaseEncryptorMock);

			mvc.perform(getJson(BASE_URL + "/needs-passphrase"))
					.andExpect(status().isOk())
					.andExpect(content().string("false"));
		}
	}

	@Test
	void Authenticate_Success() throws Exception
	{
		var passphrase = "secret";

		when(profileService.checkProfilePassphrase(any(ScrambledString.class))).thenReturn(true);

		try (var databaseEncryptorMockedStatic = mockStatic(DatabaseEncryptor.class))
		{
			var databaseEncryptorMock = mock(DatabaseEncryptor.class);
			databaseEncryptorMockedStatic.when(DatabaseEncryptor::getInstance).thenReturn(databaseEncryptorMock);

			mvc.perform(post(BASE_URL + "/authenticate")
							.header(X_AUTH_PASSPHRASE, passphrase))
					.andExpect(status().isNoContent());

			verify(databaseEncryptorMock).setPassphrase(any(ScrambledString.class));
		}

		verify(profileService).checkProfilePassphrase(any(ScrambledString.class));
	}

	@Test
	void Authenticate_Failure() throws Exception
	{
		when(profileService.checkProfilePassphrase(any(ScrambledString.class))).thenReturn(false);

		mvc.perform(post(BASE_URL + "/authenticate")
						.header(X_AUTH_PASSPHRASE, "wrong-passphrase"))
				.andExpect(status().isUnauthorized());

		verify(profileService).checkProfilePassphrase(any(ScrambledString.class));
	}
}
