/*
 * Copyright (c) 2026 by David Gerber - https://zapek.com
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

package io.xeres.app.api.controller.mail;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.xeres.app.database.model.FileMapper;
import io.xeres.app.database.model.gxs.GxsGroupItem;
import io.xeres.app.service.identity.IdentityService;
import io.xeres.app.service.location.LocationService;
import io.xeres.app.service.mail.MailMessageService;
import io.xeres.app.service.mail.MailService;
import io.xeres.app.service.unhtml.UnHtmlService;
import io.xeres.app.xrs.common.FileSet;
import io.xeres.app.xrs.service.mail.MailRsService;
import io.xeres.common.dto.mail.MailMessageDTO;
import io.xeres.common.id.Identifier;
import io.xeres.common.mail.MailType;
import io.xeres.common.rest.ScrollRequest;
import io.xeres.common.rest.forum.UpdateMailMessageReadRequest;
import io.xeres.common.rest.mail.CreateMailMessageRequest;
import io.xeres.common.rest.mail.MoveMailMessageRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.*;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.HashSet;
import java.util.Set;

import static io.xeres.app.database.model.mail.MailMapper.toDTO;
import static io.xeres.app.database.model.mail.MailMapper.toSummaryMessageDTOs;
import static io.xeres.common.rest.PathConfig.MAIL_PATH;
import static org.apache.commons.collections4.CollectionUtils.emptyIfNull;

@Tag(name = "Mail", description = "Mail")
@RestController
@RequestMapping(value = MAIL_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
public class MailController
{
	private final MailService mailService;
	private final MailRsService mailRsService;
	private final MailMessageService mailMessageService;
	private final IdentityService identityService;
	private final LocationService locationService;
	private final UnHtmlService unHtmlService;

	public MailController(MailService mailService, MailRsService mailRsService, MailMessageService mailMessageService, IdentityService identityService, LocationService locationService, UnHtmlService unHtmlService)
	{
		this.mailService = mailService;
		this.mailRsService = mailRsService;
		this.mailMessageService = mailMessageService;
		this.identityService = identityService;
		this.locationService = locationService;
		this.unHtmlService = unHtmlService;
	}

	@GetMapping("/folders/{mailType}/messages")
	@Operation(summary = "Gets the summary of messages in a folder")
	public Page<MailMessageDTO> getMailMessages(@PathVariable MailType mailType, @PageableDefault(size = 50, sort = {"published"}, direction = Sort.Direction.DESC) Pageable pageable)
	{
		var mailMessages = mailService.findAllMailMessagesSummary(mailType, pageable);
		return new PageImpl<>(toSummaryMessageDTOs(mailMessages,
				mailMessageService.getLocationsMapFromSummaries(mailMessages),
				mailMessageService.getIdentitiesMapFromSummaries(mailMessages)),
				pageable,
				mailMessages.getTotalElements());
	}

	@GetMapping("/folders/{mailType}/messages/window")
	@Operation(summary = "Gets the summary of messages in a folder")
	public Window<MailMessageDTO> getMailMessagesWindow(@PathVariable MailType mailType, ScrollRequest scrollRequest)
	{
		var mailMessages = mailService.findAllMailMessagesSummary(mailType, scrollRequest.position(), scrollRequest.sort(), scrollRequest.limit());
		return Window.from(toSummaryMessageDTOs(mailMessages,
						mailMessageService.getLocationsMapFromSummaries(mailMessages),
						mailMessageService.getIdentitiesMapFromSummaries(mailMessages)),
				mailMessages::positionAt,
				mailMessages.hasNext());
	}

	@GetMapping("/messages/{messageId}")
	@Operation(summary = "Gets a message")
	@ApiResponse(responseCode = "200", description = "Request successful")
	public MailMessageDTO getMailMessage(@PathVariable long messageId)
	{
		var mailMessage = mailService.findMailMessageById(messageId).orElseThrow();

		String fromName;

		if (mailMessage.isDirect())
		{
			var author = locationService.findLocationByLocationIdentifier(mailMessage.getLocationFrom());
			fromName = author.map(location -> location.getProfile().getName() + "@" + location.getName()).orElse(null);
		}
		else
		{
			var author = identityService.findByGxsId(mailMessage.getIdentityFrom());
			fromName = author.map(GxsGroupItem::getName).orElse(null);
		}

		return toDTO(
				unHtmlService,
				mailMessage,
				fromName,
				true
		);
	}

	@PostMapping("/messages")
	@Operation(summary = "Creates a mail message")
	@ApiResponse(responseCode = "201", description = "Mail message created successfully", headers = @Header(name = "Message", description = "The location of the created message", schema = @Schema(type = "string")))
	public ResponseEntity<Void> createMailMessage(@Valid @RequestBody CreateMailMessageRequest createMailMessageRequest)
	{
		var ownLocation = locationService.findOwnLocation().orElseThrow();
		var ownIdentity = identityService.getOwnIdentity().orElseThrow();

		if (emptyIfNull(createMailMessageRequest.locationsTo()).isEmpty())
		{
			throw new IllegalArgumentException("Missing 'To' destination");
		}

		var id = mailService.createOutgoingMailMessage(
				ownLocation.getLocationIdentifier(),
				ownIdentity.getGxsId(),
				createMailMessageRequest.locationsTo(),
				createMailMessageRequest.locationsCc(),
				createMailMessageRequest.locationsBcc(),
				createMailMessageRequest.identitiesTo(),
				createMailMessageRequest.identitiesCc(),
				createMailMessageRequest.identitiesBcc(),
				createMailMessageRequest.subject(),
				createMailMessageRequest.content(),
				new FileSet(FileMapper.toFileItems(createMailMessageRequest.files()), null, null)
		);

		Set<Identifier> destinations = new HashSet<>();
		destinations.addAll(emptyIfNull(createMailMessageRequest.locationsTo()));
		destinations.addAll(emptyIfNull(createMailMessageRequest.locationsCc()));
		destinations.addAll(emptyIfNull(createMailMessageRequest.locationsBcc()));
		destinations.addAll(emptyIfNull(createMailMessageRequest.identitiesTo()));
		destinations.addAll(emptyIfNull(createMailMessageRequest.identitiesCc()));
		destinations.addAll(emptyIfNull(createMailMessageRequest.identitiesBcc()));
		mailRsService.sendMailToDestinations(destinations);

		var location = ServletUriComponentsBuilder.fromCurrentRequest().replacePath(MAIL_PATH + "/messages/{id}").buildAndExpand(id).toUri();
		return ResponseEntity.created(location).build();
	}

	@PatchMapping("/messages")
	@Operation(summary = "Modifies mail message read state")
	@ResponseStatus(HttpStatus.OK)
	public void setMailMessageReadState(@Valid @RequestBody UpdateMailMessageReadRequest request)
	{
		mailService.setMessageReadState(request.messageId(), request.read());
	}

	@PostMapping("/messages/{messageId}/move")
	@Operation(summary = "Moves a mail message")
	@ApiResponse(responseCode = "204", description = "Mail message moved successfully")
	public ResponseEntity<Void> moveMailMessage(@PathVariable long messageId, @Valid @RequestBody MoveMailMessageRequest request)
	{
		mailService.moveMessage(messageId, request.fromType(), request.toType());
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/messages/{messageId}")
	@Operation(summary = "Deletes a mail message, can only be done from the TRASH folder")
	@ApiResponse(responseCode = "204", description = "Mail message deleted successfully")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteMailMessage(@PathVariable long messageId)
	{
		mailService.deleteMessage(messageId);
	}
}
