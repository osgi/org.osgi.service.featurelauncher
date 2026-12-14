/*******************************************************************************
 * Copyright (c) Contributors to the Eclipse Foundation
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 *******************************************************************************/

package org.osgi.test.cases.featurelauncher.launcher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.osgi.test.cases.featurelauncher.launcher.LauncherHarness.FRAMEWORK_ID;

import java.nio.file.Path;
import java.util.Arrays;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.osgi.test.cases.featurelauncher.launcher.LauncherHarness.FeatureBuilder;
import org.osgi.test.cases.featurelauncher.launcher.LauncherHarness.Result;

/**
 * Tests the Feature Launcher through its command line. Section numbers refer to
 * chapter 160, the Feature Launcher Service Specification, and each group of
 * tests is named after the section it tests.
 * <p>
 * Each test that expects a launch to fail first runs a control with the same
 * arguments that must succeed, so the failure can only come from the one thing
 * that differs.
 */
public class LauncherCliTest {

	/** The exit status that the specification gives to invalid arguments */
	private static final int	EXIT_INVALID_ARGUMENTS	= 2;

	/** The initial start level of the framework */
	private static final String	BEGINNING	= "org.osgi.framework.startlevel.beginning";

	@TempDir
	Path				dir;

	LauncherHarness		harness;

	@BeforeEach
	void setUp() throws Exception {
		harness = new LauncherHarness(dir);
		harness.installBundle("tck.one");
		harness.installBundle("tck.two");
		harness.installBundle("tck.three");
	}

	Result launch(String featureJson, String... options) throws Exception {
		String[] args = new String[options.length + 2];
		args[0] = "-f";
		args[1] = harness.writeFeature(featureJson).toString();
		System.arraycopy(options, 0, args, 2, options.length);
		return harness.run(args);
	}

	/**
	 * A launcher that hangs until the harness kills it exits with a non-zero
	 * status, so a timeout must be excluded explicitly
	 */
	static void assertFailed(Result result) {
		assertThat(result.timedOut).as("the launcher timed out\n" + result)
				.isFalse();
		assertThat(result.exit).as(result.toString()).isNotZero();
	}

	/**
	 * The launch failed: a message on the standard error stream and a non-zero
	 * exit status other than the one for invalid arguments
	 */
	static void assertLaunchFailed(Result result) {
		assertFailed(result);
		assertThat(result.exit).as(result.toString())
				.isNotEqualTo(EXIT_INVALID_ARGUMENTS);
		assertThat(result.error).as(result.toString()).isNotEmpty();
	}

	/**
	 * The arguments are not valid: a message on the standard error stream,
	 * nothing launched and the exit status for invalid arguments
	 */
	static void assertInvalidArguments(Result result) {
		assertFailed(result);
		assertThat(result.exit).as(result.toString())
				.isEqualTo(EXIT_INVALID_ARGUMENTS);
		assertThat(result.error).as(result.toString()).isNotEmpty();
		assertThat(result.lines("TCK-START ")).as(result.toString()).isEmpty();
	}

	static FeatureBuilder oneBundle() {
		return new FeatureBuilder().bundle("tck.one", null);
	}

	@Nested
	@DisplayName("160.3.2 Overriding Feature variables")
	class FeatureVariables {

		@Test
		@DisplayName("160.3.2: an override replaces the default of a variable")
		void variableOverridesAreApplied() throws Exception {
			FeatureBuilder feature = oneBundle()
					.variable("greeting", "\"hello\"")
					.launchProperty("tck.greeting", "\"${greeting}\"");
			String json = feature.json("tck.greeting");

			Result defaulted = launch(json);
			assertThat(defaulted.exit).as(defaulted.toString()).isZero();
			assertThat(defaulted.property("tck.greeting")).isEqualTo("hello");

			Result overridden = launch(json, "-v", "greeting=world");
			assertThat(overridden.exit).as(overridden.toString()).isZero();
			assertThat(overridden.property("tck.greeting")).isEqualTo("world");
		}

		@Test
		@DisplayName("160.3.2: a variable with no default must be provided")
		void variableWithoutDefaultMustBeProvided() throws Exception {
			FeatureBuilder feature = oneBundle().variable("required", null)
					.launchProperty("tck.value", "\"${required}\"");
			String json = feature.json("tck.value");

			Result provided = launch(json, "-v", "required=given");
			assertThat(provided.exit).as(provided.toString()).isZero();
			assertThat(provided.property("tck.value")).isEqualTo("given");

			Result missing = launch(json);
			assertLaunchFailed(missing);
		}
	}

	@Nested
	@DisplayName("160.3.3 Setting the bundle start levels")
	class BundleStartLevels {

		@Test
		@DisplayName("160.3.3, 160.4.3.5: bundleStartLevel and minimumStartLevel are applied")
		void bundleStartLevelMetadataAndMinimumStartLevelAreApplied()
				throws Exception {
			FeatureBuilder feature = new FeatureBuilder()
					.bundle("tck.one", "\"bundleStartLevel\":3")
					.launchProperty(BEGINNING, "\"1\"")
					.extension("bundle-start-levels",
							startLevels("\"minimumStartLevel\":3"));
			Result result = launch(feature.json());
			assertThat(result.exit).as(result.toString()).isZero();
			// The bundle only starts if the framework was raised to level 3
			assertThat(result.lines("TCK-START "))
					.containsExactly("tck.one startlevel=3");
		}

		@Test
		@DisplayName("160.3.3: defaultStartLevel applies to bundles without metadata")
		void defaultStartLevelIsAppliedToBundlesWithoutMetadata()
				throws Exception {
			FeatureBuilder feature = new FeatureBuilder()
					.bundle("tck.one", null)
					.launchProperty(BEGINNING, "\"1\"")
					.extension("bundle-start-levels", startLevels(
							"\"defaultStartLevel\":2,\"minimumStartLevel\":2"));
			Result result = launch(feature.json());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START "))
					.containsExactly("tck.one startlevel=2");
		}

