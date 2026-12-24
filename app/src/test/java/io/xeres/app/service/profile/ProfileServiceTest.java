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

package io.xeres.app.service.profile;

import io.xeres.app.application.environment.DatabaseEncryptor;
import io.xeres.app.database.model.location.LocationFakes;
import io.xeres.app.database.model.profile.Profile;
import io.xeres.app.database.model.profile.ProfileFakes;
import io.xeres.app.database.repository.ProfileRepository;
import io.xeres.app.service.ResourceCreationState;
import io.xeres.app.service.notification.contact.ContactNotificationService;
import io.xeres.app.service.settings.SettingsService;
import io.xeres.app.util.ProfileFileUtils;
import io.xeres.common.dto.profile.ProfileConstants;
import io.xeres.common.id.LocationIdentifier;
import io.xeres.common.id.ProfileFingerprint;
import io.xeres.common.util.ScrambledString;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openpgp.PGPException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.security.InvalidKeyException;
import java.security.Security;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest
{
	@Mock
	private SettingsService settingsService;

	@Mock
	private ProfileRepository profileRepository;

	@Mock
	private ContactNotificationService contactNotificationService;

	@InjectMocks
	private ProfileService profileService;

	@BeforeAll
	static void setup()
	{
		Security.addProvider(new BouncyCastleProvider());
	}

	@Test
	void GenerateProfileKeys_Success() throws PGPException, IOException, InvalidKeyException
	{
		var name = "test";
		var passphrase = new ScrambledString("foobar");

		try (var databaseEncryptorMockedStatic = mockStatic(DatabaseEncryptor.class);
		     var _ = mockStatic(ProfileFileUtils.class))
		{
			var databaseEncryptorMock = mock(DatabaseEncryptor.class);
			when(databaseEncryptorMock.getDatabasePassword()).thenReturn(passphrase.getAsCharArrayToClear());
			databaseEncryptorMockedStatic.when(DatabaseEncryptor::getInstance).thenReturn(databaseEncryptorMock);
			Assertions.assertEquals(ResourceCreationState.CREATED, profileService.generateProfileKeys(name, passphrase, "hint"));
		}

		var profile = ArgumentCaptor.forClass(Profile.class);
		verify(profileRepository).save(profile.capture());
		assertTrue(profile.getValue().getName().startsWith(name));
	}

	@Test
	void GenerateProfileKeys_AlreadyExists_Failure()
	{
		var name = "test";

		when(profileRepository.findById(ProfileConstants.OWN_PROFILE_ID)).thenReturn(Optional.of(ProfileFakes.createProfile()));

		assertEquals(ResourceCreationState.ALREADY_EXISTS, profileService.generateProfileKeys(name, new ScrambledString(), null));

		verify(profileRepository, never()).save(any(Profile.class));
	}

	@Test
	void GenerateProfileKeys_KeyIdTooShort_Failure()
	{
		var name = "";

		assertThatThrownBy(() -> profileService.generateProfileKeys(name, new ScrambledString(), null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("too short");

		verify(profileRepository, never()).save(any(Profile.class));
	}

	@Test
	void GenerateProfileKeys_KeyIdTooLong_Failure()
	{
		var name = "12345678900987654321123456789098765432120987676543432123456798765";

		assertThatThrownBy(() -> profileService.generateProfileKeys(name, new ScrambledString(), null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("too long");

		verify(profileRepository, never()).save(any(Profile.class));
	}

	@Test
	void CreateOrUpdateProfile_Update_Success()
	{
		var first = ProfileFakes.createProfile("first", 1);
		LocationFakes.createLocation("first location", first);

		var second = ProfileFakes.createProfile("first", 1);
		LocationFakes.createLocation("second location", second);

		when(profileRepository.findByProfileFingerprint(any(ProfileFingerprint.class))).thenReturn(Optional.of(first));
		when(profileRepository.save(any(Profile.class))).thenAnswer(mock -> mock.getArguments()[0]);

		var updated = profileService.createOrUpdateProfile(second);

		assertEquals(2, updated.getLocations().size());
	}

	@Test
	void CreateOrUpdateProfile_UpdateExistingLocation_Success()
	{
		var sharedIdentifier = new LocationIdentifier(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16});

		var first = ProfileFakes.createProfile("first", 1);
		first.addLocation(LocationFakes.createLocation("old name", first, sharedIdentifier));

		var second = ProfileFakes.createProfile("first", 1);
		second.addLocation(LocationFakes.createLocation("new name", second, sharedIdentifier));

		when(profileRepository.findByProfileFingerprint(any(ProfileFingerprint.class))).thenReturn(Optional.of(first));
		when(profileRepository.save(any(Profile.class))).thenAnswer(mock -> mock.getArguments()[0]);

		var updated = profileService.createOrUpdateProfile(second);

		assertEquals(1, updated.getLocations().size());
		assertEquals("new name", updated.getLocations().getFirst().getName());
	}
}
