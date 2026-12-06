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

import io.xeres.ui.client.GeneralClient;
import io.xeres.ui.client.IdentityClient;
import io.xeres.ui.client.ProfileClient;
import io.xeres.ui.controller.WindowController;
import io.xeres.ui.custom.ProgressPane;
import io.xeres.ui.custom.asyncimage.ImageCache;
import io.xeres.ui.support.util.UiUtils;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.SelectionMode;
import net.rgielen.fxweaver.core.FxmlView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.ResourceBundle;
import java.util.function.Consumer;

@Component
@FxmlView(value = "/view/mail/recipient_selector.fxml")
public class RecipientSelectorWindowController implements WindowController
{
	private static final Logger log = LoggerFactory.getLogger(RecipientSelectorWindowController.class);

	@FXML
	private Button okButton;

	@FXML
	private Button cancelButton;

	@FXML
	private ListView<Recipient> recipientsListView;

	private final ObservableList<Recipient> recipients = FXCollections.observableArrayList();

	private Consumer<List<Recipient>> result;

	private final ProfileClient profileClient;
	private final IdentityClient identityClient;
	private final GeneralClient generalClient;
	private final ImageCache imageCache;
	private final ResourceBundle bundle;

	public RecipientSelectorWindowController(ProfileClient profileClient, IdentityClient identityClient, GeneralClient generalClient, ImageCache imageCache, ResourceBundle bundle)
	{
		this.profileClient = profileClient;
		this.identityClient = identityClient;
		this.generalClient = generalClient;
		this.imageCache = imageCache;
		this.bundle = bundle;
	}

	@Override
	public void initialize()
	{
		recipientsListView.setCellFactory(_ -> new RecipientCell(generalClient, imageCache));
		recipientsListView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
		recipientsListView.setItems(recipients);

		okButton.disableProperty().bind(recipientsListView.getSelectionModel().selectedItemProperty().isNull());

		var progress = new ProgressPane();
		recipientsListView.setPlaceholder(progress);

		profileClient.findAllAccepted(true).collectList()
				.doOnSuccess(profiles -> Platform.runLater(() -> {
					assert profiles != null;
					profiles.forEach(profile -> profile.getLocations().forEach(location -> recipients.add(new Recipient(profile.getName() + "@" + location.getName(), location.getLocationIdentifier()))));
				}))
				.doOnError(UiUtils::webAlertError)
				.doFinally(_ -> Platform.runLater(() -> recipientsListView.setPlaceholder(new Label(bundle.getString("no-entries")))))
				.subscribe();

		// XXX: identities later...

		okButton.setOnAction(_ -> {
			result.accept(recipientsListView.getSelectionModel().getSelectedItems());
			UiUtils.closeWindow(cancelButton);
		});

		cancelButton.setOnAction(_ -> {
			result.accept(List.of());
			UiUtils.closeWindow(cancelButton);
		});
	}

	@Override
	public void onShowing()
	{
		var userData = UiUtils.getUserData(okButton);
		if (userData != null)
		{
			//noinspection unchecked
			result = (Consumer<List<Recipient>>) userData;
		}
		UiUtils.getWindow(cancelButton).setOnCloseRequest(_ -> result.accept(List.of()));
	}

	@Override
	public void onHidden()
	{
		recipients.clear();
	}
}
