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
import static org.osgi.service.featurelauncher.FeatureLauncherConstants.CONFIGURATION_TIMEOUT;

import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;

/**
 * Tests the creation of the configurations of a Feature, with the
 * Configuration Admin of Apache Felix in the launched framework.
 */
@DisplayName("160.4.3.4 Installing bundles and configurations")
public class ConfigurationApiTest extends LauncherApiSupport {

	private static final String CONFIGURATION_ADMIN = "org.osgi.service.cm.ConfigurationAdmin";

	/** A repository with the bundle tck:one:1.0.0 and Configuration Admin */
	private Path repositoryWithConfigurationAdmin() throws IOException,
			URISyntaxException, ClassNotFoundException {
		Path repository = Files.createDirectories(root.resolve("repo"));
		bundle(repository, "one", "tck.one");
		Path dir = Files.createDirectories(
				repository.resolve("tck/configadmin/1.0.0"));
		Files.copy(
				Path.of(Class.forName("org.apache.felix.cm.impl.ConfigurationManager")
						.getProtectionDomain().getCodeSource().getLocation()
						.toURI()),
				dir.resolve("configadmin-1.0.0.jar"));
		return repository;
	}

	private static final String BUNDLES = "[{\"id\":\"tck:configadmin:1.0.0\"},{\"id\":\"tck:one:1.0.0\"}]";

	private String featureWithConfigurations(String configurations,
			Map<String,String> variables) {
		return feature(BUNDLES, variables, Collections.emptyMap())
				.replace("\"complete\":true",
						"\"complete\":true,\"configurations\":" + configurations);
	}

	/**
	 * The properties of a configuration in the launched framework, read
	 * through the API of the framework as the test classes are not the ones
	 * that the framework uses
	 *
	 * @return the properties of the one configuration that matches the filter,
	 *         or <code>null</code> if there is none
	 */
	private static Map<String,Object> properties(Framework framework,
			String filter) throws Exception {
		// Not getServiceReference, which hides a service from a bundle that
		// does not use the same API as the bundle that registered it
		ServiceReference<?>[] references = framework.getBundleContext()
				.getAllServiceReferences(CONFIGURATION_ADMIN, null);
		assertThat(references).as("Configuration Admin is registered")
				.isNotNull().hasSize(1);
		ServiceReference<?> reference = references[0];
		Object admin = framework.getBundleContext().getService(reference);
		Class<?> adminType = reference.getBundle()
				.loadClass(CONFIGURATION_ADMIN);
		Class<?> configurationType = reference.getBundle()
				.loadClass("org.osgi.service.cm.Configuration");
		Method list = adminType.getMethod("listConfigurations", String.class);
		Object[] found = (Object[]) list.invoke(admin, filter);
		if (found == null || found.length == 0) {
			return null;
		}
		assertThat(found).hasSize(1);
		@SuppressWarnings("unchecked")
		Dictionary<String,Object> dictionary = (Dictionary<String,Object>) configurationType
				.getMethod("getProperties").invoke(found[0]);
		Map<String,Object> result = new HashMap<>();
		for (Enumeration<String> keys = dictionary.keys(); keys
				.hasMoreElements();) {
			String key = keys.nextElement();
			result.put(key, dictionary.get(key));
		}
		return result;
	}

	@Test
	@DisplayName("160.4.3.4: the configurations of the Feature exist when the launch returns")
	void configurationsExistWhenTheLaunchReturns() throws Exception {
		String json = featureWithConfigurations(
				"{\"tck.pid\":{\"tck.key\":\"value\",\"tck.number\":\"7\"}}",
				Collections.emptyMap());

		Framework framework = launch(launcher.launch(
				new StringReader(json)).withRepository(
						repository(repositoryWithConfigurationAdmin())));

		assertThat(framework.getState()).isEqualTo(Bundle.ACTIVE);
		assertThat(properties(framework, "(service.pid=tck.pid)"))
				.containsEntry("tck.key", "value")
				.containsEntry("tck.number", "7");
	}

	@Test
	@DisplayName("160.4.3.4: a factory configuration is created for its factory PID")
	void factoryConfigurationsAreCreated() throws Exception {
		String json = featureWithConfigurations(
				"{\"tck.factory~one\":{\"tck.key\":\"first\"},"
						+ "\"tck.factory~two\":{\"tck.key\":\"second\"}}",
				Collections.emptyMap());

		Framework framework = launch(launcher.launch(
				new StringReader(json)).withRepository(
						repository(repositoryWithConfigurationAdmin())));

		// The PID of a factory configuration is the factory PID and its name
		assertThat(properties(framework, "(service.pid=tck.factory~one)"))
				.containsEntry("service.factoryPid", "tck.factory")
				.containsEntry("tck.key", "first");
		assertThat(properties(framework, "(service.pid=tck.factory~two)"))
				.containsEntry("service.factoryPid", "tck.factory")
				.containsEntry("tck.key", "second");
	}

	@Test
	@DisplayName("160.3.2: the variables are replaced in the values of a configuration")
	void variablesAreReplacedInConfigurations() throws Exception {
		String json = featureWithConfigurations(
				"{\"tck.pid\":{\"tck.key\":\"${tck.variable}\"}}",
				map("tck.variable", "\"default\""));

		Framework framework = launch(launcher.launch(
				new StringReader(json))
				.withVariables(Collections.singletonMap("tck.variable",
						"overridden"))
				.withRepository(repository(repositoryWithConfigurationAdmin())));

		assertThat(properties(framework, "(service.pid=tck.pid)"))
				.containsEntry("tck.key", "overridden");
	}

	@Test
	@DisplayName("160.4.3.4: a launch does not wait for Configuration Admin when the configuration timeout is -1")
	void noWaitWhenTheTimeoutIsMinusOne() throws Exception {
		// No Configuration Admin is in the Feature, so waiting would fail
		String json = feature("[{\"id\":\"tck:one:1.0.0\"}]",
				Collections.emptyMap(), Collections.emptyMap())
						.replace("\"complete\":true",
								"\"complete\":true,\"configurations\":{\"tck.pid\":{\"tck.key\":\"value\"}}");

		// The documented type of the timeout is Long
		Framework framework = launch(builder(json).withConfiguration(
				Collections.singletonMap(CONFIGURATION_TIMEOUT, -1L)));

		assertThat(framework.getState()).isEqualTo(Bundle.ACTIVE);
	}
}
