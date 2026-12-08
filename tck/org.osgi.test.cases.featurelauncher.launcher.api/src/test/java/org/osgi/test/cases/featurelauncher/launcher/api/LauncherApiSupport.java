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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.launch.Framework;
import org.osgi.service.featurelauncher.FeatureLauncher;
import org.osgi.service.featurelauncher.FeatureLauncher.LaunchBuilder;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;

/**
 * The launcher, the bundles, the repositories and the Features that the tests
 * of the Java API of the Feature Launcher share. The launcher is found with the
 * ServiceLoader and starts a framework that is found on the class path.
 */
abstract class LauncherApiSupport {

	@TempDir
	Path				root;

	FeatureLauncher		launcher;
	/** The frameworks that a test has launched, stopped after the test */
	List<Framework>		frameworks	= new ArrayList<>();
	int					storages;

	@BeforeEach
	void findLauncher() {
		launcher = ServiceLoader.load(FeatureLauncher.class).findFirst()
				.orElseThrow(() -> new AssertionError(
						"No FeatureLauncher is provided to the ServiceLoader"));
	}

	@AfterEach
	void stopFrameworks() throws Exception {
		for (Framework framework : frameworks) {
			stop(framework);
		}
	}

	static void stop(Framework framework) throws Exception {
		framework.stop();
		framework.waitForStop(10000);
	}

	/** Writes a bundle with only a manifest, as <code>tck:&lt;name&gt;:1.0.0</code> */
	Path bundle(Path repository, String name, String symbolicName)
			throws IOException {
		Path dir = Files.createDirectories(
				repository.resolve("tck/" + name + "/1.0.0"));
		Manifest mf = new Manifest();
		Attributes a = mf.getMainAttributes();
		a.put(Attributes.Name.MANIFEST_VERSION, "1.0");
		a.putValue("Bundle-ManifestVersion", "2");
		a.putValue("Bundle-SymbolicName", symbolicName);
		a.putValue("Bundle-Version", "1.0.0");
		Path jar = dir.resolve(name + "-1.0.0.jar");
		try (OutputStream out = Files.newOutputStream(jar);
				JarOutputStream ignored = new JarOutputStream(out, mf)) {
			// the manifest is all that the bundle has
		}
		return jar;
	}

	/** A bundle that has the given class as its activator, and no other code */
	Path activatorBundle(Path repository, String name,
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

	/**
	 * A repository on a directory in the Maven layout, which does not rely on
	 * the Artifact Repository Factory of the implementation
	 */
	static ArtifactRepository repository(Path directory) {
		return id -> {
			String name = id.getArtifactId() + "-" + id.getVersion()
					+ id.getClassifier().map(c -> "-" + c).orElse("") + "."
					+ id.getType().orElse("jar");
			Path file = directory.resolve(id.getGroupId().replace('.', '/'))
					.resolve(id.getArtifactId()).resolve(id.getVersion())
					.resolve(name);
			try {
				return Files.isRegularFile(file) ? Files.newInputStream(file)
						: null;
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		};
	}

	/** A repository that holds the bundle <code>tck:one:1.0.0</code> */
	ArtifactRepository repositoryWithBundle() throws IOException {
		Path repository = Files.createDirectories(root.resolve("repo"));
		bundle(repository, "one", "tck.one");
		return repository(repository);
	}

	/**
	 * The JSON of a Feature with the bundle <code>tck:one:1.0.0</code>, the
	 * given variables and framework launch properties, which are raw JSON, and
	 * any other extensions
	 */
	String json(Map<String,String> variables,
			Map<String,String> launchProperties, String... extensions) {
		return feature("[{\"id\":\"tck:one:1.0.0\"}]", variables,
				launchProperties, extensions);
	}

	/**
	 * The JSON of a Feature with the given bundles, which are a raw JSON array,
	 * the given variables and framework launch properties, which are raw JSON,
	 * and any other extensions. Each Feature has its own framework storage, as
	 * the default storage is kept between launches and shared by frameworks
	 * that run together.
	 */
	String feature(String bundles, Map<String,String> variables,
			Map<String,String> launchProperties, String... extensions) {
		StringBuilder json = new StringBuilder(
				"{\"id\":\"tck:feature:1.0.0\",\"complete\":true");
		if (!variables.isEmpty()) {
			json.append(",\"variables\":{");
			join(json, variables);
			json.append("}");
		}
		json.append(",\"bundles\":").append(bundles);
		json.append(",\"extensions\":{"
				+ "\"framework-launching-properties\":{\"kind\":\"mandatory\","
				+ "\"type\":\"json\",\"json\":{"
				+ "\"_osgi_featurelauncher_launchprops_version\":\"1.0.0\","
				+ "\"org.osgi.framework.storage\":\""
				+ root.resolve("storage-" + (storages++)).toString()
						.replace("\\", "\\\\")
				+ "\"");
		for (Map.Entry<String,String> e : launchProperties.entrySet()) {
			json.append(",\"").append(e.getKey()).append("\":")
					.append(e.getValue());
		}
		json.append("}}");
		for (String extension : extensions) {
			json.append(",").append(extension);
		}
		json.append("}}");
		return json.toString();
	}

	String json() {
		return json(Collections.emptyMap(), Collections.emptyMap());
	}

	private static void join(StringBuilder out, Map<String,String> map) {
		boolean first = true;
		for (Map.Entry<String,String> e : map.entrySet()) {
			out.append(first ? "" : ",").append("\"").append(e.getKey())
					.append("\":").append(e.getValue());
			first = false;
		}
	}

	static Map<String,String> map(String... keysAndValues) {
		Map<String,String> map = new LinkedHashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2) {
			map.put(keysAndValues[i], keysAndValues[i + 1]);
		}
		return map;
	}

	/** A builder for the given Feature JSON, with the bundle repository */
	LaunchBuilder builder(String json) throws IOException {
		return launcher.launch(new StringReader(json))
				.withRepository(repositoryWithBundle());
	}

	/** Launches the framework and remembers it so that it is stopped */
	Framework launch(LaunchBuilder builder) {
		Framework framework = builder.launchFramework();
		frameworks.add(framework);
		return framework;
	}

	static String property(Framework framework, String key) {
		return framework.getBundleContext().getProperty(key);
	}

	static List<String> symbolicNames(Framework framework) {
		List<String> names = new ArrayList<>();
		for (Bundle bundle : framework.getBundleContext().getBundles()) {
			names.add(bundle.getSymbolicName());
		}
		return names;
	}

	static Bundle bundleNamed(Framework framework, String symbolicName) {
		for (Bundle bundle : framework.getBundleContext().getBundles()) {
			if (symbolicName.equals(bundle.getSymbolicName())) {
				return bundle;
			}
		}
		throw new AssertionError("No bundle " + symbolicName + " in "
				+ symbolicNames(framework));
	}
}
