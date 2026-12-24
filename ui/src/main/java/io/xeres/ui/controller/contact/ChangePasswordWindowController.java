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

package io.xeres.ui.controller.contact;

import atlantafx.base.controls.PasswordTextField;
import io.xeres.common.i18n.I18nUtils;
import io.xeres.common.util.ScrambledString;
import io.xeres.ui.client.ConfigClient;
import io.xeres.ui.controller.WindowController;
import io.xeres.ui.support.util.Requester;
import io.xeres.ui.support.util.TextFieldUtils;
import io.xeres.ui.support.util.UiUtils;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextField;
import javafx.util.Duration;
import me.gosimple.nbvcxz.Nbvcxz;
import net.rgielen.fxweaver.core.FxmlView;
import org.springframework.stereotype.Component;

import java.util.List;

import static io.xeres.ui.support.util.TextFieldUtils.*;

@Component
@FxmlView(value = "/view/contact/change_password.fxml")
public class ChangePasswordWindowController implements WindowController
{
	@FXML
	private PasswordTextField oldPassword;

	@FXML
	private PasswordTextField password;

	@FXML
	private TextField passwordHint;

	@FXML
	private Label passwordStrengthLabel;

	@FXML
	private ProgressBar passwordStrength;

	@FXML
	private PasswordTextField passwordConfirm;

	@FXML
	private Button changeButton;

	@FXML
	private Button cancelButton;

	private Nbvcxz nbvcxz;
	private PauseTransition passwordDebounce;

	private final ConfigClient configClient;

	public ChangePasswordWindowController(ConfigClient configClient)
	{
		this.configClient = configClient;
	}


	@Override
	public void initialize()
	{
		password.textProperty().addListener(_ -> checkPassword());
		passwordConfirm.textProperty().addListener(_ -> checkChangeButton());
		TextFieldUtils.setPasswordReveal(oldPassword);
		TextFieldUtils.setPasswordReveal(password);
		passwordStrength.setProgress(0.0);

		passwordDebounce = new PauseTransition(Duration.millis(PASSWORD_DEBOUNCE_MILLIS));
		passwordDebounce.setOnFinished(_ -> nbvcxz = TextFieldUtils.checkPasswordStrength(nbvcxz, List.of(), password, passwordStrengthLabel, passwordStrength));

		changeButton.setOnAction(_ -> {
			if (oldPassword.getPassword().equals(password.getPassword()))
			{
				Requester.showError(I18nUtils.getBundle().getString("contact.password.new-is-old"));
				return;
			}

			if (password.getLength() > 0 && passwordConfirm.getLength() > 0 && password.getPassword().equals(passwordConfirm.getPassword()))
			{
				if (isPasswordCompliant(password, passwordStrength))
				{
					configClient.changePassphrase(new ScrambledString(oldPassword.getPassword()), new ScrambledString(password.getPassword()), passwordHint.getText())
							.doOnSuccess(_ -> Platform.runLater(() -> {
								Requester.showInfo(I18nUtils.getBundle().getString("contact.password.success"));
								UiUtils.closeWindow(changeButton);
							}))
							.doOnError(UiUtils::webAlertError)
							.subscribe();
				}
			}
		});
		cancelButton.setOnAction(event -> {
			if (oldPassword.isDisabled())
			{
				forceUserToChangePassword();
			}
			else
			{
				UiUtils.closeWindow(event);
			}
		});
	}

	@Override
	public void onShown()
	{
		var userData = UiUtils.getUserData(changeButton);
		if (userData != null)
		{
			var emptyPassword = (Boolean) userData;

			if (emptyPassword)
			{
				oldPassword.setDisable(true);
			}
		}

		UiUtils.getWindow(oldPassword).setOnCloseRequest(event -> {
			if (oldPassword.isDisabled())
			{
				event.consume();
				forceUserToChangePassword();
			}
		});
	}

	@Override
	public void onHidden()
	{
		oldPassword.clear();
		password.clear();
		passwordConfirm.clear();
	}

	private void checkPassword()
	{
		checkChangeButton();
		passwordDebounce.playFromStart();
	}

	private void checkChangeButton()
	{
		changeButton.setDisable(
				password.getPassword().isBlank() ||
						password.getPassword().length() < MINIMUM_PASSWORD_LENGTH ||
						!passwordConfirm.getPassword().equals(password.getPassword())
		);
	}

	private void forceUserToChangePassword()
	{
		Requester.showError(I18nUtils.getBundle().getString("contact.password.force-change"));
	}
}
