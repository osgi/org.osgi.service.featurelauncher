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
import java.util.Collections;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.framework.BundleContext;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.feature.BuilderFactory;
import org.osgi.service.feature.Feature;
import org.osgi.service.feature.FeatureConfiguration;
import org.osgi.service.feature.FeatureService;
import org.osgi.service.feature.ID;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;
import org.osgi.service.featurelauncher.repository.ArtifactRepositoryFactory;
import org.osgi.service.featurelauncher.runtime.FeatureRuntime;
import org.osgi.service.featurelauncher.runtime.FeatureRuntimeConstants;
import org.osgi.service.featurelauncher.runtime.FeatureRuntimeException;
import org.osgi.service.featurelauncher.runtime.InstalledConfiguration;
import org.osgi.service.featurelauncher.runtime.InstalledFeature;
import org.osgi.service.featurelauncher.runtime.MergeOperationType;
import org.osgi.service.featurelauncher.runtime.RuntimeConfigurationMerge;
import org.osgi.service.featurelauncher.runtime.RuntimeConfigurationMerge.FeatureConfigurationDefinition;
import org.osgi.service.featurelauncher.runtime.RuntimeMerges;
import org.osgi.test.common.annotation.InjectBundleContext;
import org.osgi.test.common.annotation.InjectService;

/**
 * TCK tests for Section 160.5.6: a configuration merge strategy is asked for
 * the properties of a configuration that more than one installed Feature
 * defines, and the properties that it returns are used.
 */
public class RuntimeConfigurationMergeTest {

	private static final String		PID		= "merge.strategy.pid";

	@InjectService
	FeatureRuntime					runtime;

	@InjectService
	FeatureService					fs;

	@InjectService
	ArtifactRepositoryFactory		repoFactory;

	@InjectBundleContext
	BundleContext					ctx;

	private ArtifactRepository		testRepo;

	/** What a merge strategy was called with */
	private static final class Call {
		MergeOperationType				operation;
		String							feature;
		Map<String,Object>				toMerge;
		InstalledConfiguration			existing;
		List<String>					definitions	= new ArrayList<>();
	}

	private final List<Call> calls = new ArrayList<>();

	@BeforeEach
	void setUp() throws IOException {
		testRepo = TckTestHelper.createTestRepository(repoFactory);
	}

	@AfterEach
	void tearDown() throws Exception {
		TckTestHelper.cleanupInstalledFeatures(runtime);
		ConfigurationAdmin cm = ctx
				.getService(ctx.getServiceReference(ConfigurationAdmin.class));
		try {
			for (String pid : new String[] {PID}) {
				Configuration[] found = cm
						.listConfigurations("(service.pid=" + pid + ")");
				if (found != null) {
					for (Configuration configuration : found) {
						configuration.delete();
					}
				}
			}
		} finally {
			ctx.ungetService(ctx.getServiceReference(ConfigurationAdmin.class));
		}
	}

	private RuntimeConfigurationMerge recording(
			Map<String,Object> result) {
		return (operation, feature, toMerge, existing, definitions) -> {
			Call call = new Call();
			call.operation = operation;
			call.feature = feature.getID().toString();
			call.toMerge = toMerge.getValues();
			call.existing = existing;
			for (FeatureConfigurationDefinition definition : definitions) {
				call.definitions.add(definition.getFeature().getID().toString());
			}
			calls.add(call);
			return result;
		};
	}

	private Feature feature(String id, String bundle, String value) {
		return TckTestHelper.createFeatureWithConfig(fs, id, bundle, PID,
				Collections.<String,Object> singletonMap("key", value));
	}

	private InstalledFeature install(Feature feature,
			RuntimeConfigurationMerge merge) {
		return runtime.install(feature).addRepository("test", testRepo)
				.withConfigurationMerge(merge).complete();
	}

	private Map<String,Object> properties(String pid) throws Exception {
		ConfigurationAdmin cm = ctx
				.getService(ctx.getServiceReference(ConfigurationAdmin.class));
		try {
			Configuration[] found = cm
					.listConfigurations("(service.pid=" + pid + ")");
			if (found == null) {
				return null;
			}
			Dictionary<String,Object> dictionary = found[0].getProperties();
			Map<String,Object> map = new java.util.HashMap<>();
			for (java.util.Enumeration<String> keys = dictionary
					.keys(); keys.hasMoreElements();) {
				String key = keys.nextElement();
				map.put(key, dictionary.get(key));
			}
			return map;
		} finally {
			ctx.ungetService(ctx.getServiceReference(ConfigurationAdmin.class));
		}
	}

