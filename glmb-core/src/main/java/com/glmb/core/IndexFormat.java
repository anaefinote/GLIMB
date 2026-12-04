
package com.glmb.core;

/**
 * Describes the integer format used by an index buffer.
 *
 * <p>Values are backend-neutral and do not expose native
 * graphics API constants.</p>
 */
public enum IndexFormat {

    /** Unsigned 16-bit indices. */
    UINT16(2),

    /** Unsigned 32-bit indices. */
    UINT32(4);

    private final int byteSize;

    IndexFormat(int byteSize) {
        this.byteSize = byteSize;
    }

    /**
     * Returns the size of one index in bytes.
     */
    public int getByteSize() {
        return byteSize;
    }
}
