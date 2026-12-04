
package com.glmb.core;

import java.util.Objects;

public final class GLMBDevice implements AutoCloseable {

    private final GraphicsBackend backend;

    private boolean closed;

    GLMBDevice(GraphicsBackend backend) {

        this.backend = Objects.requireNonNull(
                backend,
                "backend"
        );

        if (!backend.isInitialized()) {
            throw new GraphicsException(
                    GraphicsError.INITIALIZATION_FAILED,
                    "Cannot create GLMB device: backend is not initialized."
            );
        }
    }

    public String getBackendName() {
        ensureOpen();
        return backend.getName();
    }

    public GLMBCapabilities getCapabilities() {
        ensureOpen();
        return backend.getCapabilities();
    }

    public boolean isOpen() {
        return !closed;
    }

    private void ensureOpen() {
        if (closed) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_ALREADY_DISPOSED,
                    "GLMB device has already been closed."
            );
        }
    }

    @Override
    public void close() {

        if (closed) {
            return;
        }

        backend.shutdown();

        closed = true;
    }
}