	private static InstalledConfiguration configuration(
			InstalledFeature installed) {
		return installed.getInstalledConfigurations().stream()
				.filter(c -> PID.equals(c.getPid())).findFirst().orElse(null);
	}

	@Test
	void replaceExistingProperties_remove_usesTheLatestRemainingFeature() {
		// 160.5.6: the properties of the latest Feature that remains
		Feature first = feature("test:merge-strategy-x:1.0",
				TckTestHelper.TB1_COORDS, "first");
		Feature second = feature("test:merge-strategy-y:1.0",
				TckTestHelper.TB2_COORDS, "second");
		FeatureConfiguration removed = first.getConfigurations().get(PID);
		List<FeatureConfigurationDefinition> remaining = new ArrayList<>();
		for (Feature definer : new Feature[] {first, second}) {
			remaining.add(new FeatureConfigurationDefinition() {
				@Override
				public FeatureConfiguration getFeatureConfiguration() {
					return definer.getConfigurations().get(PID);
				}

				@Override
				public Feature getFeature() {
					return definer;
				}
			});
		}

		Map<String,Object> result = RuntimeMerges.replaceExistingProperties()
				.mergeConfiguration(MergeOperationType.REMOVE, first, removed,
						null, remaining);

		assertThat(result).isEqualTo(Collections.singletonMap("key", "second"));
		assertThat(RuntimeMerges.replaceExistingProperties()
				.mergeConfiguration(MergeOperationType.REMOVE, first, removed,
						null, remaining.subList(0, 1)))
								.isEqualTo(Collections.singletonMap("key",
										"first"));
		assertThat(RuntimeMerges.replaceExistingProperties()
				.mergeConfiguration(MergeOperationType.REMOVE, first, removed,
						null, Collections.emptyList())).isNull();
	}

	@Test
	void install_sharedPid_strategyAskedAndResultUsed() throws Exception {
		install(feature("test:merge-strategy-a:1.0", TckTestHelper.TB1_COORDS,
				"a"), null);

		InstalledFeature b = install(feature("test:merge-strategy-b:1.0",
				TckTestHelper.TB2_COORDS, "b"),
				recording(Collections.singletonMap("key", "merged")));

		assertThat(calls).hasSize(1);
		Call call = calls.get(0);
		assertThat(call.operation).isEqualTo(MergeOperationType.INSTALL);
		assertThat(call.feature).isEqualTo("test:merge-strategy-b:1.0");
		assertThat(call.toMerge)
				.isEqualTo(Collections.singletonMap("key", "b"));
		assertThat(call.definitions)
				.containsExactly("test:merge-strategy-a:1.0");
		assertThat(call.existing).isNotNull();
		assertThat(call.existing.getOwningFeatures())
				.extracting(ID::toString)
				.containsExactly("test:merge-strategy-a:1.0");
		assertThat(properties(PID).get("key")).isEqualTo("merged");
		assertThat(configuration(b).getProperties())
				.isEqualTo(Collections.singletonMap("key", "merged"));
	}

	@Test
	void install_noOtherFeatureDefinesThePid_strategyNotAsked()
			throws Exception {
		install(feature("test:merge-strategy-solo:1.0",
				TckTestHelper.TB1_COORDS, "solo"),
				recording(Collections.singletonMap("key", "never")));

		assertThat(calls).isEmpty();
		assertThat(properties(PID).get("key")).isEqualTo("solo");
	}

	@Test
	void install_strategyReturnsNull_configurationDeletedAndNotListed()
			throws Exception {
		InstalledFeature a = install(feature("test:merge-strategy-c:1.0",
				TckTestHelper.TB1_COORDS, "c"), null);
		assertThat(configuration(a)).isNotNull();

		InstalledFeature d = install(feature("test:merge-strategy-d:1.0",
				TckTestHelper.TB2_COORDS, "d"), recording(null));

		assertThat(properties(PID)).isNull();
		assertThat(configuration(d)).isNull();
		for (InstalledFeature installed : runtime.getInstalledFeatures()) {
			assertThat(configuration(installed)).isNull();
		}
	}

