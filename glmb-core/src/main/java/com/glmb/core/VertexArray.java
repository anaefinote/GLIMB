
package com.glmb.core;

/**
 * Represents a configured vertex array resource.
 *
 * <p>A vertex array associates vertex data, an optional index
 * buffer, and a vertex layout. Native graphics handles are
 * intentionally hidden from the public API.</p>
 *
 * <p>Closing a vertex array does not close its referenced
 * vertex or index buffers.</p>
 */
public interface VertexArray extends AutoCloseable {

    /**
     * Returns the descriptor used to create this vertex array.
     */
    VertexArrayDescriptor getDescriptor();

    /**
     * Returns whether this vertex array is still valid.
     */
    boolean isValid();

    /**
     * Releases the backend resources owned by this vertex array.
     */
    @Override
    void close();
}
