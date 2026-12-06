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

package io.xeres.ui.controller.mail;

import atlantafx.base.theme.Styles;
import io.xeres.common.i18n.I18nUtils;
import io.xeres.common.id.GxsId;
import io.xeres.common.id.Identifier;
import io.xeres.common.id.LocationIdentifier;
import io.xeres.ui.client.LocationClient;
import io.xeres.ui.client.MailClient;
import io.xeres.ui.controller.WindowController;
import io.xeres.ui.custom.EditorView;
import io.xeres.ui.model.mail.MailMessage;
import io.xeres.ui.support.markdown.MarkdownService;
import io.xeres.ui.support.util.Requester;
import io.xeres.ui.support.util.UiUtils;
import io.xeres.ui.support.window.WindowManager;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignD;

import java.util.HashSet;
import java.util.List;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.stream.Collectors;

import static io.xeres.ui.support.util.MessageUtils.FWD_PREFIX;
import static io.xeres.ui.support.util.MessageUtils.REPLY_RE_PREFIX;
import static org.apache.commons.lang3.StringUtils.isBlank;

public class MailEditorWindowController implements WindowController
{
	@FXML
	private Button toButton;

	@FXML
	private FlowPane to;
	private final Set<Recipient> tos = new HashSet<>();

	@FXML
	private Button ccButton;

	@FXML
	private Button addCcButton;

	@FXML
	private Button addBccButton;

	@FXML
	private FlowPane cc;
	private final Set<Recipient> ccs = new HashSet<>();

	@FXML
	private Button bccButton;

	@FXML
	private FlowPane bcc;
	private final Set<Recipient> bccs = new HashSet<>();

	@FXML
	private Label subjectLabel;

	@FXML
	private TextField subject;

	@FXML
	private EditorView editorView;

	@FXML
	private ProgressBar progressBar;

	@FXML
	private Button send;

	private final MarkdownService markdownService;
	private final LocationClient locationClient;
	private final MailClient mailClient;
	private final WindowManager windowManager;
	private final ResourceBundle bundle;

	public MailEditorWindowController(MarkdownService markdownService, LocationClient locationClient, MailClient mailClient, WindowManager windowManager, ResourceBundle bundle)
	{
		this.markdownService = markdownService;
		this.locationClient = locationClient;
		this.mailClient = mailClient;
		this.windowManager = windowManager;
		this.bundle = bundle;
	}

	@Override
	public void initialize()
	{
		editorView.lengthProperty.addListener((_, _, newValue) -> checkSendable((Integer) newValue));
		editorView.setInputContextMenu(locationClient);
		editorView.setMarkdownService(markdownService);
		subject.setOnKeyTyped(_ -> checkSendable(editorView.lengthProperty.getValue()));

		setRecipientAction(toButton, tos, to, true);
		setRecipientAction(ccButton, ccs, cc, false);
		setRecipientAction(bccButton, bccs, bcc, false);

		send.setOnAction(_ -> sendMail(
				tos.stream().map(Recipient::identifier).collect(Collectors.toSet()),
				ccs.stream().map(Recipient::identifier).collect(Collectors.toSet()),
				bccs.stream().map(Recipient::identifier).collect(Collectors.toSet()),
				subject.getText(),
				editorView.getText()));

		addCcButton.setOnAction(_ -> enableCcField(true));
		setCloseContextMenu(ccButton, _ -> enableCcField(false));
		addBccButton.setOnAction(_ -> enableBccField(true));
		setCloseContextMenu(bccButton, _ -> enableBccField(false));
	}

	private void setCloseContextMenu(Button button, EventHandler<ActionEvent> event)
	{
		var menuItem = new MenuItem(bundle.getString("remove"));
		menuItem.setOnAction(event);
		var contextMenu = new ContextMenu(menuItem);
		button.setContextMenu(contextMenu);
	}

	private void setRecipientAction(Button rButton, Set<Recipient> rs, FlowPane r, boolean required)
	{
		rButton.setOnAction(event -> windowManager.openRecipientSelector(UiUtils.getWindow(event), recipients -> {
			addRecipient(recipients, rs, r);
			if (required)
			{
				checkSendable(editorView.lengthProperty.getValue());
			}
		}));
	}

	private static void addRecipient(List<Recipient> recipients, Set<Recipient> rs, FlowPane r)
	{
		rs.addAll(recipients);
		r.getChildren().clear();
		rs.forEach(recipient -> r.getChildren().add(createRecipientNode(recipient, rs, r)));
	}

	private static Button createRecipientNode(Recipient recipient, Set<Recipient> set, FlowPane flowPane)
	{
		var button = new Button(recipient.displayName());
		button.getStyleClass().add(Styles.SMALL);
		var menuItem = new MenuItem(I18nUtils.getBundle().getString("remove"), new FontIcon(MaterialDesignD.DELETE));
		menuItem.setOnAction(_ -> {
					set.remove(recipient);
					flowPane.getChildren().remove(button);
				}
		);
		button.setContextMenu(new ContextMenu(menuItem));
		return button;
	}

