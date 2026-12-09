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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Generates the certificate of a test server and the trust store that trusts
 * it, with the <code>keytool</code> of the JDK that runs the tests, as the Java
 * API has no way to create a certificate.
 */
final class TestCertificates {

	static final String	PASSWORD	= "changeit";
	static final String	FORMAT		= "PKCS12";

	/** The key store of the server, which holds the private key */
	final Path			keyStore;
	/** The trust store of the client, which holds only the certificate */
	final Path			trustStore;
	/**
	 * The same trust store in the JKS format, whose certificates are not
	 * encrypted with the password, so it can be read without one
	 */
	final Path			jksTrustStore;

	TestCertificates(Path directory) throws IOException, InterruptedException {
		Files.createDirectories(directory);
		keyStore = directory.resolve("server.p12");
		trustStore = directory.resolve("trust.p12");
		jksTrustStore = directory.resolve("trust.jks");
		Path certificate = directory.resolve("server.pem");

		keytool("-genkeypair", "-alias", "tck", "-keyalg", "RSA", "-keysize",
				"2048", "-validity", "2", "-dname", "CN=localhost", "-ext",
				"san=dns:localhost,ip:127.0.0.1,ip:::1", "-keystore",
				keyStore.toString(), "-storetype", FORMAT, "-storepass",
				PASSWORD, "-keypass", PASSWORD);
		keytool("-exportcert", "-rfc", "-alias", "tck", "-keystore",
				keyStore.toString(), "-storetype", FORMAT, "-storepass",
				PASSWORD, "-file", certificate.toString());
		keytool("-importcert", "-noprompt", "-alias", "tck", "-file",
				certificate.toString(), "-keystore", trustStore.toString(),
				"-storetype", FORMAT, "-storepass", PASSWORD);
		keytool("-importcert", "-noprompt", "-alias", "tck", "-file",
				certificate.toString(), "-keystore", jksTrustStore.toString(),
				"-storetype", "JKS", "-storepass", PASSWORD);
	}

	private static void keytool(String... arguments)
			throws IOException, InterruptedException {
		List<String> command = new ArrayList<>();
		command.add(Path.of(System.getProperty("java.home"), "bin", "keytool")
				.toString());
		command.addAll(List.of(arguments));
		Process process = new ProcessBuilder(command).redirectErrorStream(true)
				.start();
		String output = new String(process.getInputStream().readAllBytes());
		if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0) {
			throw new AssertionError(
					"keytool failed: " + command + System.lineSeparator() + output);
		}
	}
}
