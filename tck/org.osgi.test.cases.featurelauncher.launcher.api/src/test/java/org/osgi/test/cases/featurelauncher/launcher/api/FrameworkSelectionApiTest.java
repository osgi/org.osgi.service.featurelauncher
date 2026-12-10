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

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.service.featurelauncher.LaunchException;

/**
 * Tests the selection of a framework implementation by the
 * <code>launch-framework</code> extension, from the Java API.
 */
@DisplayName("160.4.2.2 Selecting a framework implementation, Java API")
public class FrameworkSelectionApiTest extends LauncherApiSupport {

	private static final String MISSING = "org.osgi.tck:no.such.framework:1.0.0";

	private String launchFramework(String kind, String... ids) {
		StringBuilder artifacts = new StringBuilder();
		for (String id : ids) {
			artifacts.append(artifacts.length() == 0 ? "" : ",")
					.append("{\"id\":\"").append(id).append("\"}");
		}
		return "\"launch-framework\":{\"kind\":\"" + kind
				+ "\",\"type\":\"artifacts\",\"artifacts\":[" + artifacts
				+ "]}";
	}

	@Test
	@Disabled("The reference launcher fails with a StackOverflowError when a repository that is not on the file system lacks the artifact")
	@DisplayName("160.4.2.2: a mandatory launch-framework with no available artifact fails the launch")
	void mandatoryWithNoAvailableArtifactFailsTheLaunch() throws Exception {
		String json = json(Collections.emptyMap(), Collections.emptyMap(),
				launchFramework("mandatory", MISSING));

		assertThatThrownBy(() -> builder(json).launchFramework())
				.isInstanceOf(LaunchException.class);
	}

	@Test
	@Disabled("The reference launcher fails with a StackOverflowError when a repository that is not on the file system lacks the artifact")
	@DisplayName("160.4.2.2: the failure is the same if none of several artifacts is available")
	void mandatoryWithNoneOfSeveralAvailableFailsTheLaunch()
			throws Exception {
		String json = json(Collections.emptyMap(), Collections.emptyMap(),
				launchFramework("mandatory", MISSING,
						"org.osgi.tck:also.missing:1.0.0"));

		assertThatThrownBy(() -> builder(json).launchFramework())
				.isInstanceOf(LaunchException.class);
	}

	@Test
	@Disabled("The reference launcher fails with a StackOverflowError when a repository that is not on the file system lacks the artifact")
	@DisplayName("160.4.2.2, 160.4.3.2: an optional launch-framework with no available artifact uses the framework on the class path")
	void optionalWithNoAvailableArtifactUsesTheClassPath() throws Exception {
		String json = json(Collections.emptyMap(), Collections.emptyMap(),
				launchFramework("optional", MISSING));

		var framework = launch(builder(json));

		assertThat(symbolicNames(framework)).contains("tck.one");
	}
}
