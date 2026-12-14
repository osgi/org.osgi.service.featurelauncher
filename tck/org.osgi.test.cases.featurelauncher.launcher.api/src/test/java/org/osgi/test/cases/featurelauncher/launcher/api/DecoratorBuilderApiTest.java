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
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.launch.Framework;
import org.osgi.service.feature.Feature;
import org.osgi.service.feature.FeatureBundle;
import org.osgi.service.feature.FeatureExtension;
import org.osgi.service.featurelauncher.FeatureLauncher.LaunchBuilder;
import org.osgi.service.featurelauncher.LaunchException;
import org.osgi.service.featurelauncher.decorator.AbandonOperationException;
import org.osgi.service.featurelauncher.decorator.BaseFeatureDecorationBuilder;
import org.osgi.service.featurelauncher.decorator.DecoratorBuilderFactory;
import org.osgi.service.featurelauncher.decorator.FeatureDecorator;
import org.osgi.service.featurelauncher.decorator.FeatureDecorator.FeatureDecoratorBuilder;
import org.osgi.service.featurelauncher.decorator.FeatureExtensionHandler;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;

/**
 * Tests the builders that a Feature Decorator and a Feature Extension Handler
 * use to produce the Feature that is launched.
 */
@DisplayName("160.3.4.1 Building decorated features")
public class DecoratorBuilderApiTest extends LauncherApiSupport {

	private static final String EXTENSION = "\"tck-extension\":{\"kind\":"
			+ "\"optional\",\"type\":\"json\",\"json\":{}}";

	/** The Feature that a decorator was given, and the one that it built */
	private static final class Seen {
		final AtomicReference<Feature>	given	= new AtomicReference<>();
		final AtomicReference<Feature>	built	= new AtomicReference<>();
	}

	/** The changes that a decorator makes with its builder and factory */
	private interface Changes {
		void apply(FeatureDecoratorBuilder builder,
				DecoratorBuilderFactory factory);
	}

	private static Changes with(
			Consumer<FeatureDecoratorBuilder> changes) {
		return (builder, factory) -> changes.accept(builder);
	}

	private Framework launchDecorated(String json, Seen seen,
			Consumer<FeatureDecoratorBuilder> changes,
			ArtifactRepository... more) throws Exception {
		return launchDecorated(json, seen, with(changes), more);
	}

	/** Runs a decorator that builds the Feature with the given changes */
	private Framework launchDecorated(String json, Seen seen, Changes changes,
			ArtifactRepository... more) throws Exception {
		FeatureDecorator decorator = (feature, repositories, builder,
				factory) -> {
			seen.given.set(feature);
			changes.apply(builder, factory);
			Feature built = builder.build();
			seen.built.set(built);
			return built;
		};
		LaunchBuilder builder = builder(json).withDecorator(decorator);
		for (ArtifactRepository repository : more) {
			builder = builder.withRepository(repository);
		}
		return launch(builder);
	}

	/** A repository with the bundle <code>tck:two:1.0.0</code> */
	private ArtifactRepository repositoryWithSecondBundle() throws Exception {
		Path repository = Files.createDirectories(root.resolve("repo-two"));
		bundle(repository, "two", "tck.two");
		return repository(repository);
	}

	@Test
	@DisplayName("160.3.4.1: build() with no changes gives a Feature with the same content and the default classifier")
	void unchangedBuildKeepsTheContent() throws Exception {
		String json = json(map("greeting", "\"hello\""), Collections.emptyMap(),
				EXTENSION);
		Seen seen = new Seen();

		Framework framework = launchDecorated(json, seen, b -> {});

		Feature given = seen.given.get();
		Feature built = seen.built.get();
		assertThat(built).isNotSameAs(given);
		assertThat(built.getID().getGroupId())
				.isEqualTo(given.getID().getGroupId());
		assertThat(built.getID().getArtifactId())
				.isEqualTo(given.getID().getArtifactId());
		assertThat(built.getID().getVersion())
				.isEqualTo(given.getID().getVersion());
		assertThat(built.getID().getClassifier()).contains(
				BaseFeatureDecorationBuilder.DEFAULT_DECORATED_CLASSIFIER);
		assertThat(built.isComplete()).isEqualTo(given.isComplete());
		assertThat(ids(built.getBundles())).isEqualTo(ids(given.getBundles()));
		assertThat(built.getConfigurations().keySet())
				.isEqualTo(given.getConfigurations().keySet());
		assertThat(built.getVariables()).isEqualTo(given.getVariables());
		assertThat(built.getExtensions().keySet())
				.isEqualTo(given.getExtensions().keySet());
		assertThat(symbolicNames(framework)).contains("tck.one");
	}

