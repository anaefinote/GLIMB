
package com.glmb.core;

/**
 * Describes the data format of a vertex attribute.
 *
 * <p>Formats are backend-neutral and do not expose native
 * graphics API constants.</p>
 */
public enum VertexFormat {

    /** One 32-bit floating-point component. */
    FLOAT32(1, 4, false, false),

    /** Two 32-bit floating-point components. */
    FLOAT32X2(2, 8, false, false),

    /** Three 32-bit floating-point components. */
    FLOAT32X3(3, 12, false, false),

    /** Four 32-bit floating-point components. */
    FLOAT32X4(4, 16, false, false),

    /** Four unsigned 8-bit integer components. */
    UINT8X4(4, 4, true, false),

    /** Four unsigned 8-bit normalized components. */
    UNORM8X4(4, 4, false, true);

    private final int componentCount;
    private final int byteSize;
    private final boolean integer;
    private final boolean normalized;

    VertexFormat(
            int componentCount,
            int byteSize,
            boolean integer,
            boolean normalized) {

        this.componentCount = componentCount;
        this.byteSize = byteSize;
        this.integer = integer;
        this.normalized = normalized;
    }

    /**
     * Returns the number of components in this format.
     */
    public int getComponentCount() {
        return componentCount;
    }

    /**
     * Returns the total size of this format in bytes.
     */
    public int getByteSize() {
        return byteSize;
    }

    /**
     * Returns whether this format represents integer
     * attribute data rather than floating-point data.
     */
    public boolean isInteger() {
        return integer;
    }

    /**
     * Returns whether the components should be normalized
     * when interpreted as floating-point attribute data.
     */
    public boolean isNormalized() {
        return normalized;
    }
}