	private void enableCcField(boolean enabled)
	{
		enableRecipientField(enabled, addCcButton, ccButton, cc, ccs);
	}

	private void enableBccField(boolean enabled)
	{
		enableRecipientField(enabled, addBccButton, bccButton, bcc, bccs);
	}

	private void enableRecipientField(boolean enabled, Button addButton, Button button, FlowPane flowPane, Set<Recipient> recipients)
	{
		UiUtils.setAbsent(addButton, enabled);
		UiUtils.setPresent(button, enabled);
		UiUtils.setPresent(flowPane, enabled);
		if (!enabled)
		{
			flowPane.getChildren().clear();
			recipients.clear();
		}
		refreshGrid();
	}

	private void refreshGrid()
	{
		var rowIndex = 1;

		GridPane.setRowIndex(ccButton, rowIndex);
		GridPane.setRowIndex(cc, rowIndex);
		if (ccButton.isVisible())
		{
			rowIndex++;
		}

		GridPane.setRowIndex(bccButton, rowIndex);
		GridPane.setRowIndex(bcc, rowIndex);
		if (bccButton.isVisible())
		{
			rowIndex++;
		}

		GridPane.setRowIndex(subjectLabel, rowIndex);
		GridPane.setRowIndex(subject, rowIndex);
	}

	@Override
	public void onShown()
	{
		var userData = UiUtils.getUserData(subject);
		if (userData == null)
		{
			throw new IllegalArgumentException("Missing CreateMailRequest");
		}

		var createMailRequest = (CreateMailRequest) userData;

		if (createMailRequest.replyMode() == ReplyMode.NONE)
		{
			if (createMailRequest.toIdentifier() != null)
			{
				addRecipient(List.of(new Recipient(createMailRequest.toIdentifier().toString(), createMailRequest.toIdentifier())), tos, to);
			}
		}
		else
		{
			assert createMailRequest.replyToId() != 0L;

			subject.setDisable(true);
			mailClient.getMessage(createMailRequest.replyToId())
					.doOnSuccess(mailMessage -> Platform.runLater(() -> {
						assert mailMessage != null;
						addReply(mailMessage, createMailRequest.replyMode());
					}))
					.subscribe();
		}

		// Prevent the message from being discarded by mistake
		UiUtils.getWindow(send).setOnCloseRequest(event -> {
			if (editorView.isModified())
			{
				Requester.confirm(bundle.getString("mail.editor.cancel"), () -> UiUtils.getWindow(send).hide());
				event.consume();
			}
		});
	}

	private void addReply(MailMessage mailMessage, ReplyMode replyMode)
	{
		if (replyMode == ReplyMode.FORWARD)
		{
			subject.setText((mailMessage.getSubject().startsWith(FWD_PREFIX) ? "" : FWD_PREFIX) + mailMessage.getSubject());
		}
		else
		{
			subject.setText((mailMessage.getSubject().startsWith(REPLY_RE_PREFIX) ? "" : REPLY_RE_PREFIX) + mailMessage.getSubject());
			addRecipient(List.of(new Recipient(mailMessage.getAuthorName(), mailMessage.getLocationFrom())), tos, to);
			if (replyMode == ReplyMode.ALL)
			{
				addRecipient(mailMessage.getLocationsTo().stream().map(locationIdentifier -> new Recipient(locationIdentifier.asString(), locationIdentifier)).toList(), tos, to);
				addRecipient(mailMessage.getLocationsCc().stream().map(locationIdentifier -> new Recipient(locationIdentifier.asString(), locationIdentifier)).toList(), ccs, cc);
			}
		}
		editorView.setReply(mailMessage.getContent());
	}

	private void checkSendable(int editorLength)
	{
		send.setDisable(isBlank(subject.getText()) || editorLength == 0 || tos.isEmpty());
	}

	private void setWaiting(boolean waiting)
	{
		subject.setDisable(waiting);
		editorView.setDisable(waiting);
		send.setDisable(waiting);
		UiUtils.setPresent(progressBar, waiting);
	}

	private void sendMail(Set<Identifier> tos, Set<Identifier> ccs, Set<Identifier> bccs, String subject, String content)
	{
		setWaiting(true);

		mailClient.createMailMessage(toLocations(tos), toLocations(ccs), toLocations(bccs), toIdentities(tos), toIdentities(ccs), toIdentities(bccs), subject, content, null)
				.doOnSuccess(_ -> Platform.runLater(() -> UiUtils.closeWindow(editorView)))
				.doOnError(UiUtils::webAlertError)
				.doFinally(_ -> setWaiting(false))
				.subscribe();
	}

	private static Set<LocationIdentifier> toLocations(Set<Identifier> in)
	{
		return in.stream()
				.filter(LocationIdentifier.class::isInstance)
				.map(LocationIdentifier.class::cast)
				.collect(Collectors.toSet());
	}

	private static Set<GxsId> toIdentities(Set<Identifier> in)
	{
		return in.stream()
				.filter(GxsId.class::isInstance)
				.map(GxsId.class::cast)
				.collect(Collectors.toSet());
	}
}
