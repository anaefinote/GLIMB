
package com.glmb.core;

/**
 * Describes depth testing and depth-buffer writing.
 *
 * <p>Depth comparisons are backend-neutral. Each graphics
 * backend translates them into its native graphics API.</p>
 */
public final class DepthState {

    public enum Comparison {
        NEVER,
        LESS,
        EQUAL,
        LESS_EQUAL,
        GREATER,
        NOT_EQUAL,
        GREATER_EQUAL,
        ALWAYS
    }

    public static final DepthState DISABLED = new DepthState(
            false,
            Comparison.LESS,
            false
    );

    public static final DepthState DEFAULT = new DepthState(
            true,
            Comparison.LESS,
            true
    );

    private final boolean enabled;
    private final Comparison comparison;
    private final boolean writeEnabled;

    public DepthState(
            boolean enabled,
            Comparison comparison,
            boolean writeEnabled) {

        if (comparison == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Depth comparison cannot be null."
            );
        }

        this.enabled = enabled;
        this.comparison = comparison;
        this.writeEnabled = writeEnabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Comparison getComparison() {
        return comparison;
    }

    public boolean isWriteEnabled() {
        return writeEnabled;
    }
}
