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
import org.osgi.service.featurelauncher.LaunchException;

/**
 * Tests the framework launch properties of the Java API that cannot be
 * represented as properties.
 */
@DisplayName("160.4.2.1 Framework launch properties, Java API")
public class LaunchPropertiesApiTest extends LauncherApiSupport {

	private void assertLaunchFails(String rawValue) {
		String json = json(Collections.emptyMap(),
				map("tck.bad", rawValue));
		assertThatThrownBy(() -> builder(json).launchFramework())
				.as(rawValue).isInstanceOf(LaunchException.class);
	}

	@Test
	@DisplayName("160.4.2.1: a scalar value is a framework property")
	void scalarValuesAreFrameworkProperties() throws Exception {
		String json = json(Collections.emptyMap(),
				map("tck.string", "\"x\"", "tck.number", "7", "tck.boolean",
						"true"));
		var framework = launch(builder(json));

		assertThat(property(framework, "tck.string")).isEqualTo("x");
		assertThat(property(framework, "tck.number")).isEqualTo("7");
		assertThat(property(framework, "tck.boolean")).isEqualTo("true");
	}

	@Test
	@DisplayName("160.4.2.1: a number is the text exactly as it is written in the JSON")
	void numbersAreTheirWrittenText() throws Exception {
		String json = json(Collections.emptyMap(),
				map("tck.integer", "5000", "tck.decimal", "1.0",
						"tck.negative.zero", "-0", "tck.exponent", "1e3",
						"tck.upper.exponent", "2.50E+2"));
		var framework = launch(builder(json));

		assertThat(property(framework, "tck.integer")).isEqualTo("5000");
		assertThat(property(framework, "tck.decimal")).isEqualTo("1.0");
		assertThat(property(framework, "tck.negative.zero")).isEqualTo("-0");
		assertThat(property(framework, "tck.exponent")).isEqualTo("1e3");
		assertThat(property(framework, "tck.upper.exponent"))
				.isEqualTo("2.50E+2");
	}

	@Test
	@DisplayName("160.4.2.1: a null value fails the launch")
	void nullValueFailsTheLaunch() throws Exception {
		assertLaunchFails("null");
	}

	@Test
	@DisplayName("160.4.2.1: an array value fails the launch")
	void arrayValueFailsTheLaunch() throws Exception {
		assertLaunchFails("[\"a\",\"b\"]");
	}

	@Test
	@DisplayName("160.4.2.1: an object value fails the launch")
	void objectValueFailsTheLaunch() throws Exception {
		assertLaunchFails("{\"a\":\"b\"}");
	}
}
