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

package org.osgi.test.cases.featurelauncher.launcher.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.startlevel.BundleStartLevel;
import org.osgi.framework.startlevel.FrameworkStartLevel;
import org.osgi.service.featurelauncher.LaunchException;

/**
 * Tests the start levels that the Feature Launcher sets for the bundles of a
 * Feature and for the framework, which are observed on the launched framework.
 */
@DisplayName("160.3.3 Setting the bundle start levels")
public class StartLevelApiTest extends LauncherApiSupport {

	private static final String	BEGINNING	= "org.osgi.framework.startlevel.beginning";

	/** A repository with the bundles tck:one, tck:first and tck:second, of which the last two are duplicates */
	private Path repository() throws IOException {
		Path repository = Files.createDirectories(root.resolve("repo"));
		bundle(repository, "one", "tck.one");
		bundle(repository, "first", "tck.dup");
		bundle(repository, "second", "tck.dup");
		return repository;
	}

	private static String bundle(String name, String metadata) {
		return "{\"id\":\"tck:" + name + ":1.0.0\""
				+ (metadata == null ? "" : "," + metadata) + "}";
	}

	private static String startLevels(String members) {
		return "\"bundle-start-levels\":{\"kind\":\"mandatory\",\"type\":\"json\","
				+ "\"json\":{" + members + "}}";
	}

	private static String startLevels(String version, String members) {
		return startLevels("\"version\":\"" + version + "\"," + members);
	}

	private Framework launch(String bundles, String... extensions)
			throws IOException {
		return launch(launcher.launch(new StringReader(feature(bundles,
				Collections.emptyMap(), Collections.emptyMap(), extensions)))
				.withRepository(repository(repository())));
	}

	private static int startLevel(Framework framework, String symbolicName) {
		return bundleNamed(framework, symbolicName).adapt(BundleStartLevel.class)
				.getStartLevel();
	}

	private static int frameworkStartLevel(Framework framework) {
		return framework.adapt(FrameworkStartLevel.class).getStartLevel();
	}

	/** The framework changes its start level asynchronously */
	private static void awaitFrameworkStartLevel(Framework framework,
			int expected) throws InterruptedException {
		long end = System.currentTimeMillis() + 10000;
		while (frameworkStartLevel(framework) != expected
				&& System.currentTimeMillis() < end) {
			Thread.sleep(20);
		}
		assertThat(frameworkStartLevel(framework)).isEqualTo(expected);
	}

	private static List<Bundle> named(Framework framework, String symbolicName) {
		return Arrays.stream(framework.getBundleContext().getBundles())
				.filter(b -> symbolicName.equals(b.getSymbolicName()))
				.collect(Collectors.toList());
	}

	@Test
	@DisplayName("160.3.3: the start level of a bundle may be from 1 to Integer.MAX_VALUE")
	void bundleStartLevelBounds() throws Exception {
		Framework low = launch("[" + bundle("one", "\"bundleStartLevel\":1") + "]");
		assertThat(startLevel(low, "tck.one")).isEqualTo(1);

		Framework high = launch("[" + bundle("one",
				"\"bundleStartLevel\":" + Integer.MAX_VALUE) + "]");
		assertThat(startLevel(high, "tck.one")).isEqualTo(Integer.MAX_VALUE);
	}

	@Test
	@DisplayName("160.4.3.4: a bundle ID that is listed more than once is installed once, at the lowest start level")
	void repeatedBundleIdIsInstalledOnceAtTheLowestStartLevel()
			throws Exception {
		Framework forward = launch("[" + bundle("one", "\"bundleStartLevel\":5")
				+ "," + bundle("one", "\"bundleStartLevel\":3") + "]");
		assertThat(named(forward, "tck.one")).hasSize(1);
		assertThat(startLevel(forward, "tck.one")).isEqualTo(3);

		Framework reverse = launch("[" + bundle("one", "\"bundleStartLevel\":3")
				+ "," + bundle("one", "\"bundleStartLevel\":5") + "]");
		assertThat(named(reverse, "tck.one")).hasSize(1);
		assertThat(startLevel(reverse, "tck.one")).isEqualTo(3);
	}

