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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Version;
import org.osgi.service.feature.Feature;
import org.osgi.service.feature.FeatureService;
import org.osgi.service.feature.ID;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryFactory;
import org.osgi.service.featurelauncher.runtime.FeatureRuntime;
import org.osgi.service.featurelauncher.runtime.FeatureRuntimeException;
import org.osgi.service.featurelauncher.runtime.InstalledBundle;
import org.osgi.service.featurelauncher.runtime.MergeOperationType;
import org.osgi.service.featurelauncher.runtime.RuntimeBundleMerge.FeatureBundleDefinition;
import org.osgi.service.featurelauncher.runtime.RuntimeMerges;
import org.osgi.test.assertj.bundle.BundleAssert;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;

/**
 * TCK tests for Section 160.5.6: behaviour of a bundle merge strategy.
 * <p>
 * Unlike {@code RuntimeMergeStrategyTest}, which only checks the
 * {@link RuntimeMerges} factory methods return non-null, this drives a real
 * overlapping-version merge through the {@link FeatureRuntime} and asserts the
 * observable outcome in the framework.
 */
public class RuntimeBundleMergeBehaviourTest {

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
	void preferExistingBundles_keepsHigherInstalledVersion() {
		// Feature A installs tbm 1.1.0 (nothing to merge with yet).
		Feature featureA = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-a:1.0", TckTestHelper.TBM_V2_COORDS);
		runtime.install(featureA)
				.addRepository("test", testRepo)
				.withBundleMerge(RuntimeMerges.preferExistingBundles())
				.complete();

		// Feature B asks for tbm 1.0.0 (same major, lower minor). The strategy
		// must keep the already-installed 1.1.0 rather than downgrade.
		Feature featureB = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-b:1.0", TckTestHelper.TBM_V1_COORDS);
		runtime.install(featureB)
				.addRepository("test", testRepo)
				.withBundleMerge(RuntimeMerges.preferExistingBundles())
				.complete();

		long tbmCount = countBundles(TckTestHelper.TBM_SYMBOLIC_NAME);
		assertThat(tbmCount)
				.as("the merge must not produce a second tbm bundle").isOne();

		Bundle tbm = findBundle(TckTestHelper.TBM_SYMBOLIC_NAME);
		assertThat(tbm)
				.as("the kept tbm bundle must still be installed")
				.isNotNull();
		assertThat(tbm.getVersion())
				.as("the higher installed version must be the one retained")
				.isEqualTo(Version.parseVersion(TckTestHelper.TBM_V2));
		BundleAssert.assertThat(tbm).isInState(Bundle.ACTIVE);

		// The retained bundle must be owned by BOTH features: prefer-existing
		// transfers ownership of the kept bundle to the merging feature
		// (160.5.6). This distinguishes a correct merge result from an empty
		// one, which would leave the bundle owned only by feature A and would
		// not be caught by the bundle-count assertions above.
		List<ID> owners = runtime.getInstalledFeatures()
				.stream()
				.flatMap(f -> f.getInstalledBundles().stream())
				.filter(ib -> ib.getBundle() != null && TckTestHelper.TBM_SYMBOLIC_NAME
						.equals(ib.getBundle().getSymbolicName()))
				.findFirst()
				.orElseThrow(() -> new AssertionError("kept tbm bundle not found in installed features"))
				.getOwningFeatures();
		assertThat(owners)
				.as("the retained bundle must be owned by both merging features")
				.contains(featureA.getID(), featureB.getID());
	}

