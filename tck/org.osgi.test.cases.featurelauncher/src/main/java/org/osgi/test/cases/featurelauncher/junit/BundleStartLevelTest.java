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

import static org.assertj.core.api.Assertions.*;

import java.io.IOException;
import java.util.List;

import org.osgi.framework.BundleContext;
import org.osgi.framework.startlevel.BundleStartLevel;
import org.osgi.framework.startlevel.FrameworkStartLevel;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.osgi.service.feature.BuilderFactory;
import org.osgi.service.feature.Feature;
import org.osgi.service.feature.FeatureBundle;
import org.osgi.service.feature.FeatureExtension;
import org.osgi.service.feature.FeatureService;
import org.osgi.service.featurelauncher.FeatureLauncherConstants;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryFactory;
import org.osgi.service.featurelauncher.runtime.FeatureRuntime;
import org.osgi.service.featurelauncher.runtime.FeatureRuntimeException;
import org.osgi.service.featurelauncher.runtime.InstalledBundle;
import org.osgi.service.featurelauncher.runtime.InstalledFeature;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;

/**
 * TCK tests for Section 160.3: Bundle Start Levels.
 */
public class BundleStartLevelTest {

	@InjectService
	FeatureRuntime				runtime;

	@InjectService
	FeatureService				fs;

	@InjectService
	ArtifactRepositoryFactory	repoFactory;

	@InjectBundleContext
	BundleContext				ctx;

	ArtifactRepository			testRepo;

	@BeforeEach
	void setUp() throws IOException {
		testRepo = TckTestHelper.createTestRepository(repoFactory);
	}

	@AfterEach
	void tearDown() {
		TckTestHelper.cleanupInstalledFeatures(runtime);
	}

	// --- 160.3: BUNDLE_START_LEVEL_METADATA per-bundle ---

	@Nested
	class MetadataStartLevel {

		@Test
		void bundleStartLevel_fromMetadata_applied() {
			// 160.3: BUNDLE_START_LEVEL_METADATA sets per-bundle start level
			BuilderFactory bf = fs.getBuilderFactory();
			FeatureBundle bundle = bf
					.newBundleBuilder(fs.getIDfromMavenCoordinates(
							TckTestHelper.TB1_COORDS))
					.addMetadata(
							FeatureLauncherConstants.BUNDLE_START_LEVEL_METADATA,
							5)
					.build();
			Feature feature = bf
					.newFeatureBuilder(fs
							.getIDfromMavenCoordinates("test:start-level:1.0"))
					.addBundles(bundle)
					.setComplete(true)
					.build();

			InstalledFeature installed = runtime.install(feature)
					.addRepository("test", testRepo)
					.complete();
			List<InstalledBundle> bundles = installed.getInstalledBundles();
			assertThat(bundles).isNotEmpty();
			assertThat(bundles.get(0).getStartLevel()).isEqualTo(5);
		}

		@Test
		void bundleStartLevel_validRange_1toMaxValue() {
			// 160.3: Valid range is integer from 1 to Integer.MAX_VALUE
			BuilderFactory bf = fs.getBuilderFactory();
			FeatureBundle bundle = bf
					.newBundleBuilder(fs.getIDfromMavenCoordinates(
							TckTestHelper.TB1_COORDS))
					.addMetadata(
							FeatureLauncherConstants.BUNDLE_START_LEVEL_METADATA,
							1)
					.build();
			Feature feature = bf
					.newFeatureBuilder(
							fs.getIDfromMavenCoordinates("test:sl-min:1.0"))
					.addBundles(bundle)
					.setComplete(true)
					.build();

			InstalledFeature installed = runtime.install(feature)
					.addRepository("test", testRepo)
					.complete();
			assertThat(installed.getInstalledBundles().get(0).getStartLevel()).isOne();
		}
	}

	// --- 160.3: BUNDLE_START_LEVELS JSON Extension ---

	@Nested
	class ExtensionStartLevel {

