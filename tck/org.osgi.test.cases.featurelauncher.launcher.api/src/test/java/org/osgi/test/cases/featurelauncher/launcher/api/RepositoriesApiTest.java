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

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.launch.Framework;
import org.osgi.service.featurelauncher.LaunchException;
import org.osgi.service.featurelauncher.decorator.FeatureDecorator;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;

/**
 * Tests the Artifact Repositories that a launch uses: a repository that fails,
 * and the repositories that a decorator can customize.
 */
@DisplayName("160.2 Artifact Repositories used by a launch")
public class RepositoriesApiTest extends LauncherApiSupport {

	private static final ArtifactRepository THROWING = id -> {
		throw new IllegalStateException("The TCK repository cannot be read");
	};

	@Test
	@Disabled("The reference launcher lets the exception of the repository out")
	@DisplayName("160.2: a repository that throws is treated as a repository without the artifact")
	void throwingRepositoryIsSkipped() throws Exception {
		Framework framework = launch(launcher.launch(new StringReader(json()))
				.withRepository(THROWING)
				.withRepository(repositoryWithBundle()));

		assertThat(symbolicNames(framework)).contains("tck.one");
	}

	@Test
	@Disabled("The reference launcher lets the exception of the repository out")
	@DisplayName("160.2: an artifact that only a repository that throws could have fails the launch with a LaunchException")
	void throwingRepositoryAloneFailsTheLaunch() {
		assertThatThrownBy(() -> launcher.launch(new StringReader(json()))
				.withRepository(THROWING).launchFramework())
						.isInstanceOf(LaunchException.class);
	}

	@Test
	@Disabled("The reference launcher does not use a repository that a decorator adds")
	@DisplayName("160.3.4.2: a decorator may add a repository that the launch uses")
	void decoratorAddsARepository() throws Exception {
		ArtifactRepository added = repositoryWithBundle();
		FeatureDecorator decorator = (feature, repositories, builder,
				factory) -> {
			repositories.add(added);
			return feature;
		};

		// The configured repository has nothing, so the added one is needed
		ArtifactRepository empty = id -> null;
		Framework framework = launch(launcher.launch(new StringReader(json()))
				.withRepository(empty).withDecorator(decorator));

		assertThat(symbolicNames(framework)).contains("tck.one");
	}

	@Test
	@DisplayName("160.3.4.2: a decorator is given the configured repositories and cannot remove or replace them")
	void decoratorCannotRemoveRepositories() throws Exception {
		ArtifactRepository configured = repositoryWithBundle();
		ArtifactRepository other = id -> null;
		List<ArtifactRepository> seen = new ArrayList<>();
		Map<String,Runnable> attempts = new LinkedHashMap<>();
		Map<String,Boolean> succeeded = new LinkedHashMap<>();
		FeatureDecorator decorator = (feature, repositories, builder,
				factory) -> {
			seen.addAll(repositories);
			attempts.put("remove(Object)",
					() -> repositories.remove(configured));
			attempts.put("remove(int)", () -> repositories.remove(0));
			attempts.put("set", () -> repositories.set(0, other));
			attempts.put("clear", repositories::clear);
			attempts.put("removeAll",
					() -> repositories.removeAll(List.of(configured)));
			attempts.put("retainAll",
					() -> repositories.retainAll(List.of(other)));
			attempts.put("removeIf", () -> repositories.removeIf(r -> true));
			attempts.put("replaceAll", () -> repositories.replaceAll(r -> other));
			attempts.put("iterator remove", () -> {
				Iterator<ArtifactRepository> iterator = repositories.iterator();
				iterator.next();
				iterator.remove();
			});
			attempts.forEach((name, attempt) -> {
				try {
					attempt.run();
					succeeded.put(name, true);
				} catch (RuntimeException e) {
					succeeded.put(name, false);
				}
			});
			return feature;
		};

		// The bundle can only be found if the repository is still there
		Framework framework = launch(launcher.launch(new StringReader(json()))
				.withRepository(configured).withDecorator(decorator));

		assertThat(seen).contains(configured);
		assertThat(succeeded).hasSameSizeAs(attempts);
		assertThat(succeeded.values()).doesNotContain(true);
		assertThat(symbolicNames(framework)).contains("tck.one");
	}
}
