
package com.glmb.core;

import java.util.Objects;

/**
 * Describes the buffers and vertex layout used by a vertex array.
 *
 * <p>This initial descriptor supports one vertex buffer and
 * an optional index buffer.</p>
 */
public final class VertexArrayDescriptor {

    private final GPUBuffer vertexBuffer;
    private final GPUBuffer indexBuffer;
    private final VertexLayout layout;

    public VertexArrayDescriptor(
            GPUBuffer vertexBuffer,
            GPUBuffer indexBuffer,
            VertexLayout layout) {

        this.vertexBuffer = Objects.requireNonNull(
                vertexBuffer,
                "Vertex buffer cannot be null."
        );

        this.layout = Objects.requireNonNull(
                layout,
                "Vertex layout cannot be null."
        );

        if (!vertexBuffer.isValid()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex buffer must be valid."
            );
        }

        if (vertexBuffer.getDescriptor().getUsage()
                != BufferUsage.VERTEX) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex buffer must use VERTEX usage."
            );
        }

        if (indexBuffer != null) {

            if (!indexBuffer.isValid()) {
                throw new GraphicsException(
                        GraphicsError.INVALID_ARGUMENT,
                        "Index buffer must be valid."
                );
            }

            if (indexBuffer.getDescriptor().getUsage()
                    != BufferUsage.INDEX) {

                throw new GraphicsException(
                        GraphicsError.INVALID_ARGUMENT,
                        "Index buffer must use INDEX usage."
                );
            }

            if (indexBuffer == vertexBuffer) {
                throw new GraphicsException(
                        GraphicsError.INVALID_ARGUMENT,
                        "Vertex and index buffers must be different."
                );
            }
        }

        this.indexBuffer = indexBuffer;
    }

    /**
     * Returns the vertex buffer.
     */
    public GPUBuffer getVertexBuffer() {
        return vertexBuffer;
    }

    /**
     * Returns the optional index buffer.
     */
    public GPUBuffer getIndexBuffer() {
        return indexBuffer;
    }

    /**
     * Returns the vertex layout.
     */
    public VertexLayout getLayout() {
        return layout;
    }

    /**
     * Returns whether this descriptor includes an index buffer.
     */
    public boolean hasIndexBuffer() {
        return indexBuffer != null;
    }
}
