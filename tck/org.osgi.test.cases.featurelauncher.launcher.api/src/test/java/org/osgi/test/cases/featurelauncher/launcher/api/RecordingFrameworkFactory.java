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

import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.concurrent.CopyOnWriteArrayList;

import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;

/**
 * A Framework Factory that records how it is used and creates the framework
 * with the factory of the framework implementation of the tests. It is
 * registered with a ServiceLoader file in a class loader of its own, so that
 * the tests choose whether the Feature Launcher can find it.
 */
public class RecordingFrameworkFactory implements FrameworkFactory {

	/** The configuration of each framework that has been created */
	static final List<Map<String,String>>	configurations	= new CopyOnWriteArrayList<>();
	/** The frameworks that have been created */
	static final List<Framework>			created			= new CopyOnWriteArrayList<>();

	static void reset() {
		configurations.clear();
		created.clear();
	}

	@Override
	public Framework newFramework(Map<String,String> configuration) {
		// The framework implementation of the tests, whichever it is
		Framework framework = ServiceLoader
				.load(FrameworkFactory.class,
						RecordingFrameworkFactory.class.getClassLoader())
				.findFirst()
				.orElseThrow(() -> new IllegalStateException(
						"No framework implementation is available to the tests"))
				.newFramework(configuration);
		configurations.add(configuration);
		created.add(framework);
		return framework;
	}
}