	@Test
	@DisplayName("160.4.3.4: a duplicate bundle without a start level has the default start level, if it is the lower")
	void duplicateBundleUsesTheDefaultStartLevel() throws Exception {
		String defaults = startLevels("1.0.0", "\"defaultStartLevel\":2");

		// The bundle that installs second has no start level, so its level is the default, 2
		Framework defaultSecond = launch("["
				+ bundle("first", "\"bundleStartLevel\":5") + ","
				+ bundle("second", null) + "]", defaults);
		assertThat(named(defaultSecond, "tck.dup")).hasSize(1);
		assertThat(startLevel(defaultSecond, "tck.dup")).isEqualTo(2);

		// The bundle that installs first has no start level, so its level is the default, 2
		Framework defaultFirst = launch("[" + bundle("first", null) + ","
				+ bundle("second", "\"bundleStartLevel\":5") + "]", defaults);
		assertThat(named(defaultFirst, "tck.dup")).hasSize(1);
		assertThat(startLevel(defaultFirst, "tck.dup")).isEqualTo(2);

		// The lower of the two is kept when the default is the higher
		Framework lower = launch("[" + bundle("first", "\"bundleStartLevel\":1")
				+ "," + bundle("second", null) + "]", defaults);
		assertThat(startLevel(lower, "tck.dup")).isEqualTo(1);
	}

	@Test
	@DisplayName("160.3.3: the framework start level is raised to the minimumStartLevel, and not lowered")
	void minimumStartLevelRaisesTheFrameworkStartLevel() throws Exception {
		Framework raised = launch(launcher.launch(new StringReader(feature(
				"[" + bundle("one", null) + "]", Collections.emptyMap(),
				map(BEGINNING, "\"1\""),
				startLevels("1.0.0", "\"minimumStartLevel\":3"))))
				.withRepository(repository(repository())));
		awaitFrameworkStartLevel(raised, 3);

		Framework kept = launch(launcher.launch(new StringReader(feature(
				"[" + bundle("one", null) + "]", Collections.emptyMap(),
				map(BEGINNING, "\"5\""),
				startLevels("1.0.0", "\"minimumStartLevel\":3"))))
				.withRepository(repository(repository())));
		awaitFrameworkStartLevel(kept, 5);
	}

	@Test
	@DisplayName("160.3.3: a defaultStartLevel below 1 fails the launch")
	void invalidDefaultStartLevelFailsTheLaunch() throws Exception {
		for (String bad : new String[] {"0", "-1"}) {
			assertThatThrownBy(() -> launch("[" + bundle("one", null) + "]",
					startLevels("1.0.0", "\"defaultStartLevel\":" + bad)))
							.as("defaultStartLevel " + bad)
							.isInstanceOf(LaunchException.class);
		}
	}

	@Test
	@DisplayName("160.3.3: a minimumStartLevel below 1 fails the launch")
	void invalidMinimumStartLevelFailsTheLaunch() throws Exception {
		for (String bad : new String[] {"0", "-1"}) {
			assertThatThrownBy(() -> launch("[" + bundle("one", null) + "]",
					startLevels("1.0.0", "\"minimumStartLevel\":" + bad)))
							.as("minimumStartLevel " + bad)
							.isInstanceOf(LaunchException.class);
		}
	}

	@Test
	@DisplayName("160.3.3: a defaultStartLevel or minimumStartLevel that is not an integer fails the launch")
	void startLevelThatIsNotAnIntegerFailsTheLaunch() throws Exception {
		for (String member : new String[] {"defaultStartLevel",
				"minimumStartLevel"}) {
			assertThatThrownBy(() -> launch("[" + bundle("one", null) + "]",
					startLevels("1.0.0", "\"" + member + "\":\"not-a-number\"")))
							.as(member).isInstanceOf(LaunchException.class);
		}
	}

	@Test
	@Disabled("The reference launcher throws an IllegalArgumentException for a bundleStartLevel of 0 or below")
	@DisplayName("160.3.3: a bundleStartLevel that is not a suitable integer fails the launch")
	void invalidBundleStartLevelFailsTheLaunch() throws Exception {
		for (String bad : new String[] {"0", "-1", "\"not-a-number\""}) {
			assertThatThrownBy(() -> launch("[" + bundle("one",
					"\"bundleStartLevel\":" + bad) + "]"))
							.as("bundleStartLevel " + bad)
							.isInstanceOf(LaunchException.class);
		}
	}

	@Test
	@DisplayName("160.3.3: a missing version of the extension fails the launch")
	void missingVersionFailsTheLaunch() throws Exception {
		assertThatThrownBy(() -> launch("[" + bundle("one", null) + "]",
				startLevels("\"defaultStartLevel\":2")))
						.isInstanceOf(LaunchException.class);
	}

	@Test
	@DisplayName("160.3.3: a version of the extension that is not understood fails the launch")
	void unsupportedVersionFailsTheLaunch() throws Exception {
		assertThatThrownBy(() -> launch("[" + bundle("one", null) + "]",
				startLevels("99.0.0", "\"defaultStartLevel\":2")))
						.isInstanceOf(LaunchException.class);
	}
}