	@Test
	void install_strategyThrows_exceptionIsTheCause() {
		install(feature("test:merge-strategy-e:1.0", TckTestHelper.TB1_COORDS,
				"e"), null);
		RuntimeException failure = new RuntimeException("merge failed");

		assertThatThrownBy(() -> install(feature("test:merge-strategy-f:1.0",
				TckTestHelper.TB2_COORDS, "f"), (op, f, t, e, d) -> {
					throw failure;
				})).isInstanceOf(FeatureRuntimeException.class)
						.hasCause(failure);
	}

	@Test
	void remove_sharedPid_defaultStrategyRestoresTheLatestRemaining()
			throws Exception {
		install(feature("test:merge-strategy-g:1.0", TckTestHelper.TB1_COORDS,
				"g"), null);
		InstalledFeature h = install(feature("test:merge-strategy-h:1.0",
				TckTestHelper.TB2_COORDS, "h"), null);
		assertThat(properties(PID).get("key")).isEqualTo("h");

		runtime.remove(h.getFeature().getID());

		assertThat(properties(PID).get("key")).isEqualTo("g");
	}

	@Test
	void update_onlyFeatureDefinesThePid_strategyAskedWithNoOwners()
			throws Exception {
		InstalledFeature a = install(feature("test:merge-strategy-i:1.0",
				TckTestHelper.TB1_COORDS, "i"), null);
		ID id = a.getFeature().getID();

		runtime.update(id, feature("test:merge-strategy-j:1.0",
				TckTestHelper.TB1_COORDS, "j")).addRepository("test", testRepo)
				.withConfigurationMerge(
						recording(Collections.singletonMap("key", "updated")))
				.complete();

		assertThat(calls).hasSize(1);
		Call call = calls.get(0);
		assertThat(call.operation).isEqualTo(MergeOperationType.UPDATE);
		assertThat(call.feature).isEqualTo("test:merge-strategy-j:1.0");
		assertThat(call.definitions).isEmpty();
		assertThat(call.existing).isNotNull();
		assertThat(call.existing.getOwningFeatures()).isEmpty();
		assertThat(properties(PID).get("key")).isEqualTo("updated");
	}

	@Test
	void install_configurationNotDefinedByAFeature_isReplacedAndKept()
			throws Exception {
		ConfigurationAdmin cm = ctx
				.getService(ctx.getServiceReference(ConfigurationAdmin.class));
		try {
			Configuration existing = cm.getConfiguration(PID, "?");
			Dictionary<String,Object> original = new Hashtable<>();
			original.put("key", "external");
			original.put("other", "kept?");
			existing.update(original);
		} finally {
			ctx.ungetService(ctx.getServiceReference(ConfigurationAdmin.class));
		}
		AtomicReference<Boolean> asked = new AtomicReference<>(false);

		InstalledFeature installed = install(
				feature("test:merge-strategy-k:1.0", TckTestHelper.TB1_COORDS,
						"k"),
				(op, f, t, e, d) -> {
					asked.set(true);
					return t.getValues();
				});

		// 160.5: the properties that existed are ignored and replaced
		assertThat(asked.get()).isFalse();
		assertThat(properties(PID))
				.containsEntry("key", "k")
				.doesNotContainKey("other");
		assertThat(configuration(installed).getOwningFeatures())
				.extracting(ID::toString)
				.contains(FeatureRuntimeConstants.EXTERNAL_FEATURE_ID);

		// and it is not deleted with the Feature
		runtime.remove(installed.getFeature().getID());
		assertThat(properties(PID)).isNotNull();
	}

	/** Marks the configuration of the pid as read only, or not */
	private void readOnly(boolean readOnly) throws Exception {
		ConfigurationAdmin cm = ctx
				.getService(ctx.getServiceReference(ConfigurationAdmin.class));
		try {
			Configuration configuration = cm.getConfiguration(PID, "?");
			if (readOnly) {
				configuration.addAttributes(
						Configuration.ConfigurationAttribute.READ_ONLY);
			} else {
				configuration.removeAttributes(
						Configuration.ConfigurationAttribute.READ_ONLY);
			}
		} finally {
			ctx.ungetService(ctx.getServiceReference(ConfigurationAdmin.class));
		}
	}