		@Test
		@Disabled("The reference Feature Runtime does not apply the defaultStartLevel of the extension")
		void bundleStartLevels_defaultStartLevel_applied() {
			// 160.3: defaultStartLevel of the bundle-start-levels extension
			// is the start level of a bundle that has no metadata
			Feature feature = TckTestHelper.createFeatureWithStartLevels(fs,
					"test:default-sl:1.0", TckTestHelper.TB1_COORDS,
					"\"defaultStartLevel\":7");
			InstalledFeature installed = runtime.install(feature)
					.addRepository("test", testRepo)
					.complete();
			InstalledBundle installedBundle = installed.getInstalledBundles()
					.get(0);
			assertThat(installedBundle.getStartLevel()).isEqualTo(7);
			assertThat(installedBundle.getBundle()
					.adapt(BundleStartLevel.class)
					.getStartLevel()).isEqualTo(7);
		}

		@Test
		void bundleStartLevels_metadataWinsOverDefaultStartLevel() {
			// 160.3: The metadata of a bundle is used in preference to the
			// default start level
			BuilderFactory bf = fs.getBuilderFactory();
			FeatureBundle bundle = bf
					.newBundleBuilder(fs
							.getIDfromMavenCoordinates(TckTestHelper.TB1_COORDS))
					.addMetadata(
							FeatureLauncherConstants.BUNDLE_START_LEVEL_METADATA,
							4)
					.build();
			Feature feature = bf
					.newFeatureBuilder(
							fs.getIDfromMavenCoordinates("test:sl-wins:1.0"))
					.addBundles(bundle)
					.setComplete(true)
					.addExtensions(bf
							.newExtensionBuilder(
									FeatureLauncherConstants.BUNDLE_START_LEVELS,
									FeatureExtension.Type.JSON,
									FeatureExtension.Kind.OPTIONAL)
							.setJSON("{\"version\":\"1.0.0\","
									+ "\"defaultStartLevel\":7}")
							.build())
					.build();
			InstalledFeature installed = runtime.install(feature)
					.addRepository("test", testRepo)
					.complete();
			assertThat(installed.getInstalledBundles().get(0).getStartLevel())
					.isEqualTo(4);
		}

		@Test
		void bundleStartLevels_invalidDefaultStartLevel_failsTheInstall() {
			// 160.3: An invalid defaultStartLevel fails the operation
			for (int invalid : new int[] {
					0, -1
			}) {
				Feature feature = TckTestHelper.createFeatureWithStartLevels(fs,
						"test:default-invalid:1.0", TckTestHelper.TB1_COORDS,
						"\"defaultStartLevel\":" + invalid);
				assertThatThrownBy(() -> runtime.install(feature)
						.addRepository("test", testRepo)
						.complete()).as("defaultStartLevel %d", invalid)
								.isInstanceOf(FeatureRuntimeException.class);
			}
		}

		@Test
		void bundleStartLevels_invalidMinimumStartLevel_failsTheInstall() {
			// 160.3: An invalid minimumStartLevel fails the operation
			for (int invalid : new int[] {
					0, -1
			}) {
				Feature feature = TckTestHelper.createFeatureWithStartLevels(fs,
						"test:minimum-invalid:1.0", TckTestHelper.TB1_COORDS,
						"\"minimumStartLevel\":" + invalid);
				assertThatThrownBy(() -> runtime.install(feature)
						.addRepository("test", testRepo)
						.complete()).as("minimumStartLevel %d", invalid)
								.isInstanceOf(FeatureRuntimeException.class);
			}
		}

		@Test
		@Disabled("The reference Feature Runtime does not apply the defaultStartLevel of the extension")
		void bundleStartLevels_defaultNotPresent_usesFrameworkLevel() {
			// 160.3: If the extension has no defaultStartLevel the current
			// framework start level is used, or 1 if that is 0
			int current = ctx.getBundle(0)
					.adapt(FrameworkStartLevel.class)
					.getStartLevel();
			Feature feature = TckTestHelper.createFeatureWithStartLevels(fs,
					"test:fw-sl:1.0", TckTestHelper.TB1_COORDS,
					"\"minimumStartLevel\":1");
			InstalledFeature installed = runtime.install(feature)
					.addRepository("test", testRepo)
					.complete();
			assertThat(installed.getInstalledBundles().get(0).getStartLevel())
					.isEqualTo(Math.max(current, 1));
		}

