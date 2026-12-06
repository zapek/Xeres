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

import io.xeres.common.i18n.I18nUtils;
import io.xeres.ui.client.LocationClient;
import io.xeres.ui.client.MailClient;
import io.xeres.ui.support.markdown.MarkdownService;
import io.xeres.ui.support.window.WindowManager;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.GridPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@ExtendWith(ApplicationExtension.class)
class MailEditorWindowControllerTest
{
	private Parent root;

	@Start
	private void start(Stage stage) throws IOException
	{
		var bundle = I18nUtils.getBundle();
		var controller = new MailEditorWindowController(
				mock(MarkdownService.class),
				mock(LocationClient.class),
				mock(MailClient.class),
				mock(WindowManager.class),
				bundle);

		// The controller is set explicitly, like WindowManager does
		var loader = new FXMLLoader(MailEditorWindowControllerTest.class.getResource("/view/mail/mail_editor_view.fxml"), bundle);
		loader.setController(controller);
		root = loader.load();

		stage.setScene(new Scene(root, 640, 480));
		stage.show();
	}

	@Test
	void initialize_HidesCcAndBcc()
	{
		assertThat(isPresent("#ccButton")).isFalse();
		assertThat(isPresent("#cc")).isFalse();
		assertThat(isPresent("#bccButton")).isFalse();
		assertThat(isPresent("#bcc")).isFalse();
		assertThat(isPresent("#addCcButton")).isTrue();
		assertThat(isPresent("#addBccButton")).isTrue();

		// No Cc or Bcc row is taken
		assertThat(rowOf("#subjectLabel")).isEqualTo(1);
		assertThat(rowOf("#subject")).isEqualTo(1);
	}

	@Test
	void addCc_ShowsCcAndPushesSubjectDown(FxRobot robot)
	{
		robot.clickOn("#addCcButton");

		assertThat(isPresent("#ccButton")).isTrue();
		assertThat(isPresent("#cc")).isTrue();
		assertThat(isPresent("#addCcButton")).isFalse();

		assertThat(rowOf("#ccButton")).isEqualTo(1);
		assertThat(rowOf("#cc")).isEqualTo(1);

		// The Bcc row is skipped, it must not overlap the Cc one
		assertThat(rowOf("#bccButton")).isEqualTo(2);
		assertThat(rowOf("#bcc")).isEqualTo(2);
		assertThat(rowOf("#subjectLabel")).isEqualTo(2);
		assertThat(rowOf("#subject")).isEqualTo(2);
	}

	@Test
	void addBcc_ShowsBccAndPushesSubjectDown(FxRobot robot)
	{
		robot.clickOn("#addBccButton");

		assertThat(isPresent("#bccButton")).isTrue();
		assertThat(isPresent("#bcc")).isTrue();
		assertThat(isPresent("#addBccButton")).isFalse();

		assertThat(rowOf("#bccButton")).isEqualTo(1);
		assertThat(rowOf("#bcc")).isEqualTo(1);
		assertThat(rowOf("#subjectLabel")).isEqualTo(2);
		assertThat(rowOf("#subject")).isEqualTo(2);
	}

	@Test
	void addCcAndBcc_StacksFieldsAndPushesSubjectToThirdRow(FxRobot robot)
	{
		robot.clickOn("#addCcButton");
		robot.clickOn("#addBccButton");

		assertThat(rowOf("#ccButton")).isEqualTo(1);
		assertThat(rowOf("#cc")).isEqualTo(1);
		assertThat(rowOf("#bccButton")).isEqualTo(2);
		assertThat(rowOf("#bcc")).isEqualTo(2);
		assertThat(rowOf("#subjectLabel")).isEqualTo(3);
		assertThat(rowOf("#subject")).isEqualTo(3);
	}

	@Test
	void removeCc_KeepsBccAboveSubject(FxRobot robot)
	{
		robot.clickOn("#addCcButton");
		robot.clickOn("#addBccButton");

		removeField(robot, "#ccButton");

		assertThat(isPresent("#ccButton")).isFalse();
		assertThat(isPresent("#cc")).isFalse();
		assertThat(isPresent("#addCcButton")).isTrue();

		assertThat(rowOf("#bccButton")).isEqualTo(1);
		assertThat(rowOf("#bcc")).isEqualTo(1);
		assertThat(rowOf("#subjectLabel")).isEqualTo(2);
		assertThat(rowOf("#subject")).isEqualTo(2);
	}

	@Test
	void removeBcc_KeepsCcAboveSubject(FxRobot robot)
	{
		robot.clickOn("#addCcButton");
		robot.clickOn("#addBccButton");

		removeField(robot, "#bccButton");

		assertThat(isPresent("#bccButton")).isFalse();
		assertThat(isPresent("#bcc")).isFalse();
		assertThat(isPresent("#addBccButton")).isTrue();

		assertThat(rowOf("#ccButton")).isEqualTo(1);
		assertThat(rowOf("#cc")).isEqualTo(1);
		assertThat(rowOf("#subjectLabel")).isEqualTo(2);
		assertThat(rowOf("#subject")).isEqualTo(2);
	}

	@Test
	void removeAllFields_RestoresInitialLayout(FxRobot robot)
	{
		robot.clickOn("#addCcButton");
		robot.clickOn("#addBccButton");

		removeField(robot, "#ccButton");
		removeField(robot, "#bccButton");

		assertThat(isPresent("#addCcButton")).isTrue();
		assertThat(isPresent("#addBccButton")).isTrue();
		assertThat(rowOf("#subjectLabel")).isEqualTo(1);
		assertThat(rowOf("#subject")).isEqualTo(1);
	}

	private boolean isPresent(String id)
	{
		var node = lookup(id);
		return node.isVisible() && node.isManaged();
	}

	private int rowOf(String id)
	{
		var rowIndex = GridPane.getRowIndex(lookup(id));
		return rowIndex == null ? 0 : rowIndex;
	}

	private void removeField(FxRobot robot, String buttonId)
	{
		var button = (Button) lookup(buttonId);
		var contextMenu = button.getContextMenu();
		assertThat(contextMenu)
				.as("Context menu of %s", buttonId)
				.isNotNull();
		var menuItem = contextMenu.getItems().getFirst();
		robot.interact(menuItem::fire);
	}

	private Node lookup(String id)
	{
		var node = root.lookup(id);
		assertThat(node)
				.as("Node %s", id)
				.isNotNull();
		return node;
	}
}
