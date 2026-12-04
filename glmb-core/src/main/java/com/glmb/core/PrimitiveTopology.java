
package com.glmb.core;

/**
 * Describes the primitive topology used when drawing geometry.
 *
 * <p>Values are backend-neutral and do not expose native
 * graphics API constants.</p>
 */
public enum PrimitiveTopology {

    /** Each vertex is rendered as an individual point. */
    POINTS,

    /** Each pair of vertices forms a line. */
    LINES,

    /** Each group of three vertices forms a triangle. */
    TRIANGLES
}
