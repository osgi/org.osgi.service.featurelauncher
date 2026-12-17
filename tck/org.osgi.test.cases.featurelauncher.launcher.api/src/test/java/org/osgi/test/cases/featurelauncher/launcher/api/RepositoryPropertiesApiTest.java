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
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.osgi.service.featurelauncher.repository.ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_BEARER_TOKEN;
import static org.osgi.service.featurelauncher.repository.ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_NAME;
import static org.osgi.service.featurelauncher.repository.ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_PASSWORD;
import static org.osgi.service.featurelauncher.repository.ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_RELEASES_ENABLED;
import static org.osgi.service.featurelauncher.repository.ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_SNAPSHOTS_ENABLED;
import static org.osgi.service.featurelauncher.repository.ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_TRUST_STORE;
import static org.osgi.service.featurelauncher.repository.ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT;
import static org.osgi.service.featurelauncher.repository.ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD;
import static org.osgi.service.featurelauncher.repository.ArtifactRepositoryConstants.ARTIFACT_REPOSITORY_USER;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.osgi.service.feature.ID;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryFactory;

/**
 * Tests the properties that configure a remote Artifact Repository, which are
 * given to {@link ArtifactRepositoryFactory#createRepository(URI, Map)}.
 */
@DisplayName("160.2.1.3 Properties of an Artifact Repository")
public class RepositoryPropertiesApiTest {

	private static final String	RELEASE		= "tck:one:1.0.0";
	private static final String	SNAPSHOT	= "tck:two:1.0.0-SNAPSHOT";

	@TempDir
	Path						root;

	Path						repository;
	ArtifactRepositoryFactory	factory;

	@BeforeEach
	void setUp() throws IOException {
		factory = ServiceLoader.load(ArtifactRepositoryFactory.class)
				.findFirst().orElseThrow(() -> new AssertionError(
						"No ArtifactRepositoryFactory is provided to the ServiceLoader"));
		repository = Files.createDirectories(root.resolve("repo"));
		write("tck/one/1.0.0/one-1.0.0.jar");
		write("tck/two/1.0.0-SNAPSHOT/two-1.0.0-SNAPSHOT.jar");
	}

	private void write(String path) throws IOException {
		Path jar = repository.resolve(path);
		Files.createDirectories(jar.getParent());
		Manifest mf = new Manifest();
		mf.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		try (OutputStream out = Files.newOutputStream(jar);
				JarOutputStream ignored = new JarOutputStream(out, mf)) {
			// the manifest is all that the file has
		}
	}

	private static ID id(String mavenCoordinates) {
		return TckFeatures.SERVICE.getIDfromMavenCoordinates(mavenCoordinates);
	}

