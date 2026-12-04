
package com.glmb.backend.lwjgl;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

import com.glmb.core.ScissorState;

/**
 * Maintains nested 2D clipping rectangles.
 *
 * Coordinates use a top-left origin and pixel units.
 *
 * Each pushed rectangle is intersected with:
 * - the viewport;
 * - its parent clipping rectangle.
 *
 * The resulting rectangle can be converted into GLMB's
 * bottom-left-origin ScissorState.
 */
public final class ClipStack2D {

    public static final class Rect {

        private final int x;
        private final int y;
        private final int width;
        private final int height;

        private Rect(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        public int x() {
            return x;
        }

        public int y() {
            return y;
        }

        public int width() {
            return width;
        }

        public int height() {
            return height;
        }

        public boolean isEmpty() {
            return width == 0 || height == 0;
        }

        @Override
        public String toString() {
            return "Rect[x=" + x
                    + ", y=" + y
                    + ", width=" + width
                    + ", height=" + height + "]";
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }

            if (!(other instanceof Rect rect)) {
                return false;
            }

            return x == rect.x
                    && y == rect.y
                    && width == rect.width
                    && height == rect.height;
        }

        @Override
        public int hashCode() {
            return Objects.hash(x, y, width, height);
        }
    }

    private final int viewportWidth;
    private final int viewportHeight;

    private final Deque<Rect> stack = new ArrayDeque<>();

    public ClipStack2D(int viewportWidth, int viewportHeight) {

        if (viewportWidth <= 0 || viewportHeight <= 0) {
            throw new IllegalArgumentException(
                    "Viewport dimensions must be positive."
            );
        }

        this.viewportWidth = viewportWidth;
        this.viewportHeight = viewportHeight;

        stack.push(
                new Rect(
                        0,
                        0,
                        viewportWidth,
                        viewportHeight
                )
        );
    }

    /**
     * Pushes a rectangle and intersects it with the
     * currently active clipping rectangle.
     */
    public Rect push(
            int x,
            int y,
            int width,
            int height) {

        if (width < 0 || height < 0) {
            throw new IllegalArgumentException(
                    "Clip dimensions cannot be negative."
            );
        }

        Rect parent = current();

        Rect requested = new Rect(
                x,
                y,
                width,
                height
        );

        Rect result = intersect(parent, requested);

        stack.push(result);

        return result;
    }

    /**
     * Removes the most recently pushed clipping rectangle.
     *
     * The viewport root cannot be removed.
     */
    public Rect pop() {

        if (stack.size() <= 1) {
            throw new IllegalStateException(
                    "Cannot pop the viewport clipping rectangle."
            );
        }

        return stack.pop();
    }

    /**
     * Returns the currently active clipping rectangle.
     */
    public Rect current() {
        return stack.peek();
    }

    /**
     * Returns the number of active nested clipping regions.
     *
     * The viewport root is not counted.
     */
    public int depth() {
        return stack.size() - 1;
    }

    /**
     * Restores the stack to its viewport root.
     */
    public void clear() {
        while (stack.size() > 1) {
            stack.pop();
        }
    }

    /**
     * Converts the current top-left-origin rectangle
     * to GLMB's bottom-left-origin scissor coordinates.
     */
    public ScissorState toScissorState() {

        Rect rect = current();

        int glY = viewportHeight
                - rect.y()
                - rect.height();

        return new ScissorState(
                true,
                rect.x(),
                glY,
                rect.width(),
                rect.height()
        );
    }

    /**
     * Intersects two rectangles using long arithmetic
     * to avoid intermediate integer overflow.
     */
    private static Rect intersect(Rect a, Rect b) {

        long left = Math.max(
                (long) a.x,
                (long) b.x
        );

        long top = Math.max(
                (long) a.y,
                (long) b.y
        );

        long right = Math.min(
                (long) a.x + a.width,
                (long) b.x + b.width
        );

        long bottom = Math.min(
                (long) a.y + a.height,
                (long) b.y + b.height
        );

        if (right <= left || bottom <= top) {

            int safeX = clampToInt(left);
            int safeY = clampToInt(top);

            return new Rect(
                    safeX,
                    safeY,
                    0,
                    0
            );
        }

        return new Rect(
                clampToInt(left),
                clampToInt(top),
                clampToInt(right - left),
                clampToInt(bottom - top)
        );
    }

    private static int clampToInt(long value) {
        return (int) Math.max(
                Integer.MIN_VALUE,
                Math.min(Integer.MAX_VALUE, value)
        );
    }
}
