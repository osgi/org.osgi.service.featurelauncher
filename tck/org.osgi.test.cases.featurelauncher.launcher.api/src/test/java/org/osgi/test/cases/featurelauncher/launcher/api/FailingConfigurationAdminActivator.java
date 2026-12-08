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
import java.lang.reflect.Proxy;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.service.cm.ConfigurationAdmin;

/**
 * The activator of a test bundle that registers a Configuration Admin which
 * cannot create a configuration
 */
public class FailingConfigurationAdminActivator implements BundleActivator {

	@Override
	public void start(BundleContext context) {
		ConfigurationAdmin failing = (ConfigurationAdmin) Proxy
				.newProxyInstance(ConfigurationAdmin.class.getClassLoader(),
						new Class<?>[] {ConfigurationAdmin.class},
						(proxy, method, args) -> {
							if (method.getDeclaringClass() == Object.class) {
								return method.invoke(this, args);
							}
							switch (method.getName()) {
								case "createFactoryConfiguration" :
								case "getFactoryConfiguration" :
								case "getConfiguration" :
									throw new IOException(
											"This Configuration Admin cannot create a configuration");
								default :
									throw new UnsupportedOperationException(
											method.getName());
							}
						});
		context.registerService(ConfigurationAdmin.class, failing, null);
	}

	@Override
	public void stop(BundleContext context) {
		// the service is unregistered with the bundle
	}
}
