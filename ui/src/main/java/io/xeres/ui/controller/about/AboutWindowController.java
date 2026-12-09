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

package io.xeres.ui.controller.about;

import io.xeres.ui.controller.WindowController;
import io.xeres.ui.support.clipboard.ClipboardUtils;
import io.xeres.ui.support.tooltip.TooltipUtils;
import io.xeres.ui.support.uri.UriService;
import io.xeres.ui.support.util.TextFlowDragSelection;
import io.xeres.ui.support.util.UiUtils;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TabPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import net.rgielen.fxweaver.core.FxmlView;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.stream.Collectors;

import static org.apache.commons.lang3.ArrayUtils.isEmpty;

@Component
@FxmlView(value = "/view/about/about.fxml")
public class AboutWindowController implements WindowController
{
	@FXML
	private Button closeWindow;

	@FXML
	private TabPane infoPane;

	@FXML
	private Text license;

	@FXML
	private Label version;

	@FXML
	private Label profile;

	@FXML
	private ScrollPane donationPane;

	@FXML
	private TextFlow donationFlow;

	@FXML
	private Button btcButton;

	@FXML
	private Text btcData;

	@FXML
	private Button xmrButton;

	@FXML
	private Text xmrData;

	@FXML
	private Button gostButton;

	@FXML
	private Text gostData;

	@FXML
	private ImageView logo;

	private final BuildProperties buildProperties;
	private final Environment environment;
	private final ResourceBundle bundle;
	private final UriService uriService;

	public AboutWindowController(BuildProperties buildProperties, Environment environment, ResourceBundle bundle, UriService uriService)
	{
		this.buildProperties = buildProperties;
		this.environment = environment;
		this.bundle = bundle;
		this.uriService = uriService;
	}

	@Override
	public void initialize() throws IOException
	{
		version.setText(buildProperties.getVersion());
		if (isEmpty(environment.getActiveProfiles()))
		{
			profile.setText(bundle.getString("about.release"));
		}
		else
		{
			profile.setText(bundle.getString("about.profiles") + " " + String.join(", ", environment.getActiveProfiles()));
		}
		license.setText(UiUtils.getResourceFileAsString(AboutWindowController.class.getResourceAsStream("/LICENSE")));
		copyToClipboard(btcButton, btcData);
		copyToClipboard(xmrButton, xmrData);
		copyToClipboard(gostButton, gostData);

		closeWindow.setOnAction(UiUtils::closeWindow);
		UiUtils.linkify(infoPane, uriService);

		UiUtils.setOnPrimaryMouseDoubleClicked(logo, _ -> {
			logo.setImage(new Image(Objects.requireNonNull(AboutWindowController.class.getResourceAsStream("/image/egg.png"))));
			TooltipUtils.install(logo, "Qrqvpngrq gb Lhyvn\u001F Nqevra\u001F Nyvan naq Kravn".chars().mapToObj(v -> (char) v).map(c -> (char) ((c < 'a') ? ((c - 'A' + 13) % 26) + 'A' : ((c - 'a' + 13) % 26) + 'a')).map(String::valueOf).collect(Collectors.joining()).replace("-", " "));
		});

		TextFlowDragSelection.enableSelection(donationFlow, donationPane);

		Platform.runLater(() -> closeWindow.requestFocus());
	}

	private void copyToClipboard(Button button, Text data)
	{
		button.setOnAction(_ -> {
			ClipboardUtils.copyTextToClipboard(data.getText());
			TooltipUtils.toast(button, bundle.getString("about.donate.copied"));
		});
	}
}
