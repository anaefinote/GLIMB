package com.glmb.core;

import java.util.Objects;

/**
 * Main public entry point for the GLMB graphics SDK.
 */
public final class GLMB {

    private GLMB() {
    }

    /**
     * Initializes GLMB using the supplied graphics backend.
     */
    public static GLMBDevice initialize(GraphicsBackend backend) {

        Objects.requireNonNull(backend, "backend");

        try {
            backend.initialize();

            if (!backend.isInitialized()) {
                throw new GraphicsException(
                        GraphicsError.INITIALIZATION_FAILED,
                        "Backend initialization did not complete."
                );
            }

            return new GLMBDevice(backend);

        } catch (GraphicsException exception) {
            cleanupAfterFailure(backend, exception);
            throw exception;

        } catch (Exception exception) {
            GraphicsException failure = new GraphicsException(
                    GraphicsError.INITIALIZATION_FAILED,
                    "Failed to initialize GLMB backend.",
                    exception
            );

            cleanupAfterFailure(backend, failure);
            throw failure;
        }
    }

    private static void cleanupAfterFailure(
            GraphicsBackend backend,
            GraphicsException failure) {

        try {
            backend.shutdown();
        } catch (Exception cleanupException) {
            failure.addSuppressed(cleanupException);
        }
    }
}
