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

import java.util.List;

import org.osgi.service.feature.Feature;
import org.osgi.service.feature.FeatureExtension;
import org.osgi.service.featurelauncher.decorator.AbandonOperationException;
import org.osgi.service.featurelauncher.decorator.DecoratorBuilderFactory;
import org.osgi.service.featurelauncher.decorator.FeatureDecorator;
import org.osgi.service.featurelauncher.decorator.FeatureExtensionHandler;
import org.osgi.service.featurelauncher.repository.ArtifactRepository;

/**
 * Decorators and extension handlers that the launcher command is given with
 * the <code>-d</code> and <code>-e</code> options. They run inside the
 * launcher process, so they report on its standard output, where the test reads
 * it.
 */
public final class TckDecorators {

	private TckDecorators() {}

	/** Reports that it ran and passes the feature through unchanged */
	public static class First implements FeatureDecorator {
		@Override
		public Feature decorate(Feature feature,
				List<ArtifactRepository> artifactRepositories,
				FeatureDecoratorBuilder decoratedFeatureBuilder,
				DecoratorBuilderFactory factory) {
			System.out.println("TCK-DECORATOR " + getClass().getSimpleName());
			return feature;
		}
	}

	public static class Second extends First {}

	/** Blocks the launch */
	public static class Abandon implements FeatureDecorator {
		@Override
		public Feature decorate(Feature feature,
				List<ArtifactRepository> artifactRepositories,
				FeatureDecoratorBuilder decoratedFeatureBuilder,
				DecoratorBuilderFactory factory)
				throws AbandonOperationException {
			throw new AbandonOperationException("Abandoned by the TCK");
		}
	}

	/** Not public */
	static class NotPublic extends First {
		public NotPublic() {}
	}

	/** Public, with no public zero-argument constructor */
	public static class NoPublicConstructor extends First {
		public NoPublicConstructor(String unused) {}
	}

	/** Public and constructible, but not a decorator or an extension handler */
	public static class NotAHandler {
		public NotAHandler() {}
	}

	/** Reports the extension it is called for and passes the feature through */
	public static class Handler implements FeatureExtensionHandler {
		@Override
		public Feature handle(Feature feature, FeatureExtension extension,
				List<ArtifactRepository> artifactRepositories,
				FeatureExtensionHandlerBuilder decoratedFeatureBuilder,
				DecoratorBuilderFactory factory) {
			System.out.println("TCK-HANDLER " + getClass().getSimpleName() + " "
					+ extension.getName());
			return feature;
		}
	}

	public static class OtherHandler extends Handler {}

	/** Not public */
	static class NotPublicHandler extends Handler {
		public NotPublicHandler() {}
	}

	/** Public, with no public zero-argument constructor */
	public static class NoPublicConstructorHandler extends Handler {
		public NoPublicConstructorHandler(String unused) {}
	}
}
