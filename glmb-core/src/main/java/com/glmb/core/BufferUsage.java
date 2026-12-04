package com.glmb.core;

/**
 * Describes the intended usage of a GPU buffer.
 */
public enum BufferUsage {

    /**
     * Buffer containing vertex data.
     */
    VERTEX,

    /**
     * Buffer containing index data.
     */
    INDEX,

    /**
     * Buffer containing general-purpose data.
     */
    STORAGE
}