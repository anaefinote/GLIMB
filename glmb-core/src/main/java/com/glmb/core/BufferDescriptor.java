package com.glmb.core;

import java.util.Objects;

/**
 * Describes the size and intended usage of a GPU buffer.
 *
 * The descriptor is backend-independent. Native buffer
 * allocation is handled by the selected graphics backend.
 */
public final class BufferDescriptor {

    private final long sizeInBytes;
    private final BufferUsage usage;

    public BufferDescriptor(
            long sizeInBytes,
            BufferUsage usage) {

        if (sizeInBytes <= 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Buffer size must be greater than zero."
            );
        }

        this.usage = Objects.requireNonNull(
                usage,
                "Buffer usage cannot be null."
        );

        this.sizeInBytes = sizeInBytes;
    }

    /**
     * Returns the requested buffer size in bytes.
     */
    public long getSizeInBytes() {
        return sizeInBytes;
    }

    /**
     * Returns the intended buffer usage.
     */
    public BufferUsage getUsage() {
        return usage;
    }
}