		@Test
		@DisplayName("160.3.3: an invalid bundleStartLevel fails the launch")
		void invalidBundleStartLevelFailsTheLaunch() throws Exception {
			// The framework starts at level 3 so a valid level 3 bundle does start
			assertThat(launch(startLevelFeature("3")).exit).isZero();

			for (String bad : Arrays.asList("0", "-1", "\"not-a-number\"")) {
				Result result = launch(startLevelFeature(bad));
				assertLaunchFailed(result);
			}
		}

		@Test
		@DisplayName("160.3.3: with no minimumStartLevel the framework start level does not change")
		void frameworkStartLevelIsNotChangedWithoutMinimumStartLevel()
				throws Exception {
			// The bundle that stops the framework is last, and is at level 1
			String bundles = "\"bundleStartLevel\":";
			FeatureBuilder without = new FeatureBuilder()
					.bundle("tck.two", bundles + "3")
					.bundle("tck.one", bundles + "1")
					.launchProperty(BEGINNING, "\"1\"");
			FeatureBuilder withDefault = new FeatureBuilder()
					.bundle("tck.two", bundles + "3")
					.bundle("tck.one", bundles + "1")
					.launchProperty(BEGINNING, "\"1\"")
					.extension("bundle-start-levels",
							startLevels("\"defaultStartLevel\":1"));

			for (FeatureBuilder feature : Arrays.asList(without, withDefault)) {
				Result result = launch(feature.json());
				assertThat(result.exit).as(result.toString()).isZero();
				// The level 3 bundle only starts if the framework was raised
				assertThat(result.lines("TCK-START ")).as(result.toString())
						.containsExactly("tck.one startlevel=1");
			}
		}

		/** The <code>bundle-start-levels</code> extension with the given members */
		private String startLevels(String members) {
			return "{\"kind\":\"mandatory\",\"type\":\"json\",\"json\":{"
					+ "\"version\":\"1.0.0\"," + members + "}}";
		}

		private String startLevelFeature(String rawStartLevel) {
			return new FeatureBuilder()
					.bundle("tck.one", "\"bundleStartLevel\":" + rawStartLevel)
					.launchProperty(BEGINNING, "\"3\"")
					.json();
		}
	}

	@Nested
	@DisplayName("160.4.2 Using a Feature Launcher")
	class UsingTheLauncher {

		@Test
		@DisplayName("160.4.2: a bundle that cannot be located fails the launch")
		void missingBundleArtifactFailsTheLaunch() throws Exception {
			assertThat(launch(oneBundle().json()).exit).isZero();

			// Same feature, but its bundle is not in any repository
			Result result = launch(new FeatureBuilder()
					.bundle("tck.not.installed", null).json());
			assertFailed(result);
			assertThat(result.exit).isNotEqualTo(EXIT_INVALID_ARGUMENTS);
			assertThat(result.error).isNotEmpty();
			assertThat(result.lines("TCK-START ")).isEmpty();
		}
	}

	@Nested
	@DisplayName("160.4.2.1 Providing Framework Launch Properties")
	class FrameworkLaunchProperties {

		@Test
		@DisplayName("160.4.2.1: string, number and boolean values are set as text")
		void featurePropertiesAreSetOnTheFramework() throws Exception {
			FeatureBuilder feature = oneBundle()
					.launchProperty("tck.text", "\"hello\"")
					.launchProperty("tck.number", "1.0")
					.launchProperty("tck.integer", "5000")
					.launchProperty("tck.flag", "true")
					.launchProperty("__tck.underscore", "\"kept\"");
			Result result = launch(feature.json("tck.text", "tck.number",
					"tck.integer", "tck.flag", "_tck.underscore"));
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.property("tck.text")).isEqualTo("hello");
			assertThat(result.property("tck.number")).isEqualTo("1.0");
			assertThat(result.property("tck.integer")).isEqualTo("5000");
			assertThat(result.property("tck.flag")).isEqualTo("true");
			assertThat(result.property("_tck.underscore")).isEqualTo("kept");
		}

