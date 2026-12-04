package com.glmb.compat.glgraphics;

/**
 * GLGraphics' constants on GLIMB. {@link #GLGRAPHICS} is the renderer name for size(); {@link #FLOAT}
 * makes offscreen buffers half-float (RGBA16F), which is what GLGraphics gave Camcorder Previz.
 */
public final class GLConstants {

    private GLConstants() {
    }

    /** size(w, h, GLConstants.GLGRAPHICS): GLIMB's GLGraphics-compatible renderer. */
    public static final String GLGRAPHICS = "com.glmb.compat.glgraphics.GLGraphics";

    // texture formats
    public static final int COLOR = 0, ALPHA = 1, FLOAT = 2, DOUBLE = 3;
    // filtering
    public static final int NEAREST_SAMPLING = 0, LINEAR_SAMPLING = 1, NEAREST = 0, LINEAR = 1,
            NEAREST_MIPMAP_NEAREST = 2, LINEAR_MIPMAP_NEAREST = 3, NEAREST_MIPMAP_LINEAR = 4, LINEAR_MIPMAP_LINEAR = 5;
    // wrapping
    public static final int CLAMP = 0, REPEAT = 1;
}
