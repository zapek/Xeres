/*
 * Copyright (c) 2024-2026 by David Gerber - https://zapek.com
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

package io.xeres.ui;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import io.xeres.ui.controller.WindowController;

import java.io.IOException;
import java.lang.classfile.*;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LineNumber;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.GeneralCodingRules.*;
import static io.xeres.CodingRulesTest.*;

@SuppressWarnings("unused")
@AnalyzeClasses(packagesOf = JavaFxApplication.class, importOptions = ImportOption.DoNotIncludeTests.class)
class UiCodingRulesTest
{
	@ArchTest
	private final ArchRule noJavaUtilLogging = NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;

	@ArchTest
	private final ArchRule noAccessToStandardStreams = noClasses()
			.should(ACCESS_STANDARD_STREAMS)
			.because("We use loggers");

	@ArchTest
	private final ArchRule loggersShouldBeFinalAndStatic = LOGGERS_SHOULD_BE_FINAL_AND_STATIC;

	@ArchTest
	private final ArchRule noFieldInjection = NO_CLASSES_SHOULD_USE_FIELD_INJECTION
			.because("Constructor injection allow detection of cyclic dependencies");

	@ArchTest
	private final ArchRule utilityClass = UTILITY_CLASS_SHOULD_HAVE_A_PRIVATE_CONSTRUCTOR_AND_BE_FINAL;

	@ArchTest
	private final ArchRule gxsIdFieldNaming = GXS_ID_FIELD_NAMING;

	@ArchTest
	private final ArchRule msgIdFieldNaming = MSG_ID_FIELD_NAMING;

	@ArchTest
	private final ArchRule rightStringUtils = STRING_UTILS_SHOULD_BE_FROM_APACHE_COMMONS;

	@ArchTest
	private final ArchRule noCallsToVisibleForTestingMethods = NO_CROSS_CALLS_TO_VISIBLE_FOR_TESTING_METHODS;

	@ArchTest
	private final ArchRule windowNaming = classes()
			.that().implement(WindowController.class)
			.should().haveSimpleNameEndingWith("WindowController");

	/// Always clone() the WebClientBuilder, otherwise the configuration will be inherited by the others and produce
	/// really nasty bugs.
	@ArchTest
	private final ArchRule webClientBuilderShouldBeCloned = classes()
			.should(new ArchCondition<>("only use a WebClient.Builder field after clone()ing it")
			{
				@Override
				public void check(JavaClass javaClass, ConditionEvents events)
				{
					javaClass.getSource().ifPresent(source ->
					{
						ClassModel classModel;
						try (var inputStream = source.getUri().toURL().openStream())
						{
							classModel = ClassFile.of().parse(inputStream.readAllBytes());
						}
						catch (IOException e)
						{
							events.add(SimpleConditionEvent.violated(javaClass,
									"Could not read " + source.getUri() + ": " + e.getMessage()));
							return;
						}

						classModel.methods().forEach(method -> method.code().ifPresent(code ->
								checkWebClientBuilderUsage(javaClass, method.methodName().stringValue(), code, events)));
					});
				}
			})
			.because("mutating the shared WebClient.Builder prototype leaks configuration between clients");

	private static final String WEB_CLIENT_BUILDER = "org/springframework/web/reactive/function/client/WebClient$Builder";
	private static final String WEB_CLIENT_BUILDER_DESCRIPTOR = "L" + WEB_CLIENT_BUILDER + ";";

	private static void checkWebClientBuilderUsage(JavaClass javaClass, String methodName, CodeModel code, ConditionEvents events)
	{
		var pendingBuilderField = false;
		var builderFieldLine = -1;
		var line = -1;

		for (var element : code)
		{
			if (element instanceof LineNumber lineNumber)
			{
				line = lineNumber.line();
				continue;
			}
			if (!(element instanceof Instruction instruction))
			{
				continue;
			}

			if (pendingBuilderField)
			{
				var opcode = instruction.opcode();
				if (opcode.kind() == Opcode.Kind.STORE
						|| opcode.kind() == Opcode.Kind.RETURN
						|| opcode.kind() == Opcode.Kind.THROW_EXCEPTION
						|| opcode.kind() == Opcode.Kind.BRANCH
						|| opcode == Opcode.POP
						|| opcode == Opcode.POP2)
				{
					// The builder reference was stored, discarded or the flow branched: we can't follow it anymore.
					pendingBuilderField = false;
				}
				else if (instruction instanceof InvokeInstruction invocation)
				{
					if (invocation.owner().asInternalName().equals(WEB_CLIENT_BUILDER))
					{
						if (!invocation.name().stringValue().equals("clone"))
						{
							events.add(SimpleConditionEvent.violated(javaClass,
									methodName + "() calls WebClient.Builder." + invocation.name().stringValue()
											+ "() directly at line " + builderFieldLine
											+ ", clone() the builder first"));
						}
						pendingBuilderField = false;
					}
					else if (invocation.typeSymbol().returnType().descriptorString().equals("V"))
					{
						// The builder reference was passed as an argument and is gone.
						pendingBuilderField = false;
					}
				}
			}

			if (instruction instanceof FieldInstruction fieldInstruction
					&& fieldInstruction.opcode() == Opcode.GETFIELD
					&& fieldInstruction.type().stringValue().equals(WEB_CLIENT_BUILDER_DESCRIPTOR))
			{
				pendingBuilderField = true;
				builderFieldLine = line;
			}
		}
	}
}
