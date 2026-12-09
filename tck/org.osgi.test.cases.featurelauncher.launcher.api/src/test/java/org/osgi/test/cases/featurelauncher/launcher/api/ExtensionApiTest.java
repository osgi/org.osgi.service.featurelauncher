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

import java.util.Collections;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.startlevel.FrameworkStartLevel;
import org.osgi.service.featurelauncher.LaunchException;

/**
 * Tests the handling of the extensions of a Feature that the launcher does
 * not itself define, and the start level of the framework.
 */
@DisplayName("160.4.3.1 Feature Decoration, extensions")
public class ExtensionApiTest extends LauncherApiSupport {

	private String unknownExtension(String kind) {
		return "\"tck-unknown\":{\"kind\":\"" + kind
				+ "\",\"type\":\"json\",\"json\":{}}";
	}

	@Test
	@DisplayName("160.4.3.1: a mandatory extension that no handler handles fails the launch")
	void mandatoryExtensionWithoutAHandlerFailsTheLaunch() throws Exception {
		String json = json(Collections.emptyMap(), Collections.emptyMap(),
				unknownExtension("mandatory"));

		assertThatThrownBy(() -> builder(json).launchFramework())
				.isInstanceOf(LaunchException.class);
	}

	@Test
	@DisplayName("160.4.3.1: an optional extension that no handler handles is ignored")
	void optionalExtensionWithoutAHandlerIsIgnored() throws Exception {
		String json = json(Collections.emptyMap(), Collections.emptyMap(),
				unknownExtension("optional"));

		assertThat(launch(builder(json)).getBundleContext()).isNotNull();
	}

	@Test
	@DisplayName("160.4.3.1: a transient extension that no handler handles is ignored")
	void transientExtensionWithoutAHandlerIsIgnored() throws Exception {
		String json = json(Collections.emptyMap(), Collections.emptyMap(),
				unknownExtension("transient"));

		assertThat(launch(builder(json)).getBundleContext()).isNotNull();
	}

	@Test
	@DisplayName("160.3.3: the framework start level does not change when there is no minimumStartLevel")
	void frameworkStartLevelIsUnchangedWithoutAMinimum() throws Exception {
		String levels = "\"bundle-start-levels\":{\"kind\":\"optional\","
				+ "\"type\":\"json\",\"json\":{\"version\":\"1.0.0\","
				+ "\"defaultStartLevel\":5}}";
		String json = json(Collections.emptyMap(),
				map("org.osgi.framework.startlevel.beginning", "\"3\""),
				levels);

		Framework framework = launch(builder(json));

		assertThat(framework.adapt(FrameworkStartLevel.class).getStartLevel())
				.isEqualTo(3);
	}
}
