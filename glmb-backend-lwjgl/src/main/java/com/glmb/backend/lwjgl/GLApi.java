package com.glmb.backend.lwjgl;

import java.util.Locale;

/**
 * Which OpenGL API the LWJGL backend opens a context for.
 *
 * The same backend logic runs on both, through {@link GLFunctions}.
 * {@link #GLES_30} is the API Android devices expose; on desktop it runs
 * on any driver or library that offers OpenGL ES 3.0 (Mesa, ANGLE,
 * vendor ES profiles), which lets the ES path be tested off-device.
 */
public enum GLApi {

    /** Desktop OpenGL 3.3 core profile (the default). */
    DESKTOP_GL_33,

    /** OpenGL ES 3.0. */
    GLES_30;

    /** System property that selects the API for the no-argument backend. */
    public static final String PROPERTY = "glmb.api";

    /**
     * Reads {@value #PROPERTY}: "gles" (or "gles30") selects OpenGL ES 3.0,
     * anything else or unset selects desktop OpenGL 3.3 core.
     */
    public static GLApi fromSystemProperty() {
        String value = System.getProperty(PROPERTY, "");
        String key = value.trim().toLowerCase(Locale.ROOT);
        return key.equals("gles") || key.equals("gles30") || key.equals("gles_30")
                ? GLES_30
                : DESKTOP_GL_33;
    }
}
