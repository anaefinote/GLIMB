
package com.glmb.core;

import java.util.Objects;

/**
 * Describes a shader program using backend-independent
 * vertex and fragment shader source code.
 *
 * Shader source translation and compilation are the
 * responsibility of the selected graphics backend.
 */
public final class ShaderProgramDescriptor {

    private final String vertexSource;
    private final String fragmentSource;

    public ShaderProgramDescriptor(
            String vertexSource,
            String fragmentSource) {

        this.vertexSource = validateSource(
                vertexSource,
                "Vertex"
        );

        this.fragmentSource = validateSource(
                fragmentSource,
                "Fragment"
        );
    }

    /**
     * Builds a descriptor from version-less shader bodies by
     * prepending the headers for the given shading language.
     *
     * Use this from backend-independent code together with
     * {@link GraphicsBackend#getShaderLanguage()}, so the same
     * shader bodies compile on every backend.
     *
     * @param language shading language of the target backend
     * @param vertexBody vertex shader without a #version line
     * @param fragmentBody fragment shader without a #version line
     */
    public static ShaderProgramDescriptor forLanguage(
            ShaderLanguage language,
            String vertexBody,
            String fragmentBody) {

        Objects.requireNonNull(language, "language");

        String vertex = validateSource(vertexBody, "Vertex");
        String fragment = validateSource(fragmentBody, "Fragment");

        if (vertex.stripLeading().startsWith("#version")
                || fragment.stripLeading().startsWith("#version")) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Shader bodies passed to forLanguage must not "
                            + "contain a #version line."
            );
        }

        return new ShaderProgramDescriptor(
                language.getVertexHeader() + vertex,
                language.getFragmentHeader() + fragment
        );
    }

    private static String validateSource(
            String source,
            String stage) {

        Objects.requireNonNull(
                source,
                stage + " shader source cannot be null."
        );

        if (source.isBlank()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    stage + " shader source cannot be blank."
            );
        }

        return source;
    }

    public String getVertexSource() {
        return vertexSource;
    }

    public String getFragmentSource() {
        return fragmentSource;
    }
}
