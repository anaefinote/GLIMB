
package com.glmb.core;

/**
 * Describes face-culling configuration used during rendering.
 *
 * <p>Face selection and front-face winding are backend-neutral.
 * Each graphics backend translates them into its native graphics API.</p>
 */
public final class CullState {

    /**
     * Faces selected for culling.
     */
    public enum Face {
        FRONT,
        BACK,
        FRONT_AND_BACK
    }

    /**
     * Vertex winding used to identify front-facing triangles.
     */
    public enum Winding {
        CLOCKWISE,
        COUNTER_CLOCKWISE
    }

    /**
     * Face culling disabled.
     */
    public static final CullState DISABLED = new CullState(
            false,
            Face.BACK,
            Winding.COUNTER_CLOCKWISE
    );

    /**
     * Standard back-face culling with counter-clockwise front faces.
     */
    public static final CullState DEFAULT = new CullState(
            true,
            Face.BACK,
            Winding.COUNTER_CLOCKWISE
    );

    private final boolean enabled;
    private final Face face;
    private final Winding winding;

    public CullState(
            boolean enabled,
            Face face,
            Winding winding) {

        if (face == null || winding == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Cull face and front-face winding cannot be null."
            );
        }

        this.enabled = enabled;
        this.face = face;
        this.winding = winding;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Face getFace() {
        return face;
    }

    public Winding getWinding() {
        return winding;
    }
}
