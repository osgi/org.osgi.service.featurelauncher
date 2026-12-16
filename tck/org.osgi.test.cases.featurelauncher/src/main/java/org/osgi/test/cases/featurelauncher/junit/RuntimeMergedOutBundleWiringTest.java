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

package org.osgi.test.cases.featurelauncher.junit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.framework.wiring.BundleWire;
import org.osgi.framework.wiring.BundleWiring;
import org.osgi.framework.wiring.FrameworkWiring;
import org.osgi.service.feature.Feature;
import org.osgi.service.feature.FeatureService;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryFactory;
import org.osgi.service.featurelauncher.runtime.FeatureRuntime;
import org.osgi.service.featurelauncher.runtime.RuntimeBundleMerge.BundleMapping;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;

/**
 * TCK tests for Sections 160.5.1 and 160.5.5: a bundle that is eligible for
 * removal stays installed until the operation has installed the new bundles,
 * and the bundles that the operation installs must not be wired to it.
 * <p>
 * The tests force the new bundle to resolve while the old bundle is still
 * installed, as the framework may resolve a bundle at any time, and then check
 * the wires of the new bundle.
 */
public class RuntimeMergedOutBundleWiringTest {

	@InjectService
	FeatureRuntime				runtime;

	@InjectService
	FeatureService				fs;

	@InjectService
	ArtifactRepositoryFactory	repoFactory;

	@InjectBundleContext
	BundleContext				ctx;

	private ArtifactRepository	testRepo;

	@BeforeEach
	void setUp() throws IOException {
		testRepo = TckTestHelper.createTestRepository(repoFactory);
	}

	@AfterEach
	void tearDown() {
		TckTestHelper.cleanupInstalledFeatures(runtime);
	}

	@Test
	void install_bundleRemovedByTheMergeIsNotWiredToTheNewBundles() {
		Feature featureA = TckTestHelper.createFeatureWithBundles(fs,
				"test:wiring-a:1.0", TckTestHelper.TBM_V2_COORDS);
		runtime.install(featureA).addRepository("test", testRepo).complete();
		Bundle old = findBundle(TckTestHelper.TBM_SYMBOLIC_NAME);
		assertThat(old).isNotNull();

		// The replacement of tbm 1.1.0 is tbm 1.0.0, so the merge removes the
		// installed bundle. The consumer, tbc, optionally requires the
		// capability that only tbm 1.1.0 provides. It is listed first, so it
		// is installed before the bundle that replaces tbm 1.1.0.
		Feature featureB = TckTestHelper.createFeatureWithBundles(fs,
				"test:wiring-b:1.0", TckTestHelper.TBC_COORDS,
				TckTestHelper.TBM_V1_COORDS);

		ResolveWhenInstalled resolver = new ResolveWhenInstalled();
		ctx.addBundleListener(resolver);
		try {
			runtime.install(featureB)
					.addRepository("test", testRepo)
					.withBundleMerge((operation, feature, toMerge,
							installedBundles, existingFeatureBundles) -> Stream
									.of(new BundleMapping(toMerge.getID(),
											Arrays.asList(featureA.getID(),
													featureB.getID()))))
					.complete();
		} finally {
			ctx.removeBundleListener(resolver);
		}

		assertThat(resolver.oldBundleInstalledWhenConsumerInstalled)
				.as("the old bundle must still have been installed when the consumer was installed")
				.isTrue();
		assertConsumerIsNotWired();
	}

	@Test
	void update_bundleOfTheReplacedFeatureIsNotWiredToTheNewBundles() {
		Feature original = TckTestHelper.createFeatureWithBundles(fs,
				"test:wiring-old:1.0", TckTestHelper.TBM_V2_COORDS);
		runtime.install(original).addRepository("test", testRepo).complete();
		assertThat(findBundle(TckTestHelper.TBM_SYMBOLIC_NAME)).isNotNull();

		Feature replacement = TckTestHelper.createFeatureWithBundles(fs,
				"test:wiring-new:1.0", TckTestHelper.TBC_COORDS);

		ResolveWhenInstalled resolver = new ResolveWhenInstalled();
		ctx.addBundleListener(resolver);
		try {
			runtime.update(original.getID(), replacement)
					.addRepository("test", testRepo)
					.complete();
		} finally {
			ctx.removeBundleListener(resolver);
		}

		assertThat(resolver.oldBundleInstalledWhenConsumerInstalled)
				.as("the old bundle must still have been installed when the consumer was installed")
				.isTrue();
		assertThat(findBundle(TckTestHelper.TBM_SYMBOLIC_NAME))
				.as("the bundle that only the replaced feature owned is removed")
				.isNull();
		assertConsumerIsNotWired();
	}

	private void assertConsumerIsNotWired() {
		Bundle consumer = findBundle(TckTestHelper.TBC_SYMBOLIC_NAME);
		assertThat(consumer).as("the consumer must be installed").isNotNull();

		// An implementation may keep the consumer unresolved until the old bundle is
		// gone, in which case it cannot be wired to it
		BundleWiring wiring = consumer.adapt(BundleWiring.class);
		if (wiring == null) {
			return;
		}

		List<BundleWire> wires = wiring.getRequiredWires(
				TckTestHelper.MERGE_CAPABILITY_NAMESPACE);
		assertThat(wires)
				.as("the consumer must not be wired to a bundle that was eligible for removal")
				.isEmpty();
	}

	private Bundle findBundle(String symbolicName) {
		for (Bundle b : ctx.getBundles()) {
			if (symbolicName.equals(b.getSymbolicName())) {
				return b;
			}
		}
		return null;
	}

	/**
	 * Tries to resolve the consumer as soon as it is installed, which is before
	 * the Feature Runtime has uninstalled any bundle that is eligible for
	 * removal. Whether it resolves is up to the Feature Runtime: it must not
	 * be wired to that bundle, and the old bundle must still be installed for
	 * the test to show it.
	 */
	private class ResolveWhenInstalled implements SynchronousBundleListener {

		volatile boolean oldBundleInstalledWhenConsumerInstalled;

		@Override
		public void bundleChanged(BundleEvent event) {
			Bundle bundle = event.getBundle();
			if (event.getType() != BundleEvent.INSTALLED
					|| !TckTestHelper.TBC_SYMBOLIC_NAME
							.equals(bundle.getSymbolicName())) {
				return;
			}
			oldBundleInstalledWhenConsumerInstalled = isInstalled(
					TckTestHelper.TBM_V2);
			ctx.getBundle(0).adapt(FrameworkWiring.class)
					.resolveBundles(Collections.singleton(bundle));
		}
	}

	private boolean isInstalled(String tbmVersion) {
		for (Bundle b : ctx.getBundles()) {
			if (TckTestHelper.TBM_SYMBOLIC_NAME.equals(b.getSymbolicName())
					&& b.getVersion().toString().equals(tbmVersion)) {
				return true;
			}
		}
		return false;
	}
}