	private static Map<String,Object> properties(Object... keysAndValues) {
		Map<String,Object> map = new HashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2) {
			map.put((String) keysAndValues[i], keysAndValues[i + 1]);
		}
		return map;
	}

	private static boolean has(ArtifactRepository created, String coordinates)
			throws IOException {
		try (InputStream in = created.getArtifact(id(coordinates))) {
			return in != null;
		}
	}

	private static Map<String,Object> trust(TestCertificates certificates) {
		return properties(ARTIFACT_REPOSITORY_TRUST_STORE,
				certificates.trustStore.toString(),
				ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT, TestCertificates.FORMAT,
				ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD,
				TestCertificates.PASSWORD);
	}

	// Snapshots and releases

	@Test
	@DisplayName("160.2.1.3: both snapshot and release versions are available if nothing is configured")
	void snapshotsAndReleasesAreAvailableByDefault() throws Exception {
		ArtifactRepository created = factory.createRepository(
				repository.toUri(), properties());

		assertThat(has(created, RELEASE)).isTrue();
		assertThat(has(created, SNAPSHOT)).isTrue();
	}

	@Test
	@DisplayName("160.2.1.3: a repository with snapshots disabled does not have a snapshot version")
	void snapshotsDisabled() throws Exception {
		for (Object disabled : new Object[] {
				Boolean.FALSE, "false", "FALSE"
		}) {
			ArtifactRepository created = factory.createRepository(
					repository.toUri(),
					properties(ARTIFACT_REPOSITORY_SNAPSHOTS_ENABLED, disabled));

			assertThat(has(created, SNAPSHOT)).as("snapshot, %s", disabled)
					.isFalse();
			assertThat(has(created, RELEASE)).as("release, %s", disabled)
					.isTrue();
		}
	}

	@Test
	@DisplayName("160.2.1.3: a repository with releases disabled does not have a release version")
	void releasesDisabled() throws Exception {
		for (Object disabled : new Object[] {
				Boolean.FALSE, "false", "False"
		}) {
			ArtifactRepository created = factory.createRepository(
					repository.toUri(),
					properties(ARTIFACT_REPOSITORY_RELEASES_ENABLED, disabled));

			assertThat(has(created, RELEASE)).as("release, %s", disabled)
					.isFalse();
			assertThat(has(created, SNAPSHOT)).as("snapshot, %s", disabled)
					.isTrue();
		}
	}

	@Test
	@DisplayName("160.2.1.3: a repository with snapshots and releases enabled has both")
	void snapshotsAndReleasesEnabled() throws Exception {
		for (Object enabled : new Object[] {
				Boolean.TRUE, "true", "TRUE"
		}) {
			ArtifactRepository created = factory.createRepository(
					repository.toUri(),
					properties(ARTIFACT_REPOSITORY_SNAPSHOTS_ENABLED, enabled,
							ARTIFACT_REPOSITORY_RELEASES_ENABLED, enabled));

			assertThat(has(created, RELEASE)).as("release, %s", enabled)
					.isTrue();
			assertThat(has(created, SNAPSHOT)).as("snapshot, %s", enabled)
					.isTrue();
		}
	}

	@Test
	@DisplayName("160.2.1.3: a remote repository treats an artifact of a kind that is not enabled as one that it does not have")
	void disabledKindsAreNullOnARemoteRepository() throws Exception {
		try (TestRepositoryServer server = new TestRepositoryServer(
				repository)) {
			ArtifactRepository noSnapshots = factory.createRepository(
					server.uri(),
					properties(ARTIFACT_REPOSITORY_SNAPSHOTS_ENABLED, "false"));
			assertThat(has(noSnapshots, SNAPSHOT)).isFalse();
			assertThat(has(noSnapshots, RELEASE)).isTrue();

			ArtifactRepository noReleases = factory.createRepository(
					server.uri(),
					properties(ARTIFACT_REPOSITORY_RELEASES_ENABLED, "false"));
			assertThat(has(noReleases, RELEASE)).isFalse();
			assertThat(has(noReleases, SNAPSHOT)).isTrue();
		}
	}

	// Types of values

	@Test
	@DisplayName("160.2.1.3: a boolean property that is neither a Boolean nor true or false is rejected")
	void invalidBooleanValuesAreRejected() {
		for (String name : new String[] {
				ARTIFACT_REPOSITORY_SNAPSHOTS_ENABLED,
				ARTIFACT_REPOSITORY_RELEASES_ENABLED
		}) {
			for (Object invalid : new Object[] {
					"maybe", "", Integer.valueOf(1)
			}) {
				// as() comes first so that the report names the case that was
				// not rejected
				assertThatExceptionOfType(IllegalArgumentException.class)
						.as("%s=%s", name, invalid)
						.isThrownBy(() -> factory.createRepository(
								repository.toUri(), properties(name, invalid)));
			}
		}
	}

	@Test
	@DisplayName("160.2.1.3: a property that must be a String is rejected if it is of another type")
	void nonStringValuesAreRejected() throws Exception {
		try (TestRepositoryServer server = new TestRepositoryServer(
				repository)) {
			for (String name : new String[] {
					ARTIFACT_REPOSITORY_NAME, ARTIFACT_REPOSITORY_USER,
					ARTIFACT_REPOSITORY_PASSWORD,
					ARTIFACT_REPOSITORY_BEARER_TOKEN, ARTIFACT_REPOSITORY_TRUST_STORE,
					ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT,
					ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD
			}) {
				// The type is checked even where the property does not apply
				assertThatExceptionOfType(IllegalArgumentException.class)
						.as(name)
						.isThrownBy(() -> factory.createRepository(server.uri(),
								properties(name, Integer.valueOf(1))));
			}
		}
	}

	// Properties that do not apply

	@Test
	@DisplayName("160.2.1.3: the user, password and token are ignored for a file URI")
	void credentialsAreIgnoredForAFileUri() throws Exception {
		ArtifactRepository created = factory.createRepository(
				repository.toUri(),
				properties(ARTIFACT_REPOSITORY_USER, "user",
						ARTIFACT_REPOSITORY_PASSWORD, "secret",
						ARTIFACT_REPOSITORY_BEARER_TOKEN, "token"));

		assertThat(has(created, RELEASE)).isTrue();
	}

	@Test
	@DisplayName("160.2.1.3: the trust store properties are ignored for a URI that is not https")
	void trustStoreIsIgnoredForAnHttpUri() throws Exception {
		Map<String,Object> properties = properties(
				ARTIFACT_REPOSITORY_TRUST_STORE,
				root.resolve("absent.p12").toString(),
				ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT, "NoSuchType",
				ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD, "secret");

		assertThat(has(factory.createRepository(repository.toUri(),
				new HashMap<>(properties)), RELEASE)).isTrue();
		try (TestRepositoryServer server = new TestRepositoryServer(
				repository)) {
			assertThat(has(factory.createRepository(server.uri(), properties),
					RELEASE)).isTrue();
		}
	}

	@Test
	@DisplayName("160.2.1.3: the trust store format and password are ignored if there is no trust store")
	void trustStoreFormatAndPasswordAreIgnoredWithoutATrustStore()
			throws Exception {
		ArtifactRepository created = factory.createRepository(
				repository.toUri(),
				properties(ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT, "NoSuchType",
						ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD, "secret"));

		assertThat(has(created, RELEASE)).isTrue();
	}

	@Test
	@DisplayName("160.2.1.3: the trust store properties are ignored for a file URI")
	void trustStoreIsIgnoredForAFileUri() throws Exception {
		ArtifactRepository created = factory.createRepository(
				repository.toUri(),
				properties(ARTIFACT_REPOSITORY_TRUST_STORE,
						root.resolve("absent.p12").toString(),
						ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT, "NoSuchType",
						ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD, "secret"));

		assertThat(has(created, RELEASE)).isTrue();
	}

	// Credentials

	@Test
	@DisplayName("160.2.1.3: a bearer token is used in preference to a user and password")
	void bearerTokenWinsOverUser() throws Exception {
		try (TestRepositoryServer server = new TestRepositoryServer(
				repository)) {
			server.challenge = true;
			ArtifactRepository created = factory.createRepository(server.uri(),
					properties(ARTIFACT_REPOSITORY_USER, "user",
							ARTIFACT_REPOSITORY_PASSWORD, "secret",
							ARTIFACT_REPOSITORY_BEARER_TOKEN, "tck-token"));

			assertThat(has(created, RELEASE)).isTrue();
			assertThat(server.authorizations).contains("Bearer tck-token");
			assertThat(server.authorizations)
					.noneMatch(header -> header.startsWith("Basic"));
		}
	}

	@Test
	@DisplayName("160.2.1.3: a user and password are given to the server")
	void userAndPasswordAreUsed() throws Exception {
		try (TestRepositoryServer server = new TestRepositoryServer(
				repository)) {
			server.challenge = true;
			ArtifactRepository created = factory.createRepository(server.uri(),
					properties(ARTIFACT_REPOSITORY_USER, "user",
							ARTIFACT_REPOSITORY_PASSWORD, "secret"));

			assertThat(has(created, RELEASE)).isTrue();
			assertThat(server.authorizations).contains("Basic "
					+ Base64.getEncoder().encodeToString("user:secret".getBytes()));
		}
	}

	// Availability

	@Test
	@DisplayName("160.2.1.3: an artifact that the server reports as not found is null")
	void notFoundIsNull() throws Exception {
		try (TestRepositoryServer server = new TestRepositoryServer(
				repository)) {
			ArtifactRepository created = factory.createRepository(server.uri(),
					properties());

			assertThat(created.getArtifact(id("tck:absent:1.0.0"))).isNull();
			assertThat(server.requests).isNotEmpty();
		}
	}

	@Test
	@DisplayName("160.2.1.3: a server that cannot be reached throws an exception and does not return null")
	void unreachableServerThrows() throws Exception {
		ArtifactRepository created;
		try (TestRepositoryServer server = new TestRepositoryServer(
				repository)) {
			created = factory.createRepository(server.uri(), properties());
		}

		assertThatThrownBy(() -> created.getArtifact(id(RELEASE)))
				.isInstanceOf(RuntimeException.class);
	}

	@Test
	@DisplayName("160.2.1.3: a server that answers with an error throws an exception and does not return null")
	void serverErrorThrows() throws Exception {
		try (TestRepositoryServer server = new TestRepositoryServer(
				repository)) {
			server.status = 500;
			ArtifactRepository created = factory.createRepository(server.uri(),
					properties());

			assertThatThrownBy(() -> created.getArtifact(id(RELEASE)))
					.isInstanceOf(RuntimeException.class);
			assertThat(server.requests).isNotEmpty();
		}
	}

	@Test
	@DisplayName("160.2.1.3: a server that refuses the request for want of credentials throws an exception and does not return null")
	void refusedCredentialsThrow() throws Exception {
		try (TestRepositoryServer server = new TestRepositoryServer(
				repository)) {
			server.challenge = true;
			ArtifactRepository created = factory.createRepository(server.uri(),
					properties());

			assertThatThrownBy(() -> created.getArtifact(id(RELEASE)))
					.isInstanceOf(RuntimeException.class);
		}
	}

	// Trust store

	@Test
	@DisplayName("160.2.1.3: a certificate that is not in the platform trust anchors is not trusted without a trust store")
	void unknownCertificateIsNotTrusted() throws Exception {
		TestCertificates certificates = new TestCertificates(
				root.resolve("certificates"));
		try (TestRepositoryServer server = new TestRepositoryServer(repository,
				certificates)) {
			ArtifactRepository created = factory.createRepository(server.uri(),
					properties());

			assertThatThrownBy(() -> created.getArtifact(id(RELEASE)))
					.isInstanceOf(RuntimeException.class);
		}
	}

	@Test
	@DisplayName("160.2.1.3: the trust store replaces the trust anchors, so a certificate that it does not hold is not trusted")
	void trustStoreReplacesTheTrustAnchors() throws Exception {
		TestCertificates server = new TestCertificates(root.resolve("server"));
		TestCertificates other = new TestCertificates(root.resolve("other"));
		try (TestRepositoryServer https = new TestRepositoryServer(repository,
				server)) {
			ArtifactRepository created = factory.createRepository(https.uri(),
					trust(other));

			assertThatThrownBy(() -> created.getArtifact(id(RELEASE)))
					.isInstanceOf(RuntimeException.class);
		}
	}

	@Test
	@DisplayName("160.2.1.3: a trust store without a password is used without validating its integrity")
	void trustStoreWithoutAPassword() throws Exception {
		TestCertificates certificates = new TestCertificates(
				root.resolve("certificates"));
		try (TestRepositoryServer server = new TestRepositoryServer(repository,
				certificates)) {
			ArtifactRepository created = factory.createRepository(server.uri(),
					properties(ARTIFACT_REPOSITORY_TRUST_STORE,
							certificates.jksTrustStore.toString(),
							ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT, "JKS"));

			assertThat(has(created, RELEASE)).isTrue();
		}
	}

	@Test
	@DisplayName("160.2.1.3: the default KeyStore type of the platform is the format of the trust store if none is set")
	void trustStoreWithTheDefaultFormat() throws Exception {
		Assumptions.assumeTrue(
				KeyStore.getDefaultType().equalsIgnoreCase(TestCertificates.FORMAT),
				"The default KeyStore type is not " + TestCertificates.FORMAT);
		TestCertificates certificates = new TestCertificates(
				root.resolve("certificates"));
		try (TestRepositoryServer server = new TestRepositoryServer(repository,
				certificates)) {
			ArtifactRepository created = factory.createRepository(server.uri(),
					properties(ARTIFACT_REPOSITORY_TRUST_STORE,
							certificates.trustStore.toString(),
							ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD,
							TestCertificates.PASSWORD));

			assertThat(has(created, RELEASE)).isTrue();
		}
	}

	@Test
	@DisplayName("160.2.1.3: a trust store that cannot be read or is not valid is rejected when the repository is created")
	void invalidTrustStoreIsRejected() throws Exception {
		TestCertificates certificates = new TestCertificates(
				root.resolve("certificates"));
		Path garbage = Files.write(root.resolve("garbage.p12"),
				"not a trust store".getBytes());
		URI https = URI.create("https://localhost:1/");

		// Each case changes one thing of a valid trust store, with its format and
		// password, so that this is the only reason that it can be rejected
		Map<String,Map<String,Object>> cases = new LinkedHashMap<>();
		Map<String,Object> absent = trust(certificates);
		absent.put(ARTIFACT_REPOSITORY_TRUST_STORE,
				root.resolve("absent.p12").toString());
		cases.put("absent file", absent);
		Map<String,Object> notATrustStore = trust(certificates);
		notATrustStore.put(ARTIFACT_REPOSITORY_TRUST_STORE, garbage.toString());
		cases.put("not a trust store", notATrustStore);
		Map<String,Object> wrongPassword = trust(certificates);
		wrongPassword.put(ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD, "wrong");
		cases.put("wrong password", wrongPassword);
		Map<String,Object> noPassword = trust(certificates);
		noPassword.remove(ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD);
		cases.put("PKCS12 without its password", noPassword);
		Map<String,Object> unknownFormat = trust(certificates);
		unknownFormat.put(ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT, "NoSuchType");
		cases.put("unknown format", unknownFormat);
		// The content is a valid trust store, which is not given in base64
		StringBuilder escaped = new StringBuilder(
				"data:application/octet-stream,");
		for (byte b : Files.readAllBytes(certificates.trustStore)) {
			escaped.append(String.format("%%%02X", b & 0xFF));
		}
		Map<String,Object> notBase64 = trust(certificates);
		notBase64.put(ARTIFACT_REPOSITORY_TRUST_STORE, escaped.toString());
		cases.put("data URI that is not base64", notBase64);

		cases.forEach((name, properties) -> assertThatExceptionOfType(
				IllegalArgumentException.class).as(name)
						.isThrownBy(() -> factory.createRepository(https,
								properties)));
	}

	@Test
	@DisplayName("160.2.1.3: a trust store in the JKS format is used with its password")
	void jksTrustStoreWithItsPassword() throws Exception {
		TestCertificates certificates = new TestCertificates(
				root.resolve("certificates"));
		try (TestRepositoryServer server = new TestRepositoryServer(repository,
				certificates)) {
			ArtifactRepository created = factory.createRepository(server.uri(),
					properties(ARTIFACT_REPOSITORY_TRUST_STORE,
							certificates.jksTrustStore.toString(),
							ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT, "JKS",
							ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD,
							TestCertificates.PASSWORD));

			assertThat(has(created, RELEASE)).isTrue();
		}
	}

	@Test
	@DisplayName("160.2.1.3: a password that is wrong for a JKS trust store is rejected when the repository is created")
	void jksTrustStoreWithAWrongPasswordIsRejected() throws Exception {
		TestCertificates certificates = new TestCertificates(
				root.resolve("certificates"));

		assertThatExceptionOfType(IllegalArgumentException.class)
				.isThrownBy(() -> factory.createRepository(
						URI.create("https://localhost:1/"),
						properties(ARTIFACT_REPOSITORY_TRUST_STORE,
								certificates.jksTrustStore.toString(),
								ARTIFACT_REPOSITORY_TRUST_STORE_FORMAT, "JKS",
								ARTIFACT_REPOSITORY_TRUST_STORE_PASSWORD,
								"wrong")));
	}
}
