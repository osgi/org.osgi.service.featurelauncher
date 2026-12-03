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

package org.osgi.test.cases.featurelauncher.launcher;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;

/**
 * Runs the Feature Launcher command line as a separate process against a
 * private Maven repository holding the test bundles and the framework.
 */
final class LauncherHarness {

	static final String	LAUNCHER_PROPERTY			= "featurelauncher.jar";
	static final String	FRAMEWORK_VERSION_PROPERTY	= "framework.version";
	static final String	CONFIGADMIN_VERSION_PROPERTY	= "configadmin.version";
	/** The Configuration Admin that the harness puts in the repository */
	static final String	CONFIGADMIN_ID				= "org.apache.felix:org.apache.felix.configadmin:"
			+ System.getProperty(CONFIGADMIN_VERSION_PROPERTY);
	static final String	EQUINOX_JAR_PROPERTY		= "equinox.jar";
	static final String	EQUINOX_VERSION_PROPERTY	= "equinox.version";
	/** The Eclipse Equinox framework that the harness can put in the repository */
	static final String	EQUINOX_ID					= "org.eclipse.platform:org.eclipse.osgi:"
			+ System.getProperty(EQUINOX_VERSION_PROPERTY);
	static final String	FRAMEWORK_ID				= "org.apache.felix:org.apache.felix.framework:"
			+ frameworkVersion();

	private static final long	TIMEOUT_SECONDS	= 30;

	private final Path	root;
	private final Path	repo;
	private final List<Path>	classpath	= new ArrayList<>();
	private Path				frameworkJar;

	/** The result of running the command */
	static final class Result {
		final int		exit;
		/** The standard output of the process */
		final String	output;
		/** The standard error of the process */
		final String	error;
		/** True if the process was killed because it ran too long */
		final boolean	timedOut;

		Result(int exit, String output, String error) {
			this(exit, output, error, false);
		}

		Result(int exit, String output, String error, boolean timedOut) {
			this.exit = exit;
			this.output = output;
			this.error = error;
			this.timedOut = timedOut;
		}

		/** The values after <code>prefix</code> on the lines starting with it */
		List<String> lines(String prefix) {
			List<String> found = new ArrayList<>();
			for (String line : output.split("\\R")) {
				if (line.startsWith(prefix)) {
					found.add(line.substring(prefix.length()).trim());
				}
			}
			return found;
		}

		/** The reported value of a framework property, not trimmed */
		String property(String key) {
			String prefix = "TCK-PROP " + key + "=";
			for (String line : output.split("\\R")) {
				if (line.startsWith(prefix)) {
					return line.substring(prefix.length());
				}
			}
			return "<not reported>";
		}

		@Override
		public String toString() {
			return "exit " + exit + "\n" + output + "\nstderr:\n" + error;
		}
	}

	LauncherHarness(Path root) throws IOException {
		this.root = root;
		this.repo = Files.createDirectories(root.resolve("repo"));
		installFramework();
	}

	/** The version of the framework the Feature runs in, set by the pom */
	static String frameworkVersion() {
		String version = System.getProperty(FRAMEWORK_VERSION_PROPERTY);
		if (version == null || version.isEmpty()) {
			throw new IllegalStateException("Set the system property "
					+ FRAMEWORK_VERSION_PROPERTY
					+ " to the version of the Apache Felix framework on the test class path");
		}
		return version;
	}

	static Path launcherJar() {
		String path = System.getProperty(LAUNCHER_PROPERTY);
		if (path == null || path.isEmpty()
				|| !Files.isRegularFile(Paths.get(path))) {
			throw new IllegalStateException("Set the system property "
					+ LAUNCHER_PROPERTY
					+ " to the executable JAR of the Feature Launcher under test, it was: "
					+ path);
		}
		return Paths.get(path);
	}

	String repositoryUri() {
		return repo.toUri().toString();
	}

	/** An empty repository, other than the one the harness always passes */
	Path createRepository(String name) throws IOException {
		return Files.createDirectories(root.resolve(name));
	}

	/** A repository whose directory name contains a comma */
	Path createCommaRepository() throws IOException {
		return Files.createDirectories(root.resolve("comma,repo"));
	}

	/** The URI of a repository with each comma written as <code>%2C</code> */
	static String uriWithEscapedComma(Path repository) {
		return repository.toUri().toString().replace(",", "%2C");
	}

	/**
	 * Puts the directory or JAR on the class path of the launcher, which is
	 * where the decorators and extension handlers that are named on the
	 * command line are loaded from
	 */
	void addToClasspath(Class<?> type) throws IOException {
		try {
			classpath.add(Paths.get(type.getProtectionDomain().getCodeSource()
					.getLocation().toURI()));
		} catch (Exception e) {
			throw new IOException(e);
		}
	}

