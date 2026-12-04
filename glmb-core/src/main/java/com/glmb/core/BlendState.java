
package com.glmb.core;

/**
 * Describes the blending configuration used during rendering.
 *
 * <p>Blend factors and operations are backend-neutral.
 * Each graphics backend translates them into its native API.</p>
 */
public final class BlendState {

    /**
     * Supported blend factors.
     */
    public enum Factor {
        ZERO,
        ONE,
        SOURCE_COLOR,
        ONE_MINUS_SOURCE_COLOR,
        DESTINATION_COLOR,
        ONE_MINUS_DESTINATION_COLOR,
        SOURCE_ALPHA,
        ONE_MINUS_SOURCE_ALPHA,
        DESTINATION_ALPHA,
        ONE_MINUS_DESTINATION_ALPHA,
        SOURCE_ALPHA_SATURATE
    }

    /**
     * Supported blend operations.
     */
    public enum Operation {
        ADD,
        SUBTRACT,
        REVERSE_SUBTRACT,
        MIN,
        MAX
    }

    /**
     * Blending disabled.
     */
    public static final BlendState DISABLED = new BlendState(
            false,
            Factor.ONE,
            Factor.ZERO,
            Operation.ADD,
            Factor.ONE,
            Factor.ZERO,
            Operation.ADD
    );

    /**
     * Standard source-over alpha blending.
     */
    public static final BlendState ALPHA_BLENDING = new BlendState(
            true,
            Factor.SOURCE_ALPHA,
            Factor.ONE_MINUS_SOURCE_ALPHA,
            Operation.ADD,
            Factor.ONE,
            Factor.ONE_MINUS_SOURCE_ALPHA,
            Operation.ADD
    );

    private final boolean enabled;

    private final Factor sourceColorFactor;
    private final Factor destinationColorFactor;
    private final Operation colorOperation;

    private final Factor sourceAlphaFactor;
    private final Factor destinationAlphaFactor;
    private final Operation alphaOperation;

    public BlendState(
            boolean enabled,
            Factor sourceColorFactor,
            Factor destinationColorFactor,
            Operation colorOperation,
            Factor sourceAlphaFactor,
            Factor destinationAlphaFactor,
            Operation alphaOperation) {

        if (sourceColorFactor == null
                || destinationColorFactor == null
                || colorOperation == null
                || sourceAlphaFactor == null
                || destinationAlphaFactor == null
                || alphaOperation == null) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Blend factors and operations cannot be null."
            );
        }

        this.enabled = enabled;

        this.sourceColorFactor = sourceColorFactor;
        this.destinationColorFactor = destinationColorFactor;
        this.colorOperation = colorOperation;

        this.sourceAlphaFactor = sourceAlphaFactor;
        this.destinationAlphaFactor = destinationAlphaFactor;
        this.alphaOperation = alphaOperation;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Factor getSourceColorFactor() {
        return sourceColorFactor;
    }

    public Factor getDestinationColorFactor() {
        return destinationColorFactor;
    }

    public Operation getColorOperation() {
        return colorOperation;
    }

    public Factor getSourceAlphaFactor() {
        return sourceAlphaFactor;
    }

    public Factor getDestinationAlphaFactor() {
        return destinationAlphaFactor;
    }

    public Operation getAlphaOperation() {
        return alphaOperation;
    }
}
