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

package io.xeres.app.service.notification.mail;

import io.xeres.app.database.model.mail.MailMessage;
import io.xeres.app.service.mail.MailMessageService;
import io.xeres.app.service.notification.NotificationService;
import io.xeres.app.service.unhtml.UnHtmlService;
import io.xeres.common.mail.MailType;
import io.xeres.common.rest.notification.mail.AddMailMessages;
import io.xeres.common.rest.notification.mail.MoveMailMessages;
import io.xeres.common.rest.notification.mail.RemoveMailMessages;
import io.xeres.common.rest.notification.mail.SetMailMessageReadState;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

import static io.xeres.app.database.model.mail.MailMapper.toMailMessageDTOs;

@Service
public class MailNotificationService extends NotificationService
{
	private final MailMessageService mailMessageService;
	private final UnHtmlService unHtmlService;

	public MailNotificationService(ApplicationEventPublisher publisher, MailMessageService mailMessageService, UnHtmlService unHtmlService)
	{
		super(publisher);
		this.mailMessageService = mailMessageService;
		this.unHtmlService = unHtmlService;
	}

	public void addMailMessages(List<MailMessage> messages)
	{
		publish(new AddMailMessages(toMailMessageDTOs(unHtmlService, messages,
				mailMessageService.getLocationsMapFromMessages(messages),
				mailMessageService.getIdentitiesMapFromMessages(messages),
				false)));
	}

	@TransactionalEventListener(fallbackExecution = true)
	public void onMailMessagesAdded(AddMailMessages notification)
	{
		sendNotification(notification);
	}

	public void removeMailMessages(List<MailMessage> messages)
	{
		// Send directly because the entity is deleted already
		sendNotification(new RemoveMailMessages(toMailMessageDTOs(unHtmlService, messages,
				mailMessageService.getLocationsMapFromMessages(messages),
				mailMessageService.getIdentitiesMapFromMessages(messages),
				false)));
	}

	public void setMessageReadState(MailType mailType, long messageId, boolean read)
	{
		publish(new SetMailMessageReadState(mailType, messageId, read));
	}

	@TransactionalEventListener(fallbackExecution = true)
	public void onMailMessageReadState(SetMailMessageReadState notification)
	{
		sendNotification(notification);
	}

	public void moveMailMessages(List<MailMessage> messages, MailType from, MailType to)
	{
		publish(new MoveMailMessages(toMailMessageDTOs(unHtmlService, messages,
				mailMessageService.getLocationsMapFromMessages(messages),
				mailMessageService.getIdentitiesMapFromMessages(messages),
				false),
				from, to));
	}

	@TransactionalEventListener(fallbackExecution = true)
	public void onMoveMailMessages(MoveMailMessages notification)
	{
		sendNotification(notification);
	}
}