	@Disabled("eclipse-osgi-technology/feature-launcher#116")
	@Test
	void preferExistingBundles_keepsTheHighestOfSeveralInstalledVersions() {
		// Feature A installs tbm 1.0.0 and feature B tbm 1.1.0 (a higher minor
		// version is installed as a new bundle), so both are installed.
		Feature featureA = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-hi-a:1.0", TckTestHelper.TBM_V1_COORDS);
		runtime.install(featureA)
				.addRepository("test", testRepo)
				.withBundleMerge(RuntimeMerges.preferExistingBundles())
				.complete();
		Feature featureB = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-hi-b:1.0", TckTestHelper.TBM_V2_COORDS);
		runtime.install(featureB)
				.addRepository("test", testRepo)
				.withBundleMerge(RuntimeMerges.preferExistingBundles())
				.complete();
		assertThat(countBundles(TckTestHelper.TBM_SYMBOLIC_NAME))
				.as("both versions are installed").isEqualTo(2);

		// Feature C asks for a version with the same major version and a minor
		// version that both installed bundles have. Either would do, and the
		// strategy must prefer the higher one (160.5.6).
		Feature featureC = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-hi-c:1.0", TckTestHelper.TBM_GROUP + ":"
						+ TckTestHelper.TBM_ARTIFACT + ":1.0.5");
		runtime.install(featureC)
				.addRepository("test", testRepo)
				.withBundleMerge(RuntimeMerges.preferExistingBundles())
				.complete();

