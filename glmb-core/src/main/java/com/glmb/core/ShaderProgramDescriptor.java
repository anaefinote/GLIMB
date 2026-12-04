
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
