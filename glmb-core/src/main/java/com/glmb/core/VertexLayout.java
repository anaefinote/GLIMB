
package com.glmb.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Describes the arrangement of vertex attributes in a vertex buffer.
 *
 * <p>All attributes use the same stride and belong to one
 * interleaved vertex stream.</p>
 */
public final class VertexLayout {

    private final List<VertexAttribute> attributes;
    private final int stride;

    public VertexLayout(
            List<VertexAttribute> attributes,
            int stride) {

        if (attributes == null || attributes.isEmpty()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex layout must contain at least one attribute."
            );
        }

        if (stride <= 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex layout stride must be greater than zero."
            );
        }

        List<VertexAttribute> attributeCopy =
                new ArrayList<>(attributes.size());

        Set<Integer> locations = new HashSet<>();

        for (VertexAttribute attribute : attributes) {

            Objects.requireNonNull(
                    attribute,
                    "Vertex layout cannot contain null attributes."
            );

            if (!locations.add(attribute.getLocation())) {
                throw new GraphicsException(
                        GraphicsError.INVALID_ARGUMENT,
                        "Vertex attribute locations must be unique."
                );
            }

            long attributeEnd =
                    (long) attribute.getOffset()
                    + attribute.getByteSize();

            if (attributeEnd > stride) {
                throw new GraphicsException(
                        GraphicsError.INVALID_ARGUMENT,
                        "Vertex attribute exceeds the declared stride."
                );
            }

            attributeCopy.add(attribute);
        }

        this.attributes = Collections.unmodifiableList(
                attributeCopy
        );

        this.stride = stride;
    }

    /**
     * Returns the immutable list of vertex attributes.
     */
    public List<VertexAttribute> getAttributes() {
        return attributes;
    }

    /**
     * Returns the size of one complete vertex in bytes.
     */
    public int getStride() {
        return stride;
    }

    /**
     * Returns the number of attributes in this layout.
     */
    public int getAttributeCount() {
        return attributes.size();
    }
}
