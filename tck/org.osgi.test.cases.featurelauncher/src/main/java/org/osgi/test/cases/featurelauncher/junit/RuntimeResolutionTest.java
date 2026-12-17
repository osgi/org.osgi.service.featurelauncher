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
import org.osgi.framework.wiring.BundleRevision;
import org.osgi.service.feature.BuilderFactory;
import org.osgi.service.feature.Feature;
import org.osgi.service.feature.FeatureBundle;
import org.osgi.service.feature.FeatureService;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryFactory;
import org.osgi.service.featurelauncher.runtime.FeatureRuntime;
import org.osgi.service.featurelauncher.runtime.InstalledFeature;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;

/**
 * TCK tests for Section 160.5: bundles that do not resolve, and fragments.
 */
public class RuntimeResolutionTest {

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

	private Feature feature(String id, boolean complete, String... bundles) {
		BuilderFactory bf = fs.getBuilderFactory();
		org.osgi.service.feature.FeatureBuilder builder = bf
				.newFeatureBuilder(fs.getIDfromMavenCoordinates(id))
				.setComplete(complete);
		for (String coordinates : bundles) {
			FeatureBundle bundle = bf
					.newBundleBuilder(fs.getIDfromMavenCoordinates(coordinates))
					.build();
			builder.addBundles(bundle);
		}
		return builder.build();
	}

	private Bundle find(String symbolicName) {
		for (Bundle b : ctx.getBundles()) {
			if (symbolicName.equals(b.getSymbolicName())) {
				return b;
			}
		}
		return null;
	}

	@Test
	@Disabled("eclipse-osgi-technology/feature-launcher#119")
	void incompleteFeature_bundleThatDoesNotResolve_isNotAFailure() {
		// 160.5: for a Feature that is not complete a resolution failure is
		// logged and does not fail the operation
		Feature incomplete = feature("test:incomplete-unresolved:1.0", false,
				TckTestHelper.TB1_COORDS, TckTestHelper.TB5_COORDS);

		InstalledFeature installed = runtime.install(incomplete)
				.addRepository("test", testRepo)
				.complete();

		assertThat(installed.getInstalledBundles()).hasSize(2);
		Bundle unresolved = find(TckTestHelper.TB5_SYMBOLIC_NAME);
		assertThat(unresolved).isNotNull();
		assertThat(unresolved.getState()).isEqualTo(Bundle.INSTALLED);
		Bundle resolved = find(TckTestHelper.TB1_SYMBOLIC_NAME);
		assertThat(resolved).isNotNull();
		assertThat(resolved.getState()).isEqualTo(Bundle.ACTIVE);
	}

	@Test
	@Disabled("eclipse-osgi-technology/feature-launcher#119")
	void incompleteFeature_bundleThatDoesNotResolve_isRemovedWithTheFeature() {
		Feature incomplete = feature("test:incomplete-removed:1.0", false,
				TckTestHelper.TB5_COORDS);
		InstalledFeature installed = runtime.install(incomplete)
				.addRepository("test", testRepo)
				.complete();

		runtime.remove(installed.getFeature().getID());

		assertThat(find(TckTestHelper.TB5_SYMBOLIC_NAME)).isNull();
	}

	@Test
	void fragment_isInstalledAttachedAndNotStarted() {
		// 160.4.7 and 160.5: a fragment is not started, and is not an error
		Feature feature = feature("test:fragment:1.0", true,
				TckTestHelper.TB1_COORDS, TckTestHelper.TBF_COORDS);

		InstalledFeature installed = runtime.install(feature)
				.addRepository("test", testRepo)
				.complete();

		assertThat(installed.getInstalledBundles()).hasSize(2);
		Bundle host = find(TckTestHelper.TB1_SYMBOLIC_NAME);
		Bundle fragment = find(TckTestHelper.TBF_SYMBOLIC_NAME);
		assertThat(host).isNotNull();
		assertThat(fragment).isNotNull();
		assertThat(fragment.adapt(BundleRevision.class).getTypes())
				.isEqualTo(BundleRevision.TYPE_FRAGMENT);
		assertThat(host.getState()).isEqualTo(Bundle.ACTIVE);
		assertThat(fragment.getState()).isEqualTo(Bundle.RESOLVED);
	}

	@Test
	void fragment_isRemovedWithTheFeature() {
		Feature feature = feature("test:fragment-removed:1.0", true,
				TckTestHelper.TB1_COORDS, TckTestHelper.TBF_COORDS);
		InstalledFeature installed = runtime.install(feature)
				.addRepository("test", testRepo)
				.complete();

		runtime.remove(installed.getFeature().getID());

		assertThat(find(TckTestHelper.TBF_SYMBOLIC_NAME)).isNull();
		assertThat(find(TckTestHelper.TB1_SYMBOLIC_NAME)).isNull();
	}
}
