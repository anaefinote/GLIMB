
package com.glmb.core;

/**
 * Immutable configuration for stencil testing.
 *
 * <p>The comparison is performed between the reference value and
 * the stencil buffer value. The three operations determine what
 * happens when the stencil test fails, when the stencil test passes
 * but the depth test fails, and when both tests pass.</p>
 *
 * <p>Read and write masks are bit masks. A value of -1 enables
 * all bits.</p>
 */
public final class StencilState {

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

    public enum Operation {
        KEEP,
        ZERO,
        REPLACE,
        INCREMENT_CLAMP,
        DECREMENT_CLAMP,
        INVERT,
        INCREMENT_WRAP,
        DECREMENT_WRAP
    }

    /**
     * Stencil testing is disabled.
     */
    public static final StencilState DISABLED =
            new StencilState(
                    false,
                    Comparison.ALWAYS,
                    0,
                    -1,
                    -1,
                    Operation.KEEP,
                    Operation.KEEP,
                    Operation.KEEP
            );

    /**
     * Stencil testing is enabled, but does not modify the stencil
     * buffer.
     */
    public static final StencilState DEFAULT =
            new StencilState(
                    true,
                    Comparison.ALWAYS,
                    0,
                    -1,
                    -1,
                    Operation.KEEP,
                    Operation.KEEP,
                    Operation.KEEP
            );

    private final boolean enabled;
    private final Comparison comparison;
    private final int reference;
    private final int readMask;
    private final int writeMask;

    private final Operation stencilFail;
    private final Operation depthFail;
    private final Operation depthPass;

    public StencilState(
            boolean enabled,
            Comparison comparison,
            int reference,
            int readMask,
            int writeMask,
            Operation stencilFail,
            Operation depthFail,
            Operation depthPass) {

        if (comparison == null
                || stencilFail == null
                || depthFail == null
                || depthPass == null) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Stencil state enum values cannot be null."
            );
        }

        this.enabled = enabled;
        this.comparison = comparison;
        this.reference = reference;
        this.readMask = readMask;
        this.writeMask = writeMask;
        this.stencilFail = stencilFail;
        this.depthFail = depthFail;
        this.depthPass = depthPass;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Comparison getComparison() {
        return comparison;
    }

    public int getReference() {
        return reference;
    }

    public int getReadMask() {
        return readMask;
    }

    public int getWriteMask() {
        return writeMask;
    }

    public Operation getStencilFail() {
        return stencilFail;
    }

    public Operation getDepthFail() {
        return depthFail;
    }

    public Operation getDepthPass() {
        return depthPass;
    }
}
