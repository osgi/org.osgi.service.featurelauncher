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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.osgi.service.feature.ID;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryFactory;

/**
 * Tests the Artifact Repository Factory, which is used in the same JVM and
 * outside OSGi. It is found with the ServiceLoader, independently of the
 * Feature Launcher.
 */
@DisplayName("160.2.1 Artifact Repository Factory")
public class ArtifactRepositoryFactoryApiTest {

	@TempDir
	Path						root;

	ArtifactRepositoryFactory	factory;

	@BeforeEach
	void findFactory() {
		factory = ServiceLoader.load(ArtifactRepositoryFactory.class)
				.findFirst().orElseThrow(() -> new AssertionError(
						"No ArtifactRepositoryFactory is provided to the ServiceLoader"));
	}

	static ID id(String mavenCoordinates) {
		return TckFeatures.SERVICE.getIDfromMavenCoordinates(mavenCoordinates);
	}

	/** Writes a file as <code>tck:one:1.0.0</code> in the Maven layout */
	Path artifact(Path repository) throws IOException {
		Path dir = Files.createDirectories(repository.resolve("tck/one/1.0.0"));
		Manifest mf = new Manifest();
		mf.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		Path jar = dir.resolve("one-1.0.0.jar");
		try (OutputStream out = Files.newOutputStream(jar);
				JarOutputStream ignored = new JarOutputStream(out, mf)) {
			// the manifest is all that the file has
		}
		return jar;
	}

	@Test
	@DisplayName("160.2.1.1: the ServiceLoader finds an Artifact Repository Factory")
	void serviceLoaderFindsTheFactory() {
		assertThat(ServiceLoader.load(ArtifactRepositoryFactory.class)
				.iterator().hasNext()).isTrue();
	}

	@Test
	@DisplayName("160.2.1.2: repositories from a path and from a file URI give the bytes of an artifact")
	void repositoriesGiveArtifacts() throws Exception {
		Path repository = Files.createDirectories(root.resolve("repo"));
		Path jar = artifact(repository);

		ArtifactRepository fromPath = factory.createRepository(repository);
		ArtifactRepository fromUri = factory.createRepository(
				repository.toUri(), new HashMap<>());

		for (ArtifactRepository created : new ArtifactRepository[] {
				fromPath, fromUri
		}) {
			try (InputStream in = created.getArtifact(id("tck:one:1.0.0"))) {
				assertThat(in).isNotNull();
				assertThat(in.readAllBytes()).isEqualTo(Files.readAllBytes(jar));
			}
			assertThat(created.getArtifact(id("tck:missing:1.0.0"))).isNull();
		}
	}

	@Test
	@DisplayName("160.2.1.2: an invalid path is rejected")
	void createRepositoryChecksItsPath() throws Exception {
		Path file = Files.write(root.resolve("file"), new byte[0]);

		assertThatThrownBy(() -> factory.createRepository((Path) null))
				.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> factory.createRepository(root.resolve("absent")))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> factory.createRepository(file))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("160.2.1.3: an invalid URI is rejected")
	void createRepositoryChecksItsUri() {
		assertThatThrownBy(
				() -> factory.createRepository((URI) null, new HashMap<>()))
						.isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> factory.createRepository(
				URI.create("tck-unsupported://host/"), new HashMap<>()))
						.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("160.2.1.3: the http, https and file schemes are supported")
	void commonSchemesAreSupported() {
		// Creating a repository does not need a network
		for (String uri : new String[] {
				"http://localhost:1/repo/", "https://localhost:1/repo/",
				root.toUri().toString()
		}) {
			assertThatCode(
					() -> factory.createRepository(URI.create(uri),
							new HashMap<>())).as(uri).doesNotThrowAnyException();
		}
	}

	@Test
	@DisplayName("160.2.1.3: a configuration property that is not recognised is ignored")
	void unrecognisedPropertiesAreIgnored() throws Exception {
		Path repository = Files.createDirectories(root.resolve("repo"));
		Path jar = artifact(repository);
		Map<String,Object> properties = new HashMap<>();
		properties.put("org.osgi.test.unrecognised", "value");

		ArtifactRepository created = factory
				.createRepository(repository.toUri(), properties);

		try (InputStream in = created.getArtifact(id("tck:one:1.0.0"))) {
			assertThat(in).isNotNull();
			assertThat(in.readAllBytes()).isEqualTo(Files.readAllBytes(jar));
		}
	}
}