	/** The path of the Eclipse Equinox JAR that the pom copies */
	static Path equinoxJar() {
		String path = System.getProperty(EQUINOX_JAR_PROPERTY);
		if (path == null || path.isEmpty()
				|| !Files.isRegularFile(Paths.get(path))) {
			throw new IllegalStateException("Set the system property "
					+ EQUINOX_JAR_PROPERTY
					+ " to the JAR of Eclipse Equinox, it was: " + path);
		}
		return Paths.get(path);
	}

	/** Puts Eclipse Equinox in the repository as <code>EQUINOX_ID</code> */
	void installEquinox() throws IOException {
		String version = System.getProperty(EQUINOX_VERSION_PROPERTY);
		Path dir = Files.createDirectories(
				repo.resolve("org/eclipse/platform/org.eclipse.osgi/" + version));
		Files.copy(equinoxJar(),
				dir.resolve("org.eclipse.osgi-" + version + ".jar"));
	}

	/** Puts a JAR on the class path of the launcher, after those already there */
	void addToClasspath(Path jar) {
		classpath.add(jar);
	}

	/** Puts the framework that the Feature runs in on the class path of the launcher */
	void addFrameworkToClasspath() {
		classpath.add(frameworkJar);
	}

	/**
	 * Runs the launcher with a framework from the class path, in place of the
	 * one in the Feature, that reports the <code>FrameworkEvent</code> type
	 * given by the <code>tck.stopevent</code> launch property when it stops.
	 * The Feature must not have a <code>launch-framework</code> extension.
	 * <p>
	 * The launcher JAR is first on the class path and the launcher uses the
	 * first framework factory that it finds, so the launcher JAR must not
	 * contain a framework factory service of its own.
	 */
	void useStopEventFramework() throws IOException {
		Path dir = Files.createDirectories(root.resolve("stop-event"));
		Path services = Files.createDirectories(dir.resolve("META-INF/services"));
		Files.write(services.resolve("org.osgi.framework.launch.FrameworkFactory"),
				TckFrameworkFactory.class.getName().getBytes(StandardCharsets.UTF_8));
		String entry = TckFrameworkFactory.class.getName().replace('.', '/')
				+ ".class";
		Path target = dir.resolve(entry);
		Files.createDirectories(target.getParent());
		try (InputStream in = TckFrameworkFactory.class.getClassLoader()
				.getResourceAsStream(entry)) {
			Files.copy(in, target);
		}
		// Ahead of the framework, which is used to do the work
		classpath.add(dir);
		classpath.add(frameworkJar);
	}

	private static String mainClass(Path launcher) throws IOException {
		try (JarFile jar = new JarFile(launcher.toFile())) {
			String main = jar.getManifest().getMainAttributes()
					.getValue("Main-Class");
			if (main == null) {
				throw new IllegalStateException(
						"The launcher JAR has no Main-Class in its manifest: "
								+ launcher);
			}
			return main;
		}
	}

	/** Installs a bundle as <code>tck:&lt;name&gt;:1.0.0</code> */
	void installBundle(String name) throws IOException {
		installBundle(repo, name);
	}

	void installBundle(Path repository, String name) throws IOException {
		installBundle(repository, name, name);
	}

	/**
	 * Installs a bundle as <code>tck:&lt;artifact&gt;:1.0.0</code> with the
	 * given symbolic name, so that two artifacts can hold the same bundle
	 */
	void installBundle(String artifact, String symbolicName) throws IOException {
		installBundle(repo, artifact, symbolicName);
	}

	/**
	 * Installs a bundle as <code>tck:&lt;name&gt;:1.0.0</code> with its own
	 * activator, which may be <code>null</code> for none, and manifest headers
	 * that are given as a name followed by its value, which replaces the default, or
	 * <code>null</code> to leave the header out
	 */
	void installBundle(String name, Class<?> activator, String... headers)
			throws IOException {
		writeBundle(repo, name, name, activator, headers);
	}

	private void installBundle(Path repository, String name, String symbolicName)
			throws IOException {
		writeBundle(repository, name, symbolicName, RecorderActivator.class);
	}