	@Test
	void install_readOnly_strategyAskedAndAChangeIsNotApplied()
			throws Exception {
		install(feature("test:merge-strategy-l:1.0", TckTestHelper.TB1_COORDS,
				"l"), null);
		readOnly(true);
		try {
			install(feature("test:merge-strategy-m:1.0",
					TckTestHelper.TB2_COORDS, "m"),
					recording(Collections.singletonMap("key", "merged")));

			assertThat(calls).hasSize(1);
			assertThat(properties(PID).get("key")).isEqualTo("l");
		} finally {
			readOnly(false);
		}
	}

	@Test
	void install_readOnly_unchangedResultIsAccepted() throws Exception {
		install(feature("test:merge-strategy-n:1.0", TckTestHelper.TB1_COORDS,
				"n"), null);
		readOnly(true);
		try {
			install(feature("test:merge-strategy-o:1.0",
					TckTestHelper.TB2_COORDS, "o"),
					recording(Collections.singletonMap("key", "n")));

			assertThat(calls).hasSize(1);
			assertThat(properties(PID).get("key")).isEqualTo("n");
		} finally {
			readOnly(false);
		}
	}

	@Test
	void install_readOnly_strategyThrows_operationFails() throws Exception {
		install(feature("test:merge-strategy-p:1.0", TckTestHelper.TB1_COORDS,
				"p"), null);
		readOnly(true);
		try {
			RuntimeException failure = new RuntimeException("merge failed");

			assertThatThrownBy(() -> install(feature("test:merge-strategy-q:1.0",
					TckTestHelper.TB2_COORDS, "q"), (op, f, t, e, d) -> {
						throw failure;
					})).isInstanceOf(FeatureRuntimeException.class)
							.hasCause(failure);
		} finally {
			readOnly(false);
		}
	}

	// --- 160.5: Configurations are replaced with updateIfDifferent ---

	/** The change count of the configuration of the pid */
	private long changeCount() throws Exception {
		ConfigurationAdmin cm = ctx
				.getService(ctx.getServiceReference(ConfigurationAdmin.class));
		try {
			return cm.getConfiguration(PID, "?").getChangeCount();
		} finally {
			ctx.ungetService(ctx.getServiceReference(ConfigurationAdmin.class));
		}
	}

	private void createExternal(String value) throws Exception {
		ConfigurationAdmin cm = ctx
				.getService(ctx.getServiceReference(ConfigurationAdmin.class));
		try {
			Dictionary<String,Object> original = new Hashtable<>();
			original.put("key", value);
			cm.getConfiguration(PID, "?").update(original);
		} finally {
			ctx.ungetService(ctx.getServiceReference(ConfigurationAdmin.class));
		}
	}

	@Test
	void install_externalConfigurationWithOtherProperties_isUpdated()
			throws Exception {
		createExternal("other");
		long before = changeCount();

		install(feature("test:update-if-different-b:1.0",
				TckTestHelper.TB1_COORDS, "different"), null);

		assertThat(properties(PID)).containsEntry("key", "different");
		assertThat(changeCount()).isGreaterThan(before);
	}

	@Test
	void install_mergeResultThatIsTheSame_isNotUpdated() throws Exception {
		install(feature("test:update-if-different-c:1.0",
				TckTestHelper.TB1_COORDS, "first"), null);
		long before = changeCount();

		install(feature("test:update-if-different-d:1.0",
				TckTestHelper.TB2_COORDS, "second"),
				(op, f, t, e, d) -> Collections.singletonMap("key", "first"));

		assertThat(properties(PID)).containsEntry("key", "first");
		assertThat(changeCount()).isEqualTo(before);
	}

	@Test
	void install_mergeResultThatIsDifferent_isUpdated() throws Exception {
		install(feature("test:update-if-different-e:1.0",
				TckTestHelper.TB1_COORDS, "first"), null);
		long before = changeCount();

		install(feature("test:update-if-different-f:1.0",
				TckTestHelper.TB2_COORDS, "second"),
				(op, f, t, e, d) -> Collections.singletonMap("key", "merged"));

		assertThat(properties(PID)).containsEntry("key", "merged");
		assertThat(changeCount()).isGreaterThan(before);
	}
}
