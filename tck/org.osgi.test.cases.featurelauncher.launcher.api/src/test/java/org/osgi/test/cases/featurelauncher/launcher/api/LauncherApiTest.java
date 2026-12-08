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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.launch.Framework;
import org.osgi.service.feature.Feature;
import org.osgi.service.feature.FeatureExtension;
import org.osgi.service.featurelauncher.FeatureLauncher;
import org.osgi.service.featurelauncher.FeatureLauncher.LaunchBuilder;
import org.osgi.service.featurelauncher.LaunchException;
import org.osgi.service.featurelauncher.decorator.AbandonOperationException;
import org.osgi.service.featurelauncher.decorator.DecoratorBuilderFactory;
import org.osgi.service.featurelauncher.decorator.FeatureDecorator;
import org.osgi.service.featurelauncher.decorator.FeatureExtensionHandler;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryFactory;

/**
 * Tests the Java API of the Feature Launcher, which is used in the same JVM
 * and outside OSGi. The launcher is found with the ServiceLoader and starts a
 * framework that is found on the class path.
 */
public class LauncherApiTest extends LauncherApiSupport {


	@Nested
	@DisplayName("160.4 Obtaining the Feature Launcher")
	class Obtaining {

		@Test
		@DisplayName("160.4: the ServiceLoader finds a Feature Launcher")
		void serviceLoaderFindsTheLauncher() {
			assertThat(ServiceLoader.load(FeatureLauncher.class).iterator()
					.hasNext()).isTrue();
		}

		@Test
		@DisplayName("160.2.1.1: the Feature Launcher is an Artifact Repository Factory")
		void launcherIsARepositoryFactory() {
			assertThat(launcher).isInstanceOf(ArtifactRepositoryFactory.class);
		}
	}

	@Nested
	@DisplayName("160.4.1 Launch builder")
	class Builder {

		@Test
		@DisplayName("160.4.1: launching a Feature object and its JSON starts the same framework")
		void featureObjectAndReader() throws Exception {
			Feature feature = TckFeatures.SERVICE
					.readFeature(new StringReader(json()));

			Framework fromObject = launch(launcher.launch(feature)
					.withRepository(repositoryWithBundle()));

			assertThat(fromObject.getState()).isEqualTo(Bundle.ACTIVE);
			assertThat(symbolicNames(fromObject)).contains("tck.one");
		}

		@Test
		@DisplayName("160.4.2: launchFramework starts the bundles of the Feature")
		void launchStartsTheBundles() throws Exception {
			Framework framework = launch(builder(json()));

			assertThat(framework.getState()).isEqualTo(Bundle.ACTIVE);
			Bundle one = bundleNamed(framework, "tck.one");
			assertThat(one.getState()).isEqualTo(Bundle.ACTIVE);
		}

		@Test
		@DisplayName("160.4.1: each builder method returns the builder")
		void methodsReturnTheBuilder() throws Exception {
			LaunchBuilder builder = builder(json());
			ArtifactRepository repository = repositoryWithBundle();
			FeatureDecorator decorator = (f, r, b, d) -> f;
			FeatureExtensionHandler handler = (f, e, r, b, d) -> f;

			assertThat(builder.withRepository(repository)).isSameAs(builder);
			assertThat(builder.withConfiguration(new HashMap<>()))
					.isSameAs(builder);
			assertThat(builder.withVariables(new HashMap<>())).isSameAs(builder);
			assertThat(builder.withFrameworkProperties(new HashMap<>()))
					.isSameAs(builder);
			assertThat(builder.withDecorator(decorator)).isSameAs(builder);
			assertThat(builder.withExtensionHandler("tck", handler))
					.isSameAs(builder);
		}

		@Test
		@DisplayName("160.4.1: null repository, decorator, extension name or handler is rejected")
		void nullArgumentsAreRejected() throws Exception {
			LaunchBuilder builder = builder(json());
			FeatureExtensionHandler handler = (f, e, r, b, d) -> f;

			assertThatThrownBy(() -> builder.withRepository(null))
					.isInstanceOf(NullPointerException.class);
			assertThatThrownBy(() -> builder.withDecorator(null))
					.isInstanceOf(NullPointerException.class);
			assertThatThrownBy(() -> builder.withExtensionHandler(null, handler))
					.isInstanceOf(NullPointerException.class);
			assertThatThrownBy(() -> builder.withExtensionHandler("tck", null))
					.isInstanceOf(NullPointerException.class);
		}

