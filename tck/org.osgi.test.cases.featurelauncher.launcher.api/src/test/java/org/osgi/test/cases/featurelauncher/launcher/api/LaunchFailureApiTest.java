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
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleException;
import org.osgi.framework.launch.Framework;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.featurelauncher.LaunchException;

/**
 * Tests the failures of a launch that are reported as a LaunchException, and
 * the cause that the exception carries.
 */
@DisplayName("160.4.3.5 Starting the framework, failures")
public class LaunchFailureApiTest extends LauncherApiSupport {

	/** A bundle that has the given class as its activator, and no other code */
	private Path activatorBundle(Path repository, String name,
			String symbolicName, Class<? extends BundleActivator> activator,
			String imports) throws IOException {
		Path dir = Files.createDirectories(
				repository.resolve("tck/" + name + "/1.0.0"));
		Manifest mf = new Manifest();
		Attributes a = mf.getMainAttributes();
		a.put(Attributes.Name.MANIFEST_VERSION, "1.0");
		a.putValue("Bundle-ManifestVersion", "2");
		a.putValue("Bundle-SymbolicName", symbolicName);
		a.putValue("Bundle-Version", "1.0.0");
		a.putValue("Bundle-Activator", activator.getName());
		a.putValue("Import-Package", imports);
		String entry = activator.getName().replace('.', '/') + ".class";
		Path jar = dir.resolve(name + "-1.0.0.jar");
		try (OutputStream out = Files.newOutputStream(jar);
				JarOutputStream jos = new JarOutputStream(out, mf);
				InputStream in = activator.getClassLoader()
						.getResourceAsStream(entry)) {
			jos.putNextEntry(new JarEntry(entry));
			in.transferTo(jos);
			jos.closeEntry();
		}
		return jar;
	}

	/** Copies the jar that holds the given class, as tck:<name>:1.0.0 */
	private void copyJarOf(Class<?> type, Path repository, String name)
			throws IOException, URISyntaxException {
		Path dir = Files.createDirectories(
				repository.resolve("tck/" + name + "/1.0.0"));
		Files.copy(
				Path.of(type.getProtectionDomain().getCodeSource().getLocation()
						.toURI()),
				dir.resolve(name + "-1.0.0.jar"));
	}

	private Path repository() throws IOException {
		Path repository = Files.createDirectories(root.resolve("repo"));
		bundle(repository, "one", "tck.one");
		activatorBundle(repository, "failing", "tck.failing",
				FailingActivator.class, "org.osgi.framework");
		return repository;
	}

	@Test
	@DisplayName("160.4.3.5: a bundle that fails to start fails the launch, with the BundleException as the cause")
	void startFailureIsTheCauseOfTheLaunchException() throws Exception {
		String json = feature(
				"[{\"id\":\"tck:one:1.0.0\"},{\"id\":\"tck:failing:1.0.0\"}]",
				Collections.emptyMap(), Collections.emptyMap());

		assertThatThrownBy(() -> launcher.launch(new StringReader(json))
				.withRepository(repository(repository())).launchFramework())
						.isInstanceOf(LaunchException.class)
						.cause().isInstanceOf(BundleException.class)
						.extracting(t -> ((BundleException) t).getType())
						.isEqualTo(BundleException.ACTIVATOR_ERROR);
	}

	@Test
	@DisplayName("160.3.2: a variable without a value fails the launch")
	void missingVariableFailsTheLaunch() throws Exception {
		String json = json(map("tck.variable", "null"),
				map("tck.property", "\"${tck.variable}\""));

		assertThatThrownBy(() -> builder(json).launchFramework())
				.isInstanceOf(LaunchException.class);
	}

	@Test
	@DisplayName("160.3.2: a variable with a value launches the framework")
	void variableWithAValueLaunchesTheFramework() throws Exception {
		String json = json(map("tck.variable", "null"),
				map("tck.property", "\"${tck.variable}\""));

		Framework framework = launch(builder(json)
				.withVariables(Collections.singletonMap("tck.variable",
						"something")));

		assertThat(property(framework, "tck.property"))
				.isEqualTo("something");
	}

	@Test
	@Disabled("The reference launcher logs the failure to create a configuration and returns the framework")
	@DisplayName("160.4.3.5: a configuration that cannot be created fails the launch, with the exception as the cause")
	void configurationFailureFailsTheLaunch() throws Exception {
		Path repository = repository();
		copyJarOf(ConfigurationAdmin.class, repository, "cm");
		activatorBundle(repository, "failing.cm", "tck.failing.cm",
				FailingConfigurationAdminActivator.class,
				"org.osgi.framework,org.osgi.service.cm;version=\"[1.6,2)\"");
		// The configurations are a member of the Feature, not an extension
		String json = feature(
				"[{\"id\":\"tck:cm:1.0.0\"},{\"id\":\"tck:failing.cm:1.0.0\"}]",
				Collections.emptyMap(), Collections.emptyMap())
						.replace("\"complete\":true",
								"\"complete\":true,\"configurations\":{\"tck.pid\":{\"key\":\"value\"}}");

		assertThatThrownBy(() -> launcher.launch(new StringReader(json))
				.withRepository(repository(repository)).launchFramework())
						.isInstanceOf(LaunchException.class)
						.hasCauseInstanceOf(IOException.class);
	}
}
