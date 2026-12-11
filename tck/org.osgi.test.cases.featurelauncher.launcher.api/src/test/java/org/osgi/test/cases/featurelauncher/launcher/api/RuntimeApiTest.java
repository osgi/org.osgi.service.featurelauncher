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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.StringReader;
import java.lang.reflect.Method;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;

/**
 * Tests a Feature Runtime of the same implementation as the launcher, in the
 * framework that the launcher starts. The Runtime is given by the system
 * property {@value #RUNTIME_CLASSES}: the names of classes, one from each jar of
 * the Runtime and the bundles that it needs, in the order in which they are
 * installed. The tests do not run if it is not set, as the specification does
 * not require a launcher to come with a Feature Runtime.
 */
@DisplayName("160.5 The Feature launched by a launcher is in the Feature Runtime")
public class RuntimeApiTest extends LauncherApiSupport {

	static final String	RUNTIME_CLASSES	= "featurelauncher.tck.runtime.classes";
	private static final String	FEATURE_RUNTIME	= "org.osgi.service.featurelauncher.runtime.FeatureRuntime";

	/** The jars of the Runtime, as the bundles tck:rt0:1.0.0, tck:rt1:1.0.0 ... */
	private String runtimeBundles(Path repository) throws Exception {
		String classes = System.getProperty(RUNTIME_CLASSES, "");
		assumeTrue(!classes.isBlank(),
				"No Feature Runtime is given in " + RUNTIME_CLASSES);
		List<String> ids = new ArrayList<>();
		int i = 0;
		for (String name : classes.split("\\s*,\\s*")) {
			Path dir = Files.createDirectories(
					repository.resolve("tck/rt" + i + "/1.0.0"));
			Files.copy(jarOf(name), dir.resolve("rt" + i + "-1.0.0.jar"));
			ids.add("{\"id\":\"tck:rt" + i + ":1.0.0\"}");
			i++;
		}
		return "[" + String.join(",", ids) + "]";
	}

	private static Path jarOf(String className)
			throws ClassNotFoundException, URISyntaxException {
		return Path.of(Class.forName(className).getProtectionDomain()
				.getCodeSource().getLocation().toURI());
	}

	/** The installed Features that the Runtime of the framework reports */
	private static List<?> installedFeatures(Framework framework)
			throws Exception {
		// The Runtime is a service of a component, which is activated
		// asynchronously after the launch returns
		ServiceReference<?>[] references = null;
		for (int i = 0; i < 100 && references == null; i++) {
			references = framework.getBundleContext()
					.getAllServiceReferences(FEATURE_RUNTIME, null);
			if (references == null) {
				Thread.sleep(100);
			}
		}
		assertThat(references).as("a Feature Runtime is registered")
				.isNotNull().hasSize(1);
		Object runtime = framework.getBundleContext()
				.getService(references[0]);
		Method installed = runtime.getClass().getMethod("getInstalledFeatures");
		installed.setAccessible(true);
		return (List<?>) installed.invoke(runtime);
	}

	private static Object call(Object target, String method) throws Exception {
		Method m = target.getClass().getMethod(method);
		m.setAccessible(true);
		return m.invoke(target);
	}

	@Test
	@DisplayName("160.5: the launched Feature is an installed Feature that is an initial launch")
	void launchedFeatureIsInstalled() throws Exception {
		Path repository = Files.createDirectories(root.resolve("repo"));
		bundle(repository, "one", "tck.one");
		String bundles = runtimeBundles(repository);
		int runtimeBundleCount = bundles.split("\\},\\{").length;
		bundles = bundles.substring(0, bundles.length() - 1)
				+ ",{\"id\":\"tck:one:1.0.0\"}]";

		Framework framework = launch(launcher
				.launch(new StringReader(feature(bundles, Collections.emptyMap(),
						Collections.emptyMap())))
				.withRepository(repository(repository)));

		List<?> installed = installedFeatures(framework);
		assertThat(installed).hasSize(1);
		Object launched = installed.get(0);
		assertThat(call(launched, "isInitialLaunch")).isEqualTo(true);
		assertThat(call(call(launched, "getFeature"), "getID").toString())
				.isEqualTo("tck:feature:1.0.0");
		assertThat((List<?>) call(launched, "getInstalledBundles"))
				.as("the bundles of the Feature").hasSize(runtimeBundleCount + 1);
	}
}