		@Test
		@DisplayName("160.4.1: a builder cannot be used after it has launched a framework")
		void builderIsSingleUse() throws Exception {
			LaunchBuilder builder = builder(json());
			launch(builder);
			ArtifactRepository repository = repositoryWithBundle();
			FeatureDecorator decorator = (f, r, b, d) -> f;
			FeatureExtensionHandler handler = (f, e, r, b, d) -> f;

			assertThatThrownBy(() -> builder.withRepository(repository))
					.isInstanceOf(IllegalStateException.class);
			assertThatThrownBy(() -> builder.withConfiguration(new HashMap<>()))
					.isInstanceOf(IllegalStateException.class);
			assertThatThrownBy(() -> builder.withVariables(new HashMap<>()))
					.isInstanceOf(IllegalStateException.class);
			assertThatThrownBy(
					() -> builder.withFrameworkProperties(new HashMap<>()))
							.isInstanceOf(IllegalStateException.class);
			assertThatThrownBy(() -> builder.withDecorator(decorator))
					.isInstanceOf(IllegalStateException.class);
			assertThatThrownBy(() -> builder.withExtensionHandler("tck", handler))
					.isInstanceOf(IllegalStateException.class);
			assertThatThrownBy(builder::launchFramework)
					.isInstanceOf(IllegalStateException.class);
		}

		@Test
		@DisplayName("160.4.1: the builder accepts configuration properties it does not recognise")
		void unknownConfigurationIsIgnored() throws Exception {
			Map<String,Object> configuration = new HashMap<>();
			configuration.put("tck.unrecognised", "value");

			assertThatCode(() -> launch(
					builder(json()).withConfiguration(configuration)))
							.doesNotThrowAnyException();
		}

		@Test
		@DisplayName("160.4.2: a failed launch is reported by launchFramework as a LaunchException")
		void failureIsALaunchException() throws Exception {
			// the bundle is in no repository
			LaunchBuilder builder = launcher.launch(new StringReader(json()))
					.withRepository(repository(Files.createDirectories(root.resolve("empty"))));

			assertThatThrownBy(builder::launchFramework)
					.isInstanceOf(LaunchException.class);
		}
	}

	@Nested
	@DisplayName("160.4.1 Replacing and adding to the builder")
	class Replacing {

		@Test
		@DisplayName("160.4.1: calling withVariables again replaces the variables")
		void variablesAreReplaced() throws Exception {
			String json = json(map("greeting", "\"default\"", "other", "\"default\""),
					map("tck.greeting", "\"${greeting}\"", "tck.other",
							"\"${other}\""));

			Framework framework = launch(builder(json)
					.withVariables(Map.of("greeting", "first"))
					.withVariables(Map.of("other", "second")));

			assertThat(property(framework, "tck.greeting")).isEqualTo("default");
			assertThat(property(framework, "tck.other")).isEqualTo("second");
		}

		@Test
		@DisplayName("160.3.2: variable values may be strings, booleans and numbers")
		void variableValueTypes() throws Exception {
			String json = json(
					map("text", "\"default\"", "flag", "false", "number", "1"),
					map("tck.text", "\"${text}\"", "tck.flag", "\"${flag}\"",
							"tck.number", "\"${number}\""));
			Map<String,Object> variables = new HashMap<>();
			variables.put("text", "hello");
			variables.put("flag", Boolean.TRUE);
			variables.put("number", new BigDecimal("42"));

			Framework framework = launch(builder(json).withVariables(variables));

			assertThat(property(framework, "tck.text")).isEqualTo("hello");
			assertThat(property(framework, "tck.flag")).isEqualTo("true");
			assertThat(property(framework, "tck.number")).isEqualTo("42");
		}

