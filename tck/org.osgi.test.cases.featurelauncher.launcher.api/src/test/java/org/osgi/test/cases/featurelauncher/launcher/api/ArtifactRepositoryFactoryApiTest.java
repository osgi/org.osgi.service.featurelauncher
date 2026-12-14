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
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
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
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryConstants;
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
	@DisplayName("160.2.1.2: a file URI that is missing or is not a directory is rejected")
	void createRepositoryChecksItsFileUri() throws Exception {
		Path file = Files.write(root.resolve("file"), new byte[0]);
		Map<String,Object> properties = new HashMap<>();

		assertThatThrownBy(() -> factory
				.createRepository(root.resolve("absent").toUri(), properties))
						.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(
				() -> factory.createRepository(file.toUri(), properties))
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

	/** Gets the artifact of the repository and checks that it is the file */
	private void assertGivesArtifact(ArtifactRepository repository, Path jar)
			throws Exception {
		try (InputStream in = repository.getArtifact(id("tck:one:1.0.0"))) {
			assertThat(in).isNotNull();
			assertThat(in.readAllBytes()).isEqualTo(Files.readAllBytes(jar));
		}
		assertThat(repository.getArtifact(id("tck:absent:1.0.0"))).isNull();
	}

	@Test
	@DisplayName("160.2.1.3: an http URI gives the artifacts of a remote repository")
	void httpRepositoryGivesArtifacts() throws Exception {
		Path repository = Files.createDirectories(root.resolve("repo"));
		Path jar = artifact(repository);

		try (TestRepositoryServer server = new TestRepositoryServer(
				repository)) {
			assertGivesArtifact(
					factory.createRepository(server.uri(), new HashMap<>()),
					jar);

			assertThat(server.requests)
					.contains("GET /tck/one/1.0.0/one-1.0.0.jar");
		}
	}

	@Test
	@DisplayName("160.2.1.3: an https URI gives the artifacts of a remote repository, with a trust store that is a file")
	void httpsRepositoryGivesArtifacts() throws Exception {
		Path repository = Files.createDirectories(root.resolve("repo"));
		Path jar = artifact(repository);
		TestCertificates certificates = new TestCertificates(
				root.resolve("certificates"));
		Map<String,Object> properties = new HashMap<>();
		properties.put(ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_TRUST_STORE,
				certificates.trustStore.toString());
		properties.put(
				ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT,
				TestCertificates.FORMAT);
		properties.put(
				ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD,
				TestCertificates.PASSWORD);

		try (TestRepositoryServer server = new TestRepositoryServer(repository,
				certificates)) {
			assertGivesArtifact(
					factory.createRepository(server.uri(), properties), jar);

			assertThat(server.requests)
					.contains("GET /tck/one/1.0.0/one-1.0.0.jar");
		}
	}

	@Test
	@DisplayName("160.2.1.3: an https URI gives the artifacts of a remote repository, with a trust store that is a data URI")
	void httpsRepositoryWithADataUriTrustStore() throws Exception {
		Path repository = Files.createDirectories(root.resolve("repo"));
		Path jar = artifact(repository);
		TestCertificates certificates = new TestCertificates(
				root.resolve("certificates"));
		String dataUri = "data:application/octet-stream;base64,"
				+ Base64.getEncoder()
						.encodeToString(Files.readAllBytes(certificates.trustStore));
		Map<String,Object> properties = new HashMap<>();
		properties.put(ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_TRUST_STORE,
				dataUri);
		properties.put(
				ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT,
				TestCertificates.FORMAT);
		properties.put(
				ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD,
				TestCertificates.PASSWORD);

		try (TestRepositoryServer server = new TestRepositoryServer(repository,
				certificates)) {
			assertGivesArtifact(
					factory.createRepository(server.uri(), properties), jar);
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