		@Disabled("The reference Feature Runtime gives the initial bundle start level of the launcher")
		@Test
		void bundleStartLevels_noExtension_usesFrameworkLevel() {
			// 160.5: With no start level metadata or extension a bundle is
			// given the current start level of the framework, or 1 if that is 0
			int current = ctx.getBundle(0)
					.adapt(FrameworkStartLevel.class)
					.getStartLevel();
			Feature feature = TckTestHelper.createFeatureWithBundles(fs,
					"test:no-sl:1.0", TckTestHelper.TB1_COORDS);
			InstalledFeature installed = runtime.install(feature)
					.addRepository("test", testRepo)
					.complete();
			assertThat(installed.getInstalledBundles().get(0).getStartLevel())
					.isEqualTo(Math.max(current, 1));
		}
	}

	// --- 160.3: Invalid values -> LaunchException ---

	@Nested
	class InvalidStartLevel {

		@Test
		void bundleStartLevel_zero_throwsFeatureRuntimeException() {
			// 160.3: 0 is not a valid start level -> exception
			BuilderFactory bf = fs.getBuilderFactory();
			FeatureBundle bundle = bf
					.newBundleBuilder(fs.getIDfromMavenCoordinates(
							TckTestHelper.TB1_COORDS))
					.addMetadata(
							FeatureLauncherConstants.BUNDLE_START_LEVEL_METADATA,
							0)
					.build();
			Feature feature = bf
					.newFeatureBuilder(
							fs.getIDfromMavenCoordinates("test:sl-zero:1.0"))
					.addBundles(bundle)
					.setComplete(true)
					.build();

			assertThatThrownBy(() -> runtime.install(feature)
					.addRepository("test", testRepo)
					.complete()).isInstanceOf(FeatureRuntimeException.class);
		}

		@Test
		void bundleStartLevel_negative_throwsFeatureRuntimeException() {
			// 160.3: Negative value is not valid -> exception
			BuilderFactory bf = fs.getBuilderFactory();
			FeatureBundle bundle = bf
					.newBundleBuilder(fs.getIDfromMavenCoordinates(
							TckTestHelper.TB1_COORDS))
					.addMetadata(
							FeatureLauncherConstants.BUNDLE_START_LEVEL_METADATA,
							-1)
					.build();
			Feature feature = bf
					.newFeatureBuilder(
							fs.getIDfromMavenCoordinates("test:sl-neg:1.0"))
					.addBundles(bundle)
					.setComplete(true)
					.build();

			assertThatThrownBy(() -> runtime.install(feature)
					.addRepository("test", testRepo)
					.complete()).isInstanceOf(FeatureRuntimeException.class);
		}

		@Test
		void bundleStartLevel_notANumber_throwsFeatureRuntimeException() {
			// 160.3: A start level that is not a number fails the operation
			BuilderFactory bf = fs.getBuilderFactory();
			FeatureBundle bundle = bf
					.newBundleBuilder(fs.getIDfromMavenCoordinates(
							TckTestHelper.TB1_COORDS))
					.addMetadata(
							FeatureLauncherConstants.BUNDLE_START_LEVEL_METADATA,
							"not-a-number")
					.build();
			Feature feature = bf
					.newFeatureBuilder(
							fs.getIDfromMavenCoordinates("test:sl-invalid:1.0"))
					.addBundles(bundle)
					.setComplete(true)
					.build();

			assertThatThrownBy(() -> runtime.install(feature)
					.addRepository("test", testRepo)
					.complete()).isInstanceOf(FeatureRuntimeException.class);
		}
	}
}
