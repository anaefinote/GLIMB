package com.glmb.core;

/**
 * Describes rectangular scissor clipping configuration.
 *
 * <p>When enabled, drawing is restricted to the specified
 * rectangle. The rectangle is measured from the lower-left
 * corner of the render target.</p>
 *
 * <p>Coordinates may be negative and dimensions may be zero.
 * A zero-sized rectangle prevents all drawing.</p>
 */
public final class ScissorState {

    /**
     * Scissor testing disabled.
     */
    public static final ScissorState DISABLED =
            new ScissorState(false, 0, 0, 0, 0);

    private final boolean enabled;
    private final int x;
    private final int y;
    private final int width;
    private final int height;

    /**
     * Creates a scissor configuration.
     *
     * @param enabled whether scissor testing is enabled
     * @param x horizontal rectangle origin
     * @param y vertical rectangle origin
     * @param width rectangle width
     * @param height rectangle height
     */
    public ScissorState(
            boolean enabled,
            int x,
            int y,
            int width,
            int height) {

        if (width < 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Scissor width cannot be negative."
            );
        }

        if (height < 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Scissor height cannot be negative."
            );
        }

        this.enabled = enabled;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public boolean isEnabled() {
        return enabled;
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