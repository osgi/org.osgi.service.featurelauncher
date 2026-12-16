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
import java.util.Arrays;
import java.util.Collections;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
import org.osgi.service.featurelauncher.runtime.InstalledFeature;
import org.osgi.service.featurelauncher.runtime.MergeOperationType;
import org.osgi.service.featurelauncher.runtime.RuntimeBundleMerge.BundleMapping;
import org.osgi.service.featurelauncher.runtime.RuntimeBundleMerge.FeatureBundleDefinition;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;

/**
 * TCK tests for Section 160.5.6: the contract between the Feature Runtime and
 * a custom bundle merge strategy. They check what the Runtime passes to the
 * strategy and what it does with the mappings that the strategy returns.
 */
public class RuntimeBundleMergeContractTest {

	@InjectService
	FeatureRuntime				runtime;

	@InjectService
	FeatureService				fs;

	@InjectService
	ArtifactRepositoryFactory	repoFactory;

	@InjectBundleContext
	BundleContext				ctx;

	private ArtifactRepository	testRepo;

	private Feature				featureA;
	private Feature				featureB;
	private ID					tbmV1;
	private ID					tbmV2;

	@BeforeEach
	void setUp() throws IOException {
		testRepo = TckTestHelper.createTestRepository(repoFactory);
		featureA = TckTestHelper.createFeatureWithBundles(fs,
				"test:contract-a:1.0", TckTestHelper.TBM_V2_COORDS);
		featureB = TckTestHelper.createFeatureWithBundles(fs,
				"test:contract-b:1.0", TckTestHelper.TBM_V1_COORDS);
		tbmV1 = fs.getIDfromMavenCoordinates(TckTestHelper.TBM_V1_COORDS);
		tbmV2 = fs.getIDfromMavenCoordinates(TckTestHelper.TBM_V2_COORDS);
	}

	@AfterEach
	void tearDown() {
		TckTestHelper.cleanupInstalledFeatures(runtime);
	}

	@Test
	void install_mergeIsGivenTheInstalledBundlesAndTheOtherFeatures() {
		runtime.install(featureA).addRepository("test", testRepo).complete();

		List<MergeOperationType> operations = new ArrayList<>();
		List<ID> features = new ArrayList<>();
		List<ID> merged = new ArrayList<>();
		List<ID> installed = new ArrayList<>();
		List<ID> existingFeatures = new ArrayList<>();
		List<ID> existingBundles = new ArrayList<>();

		runtime.install(featureB)
				.addRepository("test", testRepo)
				.withBundleMerge((operation, feature, toMerge,
						installedBundles, existingFeatureBundles) -> {
					operations.add(operation);
					// By id: the Runtime may pass a decorated or rebuilt Feature
					features.add(feature.getID());
					merged.add(toMerge.getID());
					installedBundles.stream()
							.map(InstalledBundle::getBundleId)
							.forEach(installed::add);
					for (FeatureBundleDefinition d : existingFeatureBundles) {
						existingFeatures.add(d.getFeature().getID());
						existingBundles.add(d.getFeatureBundle().getID());
					}
					return keepInstalled(installedBundles, feature);
				})
				.complete();

		assertThat(operations).containsExactly(MergeOperationType.INSTALL);
		assertThat(features).containsExactly(featureB.getID());
		assertThat(merged).containsExactly(tbmV1);
		assertThat(installed)
				.as("the installed bundle with the same group, artifact, type and classifier")
				.containsExactly(tbmV2);
		assertThat(existingFeatures)
				.as("the Feature being installed is not one of the existing Features")
				.containsExactly(featureA.getID());
		assertThat(existingBundles).containsExactly(tbmV2);
	}

	@Disabled("eclipse-osgi-technology/feature-launcher#107")
	@Test
	void install_bundleOmittedFromTheStreamIsRemoved() {
		runtime.install(featureA).addRepository("test", testRepo).complete();

		runtime.install(featureB)
				.addRepository("test", testRepo)
				.withBundleMerge((operation, feature, toMerge,
						installedBundles, existingFeatureBundles) -> Stream
								.of(new BundleMapping(toMerge.getID(),
										Arrays.asList(featureA.getID(),
												featureB.getID()))))
				.complete();

		assertThat(tbmVersions())
				.as("the installed bundle that the strategy left out is removed and the new one installed")
				.containsExactly(Version.parseVersion(TckTestHelper.TBM_V1));
		assertThat(ownersOfTbm())
				.containsExactlyInAnyOrder(featureA.getID(), featureB.getID());
	}

