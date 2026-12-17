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

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

/**
 * An HTTP or HTTPS server on the loopback address that serves a directory in
 * the Maven layout, to test a remote Artifact Repository. It answers 200 with
 * the file, or 404 if there is no such file, and records the requests and the
 * credentials that they carry. It can require credentials, with a challenge for
 * basic authentication, or answer every request with a given status.
 */
final class TestRepositoryServer implements AutoCloseable {

	private final HttpServer	server;
	private final boolean		secure;
	/** The request lines ("GET /path") that the server has answered */
	final List<String>			requests	= new CopyOnWriteArrayList<>();
	/** The Authorization header of each request, or "none" if it has none */
	final List<String>			authorizations	= new CopyOnWriteArrayList<>();
	/** True to answer 401 to a request that has no Authorization header */
	volatile boolean			challenge;
	/** A status to answer to every request, or 0 to answer as usual */
	volatile int				status;

	/** A server for plain HTTP */
	TestRepositoryServer(Path repository) throws Exception {
		this(repository, null);
	}

	/** A server for HTTPS, whose private key is in the given certificates */
	TestRepositoryServer(Path repository, TestCertificates certificates)
			throws Exception {
		secure = certificates != null;
		InetSocketAddress address = new InetSocketAddress(
				InetAddress.getLoopbackAddress(), 0);
		if (secure) {
			KeyStore keys = KeyStore.getInstance(TestCertificates.FORMAT);
			try (InputStream in = new FileInputStream(
					certificates.keyStore.toFile())) {
				keys.load(in, TestCertificates.PASSWORD.toCharArray());
			}
			KeyManagerFactory factory = KeyManagerFactory
					.getInstance(KeyManagerFactory.getDefaultAlgorithm());
			factory.init(keys, TestCertificates.PASSWORD.toCharArray());
			SSLContext context = SSLContext.getInstance("TLS");
			context.init(factory.getKeyManagers(), null, null);
			HttpsServer https = HttpsServer.create(address, 0);
			https.setHttpsConfigurator(new HttpsConfigurator(context));
			server = https;
		} else {
			server = HttpServer.create(address, 0);
		}
		server.createContext("/", exchange -> serve(repository, exchange));
		server.start();
	}

	private void serve(Path repository, HttpExchange exchange)
			throws IOException {
		try (exchange) {
			requests.add(
					exchange.getRequestMethod() + " " + exchange.getRequestURI());
			String authorization = exchange.getRequestHeaders()
					.getFirst("Authorization");
			authorizations.add(authorization == null ? "none" : authorization);
			if (status != 0) {
				exchange.sendResponseHeaders(status, -1);
				return;
			}
			if (challenge && authorization == null) {
				exchange.getResponseHeaders().add("WWW-Authenticate",
						"Basic realm=\"tck\"");
				exchange.sendResponseHeaders(401, -1);
				return;
			}
			Path file = repository
					.resolve(exchange.getRequestURI().getPath().substring(1))
					.normalize();
			if (file.startsWith(repository) && Files.isRegularFile(file)) {
				byte[] bytes = Files.readAllBytes(file);
				exchange.sendResponseHeaders(200, bytes.length);
				exchange.getResponseBody().write(bytes);
			} else {
				exchange.sendResponseHeaders(404, -1);
			}
		}
	}

	/** The root of the repository, which ends with a slash */
	URI uri() {
		return URI.create((secure ? "https" : "http") + "://localhost:"
				+ server.getAddress().getPort() + "/");
	}

	@Override
	public void close() {
		server.stop(0);
	}
}
