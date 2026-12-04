package com.glmb.core;

/**
 * Shading-language dialect spoken by a graphics backend.
 *
 * Backend-independent modules (such as glmb-2d) write shader bodies
 * without a {@code #version} line. The backend reports its dialect and
 * {@link ShaderProgramDescriptor#forLanguage} prepends the matching
 * header, so the same shader body compiles on desktop OpenGL and on
 * OpenGL ES (Android).
 *
 * Shader bodies must stay within the common subset of GLSL 3.30 core
 * and GLSL ES 3.00: explicit attribute locations, {@code in}/{@code out},
 * {@code texture()}, a single {@code out vec4} fragment output.
 */
public enum ShaderLanguage {

    /**
     * Desktop OpenGL 3.3 core profile.
     */
    GLSL_330_CORE(
            "#version 330 core\n",
            "#version 330 core\n"
    ),

    /**
     * OpenGL ES 3.0 (Android, WebGL 2 class hardware).
     * Fragment shaders get explicit high precision, which ES requires.
     */
    GLSL_ES_300(
            "#version 300 es\n",
            "#version 300 es\n"
                    + "precision highp float;\n"
                    + "precision highp int;\n"
                    + "precision highp sampler2D;\n"
    );

    private final String vertexHeader;
    private final String fragmentHeader;

    ShaderLanguage(String vertexHeader, String fragmentHeader) {
        this.vertexHeader = vertexHeader;
        this.fragmentHeader = fragmentHeader;
    }

    /**
     * Header placed before a vertex shader body.
     */
    public String getVertexHeader() {
        return vertexHeader;
    }

    /**
     * Header placed before a fragment shader body.
     */
    public String getFragmentHeader() {
        return fragmentHeader;
    }
}