	private void writeBundle(Path repository, String name, String symbolicName,
			Class<?> activator, String... headers) throws IOException {
		Path dir = Files.createDirectories(
				repository.resolve("tck/" + name + "/1.0.0"));
		Manifest mf = new Manifest();
		Attributes a = mf.getMainAttributes();
		a.put(Attributes.Name.MANIFEST_VERSION, "1.0");
		a.putValue("Bundle-ManifestVersion", "2");
		a.putValue("Bundle-SymbolicName", symbolicName);
		a.putValue("Bundle-Version", "1.0.0");
		if (activator != null) {
			a.putValue("Bundle-Activator", activator.getName());
		}
		a.putValue("Import-Package",
				"org.osgi.framework,org.osgi.framework.startlevel");
		for (int i = 0; i < headers.length; i += 2) {
			if (headers[i + 1] == null) {
				a.remove(new Attributes.Name(headers[i]));
			} else {
				a.putValue(headers[i], headers[i + 1]);
			}
		}

		try (OutputStream out = Files.newOutputStream(dir.resolve(name + "-1.0.0.jar"));
				JarOutputStream jar = new JarOutputStream(out, mf)) {
			if (activator != null) {
				String entry = activator.getName().replace('.', '/') + ".class";
				try (InputStream in = activator.getClassLoader()
						.getResourceAsStream(entry)) {
					jar.putNextEntry(new ZipEntry(entry));
					in.transferTo(jar);
					jar.closeEntry();
				}
			}
		}
	}

