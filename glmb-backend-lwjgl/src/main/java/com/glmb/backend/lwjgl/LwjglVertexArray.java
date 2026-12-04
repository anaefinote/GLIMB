
package com.glmb.backend.lwjgl;

import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

public final class LwjglVertexArray implements VertexArray {

    private final LwjglGraphicsBackend backend;
    private final VertexArrayDescriptor descriptor;

    private int vertexArrayId;
    private boolean valid;

    LwjglVertexArray(
            LwjglGraphicsBackend backend,
            VertexArrayDescriptor descriptor) {

        if (backend == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex array backend cannot be null."
            );
        }

        if (descriptor == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex array descriptor cannot be null."
            );
        }

        this.backend = backend;
        this.descriptor = descriptor;

        validateBuffers();
        create();
    }

    private void validateBuffers() {

        if (!(descriptor.getVertexBuffer()
                instanceof LwjglBuffer vertexBuffer)) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex buffer must be an LWJGL buffer."
            );
        }

        if (vertexBuffer.getBackend() != backend) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex buffer belongs to another backend."
            );
        }

        if (!vertexBuffer.isValid()) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Vertex buffer is no longer valid."
            );
        }

        if (descriptor.hasIndexBuffer()) {

            if (!(descriptor.getIndexBuffer()
                    instanceof LwjglBuffer indexBuffer)) {

                throw new GraphicsException(
                        GraphicsError.INVALID_ARGUMENT,
                        "Index buffer must be an LWJGL buffer."
                );
            }

            if (indexBuffer.getBackend() != backend) {
                throw new GraphicsException(
                        GraphicsError.INVALID_ARGUMENT,
                        "Index buffer belongs to another backend."
                );
            }

            if (!indexBuffer.isValid()) {
                throw new GraphicsException(
                        GraphicsError.RESOURCE_NOT_READY,
                        "Index buffer is no longer valid."
                );
            }
        }
    }

    private void clearPreviousErrors() {

        for (int i = 0; i < 16; i++) {

            if (backend.gl().glGetError() == GL11.GL_NO_ERROR) {
                return;
            }
        }
    }

    private void create() {

        backend.assertContextCurrent();

        clearPreviousErrors();

        int previousVertexArray =
                backend.gl().glGetInteger(
                        GL30.GL_VERTEX_ARRAY_BINDING
                );

        int previousArrayBuffer =
                backend.gl().glGetInteger(
                        GL15.GL_ARRAY_BUFFER_BINDING
                );

        int createdVertexArray =
                backend.gl().glGenVertexArrays();

        if (createdVertexArray == 0) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_CREATION_FAILED,
                    "Failed to generate OpenGL vertex array."
            );
        }

        RuntimeException failure = null;

        try {

            backend.gl().glBindVertexArray(createdVertexArray);

            LwjglBuffer vertexBuffer =
                    (LwjglBuffer) descriptor.getVertexBuffer();

            backend.gl().glBindBuffer(
                    GL15.GL_ARRAY_BUFFER,
                    vertexBuffer.getBufferId()
            );

            configureAttributes();

            if (descriptor.hasIndexBuffer()) {

                LwjglBuffer indexBuffer =
                        (LwjglBuffer) descriptor.getIndexBuffer();

                /*
                 * Element array buffer binding belongs
                 * to the currently bound VAO.
                 */
                backend.gl().glBindBuffer(
                        GL15.GL_ELEMENT_ARRAY_BUFFER,
                        indexBuffer.getBufferId()
                );
            }

            int error = backend.gl().glGetError();

            if (error != GL11.GL_NO_ERROR) {
                throw new GraphicsException(
                        GraphicsError.RESOURCE_CREATION_FAILED,
                        "OpenGL vertex array configuration failed. "
                                + "Error code: 0x"
                                + Integer.toHexString(error)
                );
            }

        } catch (RuntimeException exception) {

            failure = exception;
        }

        /*
         * Restore both pieces of OpenGL state independently.
         * A failure restoring one must not prevent attempting
         * restoration of the other.
         */
        failure = attemptCleanup(
                failure,
                () -> backend.gl().glBindVertexArray(previousVertexArray)
        );

        failure = attemptCleanup(
                failure,
                () -> backend.gl().glBindBuffer(
                        GL15.GL_ARRAY_BUFFER,
                        previousArrayBuffer
                )
        );

        /*
         * Do not publish the VAO until configuration and
         * restoration of previous state have both succeeded.
         */
        if (failure != null) {

            failure = attemptCleanup(
                    failure,
                    () -> {
                        backend.gl().glDeleteVertexArrays(createdVertexArray);

                        int error = backend.gl().glGetError();

                        if (error != GL11.GL_NO_ERROR) {
                            throw new GraphicsException(
                                    GraphicsError.INVALID_STATE,
                                    "Failed to delete partially created "
                                            + "vertex array. Error code: 0x"
                                            + Integer.toHexString(error)
                            );
                        }
                    }
            );

            throw failure;
        }

        vertexArrayId = createdVertexArray;
        valid = true;
    }

    private void configureAttributes() {

        int stride = descriptor.getLayout().getStride();

        for (VertexAttribute attribute :
                descriptor.getLayout().getAttributes()) {

            int location = attribute.getLocation();

            VertexFormat format = attribute.getFormat();

            int componentCount =
                    format.getComponentCount();

            long offset = attribute.getOffset();

            backend.gl().glEnableVertexAttribArray(location);

            if (format.isInteger()) {

                /*
                 * Integer shader inputs must use
                 * glVertexAttribIPointer.
                 *
                 * This supports UINT8X4.
                 */
                backend.gl().glVertexAttribIPointer(
                        location,
                        componentCount,
                        getOpenGLType(format),
                        stride,
                        offset
                );

            } else {

                /*
                 * Floating-point inputs use
                 * glVertexAttribPointer.
                 *
                 * UNORM8X4 uses normalization.
                 */
                backend.gl().glVertexAttribPointer(
                        location,
                        componentCount,
                        getOpenGLType(format),
                        format.isNormalized(),
                        stride,
                        offset
                );
            }
        }
    }

    private int getOpenGLType(VertexFormat format) {

        return switch (format) {

            case FLOAT32,
                 FLOAT32X2,
                 FLOAT32X3,
                 FLOAT32X4 -> GL11.GL_FLOAT;

            case UINT8X4,
                 UNORM8X4 -> GL11.GL_UNSIGNED_BYTE;
        };
    }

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
    public VertexArrayDescriptor getDescriptor() {

        return descriptor;
    }

    @Override
    public boolean isValid() {

        return valid;
    }

    int getVertexArrayId() {

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Vertex array is not valid."
            );
        }

        return vertexArrayId;
    }

    LwjglGraphicsBackend getBackend() {

        return backend;
    }

    @Override
    public void close() {

        if (!valid) {
            return;
        }

        backend.assertContextCurrent();

        /*
         * Ignore earlier unrelated OpenGL errors so that
         * the following check belongs to this deletion.
         */
        clearPreviousErrors();

        backend.gl().glDeleteVertexArrays(vertexArrayId);
        backend.vertexArrayDeleted(vertexArrayId);

        int error = backend.gl().glGetError();

        if (error != GL11.GL_NO_ERROR) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "OpenGL vertex array deletion failed. "
                            + "Error code: 0x"
                            + Integer.toHexString(error)
            );
        }

        vertexArrayId = 0;
        valid = false;

        backend.unregisterVertexArray(this);
    }
}
