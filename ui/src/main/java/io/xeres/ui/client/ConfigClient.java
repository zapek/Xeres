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

package io.xeres.ui.client;

import io.xeres.common.events.StartupEvent;
import io.xeres.common.location.Availability;
import io.xeres.common.rest.config.*;
import io.xeres.common.util.RemoteUtils;
import io.xeres.common.util.ScrambledString;
import org.springframework.context.event.EventListener;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.io.File;
import java.util.Set;

import static io.xeres.common.protocol.rest.CustomHeaders.X_AUTH_PASSPHRASE;
import static io.xeres.common.rest.PathConfig.CONFIG_PATH;
import static io.xeres.ui.support.util.ClientUtils.fromFile;

@Component
public class ConfigClient
{
	private final WebClient.Builder webClientBuilder;

	private WebClient webClient;

	public ConfigClient(WebClient.Builder webClientBuilder)
	{
		this.webClientBuilder = webClientBuilder;
	}

	@EventListener
	public void init(@SuppressWarnings("unused") StartupEvent event)
	{
		webClient = webClientBuilder.clone()
				.baseUrl(RemoteUtils.getControlUrl() + CONFIG_PATH)
				.build();
	}

	public Mono<Void> createProfile(String name, ScrambledString passphrase, String passwordHint)
	{
		var profileRequest = new OwnProfileRequest(name, passwordHint);

		return webClient.post()
				.uri("/profile")
				.header(X_AUTH_PASSPHRASE, passphrase.getAsInsecureString())
				.bodyValue(profileRequest)
				.retrieve()
				.bodyToMono(Void.class);
	}

	public Mono<Void> createLocation(String name, ScrambledString passphrase)
	{
		var locationRequest = new OwnLocationRequest(name);

		return webClient.post()
				.uri("/location")
				.header(X_AUTH_PASSPHRASE, passphrase.getAsInsecureString())
				.bodyValue(locationRequest)
				.retrieve()
				.bodyToMono(Void.class);
	}

	public Mono<Void> createIdentity(String name, boolean anonymous, ScrambledString passphrase)
	{
		var identityRequest = new OwnIdentityRequest(name, anonymous);

		return webClient.post()
				.uri("/identity")
				.header(X_AUTH_PASSPHRASE, passphrase.getAsInsecureString())
				.bodyValue(identityRequest)
				.retrieve()
				.bodyToMono(Void.class);
	}

	/// Changes the user's profile passphrase.
	///
	/// @param oldPassphrase the old passphrase, is disposed automatically, do not dispose yourself or reuse
	/// @param passphrase    the new passphrase, is disposed automatically, do not dispose yourself or reuse
	/// @return nothing
	public Mono<Void> changePassphrase(ScrambledString oldPassphrase, ScrambledString passphrase, String passwordHint)
	{
		var oldPassphraseInsecure = oldPassphrase.getAsInsecureString();
		var newPassphraseInsecure = passphrase.getAsInsecureString();
		oldPassphrase.dispose();
		passphrase.dispose();
		var changePassphraseRequest = new ChangePassphraseRequest(newPassphraseInsecure, passwordHint);

		return webClient.post()
				.uri("/change-passphrase")
				.header(X_AUTH_PASSPHRASE, oldPassphraseInsecure)
				.bodyValue(changePassphraseRequest)
				.retrieve()
				.bodyToMono(Void.class);
	}

	public Mono<Void> changeAvailability(Availability availability)
	{
		return webClient.put()
				.uri("/location/availability")
				.bodyValue(availability)
				.retrieve()
				.bodyToMono(Void.class);
	}

	public Mono<IpAddressResponse> getExternalIpAddress()
	{
		return webClient.get()
				.uri("/external-ip")
				.retrieve()
				.bodyToMono(IpAddressResponse.class);
	}

	public Mono<IpAddressResponse> getInternalIpAddress()
	{
		return webClient.get()
				.uri("/internal-ip")
				.retrieve()
				.bodyToMono(IpAddressResponse.class);
	}

	public Mono<HostnameResponse> getHostname()
	{
		return webClient.get()
				.uri("/hostname")
				.retrieve()
				.bodyToMono(HostnameResponse.class);
	}

	public Mono<UsernameResponse> getUsername()
	{
		return webClient.get()
				.uri("/username")
				.retrieve()
				.bodyToMono(UsernameResponse.class);
	}

	public Mono<Set<String>> getCapabilities()
	{
		return webClient.get()
				.uri("/capabilities")
				.retrieve()
				.bodyToMono(new ParameterizedTypeReference<>()
				{
				});
	}

	public Flux<DataBuffer> getBackup()
	{
		return webClient.get()
				.uri("/export")
				.retrieve()
				.bodyToFlux(DataBuffer.class);
	}

	public Mono<Void> sendBackup(File file, String locationName, ScrambledString passphrase)
	{
		return webClient.post()
				.uri(uriBuilder -> uriBuilder
						.path("/import")
						.queryParam("locationName", locationName)
						.build())
				.contentType(MediaType.MULTIPART_FORM_DATA)
				.header(X_AUTH_PASSPHRASE, passphrase.getAsInsecureString())
				.body(BodyInserters.fromMultipartData(fromFile(file)))
				.retrieve()
				.bodyToMono(Void.class);
	}

	public Mono<Void> sendRsKeyring(File file, String locationName, ScrambledString passphrase)
	{
		return webClient.post()
				.uri(uriBuilder -> uriBuilder
						.path("/import-profile-from-rs")
						.queryParam("locationName", locationName)
						.build())
				.contentType(MediaType.MULTIPART_FORM_DATA)
				.header(X_AUTH_PASSPHRASE, passphrase.getAsInsecureString())
				.body(BodyInserters.fromMultipartData(fromFile(file)))
				.retrieve()
				.bodyToMono(Void.class);
	}

	public Mono<ImportRsFriendsResponse> sendRsFriends(File file)
	{
		return webClient.post()
				.uri("/import-friends-from-rs")
				.contentType(MediaType.MULTIPART_FORM_DATA)
				.body(BodyInserters.fromMultipartData(fromFile(file)))
				.retrieve()
				.bodyToMono(ImportRsFriendsResponse.class);
	}

	public Mono<Boolean> verifyUpdate(String filePath, byte[] signature)
	{
		var request = new VerifyUpdateRequest(filePath, signature);

		return webClient.post()
				.uri("/verify-update")
				.bodyValue(request)
				.retrieve()
				.bodyToMono(Boolean.class);
	}

	public Mono<Boolean> needsPassphrase()
	{
		return webClient.get()
				.uri("/needs-passphrase")
				.retrieve()
				.bodyToMono(Boolean.class);
	}

	/// Authenticates the user's profile.
	///
	/// @param passphrase the passphrase, is disposed automatically, do not dispose yourself or reuse
	/// @return nothing
	public Mono<Void> authenticate(ScrambledString passphrase)
	{
		var insecureString = passphrase.getAsInsecureString();
		passphrase.dispose();
		return webClient.post()
				.uri("/authenticate")
				.header(X_AUTH_PASSPHRASE, insecureString)
				.retrieve()
				.bodyToMono(Void.class);
	}
}
