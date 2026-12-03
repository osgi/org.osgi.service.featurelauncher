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

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.ServiceLoader;

import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;

/**
 * A framework factory that creates an Apache Felix framework which reports the
 * <code>FrameworkEvent</code> type given by the framework property
 * <code>tck.stopevent</code> when it has stopped, so the launcher can be
 * tested with each way that a framework can stop. The framework itself behaves
 * as normal.
 * <p>
 * The harness registers it ahead of Felix on the class path of the launcher.
 */
public class TckFrameworkFactory implements FrameworkFactory {

	static final String	STOP_EVENT	= "tck.stopevent";

	@Override
	public Framework newFramework(Map<String,String> configuration) {
		FrameworkFactory felix = null;
		for (FrameworkFactory factory : ServiceLoader.load(FrameworkFactory.class)) {
			if (!(factory instanceof TckFrameworkFactory)) {
				felix = factory;
				break;
			}
		}
		if (felix == null) {
			throw new IllegalStateException("There is no framework to wrap");
		}
		Framework framework = felix.newFramework(configuration);
		String stopEvent = configuration.get(STOP_EVENT);
		if (stopEvent == null) {
			return framework;
		}

		int type;
		try {
			type = FrameworkEvent.class.getField(stopEvent).getInt(null);
		} catch (ReflectiveOperationException e) {
			throw new IllegalArgumentException(stopEvent, e);
		}
		return (Framework) Proxy.newProxyInstance(
				Framework.class.getClassLoader(), new Class<?>[] {
						Framework.class
				}, (proxy, method, args) -> {
					try {
						Object result = method.invoke(framework, args);
						// Only a stop is replaced: a timeout or an update means the
						// framework is still running, or is about to restart
						if (method.getName().equals("waitForStop")
								&& result instanceof FrameworkEvent
								&& ((FrameworkEvent) result)
										.getType() == FrameworkEvent.STOPPED) {
							return new FrameworkEvent(type, framework, null);
						}
						return result;
					} catch (InvocationTargetException e) {
						throw e.getCause();
					}
				});
	}
}