		@Test
		@DisplayName("160.4.2.1: a property whose name starts with a single underscore is not a launch property")
		void singleUnderscorePropertiesAreNotSetOnTheFramework()
				throws Exception {
			FeatureBuilder feature = oneBundle()
					.launchProperty("_tck.implementation", "\"hidden\"")
					.launchProperty("_osgi.tck.reserved", "\"hidden\"")
					.launchProperty("tck.visible", "\"shown\"");
			Result result = launch(feature.json("_tck.implementation",
					"_osgi.tck.reserved", "tck.visible",
					"_osgi_featurelauncher_launchprops_version"));
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.property("tck.visible")).isEqualTo("shown");
			assertThat(result.property("_tck.implementation")).isEqualTo("null");
			assertThat(result.property("_osgi.tck.reserved")).isEqualTo("null");
			// The version of the extension describes it, it is not a property
			assertThat(result.property("_osgi_featurelauncher_launchprops_version"))
					.isEqualTo("null");
		}

		@Test
		@DisplayName("160.4.2.1: a non-scalar value fails the launch")
		void nonScalarFrameworkPropertyFailsTheLaunch() throws Exception {
			assertThat(launch(oneBundle()
					.launchProperty("tck.ok", "\"x\"").json()).exit).isZero();

			Result result = launch(oneBundle()
					.launchProperty("tck.bad", "[\"a\",\"b\"]").json());
			assertLaunchFailed(result);
		}

		@Test
		@DisplayName("160.4.2.1, 160.4.2.4: -l properties override those of the feature")
		void commandLinePropertiesOverrideTheFeature() throws Exception {
			FeatureBuilder feature = oneBundle()
					.launchProperty("tck.text", "\"from-feature\"");
			String json = feature.json("tck.text", "tck.extra");
			Result result = launch(json, "-l", "tck.text=from-cli", "-l",
					"tck.extra=added");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.property("tck.text")).isEqualTo("from-cli");
			assertThat(result.property("tck.extra")).isEqualTo("added");
		}
	}

	@Nested
	@DisplayName("160.4.2.2 Selecting a framework implementation")
	class SelectingAFramework {

		/** An artifact that does not exist in any repository */
		private static final String	MISSING	= "org.osgi.tck:no.such.framework:1.0.0";

		@Test
		@DisplayName("160.4.2.2: the first listed artifact that can be found is used")
		void firstFoundArtifactIsUsed() throws Exception {
			// A mandatory extension with nothing available fails the launch
			assertLaunchFailed(launch(oneBundle()
					.frameworkArtifacts("mandatory", MISSING).json()));

			Result result = launch(oneBundle()
					.frameworkArtifacts("mandatory", MISSING, FRAMEWORK_ID)
					.json());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.isNotEmpty();
		}

		@Test
		@DisplayName("160.4.2.2: an artifact that is not a framework is skipped")
		void artifactThatIsNotAFrameworkIsSkipped() throws Exception {
			Result result = launch(oneBundle()
					.frameworkArtifacts("mandatory", "tck:tck.two:1.0.0",
							FRAMEWORK_ID)
					.json());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.isNotEmpty();
		}

		@Test
		@DisplayName("160.4.3.2: a framework named by the feature is used in preference to one on the class path")
		void featureFrameworkIsPreferredToTheClassPath() throws Exception {
			harness.useStopEventFramework();

			// The class path framework is used when the feature names none
			assertLaunchFailed(launch(oneBundle().noLaunchFramework().json(),
					"-l", "tck.stopevent=ERROR"));

			// So it is not used when the feature does, or it would stop with ERROR
			Result result = launch(oneBundle().json(), "-l",
					"tck.stopevent=ERROR");
			assertThat(result.exit).as(result.toString()).isZero();
		}

		private static final String	VENDOR	= "org.osgi.framework.vendor";

		/** The vendor of the framework that a launch used, for the vendor key */
		private String vendor(Result result) {
			assertThat(result.exit).as(result.toString()).isZero();
			return result.property(VENDOR);
		}

		@Test
		@DisplayName("160.4.3.2: the first suitable framework on the class path is used")
		void firstFrameworkOnTheClassPathIsUsed() throws Exception {
			String json = oneBundle().noLaunchFramework().json(VENDOR);

			// Equinox is ahead of Felix on the class path
			harness.addToClasspath(LauncherHarness.equinoxJar());
			harness.addFrameworkToClasspath();
			assertThat(vendor(launch(json))).containsIgnoringCase("Eclipse");
		}

		@Test
		@DisplayName("160.4.3.2: the first suitable framework on the class path is used, whichever it is")
		void classPathOrderDecidesWhichFrameworkIsUsed() throws Exception {
			String json = oneBundle().noLaunchFramework().json(VENDOR);

			// With Felix ahead of Equinox, so it is the order and not the framework
			harness.addFrameworkToClasspath();
			harness.addToClasspath(LauncherHarness.equinoxJar());
			assertThat(vendor(launch(json))).containsIgnoringCase("Apache");
		}

		@Test
		@DisplayName("160.4.2.2: the first listed artifact is used when more than one is available")
		void firstListedFrameworkIsUsedWhenBothAreAvailable() throws Exception {
			harness.installEquinox();

			String equinoxFirst = oneBundle().frameworkArtifacts("mandatory",
					LauncherHarness.EQUINOX_ID, FRAMEWORK_ID).json(VENDOR);
			assertThat(vendor(launch(equinoxFirst))).containsIgnoringCase("Eclipse");

			String felixFirst = oneBundle().frameworkArtifacts("mandatory",
					FRAMEWORK_ID, LauncherHarness.EQUINOX_ID).json(VENDOR);
			assertThat(vendor(launch(felixFirst))).containsIgnoringCase("Apache");
		}

		@Test
		@DisplayName("160.4.3.2: a framework named by the feature is used in preference to the first on the class path")
		void featureFrameworkIsPreferredToAnotherOnTheClassPath()
				throws Exception {
			harness.addToClasspath(LauncherHarness.equinoxJar());

			String json = oneBundle().json(VENDOR);
			assertThat(vendor(launch(json))).containsIgnoringCase("Apache");
		}
	}

	@Nested
	@DisplayName("160.4.2.4 The Feature Launcher Command Line")
	class CommandLine {

		@Test
		@DisplayName("160.4.2.4: the command waits for the framework to stop and exits 0")
		void launchWaitsForTheFrameworkToStopAndExitsZero() throws Exception {
			Result result = launch(oneBundle().json());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).hasSize(1);
		}

		@Test
		@DisplayName("160.4.2.4: an unreadable feature file is rejected")
		void unreadableFeatureFileIsRejected() throws Exception {
			assertThat(launch(oneBundle().json()).exit).isZero();

			Result result = harness
					.run("-f", dir.resolve("absent.json").toString());
			assertInvalidArguments(result);
		}

		@Test
		@DisplayName("160.4.2.4: -f together with a feature argument is rejected")
		void featureFileAndFeatureArgumentTogetherAreRejected()
				throws Exception {
			String file = harness.writeFeature(oneBundle().json()).toString();
			assertThat(harness.run("-f", file).exit).isZero();

			Result result = harness.run("-f", file, file);
			assertFailed(result);
			assertThat(result.exit).as(result.toString()).isEqualTo(EXIT_INVALID_ARGUMENTS);
			assertThat(result.error).isNotEmpty();
			assertThat(result.lines("TCK-START ")).isEmpty();
		}

		@Test
		@DisplayName("160.4.2.4: a value that cannot be converted is rejected")
		void unconvertibleConfigurationValueIsRejected() throws Exception {
			String json = oneBundle().json();
			assertThat(launch(json, "-c", "configuration.timeout=1000").exit)
					.isZero();

			// A Long is an optional minus sign followed by decimal digits
			assertThat(launch(json, "-c", "configuration.timeout=-1").exit)
					.isZero();

			for (String bad : Arrays.asList("notanumber", "+1", "1.5", "0x10",
					"")) {
				Result result = launch(json, "-c",
						"configuration.timeout=" + bad);
				assertFailed(result);
				assertThat(result.exit).as(result.toString())
						.isEqualTo(EXIT_INVALID_ARGUMENTS);
				assertThat(result.error).isNotEmpty();
			}
		}

		@Test
		@DisplayName("160.4.2.4: a repeated option applies every occurrence")
		void repeatedCommandLineOptionsAreAllApplied() throws Exception {
			String json = oneBundle().json("tck.a", "tck.b");
			Result result = launch(json, "-l", "tck.a=1", "-l", "tck.b=2");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.property("tck.a")).isEqualTo("1");
			assertThat(result.property("tck.b")).isEqualTo("2");
		}

		@Test
		@DisplayName("160.4.2.4: the first equals sign ends the key and the rest is the value")
		void firstEqualsSignSplitsThePair() throws Exception {
			String json = oneBundle().json("tck.eq", "tck.comma", "tck.empty");
			Result result = launch(json, "-l", "tck.eq=a=b", "-l",
					"tck.comma=a,b", "-l", "tck.empty=");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.property("tck.eq")).isEqualTo("a=b");
			assertThat(result.property("tck.comma")).isEqualTo("a,b");
			assertThat(result.property("tck.empty")).isEmpty();
		}

		// The JDK does not escape embedded quotation marks when it starts a
		// process on Windows, so java.exe would remove them from the arguments
		@DisabledOnOs(OS.WINDOWS)
		@Test
		@DisplayName("160.4.2.4: backslashes and quotation marks in a value are literal")
		void backslashesAndQuotesAreLiteral() throws Exception {
			String json = oneBundle().json("tck.path", "tck.trailing",
					"tck.quoted", "tck.escape");
			Result result = launch(json, "-l", "tck.path=C:\\dir\\sub", "-l",
					"tck.trailing=C:\\dir\\", "-l", "tck.quoted=\"x\"", "-l",
					"tck.escape=a\\,b");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.property("tck.path")).isEqualTo("C:\\dir\\sub");
			assertThat(result.property("tck.trailing")).isEqualTo("C:\\dir\\");
			assertThat(result.property("tck.quoted")).isEqualTo("\"x\"");
			assertThat(result.property("tck.escape")).isEqualTo("a\\,b");
		}

		@Test
		@DisplayName("160.4.2.4: the last occurrence of a key takes precedence")
		void lastOccurrenceOfAKeyWins() throws Exception {
			Result result = launch(oneBundle().json("tck.a"), "-l", "tck.a=1",
					"-l", "tck.a=2");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.property("tck.a")).isEqualTo("2");
		}

		@Test
		@DisplayName("160.4.2.4: a value without an equals sign or with an empty key is invalid")
		void missingEqualsSignOrEmptyKeyIsInvalid() throws Exception {
			String json = oneBundle().json();
			assertThat(launch(json, "-l", "tck.a=1").exit).isZero();

			for (String option : Arrays.asList("-l", "-v", "-c")) {
				for (String bad : Arrays.asList("novalue", "=value")) {
					Result result = launch(json, option, bad);
					assertThat(result.exit).as(option + " " + bad + "\n" + result)
							.isEqualTo(EXIT_INVALID_ARGUMENTS);
					assertThat(result.error).isNotEmpty();
					assertThat(result.lines("TCK-START ")).isEmpty();
				}
			}

			// An empty repository URI is not valid either
			Result result = launch(json, "-a", "");
			assertThat(result.exit).as(result.toString())
					.isEqualTo(EXIT_INVALID_ARGUMENTS);
			assertThat(result.error).isNotEmpty();
			assertThat(result.lines("TCK-START ")).isEmpty();
		}

		@Test
		@DisplayName("160.4.2.4: a long option accepts an equals sign before its value")
		void longOptionAcceptsEqualsSign() throws Exception {
			Result result = launch(oneBundle().json("tck.a"),
					"--launch-property=tck.a=1=2");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.property("tck.a")).isEqualTo("1=2");
		}

		@Test
		@DisplayName("160.4.2.4: a variable takes the type of its default and a null default is a String")
		void variableTakesTheTypeOfItsDefault() throws Exception {
			FeatureBuilder feature = oneBundle().variable("text", "\"x\"")
					.variable("flag", "false").variable("count", "5")
					.variable("required", null)
					.launchProperty("tck.text", "\"${text}\"")
					.launchProperty("tck.flag", "\"${flag}\"")
					.launchProperty("tck.count", "\"${count}\"")
					.launchProperty("tck.required", "\"${required}\"");
			String json = feature.json("tck.text", "tck.flag", "tck.count",
					"tck.required");

			Result valid = launch(json, "-v", "text=007", "-v", "flag=true",
					"-v", "count=6", "-v", "required=yes");
			assertThat(valid.exit).as(valid.toString()).isZero();
			assertThat(valid.property("tck.text")).isEqualTo("007");
			assertThat(valid.property("tck.flag")).isEqualTo("true");
			assertThat(valid.property("tck.count")).isEqualTo("6");
			assertThat(valid.property("tck.required")).isEqualTo("yes");

			// A BigDecimal is a number in the JSON number syntax
			for (String good : Arrays.asList("count=-1", "count=1.5",
					"count=1e3")) {
				Result result = launch(json, "-v", "required=given", "-v",
						good);
				assertThat(result.exit).as(good + "\n" + result).isZero();
			}

			for (String bad : Arrays.asList("flag=yes", "flag=TRUE", "flag=",
					"count=six", "count=0x10", "count=", "count=+1",
					"count=.5", "count=01", "count=1.")) {
				Result result = launch(json, "-v", "required=given", "-v",
						bad);
				assertThat(result.exit).as(bad + "\n" + result).isEqualTo(EXIT_INVALID_ARGUMENTS);
				assertThat(result.error).isNotEmpty();
				assertThat(result.lines("TCK-START ")).isEmpty();
			}
		}

		@Test
		@DisplayName("160.4.2.4: a repository property takes its documented type")
		void repositoryPropertiesTakeTheirDocumentedType() throws Exception {
			String json = oneBundle().json();
			String repo = harness.repositoryUri();
			Result valid = launch(json, "-a", repo + ",snapshot=false", "-a",
					repo + ",release=true");
			assertThat(valid.exit).as(valid.toString()).isZero();
			assertThat(valid.lines("TCK-START ")).hasSize(1);

			Result invalid = launch(json, "-a", repo + ",snapshot=yes");
			assertThat(invalid.exit).as(invalid.toString()).isEqualTo(EXIT_INVALID_ARGUMENTS);
			assertThat(invalid.error).isNotEmpty();
			assertThat(invalid.lines("TCK-START ")).isEmpty();
		}

		@Test
		@DisplayName("160.4.2.4: a repository property value may contain commas and a URI needs a comma written as %2C")
		void repositoryPropertyValueMayContainCommas() throws Exception {
			String json = oneBundle().json();
			String repo = harness.repositoryUri();
			Result result = launch(json, "-a", repo + ",name=one,two");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).hasSize(1);

			for (String bad : Arrays.asList(",name=x", repo + ",name",
					repo + ",=x")) {
				Result invalid = launch(json, "-a", bad);
				assertThat(invalid.exit).as(bad + "\n" + invalid).isEqualTo(EXIT_INVALID_ARGUMENTS);
				assertThat(invalid.error).isNotEmpty();
			}
		}

		@Test
		@DisplayName("160.4.2.4: repeating -a with the same URI adds properties and no repository")
		void repeatedRepositoryUriAddsNoRepository() throws Exception {
			Result result = launch(oneBundle().json(), "-a",
					harness.repositoryUri() + ",name=first", "-a",
					harness.repositoryUri() + ",name=second");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).hasSize(1);
		}

		@Test
		@DisplayName("160.4.2.4: a framework that stops for an update is waited for until it stops again")
		void updateRestartIsWaitedFor() throws Exception {
			FeatureBuilder feature = oneBundle().launchProperty("tck.restart",
					"\"yes\"");
			Result result = launch(feature.json());
			assertThat(result.exit).as(result.toString()).isZero();
			// Once for the first start and once after the restart
			assertThat(result.lines("TCK-START ")).hasSize(2);
		}

		// The JDK does not escape embedded quotation marks when it starts a
		// process on Windows, so java.exe would remove them from the arguments
		@DisabledOnOs(OS.WINDOWS)
		@Test
		@DisplayName("160.4.2.4: the feature may be given as an argument instead of a file")
		void featureJsonArgumentIsAccepted() throws Exception {
			Result result = harness.run(oneBundle().json());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).hasSize(1);
		}

		@Test
		@DisplayName("160.4.2.4: the long names of -f, -a, -l, -v and -c are accepted, with a separate value or after an equals sign")
		void longOptionNamesAreAccepted() throws Exception {
			// The harness always passes its own repository, so the bundle is
			// in another one that only the long option can supply
			Path other = harness.createRepository("other");
			harness.installBundle(other, "tck.long");
			FeatureBuilder feature = new FeatureBuilder()
					.bundle("tck.long", null)
					.variable("greeting", "\"hello\"")
					.launchProperty("tck.greeting", "\"${greeting}\"");
			String file = harness
					.writeFeature(feature.json("tck.greeting", "tck.a"))
					.toString();
			String repo = other.toUri().toString();

			Result separate = harness.run("--feature-file", file,
					"--artifact-repository", repo, "--launch-property",
					"tck.a=1", "--variable-override", "greeting=world",
					"--configuration", "configuration.timeout=1000");
			assertThat(separate.exit).as(separate.toString()).isZero();
			assertThat(separate.lines("TCK-START ")).hasSize(1);
			assertThat(separate.property("tck.a")).isEqualTo("1");
			assertThat(separate.property("tck.greeting")).isEqualTo("world");

			Result equals = harness.run("--feature-file=" + file,
					"--artifact-repository=" + repo,
					"--launch-property=tck.a=2",
					"--variable-override=greeting=again",
					"--configuration=configuration.timeout=1000");
			assertThat(equals.exit).as(equals.toString()).isZero();
			assertThat(equals.lines("TCK-START ")).hasSize(1);
			assertThat(equals.property("tck.a")).isEqualTo("2");
			assertThat(equals.property("tck.greeting")).isEqualTo("again");
		}

		@Test
		@DisplayName("160.4.2.4: a key or a value is not trimmed")
		void keysAndValuesAreNotTrimmed() throws Exception {
			String json = oneBundle().json("tck.pad", " tck.key");
			Result result = launch(json, "-l", "tck.pad= v ", "-l",
					" tck.key=w");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.property("tck.pad")).isEqualTo(" v ");
			assertThat(result.property(" tck.key")).isEqualTo("w");
		}

		@Test
		@DisplayName("160.4.2.4: the last occurrence of a variable or a configuration key takes precedence")
		void lastOccurrenceWinsForVariablesAndConfiguration()
				throws Exception {
			FeatureBuilder feature = oneBundle()
					.variable("greeting", "\"hello\"")
					.launchProperty("tck.greeting", "\"${greeting}\"");
			String json = feature.json("tck.greeting");

			Result variable = launch(json, "-v", "greeting=first", "-v",
					"greeting=second");
			assertThat(variable.exit).as(variable.toString()).isZero();
			assertThat(variable.property("tck.greeting")).isEqualTo("second");

			// The earlier value cannot be converted, but it is replaced and
			// ignored, so it does not make the arguments invalid
			Result configuration = launch(json, "-c",
					"configuration.timeout=notanumber", "-c",
					"configuration.timeout=1000");
			assertThat(configuration.exit).as(configuration.toString())
					.isZero();
		}

		@Test
		@DisplayName("160.4.2.4: a comma in a repository URI is written as %2C")
		void commaInARepositoryUriIsWrittenAsPercent2C() throws Exception {
			// Only this repository holds the bundle, so it must be used
			Path repository = harness.createCommaRepository();
			harness.installBundle(repository, "tck.comma");
			String json = new FeatureBuilder().bundle("tck.comma", null)
					.json();

			Result result = launch(json, "-a",
					LauncherHarness.uriWithEscapedComma(repository));
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START "))
					.containsExactly("tck.comma startlevel=1");
		}

		@Test
		@DisplayName("160.4.2.4: the command does not exit until the framework has stopped")
		void commandWaitsForTheFrameworkToStop() throws Exception {
			// Unlike launchWaitsForTheFrameworkToStopAndExitsZero, the delay
			// catches a launcher that exits right after launching the framework
			FeatureBuilder feature = oneBundle().launchProperty("tck.delay",
					"\"3000\"");
			Result result = launch(feature.json());
			assertThat(result.exit).as(result.toString()).isZero();
			// Reported when the framework stops, which is after the delay
			assertThat(result.lines("TCK-STOP ")).contains("tck.one");
		}

		@Test
		@DisplayName("160.4.2.4: a feature must be given")
		void noFeatureIsRejected() throws Exception {
			assertThat(launch(oneBundle().json()).exit).isZero();

			assertInvalidArguments(harness.run());
		}

		@Test
		@DisplayName("160.4.2.4: an option that is not defined is rejected")
		void unknownOptionIsRejected() throws Exception {
			String json = oneBundle().json();
			assertThat(launch(json).exit).isZero();

			for (String unknown : Arrays.asList("--bogus", "--bogus=value",
					"--impl", "-z")) {
				assertInvalidArguments(launch(json, unknown));
			}
		}

		@Test
		@DisplayName("160.4.2.4: feature JSON that cannot be read is a failed launch")
		void malformedFeatureJsonIsALaunchFailure() throws Exception {
			String json = oneBundle().json();
			assertThat(launch(json).exit).isZero();

			String malformed = "{\"id\":";
			assertLaunchFailed(launch(malformed));
			assertLaunchFailed(harness.run(malformed));
		}

		private FeatureBuilder withExtension() {
			return oneBundle().extension("tck-ext",
					"{\"kind\":\"mandatory\",\"type\":\"json\",\"json\":{}}");
		}

		@Test
		@DisplayName("160.4.2.4: every decorator given with -d is called, in the order given")
		void decoratorsAreCalled() throws Exception {
			harness.addToClasspath(TckDecorators.class);
			String json = oneBundle().json();
			Result without = launch(json);
			assertThat(without.exit).as(without.toString()).isZero();
			assertThat(without.lines("TCK-DECORATOR ")).isEmpty();

			Result result = launch(json, "-d", TckDecorators.First.class.getName(),
					"--decorator=" + TckDecorators.Second.class.getName());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-DECORATOR ")).as(result.toString())
					.containsExactly("First", "Second");

			// The long option name with a separate value
			Result separate = launch(json, "--decorator",
					TckDecorators.Second.class.getName());
			assertThat(separate.exit).as(separate.toString()).isZero();
			assertThat(separate.lines("TCK-DECORATOR "))
					.as(separate.toString()).containsExactly("Second");
		}

		@Test
		@DisplayName("160.4.2.4: a decorator that abandons the operation fails the launch")
		void decoratorCanAbandon() throws Exception {
			harness.addToClasspath(TckDecorators.class);
			String json = oneBundle().json();
			assertThat(
					launch(json, "-d", TckDecorators.First.class.getName()).exit)
							.isZero();

			Result result = launch(json, "-d",
					TckDecorators.Abandon.class.getName());
			assertLaunchFailed(result);
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.isEmpty();
		}

		@Test
		@DisplayName("160.4.2.4: an extension handler given with -e handles the extension it is named for")
		void extensionHandlersAreCalled() throws Exception {
			harness.addToClasspath(TckDecorators.class);
			String json = withExtension().json();
			// A mandatory extension that nothing handles fails the launch
			assertLaunchFailed(launch(json));

			Result result = launch(json, "-e",
					"tck-ext=" + TckDecorators.Handler.class.getName());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-HANDLER ")).as(result.toString())
					.containsExactly("Handler tck-ext");

			// The long option name, with a separate value and after an equals sign
			for (String[] options : new String[][] {
					{ "--extension-handler",
							"tck-ext=" + TckDecorators.Handler.class.getName() },
					{ "--extension-handler=tck-ext="
							+ TckDecorators.Handler.class.getName() } }) {
				Result longForm = launch(json, options);
				assertThat(longForm.exit).as(longForm.toString()).isZero();
				assertThat(longForm.lines("TCK-HANDLER "))
						.as(longForm.toString())
						.containsExactly("Handler tck-ext");
			}
		}

		@Test
		@DisplayName("160.4.2.4: -e may be repeated, one extension handler for each extension")
		void extensionHandlersMayBeRepeated() throws Exception {
			harness.addToClasspath(TckDecorators.class);
			String json = withExtension()
					.extension("tck-other",
							"{\"kind\":\"mandatory\",\"type\":\"json\",\"json\":{}}")
					.json();
			Result result = launch(json, "-e",
					"tck-ext=" + TckDecorators.Handler.class.getName(), "-e",
					"tck-other=" + TckDecorators.OtherHandler.class.getName());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-HANDLER ")).as(result.toString())
					.containsExactlyInAnyOrder("Handler tck-ext",
							"OtherHandler tck-other");
		}

		@Test
		@DisplayName("160.4.2.4: only the last -e for an extension takes effect, so an earlier one is not checked")
		void lastExtensionHandlerTakesPrecedence() throws Exception {
			harness.addToClasspath(TckDecorators.class);
			String json = withExtension().json();

			Result result = launch(json, "-e", "tck-ext=org.osgi.tck.NoSuchClass",
					"-e", "tck-ext=" + TckDecorators.Handler.class.getName());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-HANDLER ")).as(result.toString())
					.containsExactly("Handler tck-ext");

			assertInvalidArguments(launch(json, "-e",
					"tck-ext=" + TckDecorators.Handler.class.getName(), "-e",
					"tck-ext=org.osgi.tck.NoSuchClass"));
		}

		@Test
		@DisplayName("160.4.2.4: a framework that stops with ERROR or STOPPED_BOOTCLASSPATH_MODIFIED fails the command")
		void stopEventsSetTheExitStatus() throws Exception {
			harness.useStopEventFramework();
			String json = oneBundle().noLaunchFramework().json();

			Result stopped = launch(json, "-l", "tck.stopevent=STOPPED");
			assertThat(stopped.exit).as(stopped.toString()).isZero();
			assertThat(stopped.lines("TCK-START ")).as(stopped.toString())
					.isNotEmpty();

			for (String event : Arrays.asList("ERROR",
					"STOPPED_BOOTCLASSPATH_MODIFIED")) {
				assertLaunchFailed(launch(json, "-l", "tck.stopevent=" + event));
			}
		}

		private static final String	CONFIGURATION	= "{\"tck.key\":\"value\"}";

		@Test
		@DisplayName("160.4.3.5: a configuration.timeout of -1 does not wait for the configurations")
		void negativeTimeoutDoesNotWait() throws Exception {
			// There is no Configuration Admin, so an implementation that waited
			// for the configurations would fail the launch when the wait expired
			Result result = launch(
					oneBundle().configuration("tck.pid", CONFIGURATION).json(),
					"-c", "configuration.timeout=-1");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.isNotEmpty();
		}

		@Test
		@DisplayName("160.4.2.4: a decorator or extension handler class that cannot be loaded is invalid arguments")
		void missingClassIsRejected() throws Exception {
			harness.addToClasspath(TckDecorators.class);
			String json = withExtension().json();
			assertThat(launch(json, "-d", TckDecorators.First.class.getName(),
					"-e", "tck-ext=" + TckDecorators.Handler.class.getName())
							.exit).isZero();

			assertInvalidArguments(
					launch(json, "-d", "org.osgi.tck.NoSuchClass", "-e",
							"tck-ext=" + TckDecorators.Handler.class.getName()));
			assertInvalidArguments(launch(json, "-d",
					TckDecorators.First.class.getName(), "-e",
					"tck-ext=org.osgi.tck.NoSuchClass"));
		}

		@Test
		@DisplayName("160.4.2.4: a decorator or extension handler class that is not of the required type or cannot be instantiated is invalid arguments")
		void unusableClassIsRejected() throws Exception {
			harness.addToClasspath(TckDecorators.class);
			String json = withExtension().json();
			assertThat(launch(json, "-d", TckDecorators.First.class.getName(),
					"-e", "tck-ext=" + TckDecorators.Handler.class.getName())
							.exit).isZero();

			// The mandatory extension is handled, so only the class given with
			// -d can be the reason for the failure
			String handler = "tck-ext=" + TckDecorators.Handler.class.getName();
			for (String unusable : Arrays.asList(
					TckDecorators.NotPublic.class.getName(),
					TckDecorators.NoPublicConstructor.class.getName())) {
				assertInvalidArguments(
						launch(json, "-d", unusable, "-e", handler));
			}
			for (String unusable : Arrays.asList(
					TckDecorators.NotPublicHandler.class.getName(),
					TckDecorators.NoPublicConstructorHandler.class
							.getName())) {
				assertInvalidArguments(
						launch(json, "-e", "tck-ext=" + unusable));
			}

			// A class of the wrong type, including one for the other option
			assertInvalidArguments(launch(json, "-d",
					TckDecorators.NotAHandler.class.getName(), "-e", handler));
			assertInvalidArguments(launch(json, "-d",
					TckDecorators.Handler.class.getName(), "-e", handler));
			assertInvalidArguments(launch(json, "-e",
					"tck-ext=" + TckDecorators.NotAHandler.class.getName()));
			assertInvalidArguments(launch(json, "-e",
					"tck-ext=" + TckDecorators.First.class.getName()));
		}
	}

	@Nested
	@DisplayName("160.4.3.5 Starting the framework")
	class LaunchFailures {

		/** Keeps the first bundle running until the launch has failed or finished */
		private static final String	DELAY	= "1000";

		private FeatureBuilder feature() {
			return oneBundle().launchProperty("tck.delay", "\"" + DELAY + "\"");
		}

		@Test
		@DisplayName("160.4.3.5: a bundle that fails to resolve fails the launch of a complete Feature")
		void unresolvedBundleFailsTheLaunchOfACompleteFeature()
				throws Exception {
			harness.installBundle("tck.unresolved", RecorderActivator.class,
					"Import-Package", "org.osgi.framework,tck.no.such.package");

			Result result = launch(feature().bundleArtifact("tck.unresolved", null)
					.json());
			assertLaunchFailed(result);
		}

		@Test
		@DisplayName("160.4.3.5: a bundle that fails to resolve does not fail the launch of an incomplete Feature")
		void unresolvedBundleDoesNotFailTheLaunchOfAnIncompleteFeature()
				throws Exception {
			harness.installBundle("tck.unresolved", RecorderActivator.class,
					"Import-Package", "org.osgi.framework,tck.no.such.package");

			Result result = launch(feature().incomplete()
					.bundleArtifact("tck.unresolved", null).json());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.containsExactly("tck.one startlevel=1");
		}

		@Test
		@DisplayName("160.4.3.5, 160.4.3.6: a bundle that fails to start fails the launch, and the framework is stopped")
		void bundleThatFailsToStartFailsTheLaunchAndTheFrameworkIsStopped()
				throws Exception {
			harness.installBundle("tck.failing", FailingActivator.class);

			Result result = launch(feature().bundleArtifact("tck.failing", null)
					.json());
			assertLaunchFailed(result);
			// The first bundle was started, and is stopped with the framework
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.containsExactly("tck.one startlevel=1");
			assertThat(result.lines("TCK-STOP ")).as(result.toString())
					.containsExactly("tck.one");
		}

		@Test
		@DisplayName("160.4.3.5: an extension bundle is not started")
		void extensionBundleIsNotStarted() throws Exception {
			// An extension bundle may have no imports, so the default is left out
			harness.installBundle("tck.extension", null, "Import-Package", null,
					"Fragment-Host", "system.bundle;extension:=framework");

			Result result = launch(feature().bundleArtifact("tck.extension", null)
					.json());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.containsExactly("tck.one startlevel=1");
		}

		@Test
		@DisplayName("160.4.3.5: a fragment is not started")
		void fragmentIsNotStarted() throws Exception {
			harness.installBundle("tck.fragment", null, "Fragment-Host",
					"tck.one");

			// Starting a fragment is an error, so only a launcher that skips it succeeds
			Result result = launch(feature().bundleArtifact("tck.fragment", null)
					.json());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.containsExactly("tck.one startlevel=1");
		}
	}

	@Nested
	@DisplayName("160.4.3.4 Configurations")
	class Configurations {

		@BeforeEach
		void installConfigurationAdmin() throws Exception {
			harness.installConfigurationAdmin();
			harness.installBundle("tck.config", ConfigReporter.class,
					"Import-Package",
					"org.osgi.framework,org.osgi.service.cm,org.osgi.util.tracker");
		}

		/** Configuration Admin, and a bundle that reports what it holds */
		private FeatureBuilder feature(int configurations) {
			return new FeatureBuilder()
					.bundleId(LauncherHarness.CONFIGADMIN_ID, null)
					.bundle("tck.config", null)
					.launchProperty("tck.configs", "\"" + configurations + "\"");
		}

		@Test
		@DisplayName("160.4.3.4: the configurations of the Feature are created when Configuration Admin is registered")
		void configurationsAreCreated() throws Exception {
			String json = feature(1).configuration("tck.pid",
					"{\"tck.key\":\"value\",\"tck.number:Long\":5,\"tck.flag\":true}")
					.json();

			Result result = launch(json);
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-CONFIG ")).as(result.toString())
					.containsExactly("tck.pid - tck.flag=true(Boolean) tck.key=value tck.number=5(Long)");
		}

		@Test
		@DisplayName("160.4.3.4: a factory configuration is created for its factory PID")
		void factoryConfigurationsAreCreated() throws Exception {
			String json = feature(2)
					.configuration("tck.factory~one", "{\"tck.key\":\"first\"}")
					.configuration("tck.factory~two", "{\"tck.key\":\"second\"}")
					.json();

			Result result = launch(json);
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-CONFIG ")).as(result.toString())
					.containsExactlyInAnyOrder(
							"tck.factory~one tck.factory tck.key=first",
							"tck.factory~two tck.factory tck.key=second");
		}

		@Test
		@DisplayName("160.3.2, 160.4.3.4: variables are replaced in the configurations")
		void variablesAreReplacedInConfigurations() throws Exception {
			String json = feature(1).variable("greeting", "\"hello\"")
					.configuration("tck.pid", "{\"tck.key\":\"${greeting}\"}")
					.json();

			Result defaulted = launch(json);
			assertThat(defaulted.exit).as(defaulted.toString()).isZero();
			assertThat(defaulted.lines("TCK-CONFIG ")).as(defaulted.toString())
					.containsExactly("tck.pid - tck.key=hello");

			Result overridden = launch(json, "-v", "greeting=world");
			assertThat(overridden.exit).as(overridden.toString()).isZero();
			assertThat(overridden.lines("TCK-CONFIG "))
					.as(overridden.toString())
					.containsExactly("tck.pid - tck.key=world");
		}

		@Test
		@DisplayName("160.4.3.5: a configuration.timeout of -1 does not stop the configurations being created")
		void configurationsAreCreatedAfterANegativeTimeout() throws Exception {
			String json = feature(1)
					.configuration("tck.pid", "{\"tck.key\":\"value\"}").json();

			Result result = launch(json, "-c", "configuration.timeout=-1");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-CONFIG ")).as(result.toString())
					.containsExactly("tck.pid - tck.key=value");
		}

		@Test
		@DisplayName("160.4.3.5: a long configuration.timeout does not prevent the configurations being created")
		void configurationsAreCreatedWithALongTimeout() throws Exception {
			String json = feature(1)
					.configuration("tck.pid", "{\"tck.key\":\"value\"}").json();

			Result result = launch(json, "-c", "configuration.timeout=10000");
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-CONFIG ")).as(result.toString())
					.containsExactly("tck.pid - tck.key=value");
		}
	}

	@Nested
	@DisplayName("160.4.3.4 Installing bundles and configurations")
	class InstallingBundles {

		@Test
		@DisplayName("160.4.3.4: bundles are installed in the order the feature declares them")
		void bundlesAreInstalledAndStartedInDeclaredOrder() throws Exception {
			FeatureBuilder feature = new FeatureBuilder()
					.bundle("tck.three", null).bundle("tck.one", null)
					.bundle("tck.two", null);
			Result result = launch(feature.json());
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START "))
					.map(line -> line.substring(0, line.indexOf(' ')))
					.containsExactly("tck.three", "tck.one", "tck.two");
		}

		@Test
		@DisplayName("160.4.3.4: a bundle that the framework finds to be a duplicate is a success, at the lower start level")
		void duplicateBundleIsASuccessAtTheLowerStartLevel() throws Exception {
			harness.installBundle("tck.copy", "tck.one");
			// The bundle stops the framework by its symbolic name, which is tck.one
			FeatureBuilder feature = new FeatureBuilder()
					.bundle("tck.one", "\"bundleStartLevel\":5")
					.bundleArtifact("tck.copy", "\"bundleStartLevel\":3")
					.launchProperty(BEGINNING, "\"5\"");
			Result result = launch(feature.json());
			assertThat(result.exit).as(result.toString()).isZero();
			// One bundle, which keeps the lower of the two start levels
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.containsExactly("tck.one startlevel=3");

			// The start level of the one that failed to install is the lower
			// when it is declared first, too
			FeatureBuilder reversed = new FeatureBuilder()
					.bundle("tck.one", "\"bundleStartLevel\":3")
					.bundleArtifact("tck.copy", "\"bundleStartLevel\":5")
					.launchProperty(BEGINNING, "\"5\"");
			Result second = launch(reversed.json());
			assertThat(second.exit).as(second.toString()).isZero();
			assertThat(second.lines("TCK-START ")).as(second.toString())
					.containsExactly("tck.one startlevel=3");
		}
	}

	@Nested
	@DisplayName("160.4.3.1 Feature Decoration, extensions without a handler")
	class ExtensionsWithoutAHandler {

		private String withExtension(String kind) {
			return oneBundle().extension("tck-unknown-extension",
					"{\"kind\":\"" + kind
							+ "\",\"type\":\"json\",\"json\":{}}")
					.json();
		}

		@Test
		@DisplayName("160.4.3.1: a mandatory extension that no handler handles fails the launch")
		void mandatoryExtensionFailsTheLaunch() throws Exception {
			assertLaunchFailed(launch(withExtension("mandatory")));
		}

		@Test
		@DisplayName("160.4.3.1: an optional extension that no handler handles is ignored")
		void optionalExtensionIsIgnored() throws Exception {
			Result result = launch(withExtension("optional"));
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.containsExactly("tck.one startlevel=1");
		}

		@Test
		@DisplayName("160.4.3.1: a transient extension that no handler handles is ignored")
		void transientExtensionIsIgnored() throws Exception {
			Result result = launch(withExtension("transient"));
			assertThat(result.exit).as(result.toString()).isZero();
			assertThat(result.lines("TCK-START ")).as(result.toString())
					.containsExactly("tck.one startlevel=1");
		}
	}
}
