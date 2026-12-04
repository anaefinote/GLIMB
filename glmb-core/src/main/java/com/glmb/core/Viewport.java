package com.glmb.core;

/**
 * Describes the rectangular region into which geometry
 * is mapped during rendering.
 *
 * <p>Coordinates are measured from the lower-left corner
 * of the render target.</p>
 *
 * <p>The viewport may extend beyond the render target
 * boundaries. Only its dimensions must be positive.</p>
 */
public final class Viewport {

    private final int x;
    private final int y;
    private final int width;
    private final int height;

    /**
     * Creates a viewport.
     *
     * @param x horizontal viewport origin
     * @param y vertical viewport origin
     * @param width viewport width
     * @param height viewport height
     */
    public Viewport(
            int x,
            int y,
            int width,
            int height) {

        if (width <= 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Viewport width must be greater than zero."
            );
        }

        if (height <= 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Viewport height must be greater than zero."
            );
        }

        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }
}