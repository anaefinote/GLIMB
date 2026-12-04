package com.glmb.core;

import java.nio.ByteBuffer;

/**
 * Represents a backend-independent GPU buffer resource.
 *
 * The native buffer allocation is owned and managed
 * by the selected graphics backend.
 *
 * Native graphics handles are never exposed through
 * this interface.
 */
public interface GPUBuffer extends AutoCloseable {

    /**
     * Returns the descriptor used to create this buffer.
     */
    BufferDescriptor getDescriptor();

    /**
     * Returns whether this buffer is currently valid.
     */
    boolean isValid();

    /**
     * Uploads data into this GPU buffer, beginning at
     * the specified byte offset.
     *
     * The source buffer's remaining bytes determine
     * the amount of data uploaded.
     *
     * The source buffer position is not modified.
     *
     * @param byteOffset destination offset in bytes
     * @param data source data
     */
    void upload(long byteOffset, ByteBuffer data);

    /**
     * Releases the GPU buffer and its associated
     * backend resources.
     */
    @Override
    void close();
}