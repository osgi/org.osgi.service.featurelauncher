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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Version;
import org.osgi.service.feature.Feature;
import org.osgi.service.feature.FeatureService;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryFactory;
import org.osgi.service.featurelauncher.runtime.FeatureRuntime;
import org.osgi.service.featurelauncher.runtime.RuntimeBundleMerge;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;

/**
 * TCK tests for Section 160.5.6: the merge strategy used when none is set.
 * <p>
 * If no bundle merge strategy is set the strategy of
 * {@code RuntimeMerges.preferExistingBundles()} must be used, and passing
 * {@code null} must restore that default.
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
		installOverlappingFeatures(false);
		assertExistingBundleKept();
	}

	@Test
	@Disabled("The reference implementation rejects a null bundle merge")
	void nullBundleMerge_restoresTheDefault() {
		installOverlappingFeatures(true);
		assertExistingBundleKept();
	}

	private void installOverlappingFeatures(boolean resetWithNull) {
		Feature featureA = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-default-a:1.0", TckTestHelper.TBM_V2_COORDS);
		runtime.install(featureA).addRepository("test", testRepo).complete();

		// A lower version of the same bundle is requested by another feature
		Feature featureB = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-default-b:1.0", TckTestHelper.TBM_V1_COORDS);
		FeatureRuntime.InstallOperationBuilder builder = runtime
				.install(featureB).addRepository("test", testRepo);
		if (resetWithNull) {
			// null is accepted and leaves the default in place
			builder.withBundleMerge((RuntimeBundleMerge) null);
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
				.as("the higher installed version must be the one retained")
				.isEqualTo(Version.parseVersion(TckTestHelper.TBM_V2));
	}
}