	@Test
	@DisplayName("160.3.4.1: the ID of the Feature that is built has the type of the original")
	void builtFeatureHasTheTypeOfTheOriginal() throws Exception {
		Seen seen = new Seen();

		// An ID with a classifier needs a type, so the original has one
		launchDecorated(
				json().replace("tck:feature:1.0.0", "tck:feature:zip:1.0.0"),
				seen, b -> {});

		assertThat(seen.given.get().getID().getType()).contains("zip");
		assertThat(seen.built.get().getID().getType()).contains("zip");
	}

	@Test
	@DisplayName("160.3.4.1: setClassifier replaces the classifier of the Feature that is built")
	void classifierIsReplaced() throws Exception {
		Seen seen = new Seen();

		launchDecorated(json(), seen, b -> b.setClassifier("tck-classifier"));

		assertThat(seen.built.get().getID().getClassifier())
				.contains("tck-classifier");
	}

	@Test
	@DisplayName("160.3.4.1: setBundles replaces the bundles of the Feature, they are not added to")
	void bundlesAreReplaced() throws Exception {
		Seen seen = new Seen();
		ArtifactRepository second = repositoryWithSecondBundle();

		Framework framework = launchDecorated(json(), seen,
				(Changes) (b, f) -> b.setBundles(Collections.singletonList(
						f.newBundleBuilder(TckFeatures.SERVICE
								.getIDfromMavenCoordinates("tck:two:1.0.0"))
								.build())),
				second);

		assertThat(ids(seen.built.get().getBundles()))
				.containsExactly("tck:two:1.0.0");
		assertThat(symbolicNames(framework)).contains("tck.two")
				.doesNotContain("tck.one");
	}

	@Test
	@Disabled("The reference builder discards the other variables of the Feature when setVariable is the first change")
	@DisplayName("160.3.4.1: setVariable replaces one variable and keeps the others")
	void setVariableChangesOneVariable() throws Exception {
		String json = json(map("greeting", "\"hello\"", "other", "\"kept\""),
				map("tck.greeting", "\"${greeting}\"",
						"tck.other", "\"${other}\""));
		Seen seen = new Seen();

		Framework framework = launchDecorated(json, seen,
				b -> b.setVariable("greeting", "changed"));

		assertThat(seen.built.get().getVariables())
				.containsEntry("greeting", "changed")
				.containsEntry("other", "kept");
		assertThat(property(framework, "tck.greeting")).isEqualTo("changed");
		assertThat(property(framework, "tck.other")).isEqualTo("kept");
	}

	@Test
	@DisplayName("160.3.4.1: setVariables replaces the variables that the launch uses")
	void setVariablesChangesTheLaunch() throws Exception {
		String json = json(map("greeting", "\"hello\"", "other", "\"kept\""),
				map("tck.greeting", "\"${greeting}\"",
						"tck.other", "\"${other}\""));
		Seen seen = new Seen();
		Map<String,Object> replacement = new HashMap<>();
		replacement.put("greeting", "replaced");
		replacement.put("other", "also replaced");

		Framework framework = launchDecorated(json, seen,
				b -> b.setVariables(replacement));

		assertThat(seen.built.get().getVariables()).isEqualTo(replacement);
		assertThat(property(framework, "tck.greeting")).isEqualTo("replaced");
		assertThat(property(framework, "tck.other"))
				.isEqualTo("also replaced");
	}

	@Test
	@DisplayName("160.3.4.1: setVariables discards the variables that the Feature had")
	void setVariablesDiscardsTheCurrentValues() throws Exception {
		Seen seen = new Seen();

		launchDecorated(json(map("greeting", "\"hello\""),
				Collections.emptyMap()), seen,
				b -> b.setVariables(Collections.singletonMap("tck.new", true)));

		assertThat(seen.built.get().getVariables())
				.containsOnlyKeys("tck.new");
	}