		@Test
		@DisplayName("160.4.1: calling withFrameworkProperties again replaces the properties")
		void frameworkPropertiesAreReplaced() throws Exception {
			Framework framework = launch(builder(json())
					.withFrameworkProperties(Map.of("tck.first", "1"))
					.withFrameworkProperties(Map.of("tck.second", "2")));

			assertThat(property(framework, "tck.first")).isNull();
			assertThat(property(framework, "tck.second")).isEqualTo("2");
		}

		@Test
		@DisplayName("160.4.2.1: framework properties override those of the Feature, and null removes one")
		void frameworkPropertiesTakePrecedence() throws Exception {
			String json = json(Collections.emptyMap(), map("tck.overridden",
					"\"feature\"", "tck.removed", "\"feature\"", "tck.kept",
					"\"feature\""));
			Map<String,String> properties = new HashMap<>();
			properties.put("tck.overridden", "builder");
			properties.put("tck.removed", null);

			Framework framework = launch(
					builder(json).withFrameworkProperties(properties));

			assertThat(property(framework, "tck.overridden")).isEqualTo("builder");
			assertThat(property(framework, "tck.removed")).isNull();
			assertThat(property(framework, "tck.kept")).isEqualTo("feature");
		}

		@Test
		@DisplayName("160.4.1: repositories are searched in the order that they were added")
		void repositoriesAreSearchedInOrder() throws Exception {
			Path first = Files.createDirectories(root.resolve("first"));
			Path second = Files.createDirectories(root.resolve("second"));
			bundle(first, "one", "tck.from.first");
			bundle(second, "one", "tck.from.second");
			ArtifactRepository empty = id -> null;

			Framework forward = launch(launcher.launch(new StringReader(json()))
					.withRepository(empty)
					.withRepository(repository(first))
					.withRepository(repository(second)));
			List<String> forwardNames = symbolicNames(forward);
			// The frameworks would share their default storage if both ran
			stop(forward);
			Framework reverse = launch(launcher.launch(new StringReader(json()))
					.withRepository(repository(second))
					.withRepository(repository(first)));

			assertThat(forwardNames).contains("tck.from.first")
					.doesNotContain("tck.from.second");
			assertThat(symbolicNames(reverse)).contains("tck.from.second")
					.doesNotContain("tck.from.first");
		}

		@Test
		@DisplayName("160.4.3.1: decorators are called in the order that they were added")
		void decoratorsAreCalledInOrder() throws Exception {
			List<String> called = new ArrayList<>();
			FeatureDecorator first = recording(called, "first");
			FeatureDecorator second = recording(called, "second");

			launch(builder(json()).withDecorator(first).withDecorator(second));

			assertThat(called).containsExactly("first", "second");
		}

		@Test
		@DisplayName("160.3.4.3: a later extension handler replaces an earlier one for the same extension")
		void extensionHandlerIsReplaced() throws Exception {
			List<String> called = new ArrayList<>();
			String extension = "\"tck-extension\":{\"kind\":\"optional\","
					+ "\"type\":\"json\",\"json\":{}}";

			launch(builder(json(Collections.emptyMap(), Collections.emptyMap(),
					extension))
							.withExtensionHandler("tck-extension",
									handling(called, "first"))
							.withExtensionHandler("tck-other",
									handling(called, "other"))
							.withExtensionHandler("tck-extension",
									handling(called, "second")));

			assertThat(called).containsExactly("second");
		}

		@Test
		@DisplayName("160.4.3.1: a decorator that abandons the operation fails the launch")
		void abandonFailsTheLaunch() throws Exception {
			FeatureDecorator abandon = (f, r, b, d) -> {
				throw new AbandonOperationException("Abandoned by the TCK");
			};

			assertThatThrownBy(
					() -> launch(builder(json()).withDecorator(abandon)))
							.isInstanceOf(LaunchException.class);
		}

		private FeatureDecorator recording(List<String> called, String name) {
			return (feature, repositories, builder, factory) -> {
				called.add(name);
				return feature;
			};
		}

		private FeatureExtensionHandler handling(List<String> called,
				String name) {
			return (Feature feature, FeatureExtension extension,
					List<ArtifactRepository> repositories,
					FeatureExtensionHandler.FeatureExtensionHandlerBuilder builder,
					DecoratorBuilderFactory factory) -> {
				called.add(name);
				return feature;
			};
		}
	}
}