	@Test
	void install_mappingsForTheSameBundleAreCombined() {
		runtime.install(featureA).addRepository("test", testRepo).complete();

		runtime.install(featureB)
				.addRepository("test", testRepo)
				.withBundleMerge((operation, feature, toMerge,
						installedBundles, existingFeatureBundles) -> Stream.of(
								new BundleMapping(tbmV2,
										Arrays.asList(featureA.getID())),
								new BundleMapping(tbmV2,
										Arrays.asList(featureB.getID()))))
				.complete();

		assertThat(tbmVersions())
				.containsExactly(Version.parseVersion(TckTestHelper.TBM_V2));
		assertThat(ownersOfTbm())
				.as("the owners of the two mappings are united")
				.containsExactlyInAnyOrder(featureA.getID(), featureB.getID());
	}

	@Disabled("eclipse-osgi-technology/feature-launcher#106")
	@Test
	void install_mappingToAnUnknownBundleFailsTheOperation() {
		runtime.install(featureA).addRepository("test", testRepo).complete();
		ID unknown = fs.getIDfromMavenCoordinates(TckTestHelper.TB1_COORDS);

		assertThatThrownBy(() -> runtime.install(featureB)
				.addRepository("test", testRepo)
				.withBundleMerge((operation, feature, toMerge,
						installedBundles, existingFeatureBundles) -> Stream.of(
								new BundleMapping(unknown,
										Arrays.asList(featureA.getID(),
												featureB.getID()))))
				.complete()).isInstanceOf(FeatureRuntimeException.class);

		assertOnlyFeatureAInstalled();
	}

	@Disabled("eclipse-osgi-technology/feature-launcher#106")
	@Test
	void install_mappingsThatDoNotOwnEveryFeatureFailTheOperation() {
		runtime.install(featureA).addRepository("test", testRepo).complete();

		assertThatThrownBy(() -> runtime.install(featureB)
				.addRepository("test", testRepo)
				.withBundleMerge((operation, feature, toMerge,
						installedBundles, existingFeatureBundles) -> Stream
								.of(new BundleMapping(tbmV2,
										Arrays.asList(featureA.getID()))))
				.complete()).isInstanceOf(FeatureRuntimeException.class);

		assertOnlyFeatureAInstalled();
	}

	@Disabled("eclipse-osgi-technology/feature-launcher#106")
	@Test
	void install_emptyOwnerListFailsTheOperation() {
		runtime.install(featureA).addRepository("test", testRepo).complete();

		assertThatThrownBy(() -> runtime.install(featureB)
				.addRepository("test", testRepo)
				.withBundleMerge((operation, feature, toMerge,
						installedBundles, existingFeatureBundles) -> Stream
								.of(new BundleMapping(tbmV2, Collections.emptyList())))
				.complete()).isInstanceOf(FeatureRuntimeException.class);

		assertOnlyFeatureAInstalled();
	}

	private void assertOnlyFeatureAInstalled() {
		assertThat(runtime.getInstalledFeatures())
				.extracting(f -> f.getFeature().getID())
				.as("a failed operation leaves the earlier state")
				.containsExactly(featureA.getID());
		assertThat(tbmVersions())
				.containsExactly(Version.parseVersion(TckTestHelper.TBM_V2));
	}

	/** Keeps every installed bundle and gives it to the Feature as well */
	private Stream<BundleMapping> keepInstalled(
			Collection<InstalledBundle> installedBundles,
			Feature feature) {
		return installedBundles.stream().map(i -> {
			List<ID> owners = new ArrayList<>(i.getOwningFeatures());
			owners.add(feature.getID());
			return new BundleMapping(i.getBundleId(), owners);
		});
	}

	private List<Version> tbmVersions() {
		List<Version> versions = new ArrayList<>();
		for (Bundle b : ctx.getBundles()) {
			if (TckTestHelper.TBM_SYMBOLIC_NAME.equals(b.getSymbolicName())) {
				versions.add(b.getVersion());
			}
		}
		return versions;
	}

	private List<ID> ownersOfTbm() {
		Bundle live = null;
		for (Bundle b : ctx.getBundles()) {
			if (TckTestHelper.TBM_SYMBOLIC_NAME.equals(b.getSymbolicName())) {
				live = b;
			}
		}
		assertThat(live).as("a tbm bundle is installed").isNotNull();
		List<ID> owners = new ArrayList<>();
		for (InstalledFeature f : runtime.getInstalledFeatures()) {
			for (InstalledBundle ib : f.getInstalledBundles()) {
				if (live.equals(ib.getBundle())) {
					owners.addAll(ib.getOwningFeatures());
				}
			}
		}
		return owners.stream().distinct().collect(Collectors.toList());
	}
}