	/** Puts Apache Felix Configuration Admin in the repository as <code>CONFIGADMIN_ID</code> */
	void installConfigurationAdmin() throws IOException {
		Class<?> factory;
		try {
			factory = Class.forName("org.apache.felix.cm.impl.ConfigurationAdminFactory");
		} catch (ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
		Path jar;
		try {
			jar = Paths.get(factory.getProtectionDomain().getCodeSource()
					.getLocation().toURI());
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
		String version = System.getProperty(CONFIGADMIN_VERSION_PROPERTY);
		Path dir = Files.createDirectories(repo
				.resolve("org/apache/felix/org.apache.felix.configadmin/" + version));
		Files.copy(jar,
				dir.resolve("org.apache.felix.configadmin-" + version + ".jar"));
	}

	private void installFramework() throws IOException {
		Class<?> factory;
		try {
			factory = Class.forName("org.apache.felix.framework.FrameworkFactory");
		} catch (ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
		CodeSource source = factory.getProtectionDomain().getCodeSource();
		Path jar;
		try {
			jar = Paths.get(source.getLocation().toURI());
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
		frameworkJar = jar;
		String version = frameworkVersion();
		Path dir = Files.createDirectories(repo
				.resolve("org/apache/felix/org.apache.felix.framework/" + version));
		Files.copy(jar,
				dir.resolve("org.apache.felix.framework-" + version + ".jar"));
	}

	/** Writes a feature file and returns its path */
	Path writeFeature(String json) throws IOException {
		Path file = Files.createTempFile(root, "feature", ".json");
		Files.write(file, json.getBytes(StandardCharsets.UTF_8));
		return file;
	}

	/**
	 * Runs <code>java -jar &lt;launcher&gt; -a &lt;repository&gt; args...</code>
	 * and waits for it to exit
	 */
	Result run(String... args) throws Exception {
		List<String> command = new ArrayList<>();
		command.add(Paths.get(System.getProperty("java.home"), "bin", "java")
				.toString());
		if (classpath.isEmpty()) {
			command.add("-jar");
			command.add(launcherJar().toString());
		} else {
			StringBuilder path = new StringBuilder(launcherJar().toString());
			for (Path entry : classpath) {
				path.append(File.pathSeparator).append(entry);
			}
			command.add("-cp");
			command.add(path.toString());
			command.add(mainClass(launcherJar()));
		}
		command.add("-a");
		command.add(repositoryUri());
		for (String arg : args) {
			command.add(arg);
		}

		Path log = Files.createTempFile(root, "launcher", ".log");
		Path errorLog = Files.createTempFile(root, "launcher", ".err");
		Process process = new ProcessBuilder(command).directory(root.toFile())
				.redirectOutput(log.toFile())
				.redirectError(errorLog.toFile())
				.start();
		if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
			process.destroyForcibly().waitFor();
			return new Result(-1, "TIMED OUT after " + TIMEOUT_SECONDS
					+ " seconds\n" + new String(Files.readAllBytes(log),
							StandardCharsets.UTF_8),
					new String(Files.readAllBytes(errorLog),
							StandardCharsets.UTF_8),
					true);
		}
		return new Result(process.exitValue(),
				new String(Files.readAllBytes(log), StandardCharsets.UTF_8),
				new String(Files.readAllBytes(errorLog),
						StandardCharsets.UTF_8));
	}

	/** A Feature that runs in the framework and records what it sees */
	static final class FeatureBuilder {
		private final List<String>				bundles		= new ArrayList<>();
		private final Map<String,String>		launchProps	= new LinkedHashMap<>();
		private final Map<String,String>		variables	= new LinkedHashMap<>();
		private final List<String>				extensions	= new ArrayList<>();
		private final Map<String,String>		configurations	= new LinkedHashMap<>();
		private String							launchFramework	= "{\"kind\":\"mandatory\","
				+ "\"type\":\"artifacts\",\"artifacts\":[{\"id\":\"" + FRAMEWORK_ID
				+ "\"}]}";
		private String							stopper;
		private boolean							complete	= true;

		/** A bundle with optional extra JSON members of the bundle entry */
		FeatureBuilder bundle(String name, String extraMembers) {
			bundles.add("{\"id\":\"tck:" + name + ":1.0.0\""
					+ (extraMembers == null ? "" : "," + extraMembers) + "}");
			stopper = name;
			return this;
		}

		/**
		 * A bundle from the artifact of the given name, which is not the one
		 * that stops the framework
		 */
		FeatureBuilder bundleArtifact(String artifact, String extraMembers) {
			bundles.add("{\"id\":\"tck:" + artifact + ":1.0.0\""
					+ (extraMembers == null ? "" : "," + extraMembers) + "}");
			return this;
		}

		/** A Feature that is not complete, so a bundle may fail to resolve */
		FeatureBuilder incomplete() {
			complete = false;
			return this;
		}

		/** A bundle with the given Maven coordinates, which does not stop the framework */
		FeatureBuilder bundleId(String id, String extraMembers) {
			bundles.add("{\"id\":\"" + id + "\""
					+ (extraMembers == null ? "" : "," + extraMembers) + "}");
			return this;
		}

		FeatureBuilder launchProperty(String key, String rawJsonValue) {
			launchProps.put(key, rawJsonValue);
			return this;
		}

		/** A variable, <code>null</code> raw JSON means no default */
		FeatureBuilder variable(String name, String rawJsonValue) {
			variables.put(name, rawJsonValue == null ? "null" : rawJsonValue);
			return this;
		}

		FeatureBuilder extension(String name, String rawJson) {
			extensions.add("\"" + name + "\":" + rawJson);
			return this;
		}

		/** A configuration, the raw JSON is its properties */
		FeatureBuilder configuration(String pid, String rawJsonProperties) {
			configurations.put(pid, rawJsonProperties);
			return this;
		}

		/** Leaves out the framework, so the launcher uses one on its class path */
		FeatureBuilder noLaunchFramework() {
			launchFramework = null;
			return this;
		}

		/** The artifacts of the <code>launch-framework</code> extension, in order */
		FeatureBuilder frameworkArtifacts(String kind, String... ids) {
			StringBuilder artifacts = new StringBuilder();
			for (String id : ids) {
				artifacts.append(artifacts.length() == 0 ? "" : ",")
						.append("{\"id\":\"").append(id).append("\"}");
			}
			launchFramework = "{\"kind\":\"" + kind
					+ "\",\"type\":\"artifacts\",\"artifacts\":[" + artifacts + "]}";
			return this;
		}

		String json(String... reported) {
			StringBuilder report = new StringBuilder();
			for (String key : reported) {
				report.append(report.length() == 0 ? "" : ",").append(key);
			}
			Map<String,String> props = new LinkedHashMap<>(launchProps);
			if (report.length() > 0) {
				props.put("tck.report", "\"" + report + "\"");
			}
			if (stopper != null) {
				props.put("tck.stopper", "\"" + stopper + "\"");
			}

			StringBuilder json = new StringBuilder(
					"{\"id\":\"tck:feature:1.0.0\",\"complete\":" + complete);
			if (!variables.isEmpty()) {
				json.append(",\"variables\":{");
				join(json, variables);
				json.append("}");
			}
			if (!configurations.isEmpty()) {
				json.append(",\"configurations\":{");
				join(json, configurations);
				json.append("}");
			}
			json.append(",\"bundles\":[").append(String.join(",", bundles))
					.append("]");
			json.append(",\"extensions\":{");
			if (launchFramework != null) {
				json.append("\"launch-framework\":").append(launchFramework)
						.append(",");
			}
			json.append("\"framework-launching-properties\":{"
					+ "\"kind\":\"mandatory\",\"type\":\"json\",\"json\":{"
					+ "\"_osgi_featurelauncher_launchprops_version\":\"1.0.0\"");
			for (Map.Entry<String,String> e : props.entrySet()) {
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

		private static void join(StringBuilder out, Map<String,String> map) {
			boolean first = true;
			for (Map.Entry<String,String> e : map.entrySet()) {
				out.append(first ? "" : ",").append("\"").append(e.getKey())
						.append("\":").append(e.getValue());
				first = false;
			}
		}
	}
}