	@Test
	@Disabled("The reference builder accepts a variable value of any type")
	@DisplayName("160.3.4.1: a variable value of a type that is not allowed is rejected")
	void invalidVariableTypeIsRejected() throws Exception {
		launchDecorated(json(), new Seen(), b -> {
			assertThatThrownBy(() -> b.setVariable("tck.bad", new Object()))
					.isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> b.setVariables(
					Collections.singletonMap("tck.bad", new Object())))
							.isInstanceOf(IllegalArgumentException.class);
		});
	}

	@Test
	@DisplayName("160.3.4.1: String, Boolean and BigDecimal variable values are accepted")
	void validVariableTypesAreAccepted() throws Exception {
		Seen seen = new Seen();

		launchDecorated(json(), seen, b -> {
			b.setVariable("tck.string", "text");
			b.setVariable("tck.boolean", true);
			b.setVariable("tck.number", new BigDecimal("1.5"));
		});

		assertThat(seen.built.get().getVariables())
				.containsEntry("tck.string", "text")
				.containsEntry("tck.boolean", true)
				.containsEntry("tck.number", new BigDecimal("1.5"));
	}

	@Test
	@DisplayName("160.3.4.1: setConfigurations replaces the configurations of the Feature")
	void configurationsAreReplaced() throws Exception {
		Seen seen = new Seen();
		// No Configuration Admin is installed, so the launch is abandoned
		// once the Feature has been built
		FeatureDecorator decorator = (feature, repositories, builder,
				factory) -> {
			seen.built.set(builder.setConfigurations(Collections.singletonList(
					factory.newConfigurationBuilder("tck.pid")
							.addValue("tck.key", "value").build())).build());
			throw new AbandonOperationException("Abandoned by the TCK");
		};

		assertThatThrownBy(
				() -> launch(builder(json()).withDecorator(decorator)))
						.isInstanceOf(LaunchException.class);

		assertThat(seen.built.get().getConfigurations())
				.containsOnlyKeys("tck.pid");
	}

	@Test
	@Disabled("The reference builder keeps the original content when it is replaced with nothing")
	@DisplayName("160.3.4.1: replacing the bundles, configurations, variables and extensions with nothing discards them")
	void replacingWithNothingDiscardsTheContent() throws Exception {
		Seen seen = new Seen();

		launchDecorated(json(map("greeting", "\"hello\""),
				Collections.emptyMap(), EXTENSION), seen, b -> b
						.setBundles(Collections.emptyList())
						.setConfigurations(Collections.emptyList())
						.setVariables(Collections.emptyMap())
						.setExtensions(Collections.emptyList()));

		Feature built = seen.built.get();
		assertThat(built.getBundles()).isEmpty();
		assertThat(built.getConfigurations()).isEmpty();
		assertThat(built.getVariables()).isEmpty();
		assertThat(built.getExtensions()).isEmpty();
	}

	@Test
	@Disabled("The reference builder adds the extensions that it is given to the original ones")
	@DisplayName("160.3.4.1: a Feature Decorator can replace the extensions, so the extension handler does not see a removed one")
	void decoratorReplacesTheExtensions() throws Exception {
		String json = json(Collections.emptyMap(), Collections.emptyMap(),
				EXTENSION);
		List<String> handled = new ArrayList<>();
		FeatureExtensionHandler handler = (feature, extension, repositories,
				builder, factory) -> {
			handled.add(extension.getName());
			return feature;
		};
		Seen seen = new Seen();
		FeatureDecorator decorator = (feature, repositories, builder,
				factory) -> {
			seen.given.set(feature);
			List<FeatureExtension> replacement = new ArrayList<>();
			feature.getExtensions().values().stream()
					.filter(e -> !e.getName().equals("tck-extension"))
					.forEach(replacement::add);
			Feature built = builder.setExtensions(replacement).build();
			seen.built.set(built);
			return built;
		};

		launch(builder(json).withExtensionHandler("tck-extension", handler)
				.withDecorator(decorator));

		assertThat(seen.given.get().getExtensions())
				.containsKey("tck-extension");
		assertThat(seen.built.get().getExtensions())
				.doesNotContainKey("tck-extension");
		assertThat(handled).isEmpty();
	}

	@Test
	@Disabled("The reference launcher gives the original Feature, not the result of the previous decorator or handler, to the next one")
	@DisplayName("160.4.3.1: each decorator is given the Feature that the previous one returned")
	void decoratorsAreChained() throws Exception {
		AtomicReference<Feature> given = new AtomicReference<>();
		FeatureDecorator first = (feature, repositories, builder,
				factory) -> builder.setClassifier("tck-first").build();
		FeatureDecorator second = (feature, repositories, builder,
				factory) -> {
			given.set(feature);
			return feature;
		};

		launch(builder(json()).withDecorator(first).withDecorator(second));

		assertThat(given.get().getID().getClassifier()).contains("tck-first");
	}

	@Test
	@Disabled("The reference launcher gives the original Feature, not the result of the previous decorator or handler, to the next one")
	@DisplayName("160.4.3.1: each extension handler is given the Feature that the previous one returned")
	void extensionHandlersAreChained() throws Exception {
		String json = json(Collections.emptyMap(), Collections.emptyMap(),
				"\"tck-a\":{\"kind\":\"optional\",\"type\":\"json\","
						+ "\"json\":{}}",
				"\"tck-b\":{\"kind\":\"optional\",\"type\":\"json\","
						+ "\"json\":{}}");
		// The order in which the extensions are handled is not specified, so
		// each handler records what it was given and what it returned
		List<Feature> given = new ArrayList<>();
		List<Feature> returned = new ArrayList<>();
		FeatureExtensionHandler handler = (feature, extension, repositories,
				builder, factory) -> {
			given.add(feature);
			Feature built = builder.setClassifier("tck-" + extension.getName())
					.build();
			returned.add(built);
			return built;
		};

		launch(builder(json).withExtensionHandler("tck-a", handler)
				.withExtensionHandler("tck-b", handler));

		assertThat(given).hasSize(2);
		assertThat(given.get(1)).isSameAs(returned.get(0));
	}

	@Test
	@Disabled("The reference launcher gives each extension handler the original Feature, so the result depends on the order of the extensions")
	@DisplayName("160.3.4.1: the builder of an extension handler also builds the Feature that is launched")
	void extensionHandlerBuilderIsUsed() throws Exception {
		// The only extension is the one of the test, so no other handler runs
		// and the order of the extensions does not matter
		String json = "{\"id\":\"tck:feature:1.0.0\",\"complete\":true,"
				+ "\"bundles\":[{\"id\":\"tck:one:1.0.0\"}],\"extensions\":{"
				+ EXTENSION + "}}";
		ArtifactRepository second = repositoryWithSecondBundle();
		FeatureExtensionHandler handler = (feature, extension, repositories,
				builder, factory) -> builder
						.setBundles(Collections.singletonList(
								factory.newBundleBuilder(TckFeatures.SERVICE
										.getIDfromMavenCoordinates(
												"tck:two:1.0.0"))
										.build()))
						.build();

		Framework framework = launch(builder(json).withRepository(second)
				.withFrameworkProperties(Collections.singletonMap(
						"org.osgi.framework.storage",
						root.resolve("storage-handler").toString()))
				.withExtensionHandler("tck-extension", handler));

		assertThat(symbolicNames(framework)).contains("tck.two")
				.doesNotContain("tck.one");
	}

	@Test
	@DisplayName("160.3.4.1: a builder cannot be used after it has built the Feature")
	void builderIsSingleUse() throws Exception {
		AtomicReference<FeatureDecoratorBuilder> used = new AtomicReference<>();

		launchDecorated(json(), new Seen(), used::set);

		FeatureDecoratorBuilder builder = used.get();
		assertThatThrownBy(builder::build)
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> builder.setClassifier("again"))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(
				() -> builder.setBundles(Collections.emptyList()))
						.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> builder.setVariable("a", "b"))
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("160.3.4.1: a Feature that neither is the original nor was built by the builder fails the launch")
	void foreignFeatureFailsTheLaunch() throws Exception {
		Feature foreign = TckFeatures.SERVICE
				.readFeature(new StringReader(json()));
		FeatureDecorator decorator = (feature, repositories, builder,
				factory) -> foreign;

		assertThatThrownBy(
				() -> launch(builder(json()).withDecorator(decorator)))
						.isInstanceOf(LaunchException.class);

		FeatureExtensionHandler handler = (feature, extension, repositories,
				builder, factory) -> foreign;
		assertThatThrownBy(() -> launch(builder(json(Collections.emptyMap(),
				Collections.emptyMap(), EXTENSION))
						.withExtensionHandler("tck-extension", handler)))
								.isInstanceOf(LaunchException.class);
	}

	@Test
	@DisplayName("160.3.4.1: a Feature that a decorator returns as the original instance is accepted")
	void originalFeatureIsAccepted() throws Exception {
		FeatureDecorator decorator = (feature, repositories, builder,
				factory) -> feature;

		Framework framework = launch(
				builder(json()).withDecorator(decorator));

		assertThat(symbolicNames(framework)).contains("tck.one");
	}

	@Test
	@DisplayName("160.3.4.2: a repository can be inserted at an index of the list that a decorator is given")
	void repositoryIsInsertedAtAnIndex() throws Exception {
		Path inserted = Files.createDirectories(root.resolve("repo-inserted"));
		bundle(inserted, "one", "tck.inserted");
		FeatureDecorator decorator = (feature, repositories, builder,
				factory) -> {
			repositories.add(0, repository(inserted));
			return feature;
		};

		Framework framework = launch(
				builder(json()).withDecorator(decorator));

		assertThat(symbolicNames(framework)).contains("tck.inserted")
				.doesNotContain("tck.one");
	}

	private static List<String> ids(List<FeatureBundle> bundles) {
		List<String> ids = new ArrayList<>();
		for (FeatureBundle bundle : bundles) {
			ids.add(bundle.getID().toString());
		}
		return ids;
	}
}
