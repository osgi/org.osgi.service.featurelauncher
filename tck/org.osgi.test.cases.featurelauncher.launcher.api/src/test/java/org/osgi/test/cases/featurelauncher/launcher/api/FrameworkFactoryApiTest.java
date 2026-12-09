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
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.launch.Framework;
import org.osgi.service.featurelauncher.LaunchException;

/**
 * Tests how the Feature Launcher finds the framework implementation and
 * creates the framework, by making a Framework Factory that records its use
 * visible to the launcher through the Thread Context Class Loader.
 */
@DisplayName("160.4.3 The Feature Launching Process, framework")
public class FrameworkFactoryApiTest extends LauncherApiSupport {

	private ClassLoader contextClassLoader;

	@BeforeEach
	void recordTheContextClassLoader() {
		contextClassLoader = Thread.currentThread().getContextClassLoader();
		RecordingFrameworkFactory.reset();
	}

	@AfterEach
	void restoreTheContextClassLoader() throws Exception {
		// Do not leave a framework running if the launcher failed to stop it
		for (Framework framework : RecordingFrameworkFactory.created) {
			framework.stop();
			framework.waitForStop(10000);
		}
		Thread.currentThread().setContextClassLoader(contextClassLoader);
	}

	/**
	 * A class loader that finds only the recording Framework Factory, as a
	 * framework implementation, and the OSGi API that it needs
	 */
	private ClassLoader loaderWithRecordingFactory() throws IOException {
		Path services = Files.createDirectories(
				root.resolve("services/META-INF/services"));
		Files.writeString(
				services.resolve("org.osgi.framework.launch.FrameworkFactory"),
				RecordingFrameworkFactory.class.getName());
		ClassLoader tests = getClass().getClassLoader();
		// Only the API is shared, so that the framework implementation of the
		// tests is not visible through this class loader
		ClassLoader api = new ClassLoader(
				ClassLoader.getPlatformClassLoader()) {
			@Override
			protected Class<?> loadClass(String name, boolean resolve)
					throws ClassNotFoundException {
				if (name.startsWith("org.osgi.")) {
					return tests.loadClass(name);
				}
				return super.loadClass(name, resolve);
			}
		};
		return new URLClassLoader(
				new URL[] {
						services.getParent().getParent().toUri().toURL()},
				api);
	}

	private Framework launchWithoutFrameworkInTheFeature() throws IOException {
		return launch(builder(json()));
	}

	@Test
	@DisplayName("160.4.3.2: the framework found by the Thread Context Class Loader is used when the Feature names none")
	void contextClassLoaderFrameworkIsUsed() throws Exception {
		Thread.currentThread()
				.setContextClassLoader(loaderWithRecordingFactory());

		Framework framework = launchWithoutFrameworkInTheFeature();

		assertThat(RecordingFrameworkFactory.created).containsExactly(framework);
		assertThat(framework.getState()).isEqualTo(Bundle.ACTIVE);
	}

	@Test
	@DisplayName("160.4.3.2: the class loader of the caller is used when there is no Thread Context Class Loader")
	void callerClassLoaderIsUsedWithoutAContextClassLoader() throws Exception {
		Thread.currentThread().setContextClassLoader(null);

		Framework framework = launchWithoutFrameworkInTheFeature();

		assertThat(framework.getState()).isEqualTo(Bundle.ACTIVE);
		assertThat(RecordingFrameworkFactory.created).isEmpty();
	}

	@Test
	@DisplayName("160.4.3.3: the framework is created with the launch properties of the Feature, with the variables replaced")
	void frameworkIsCreatedWithTheLaunchProperties() throws Exception {
		Thread.currentThread()
				.setContextClassLoader(loaderWithRecordingFactory());
		String json = json(map("level", "\"1\""),
				map("tck.launch.property", "\"level-${level}\""));

		Framework framework = launch(builder(json)
				.withVariables(Collections.singletonMap("level", "2")));

		assertThat(RecordingFrameworkFactory.configurations).hasSize(1);
		assertThat(RecordingFrameworkFactory.configurations.get(0))
				.containsEntry("tck.launch.property", "level-2");
		assertThat(property(framework, "tck.launch.property"))
				.isEqualTo("level-2");
	}

	@Test
	@DisplayName("160.4.3.6: a framework that has been created is stopped when the launch fails")
	void frameworkIsStoppedAfterAFailedLaunch() throws Exception {
		Thread.currentThread()
				.setContextClassLoader(loaderWithRecordingFactory());
		String json = feature("[{\"id\":\"tck:missing:1.0.0\"}]",
				Collections.emptyMap(), Collections.emptyMap());

		assertThatThrownBy(() -> launcher.launch(new StringReader(json))
				.withRepository(repositoryWithBundle()).launchFramework())
						.isInstanceOf(LaunchException.class);

		// A launcher may fetch all of the artifacts before it creates the
		// framework (160.4.3), so whether one was created is not asserted
		assertThat(RecordingFrameworkFactory.created).allSatisfy(
				framework -> assertThat(framework.getState())
						.isIn(Bundle.RESOLVED, Bundle.INSTALLED));
	}

	@Test
	@DisplayName("160.4.3.6: a framework that has been created is stopped when a bundle fails to start")
	void frameworkIsStoppedAfterABundleFailsToStart() throws Exception {
		Thread.currentThread()
				.setContextClassLoader(loaderWithRecordingFactory());
		Path repository = Files.createDirectories(root.resolve("repo"));
		// This bundle does not cause the failure, it is started first
		bundle(repository, "one", "tck.one");
		activatorBundle(repository, "failing", "tck.failing",
				FailingActivator.class, "org.osgi.framework");
		String json = feature(
				"[{\"id\":\"tck:one:1.0.0\"},{\"id\":\"tck:failing:1.0.0\"}]",
				Collections.emptyMap(), Collections.emptyMap());

		assertThatThrownBy(() -> launcher.launch(new StringReader(json))
				.withRepository(repository(repository)).launchFramework())
						.isInstanceOf(LaunchException.class)
						.cause().isInstanceOf(BundleException.class)
						.extracting(t -> ((BundleException) t).getType())
						.isEqualTo(BundleException.ACTIVATOR_ERROR);

		// The framework is created before any bundle can be started
		assertThat(RecordingFrameworkFactory.created).hasSize(1);
		assertThat(RecordingFrameworkFactory.created.get(0).getState())
				.isIn(Bundle.RESOLVED, Bundle.INSTALLED);
	}
}
