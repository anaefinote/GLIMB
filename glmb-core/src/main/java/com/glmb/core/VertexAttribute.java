
package com.glmb.core;

import java.util.Objects;

/**
 * Describes one vertex attribute within a vertex layout.
 *
 * <p>Each attribute has a shader input location, a data format,
 * and a byte offset within its vertex.</p>
 */
public final class VertexAttribute {

    private final int location;
    private final VertexFormat format;
    private final int offset;

    public VertexAttribute(
            int location,
            VertexFormat format,
            int offset) {

        if (location < 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex attribute location cannot be negative."
            );
        }

        if (offset < 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex attribute offset cannot be negative."
            );
        }

        this.format = Objects.requireNonNull(
                format,
                "Vertex attribute format cannot be null."
        );

        this.location = location;
        this.offset = offset;
    }

    /**
     * Returns the shader input location.
     */
    public int getLocation() {
        return location;
    }

    /**
     * Returns the attribute data format.
     */
    public VertexFormat getFormat() {
        return format;
    }

    /**
     * Returns the byte offset within each vertex.
     */
    public int getOffset() {
        return offset;
    }

    /**
     * Returns the size of this attribute in bytes.
     */
    public int getByteSize() {
        return format.getByteSize();
    }
}