		assertThat(countBundles(TckTestHelper.TBM_SYMBOLIC_NAME))
				.as("no third bundle is installed").isEqualTo(2);
		List<Version> ownedByC = runtime.getInstalledFeatures().stream()
				.flatMap(f -> f.getInstalledBundles().stream())
				.filter(ib -> ib.getBundle() != null && TckTestHelper.TBM_SYMBOLIC_NAME
						.equals(ib.getBundle().getSymbolicName()))
				.filter(ib -> ib.getOwningFeatures().contains(featureC.getID()))
				.map(ib -> ib.getBundle().getVersion()).distinct()
				.collect(java.util.stream.Collectors.toList());
		assertThat(ownedByC)
				.as("the feature must own the highest installed version only")
				.containsExactly(Version.parseVersion(TckTestHelper.TBM_V2));
	}

	// Section 160.5 (The Feature Update Process): the bundles of the Feature
	// being replaced are still available while the new bundles are installed,
	// so they take part in the merge, also when the new Feature has the same
	// id. The reference implementation removes the old Feature first in that
	// case (eclipse-osgi-technology/feature-launcher#105).

	@Disabled("eclipse-osgi-technology/feature-launcher#105")
	@Test
	void sameIdUpdate_callsTheMergeWithTheReplacedBundle() {
		Feature original = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-same:1.0", TckTestHelper.TBM_V1_COORDS);
		runtime.install(original)
				.addRepository("test", testRepo)
				.complete();
		Bundle replaced = findBundle(TckTestHelper.TBM_SYMBOLIC_NAME);

		Feature replacement = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-same:1.0", TckTestHelper.TBM_V2_COORDS);
		List<MergeOperationType> operations = new ArrayList<>();
		List<Bundle> installed = new ArrayList<>();
		List<ID> owners = new ArrayList<>();
		List<FeatureBundleDefinition> existing = new ArrayList<>();
		runtime.update(original.getID(), replacement)
				.addRepository("test", testRepo)
				.withBundleMerge((operation, feature, toMerge,
						installedBundles, existingFeatureBundles) -> {
					operations.add(operation);
					installedBundles.stream()
							.map(InstalledBundle::getBundle)
							.forEach(installed::add);
					installedBundles.forEach(
							i -> owners.addAll(i.getOwningFeatures()));
					existing.addAll(existingFeatureBundles);
					return RuntimeMerges.preferExistingBundles().mergeBundle(
							operation, feature, toMerge, installedBundles,
							existingFeatureBundles);
				})
				.complete();

		assertThat(operations)
				.as("the merge must be called once, as an update")
				.containsExactly(MergeOperationType.UPDATE);
		assertThat(installed)
				.as("the bundle being replaced must be among the installed bundles")
				.contains(replaced);
		// The Feature being updated has been removed from the owners of its
		// bundles and from the Feature Bundle Definitions, and it is the only
		// Feature that had the bundle
		assertThat(owners)
				.as("the bundle being replaced must come without owning Features")
				.isEmpty();
		assertThat(existing)
				.as("no other Feature has a bundle in the merge")
				.isEmpty();
	}

	@Disabled("eclipse-osgi-technology/feature-launcher#105")
	@Test
	void sameIdUpdate_mergeCanKeepTheReplacedBundle() {
		Feature original = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-keep:1.0", TckTestHelper.TBM_V2_COORDS);
		runtime.install(original)
				.addRepository("test", testRepo)
				.complete();
		Bundle kept = findBundle(TckTestHelper.TBM_SYMBOLIC_NAME);

		Feature replacement = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-keep:1.0", TckTestHelper.TBM_V1_COORDS);
		runtime.update(original.getID(), replacement)
				.addRepository("test", testRepo)
				.withBundleMerge(RuntimeMerges.preferExistingBundles())
				.complete();

		assertThat(countBundles(TckTestHelper.TBM_SYMBOLIC_NAME))
				.as("the merge must not produce a second tbm bundle").isOne();
		assertThat(findBundle(TckTestHelper.TBM_SYMBOLIC_NAME))
				.as("the higher version that the merge kept must be the same bundle")
				.isSameAs(kept);
		BundleAssert.assertThat(kept).isInState(Bundle.ACTIVE);
		assertThat(runtime.getInstalledFeatures())
				.as("the Feature must be installed once")
				.filteredOn(f -> f.getFeature().getID().equals(original.getID()))
				.hasSize(1);
		assertThat(runtime.getInstalledFeatures().stream()
				.filter(f -> f.getFeature().getID().equals(original.getID()))
				.flatMap(f -> f.getInstalledBundles().stream())
				.filter(ib -> kept.equals(ib.getBundle()))
				.flatMap(ib -> ib.getOwningFeatures().stream()))
						.as("the kept bundle must be owned by the Feature")
						.containsExactly(original.getID());
	}

	@Disabled("eclipse-osgi-technology/feature-launcher#105")
	@Test
	void sameIdUpdate_mergeFailureIsTheCauseAndKeepsTheOriginal() {
		Feature original = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-fail:1.0", TckTestHelper.TBM_V1_COORDS);
		runtime.install(original)
				.addRepository("test", testRepo)
				.complete();
		Bundle before = findBundle(TckTestHelper.TBM_SYMBOLIC_NAME);

		Feature replacement = TckTestHelper.createFeatureWithBundles(fs,
				"test:merge-fail:1.0", TckTestHelper.TBM_V2_COORDS);
		FeatureRuntimeException failure = new FeatureRuntimeException(
				"Merge strategy failure");

		assertThatThrownBy(() -> runtime.update(original.getID(), replacement)
				.addRepository("test", testRepo)
				.withBundleMerge((operation, feature, toMerge,
						installedBundles, existingFeatureBundles) -> {
					throw failure;
				})
				.complete())
						.isInstanceOf(FeatureRuntimeException.class)
						.hasCause(failure);

		assertThat(findBundle(TckTestHelper.TBM_SYMBOLIC_NAME))
				.as("the failed update must leave the original bundle installed")
				.isSameAs(before);
		assertThat(runtime.getInstalledFeatures())
				.as("the failed update must leave the original Feature installed")
				.anyMatch(f -> f.getFeature().getID().equals(original.getID()));
	}

	private long countBundles(String symbolicName) {
		long count = 0;
		for (Bundle b : ctx.getBundles()) {
			if (symbolicName.equals(b.getSymbolicName())) {
				count++;
			}
		}
		return count;
	}

	private Bundle findBundle(String symbolicName) {
		for (Bundle b : ctx.getBundles()) {
			if (symbolicName.equals(b.getSymbolicName())) {
				return b;
			}
		}
		return null;
	}
}
