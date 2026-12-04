package com.glmb.core;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable report of graphics capabilities exposed by a GLMB device.
 */
public final class GLMBCapabilities {

    private final Map<GraphicsFeature, GraphicsSupport> features;

    private GLMBCapabilities(
            Map<GraphicsFeature, GraphicsSupport> features) {

        this.features = Collections.unmodifiableMap(
                new EnumMap<>(features)
        );
    }

    /**
     * Returns the support level of a graphics feature.
     *
     * Features that have not been reported default to NOT_TESTED.
     */
    public GraphicsSupport getSupport(GraphicsFeature feature) {
        Objects.requireNonNull(feature, "feature");

        return features.getOrDefault(
                feature,
                GraphicsSupport.NOT_TESTED
        );
    }

    /**
     * Returns true only when a feature is fully supported.
     */
    public boolean isSupported(GraphicsFeature feature) {
        return getSupport(feature) == GraphicsSupport.SUPPORTED;
    }

    /**
     * Returns an immutable view of all reported feature states.
     */
    public Map<GraphicsFeature, GraphicsSupport> getAllFeatures() {
        return features;
    }

    /**
     * Creates a builder for a capability report.
     */
    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private final EnumMap<GraphicsFeature, GraphicsSupport> features =
                new EnumMap<>(GraphicsFeature.class);

        private Builder() {
        }

        public Builder set(
                GraphicsFeature feature,
                GraphicsSupport support) {

            Objects.requireNonNull(feature, "feature");
            Objects.requireNonNull(support, "support");

            features.put(feature, support);
            return this;
        }

        public GLMBCapabilities build() {
            return new GLMBCapabilities(features);
        }
    }
}
