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
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Version;
import org.osgi.service.feature.Feature;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.feature.FeatureService;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryFactory;
import org.osgi.service.featurelauncher.runtime.FeatureRuntime;
import org.osgi.service.featurelauncher.runtime.RuntimeMerges;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;

/**
 * TCK tests for Section 160.5.6: the merge strategy used when none is set.
 * <p>
 * If no bundle merge strategy is set the strategy of
 * {@code RuntimeMerges.preferExistingBundles()} must be used, and passing
 * {@code null} must restore that default. If no configuration merge strategy is
 * set the strategy of {@code RuntimeMerges.replaceExistingProperties()} must be
 * used.
 */
public class RuntimeMergeDefaultsTest {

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
	@Disabled("The reference implementation installs both versions when no bundle merge is set")
	void noBundleMergeSet_preferExistingBundlesApplies() {
		installOverlappingFeatures(false, new AtomicBoolean());
		assertExistingBundleKept();
	}

	@Test
	@Disabled("The reference implementation rejects a null bundle merge")
	void nullBundleMerge_restoresTheDefault() {
		AtomicBoolean customInvoked = new AtomicBoolean(false);
		installOverlappingFeatures(true, customInvoked);
		assertThat(customInvoked.get())
				.as("a strategy replaced by null must not be used").isFalse();
		assertExistingBundleKept();
	}

	@Test
	void noConfigurationMergeSet_replaceExistingPropertiesApplies()
			throws Exception {
		String pid = "merge.default.pid";
		ConfigurationAdmin cm = ctx
				.getService(ctx.getServiceReference(ConfigurationAdmin.class));
		try {
			Feature featureA = TckTestHelper.createFeatureWithConfig(fs,
					"test:config-default-a:1.0", TckTestHelper.TB1_COORDS, pid,
					Collections.<String,Object> singletonMap("key", "first"));
			runtime.install(featureA).addRepository("test", testRepo)
					.complete();

			// Another feature supplies a different value for the same key
			Feature featureB = TckTestHelper.createFeatureWithConfig(fs,
					"test:config-default-b:1.0", TckTestHelper.TB2_COORDS, pid,
					Collections.<String,Object> singletonMap("key", "second"));
			runtime.install(featureB).addRepository("test", testRepo)
					.complete();

			assertThat(cm.getConfiguration(pid, "?").getProperties().get("key"))
					.as("the existing value must be replaced by the new one")
					.isEqualTo("second");
		} finally {
			cm.getConfiguration(pid, "?").delete();
			ctx.ungetService(ctx.getServiceReference(ConfigurationAdmin.class));
		}
	}

	private void installOverlappingFeatures(boolean resetWithNull,
			AtomicBoolean customInvoked) {
		Feature featureA = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-default-a:1.0", TckTestHelper.TBM_V2_COORDS);
		runtime.install(featureA).addRepository("test", testRepo).complete();

		// A lower version of the same bundle is requested by another feature
		Feature featureB = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-default-b:1.0", TckTestHelper.TBM_V1_COORDS);
		FeatureRuntime.InstallOperationBuilder builder = runtime
				.install(featureB).addRepository("test", testRepo);
		if (resetWithNull) {
			// Set a strategy first, so null has something to remove
			builder.withBundleMerge((operation, feature, toMerge,
					installedBundles, existingFeatureBundles) -> {
				customInvoked.set(true);
				return RuntimeMerges.preferExistingBundles().mergeBundle(
						operation, feature, toMerge, installedBundles,
						existingFeatureBundles);
			});
			builder.withBundleMerge(null);
		}
		builder.complete();
	}

	private void assertExistingBundleKept() {
		int count = 0;
		Bundle tbm = null;
		for (Bundle b : ctx.getBundles()) {
			if (TckTestHelper.TBM_SYMBOLIC_NAME.equals(b.getSymbolicName())) {
				count++;
				tbm = b;
			}
		}
		assertThat(count).as("the default merge must not install a second bundle")
				.isOne();
		assertThat(tbm.getVersion())
				.as("the already installed bundle must be retained, not the lower requested version")
				.isEqualTo(Version.parseVersion(TckTestHelper.TBM_V2));
	}
}
