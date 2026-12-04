package com.glmb.core;

/**
 * Exception thrown when a GLMB graphics operation fails.
 *
 * This class is backend-neutral. It does not expose
 * OpenGL, Vulkan, Metal, or platform-specific objects.
 */
public class GraphicsException extends RuntimeException {

    private final GraphicsError error;

    public GraphicsException(GraphicsError error, String message) {
        super(message);
        this.error = error;
    }

    public GraphicsException(
            GraphicsError error,
            String message,
            Throwable cause) {

        super(message, cause);
        this.error = error;
    }

    public GraphicsError getError() {
        return error;
    }
}
