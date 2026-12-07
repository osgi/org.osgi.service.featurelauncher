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

import java.io.IOException;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.TreeMap;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.util.tracker.ServiceTracker;

/**
 * The activator of a bundle that reports the configurations in Configuration
 * Admin, once as many as the framework property <code>tck.configs</code> have
 * been created, and then stops the framework so the launch command returns.
 * <p>
 * Each configuration is reported as <code>TCK-CONFIG pid factoryPid key=value
 * ...</code>, with <code>-</code> for no factory PID and the keys in order.
 * Nothing is reported if Configuration Admin is not registered within ten
 * seconds, and what has been created is reported after five seconds.
 */
public class ConfigReporter implements BundleActivator {

	@Override
	public void start(BundleContext ctx) {
		System.out.println("TCK-START " + ctx.getBundle().getSymbolicName());
		int expected = Integer
				.parseInt(String.valueOf(ctx.getProperty("tck.configs")));
		// Waiting inside start() would hold up the framework
		Thread reporter = new Thread(() -> {
			try {
				report(ctx, expected);
			} catch (Exception e) {
				e.printStackTrace();
			} finally {
				try {
					ctx.getBundle(0).stop();
				} catch (Exception e) {
					e.printStackTrace();
				}
			}
		}, "tck-config-reporter");
		reporter.start();
	}

	private void report(BundleContext ctx, int expected)
			throws InterruptedException, IOException, InvalidSyntaxException {
		ServiceTracker<ConfigurationAdmin,ConfigurationAdmin> tracker = new ServiceTracker<>(
				ctx, ConfigurationAdmin.class, null);
		tracker.open();
		try {
			ConfigurationAdmin admin = tracker.waitForService(10_000);
			if (admin == null) {
				return;
			}

			long deadline = System.currentTimeMillis() + 5_000;
			Configuration[] found;
			while ((found = admin.listConfigurations(null)) == null
					|| found.length < expected) {
				if (System.currentTimeMillis() > deadline) {
					break;
				}
				Thread.sleep(20);
			}
			if (found != null) {
				for (Configuration config : found) {
					print(config);
				}
			}
		} finally {
			tracker.close();
		}
	}

	private static void print(Configuration config) {
		StringBuilder line = new StringBuilder("TCK-CONFIG ")
				.append(config.getPid()).append(' ')
				.append(config.getFactoryPid() == null ? "-"
						: config.getFactoryPid());
		Dictionary<String,Object> properties = config.getProperties();
		TreeMap<String,Object> sorted = new TreeMap<>();
		for (Enumeration<String> keys = properties.keys(); keys
				.hasMoreElements();) {
			String key = keys.nextElement();
			if (!key.startsWith("service.") && !key.startsWith("felix.")) {
				sorted.put(key, properties.get(key));
			}
		}
		sorted.forEach((k, v) -> line.append(' ').append(k).append('=')
				.append(v).append(typeOf(v)));
		System.out.println(line);
	}

	// A String is the default, so only another type is named: 5(Long)
	private static String typeOf(Object value) {
		return value instanceof String ? ""
				: "(" + value.getClass().getSimpleName() + ")";
	}

	@Override
	public void stop(BundleContext ctx) {
		System.out.println("TCK-STOP " + ctx.getBundle().getSymbolicName());
	}
}
