
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GPUBuffer;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;

import org.lwjgl.opengl.GL15;

public final class LwjglBuffer implements GPUBuffer {

    private static final int MAX_ERROR_DRAIN_ATTEMPTS = 16;

    private final LwjglGraphicsBackend backend;
    private final BufferDescriptor descriptor;

    private int bufferId;
    private boolean valid;

    LwjglBuffer(
            LwjglGraphicsBackend backend,
            BufferDescriptor descriptor) {

        if (backend == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Buffer backend cannot be null."
            );
        }

        if (descriptor == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Buffer descriptor cannot be null."
            );
        }

        if (descriptor.getSizeInBytes() > Integer.MAX_VALUE) {
            throw new GraphicsException(
                    GraphicsError.UNSUPPORTED_FEATURE,
                    "LWJGL buffer allocation currently supports "
                            + "buffer sizes up to Integer.MAX_VALUE bytes."
            );
        }

        if (descriptor.getUsage() == BufferUsage.STORAGE) {
            throw new GraphicsException(
                    GraphicsError.UNSUPPORTED_FEATURE,
                    "Storage buffers are not supported by the "
                            + "current OpenGL 3.3 backend."
            );
        }

        this.backend = backend;
        this.descriptor = descriptor;

        create();
    }

    private int getBufferTarget() {

        return switch (descriptor.getUsage()) {

            case VERTEX, INDEX -> GL15.GL_ARRAY_BUFFER;

            case STORAGE -> throw new GraphicsException(
                    GraphicsError.UNSUPPORTED_FEATURE,
                    "Storage buffers require a newer OpenGL backend."
            );
        };
    }

    private int getBindingQuery() {
        return GL15.GL_ARRAY_BUFFER_BINDING;
    }

    private void clearPreviousErrors() {

        for (int i = 0; i < MAX_ERROR_DRAIN_ATTEMPTS; i++) {

            if (backend.gl().glGetError() == GL15.GL_NO_ERROR) {
                return;
            }
        }
    }

    private void checkOpenGLError(String operation) {

        int error = backend.gl().glGetError();

        if (error != GL15.GL_NO_ERROR) {
            throw new GraphicsException(
                    GraphicsError.INTERNAL_ERROR,
                    "OpenGL error during " + operation
                            + ": 0x" + Integer.toHexString(error)
            );
        }
    }

    /**
     * Creates the native buffer transactionally.
     *
     * The resource is published as valid only after allocation
     * and restoration of the previous OpenGL binding succeed.
     */
    private void create() {

        backend.assertContextCurrent();

        clearPreviousErrors();

        final int target = getBufferTarget();

        int previousBinding = backend.gl().glGetInteger(
                getBindingQuery()
        );

        int createdBuffer = 0;
        RuntimeException failure = null;

        try {

            createdBuffer = backend.gl().glGenBuffers();

            if (createdBuffer == 0) {
                throw new GraphicsException(
                        GraphicsError.RESOURCE_CREATION_FAILED,
                        "OpenGL failed to generate a buffer."
                );
            }

            backend.gl().glBindBuffer(
                    target,
                    createdBuffer
            );

            backend.gl().glBufferData(
                    target,
                    descriptor.getSizeInBytes(),
                    GL15.GL_DYNAMIC_DRAW
            );

            checkOpenGLError("buffer creation");

        } catch (RuntimeException exception) {
            failure = exception;
        }

        /*
         * Do not publish the buffer yet. First restore the
         * caller's previous OpenGL binding.
         */
        failure = attemptCleanup(
                failure,
                () -> backend.gl().glBindBuffer(
                        target,
                        previousBinding
                )
        );

        /*
         * If allocation or binding restoration failed,
         * dispose of the unpublished native buffer.
         */
        if (failure != null && createdBuffer != 0) {

            final int bufferToDelete = createdBuffer;

            failure = attemptCleanup(
                    failure,
                    () -> backend.gl().glDeleteBuffers(bufferToDelete)
            );

            /*
             * Retry binding restoration after deletion.
             * This is independent of the deletion result.
             */
            failure = attemptCleanup(
                    failure,
                    () -> backend.gl().glBindBuffer(
                            target,
                            previousBinding
                    )
            );
        }

        if (failure != null) {
            throw failure;
        }

        /*
         * Publish only after allocation and state restoration
         * have both succeeded.
         */
        bufferId = createdBuffer;
        valid = true;
    }

    @Override
    public BufferDescriptor getDescriptor() {
        return descriptor;
    }

    @Override
    public boolean isValid() {
        return valid;
    }

    LwjglGraphicsBackend getBackend() {
        return backend;
    }

    /**
     * Uploads bytes into this buffer.
     *
     * The caller's ByteBuffer position and limit are preserved.
     * A duplicate is passed to LWJGL so the caller's buffer
     * state is not modified by the upload operation.
     */
    @Override
    public void upload(
            long offset,
            ByteBuffer data) {

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot upload data to a closed buffer."
            );
        }

        if (data == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Buffer upload data cannot be null."
            );
        }

        if (offset < 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Buffer upload offset cannot be negative."
            );
        }

        if (offset > descriptor.getSizeInBytes()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Buffer upload offset exceeds buffer capacity."
            );
        }

        long uploadSize = data.remaining();

        if (uploadSize > descriptor.getSizeInBytes() - offset) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Buffer upload exceeds buffer capacity."
            );
        }

        backend.assertContextCurrent();

        final int target = getBufferTarget();

        /*
         * Duplicate preserves the caller's position and limit.
         */
        ByteBuffer uploadData = data.duplicate();

        clearPreviousErrors();

        int previousBinding = backend.gl().glGetInteger(
                getBindingQuery()
        );

        RuntimeException failure = null;

        try {

            backend.gl().glBindBuffer(
                    target,
                    bufferId
            );

            backend.gl().glBufferSubData(
                    target,
                    offset,
                    uploadData
            );

            checkOpenGLError("buffer upload");

        } catch (RuntimeException exception) {
            failure = exception;
        }

        /*
         * Restore the previous binding independently.
         * Any restoration failure is attached to the original
         * upload failure instead of replacing it.
         */
        failure = attemptCleanup(
                failure,
                () -> backend.gl().glBindBuffer(
                        target,
                        previousBinding
                )
        );

        if (failure != null) {
            throw failure;
        }
    }

    int getBufferId() {

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Cannot access a closed buffer."
            );
        }

        backend.assertContextCurrent();

        return bufferId;
    }

    /**
     * Attempts cleanup without replacing an earlier failure.
     *
     * If no primary failure exists, the cleanup failure
     * becomes the primary failure.
     */
    private static RuntimeException attemptCleanup(
            RuntimeException primary,
            Runnable cleanup) {

        try {
            cleanup.run();

        } catch (RuntimeException cleanupFailure) {

            if (primary == null) {
                return cleanupFailure;
            }

            if (primary != cleanupFailure) {
                primary.addSuppressed(cleanupFailure);
            }
        }

        return primary;
    }

    @Override
    public void close() {

        if (!valid) {
            return;
        }

        backend.assertContextCurrent();

        /*
         * Preserve the existing dependency protection:
         * buffers referenced by live vertex arrays cannot close.
         */
        backend.assertBufferCanClose(this);

        clearPreviousErrors();

        backend.gl().glDeleteBuffers(bufferId);

        /*
         * Do not invalidate or unregister the buffer unless
         * OpenGL reports that deletion completed without error.
         */
        checkOpenGLError("buffer deletion");

        bufferId = 0;
        valid = false;

        backend.unregisterBuffer(this);
    }
}
