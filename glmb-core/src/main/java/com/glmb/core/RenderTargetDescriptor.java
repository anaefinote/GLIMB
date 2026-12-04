
package com.glmb.core;

import java.util.Objects;

/**
 * Describes the configuration of an offscreen render target.
 *
 * <p>A render target always has a color attachment. Depth and
 * stencil attachments can be enabled independently.</p>
 */
public final class RenderTargetDescriptor {

    private final int width;
    private final int height;
    private final TextureFormat colorFormat;
    private final boolean depthBufferEnabled;
    private final boolean stencilBufferEnabled;

    /**
     * Creates a render target with no depth or stencil attachment.
     *
     * @param width target width in pixels
     * @param height target height in pixels
     * @param colorFormat color attachment format
     */
    public RenderTargetDescriptor(
            int width,
            int height,
            TextureFormat colorFormat) {

        this(width, height, colorFormat, false, false);
    }

    /**
     * Creates a render target with an optional depth attachment
     * and no stencil attachment.
     *
     * @param width target width in pixels
     * @param height target height in pixels
     * @param colorFormat color attachment format
     * @param depthBufferEnabled whether to create a depth attachment
     */
    public RenderTargetDescriptor(
            int width,
            int height,
            TextureFormat colorFormat,
            boolean depthBufferEnabled) {

        this(width, height, colorFormat, depthBufferEnabled, false);
    }

    /**
     * Creates a render target with independently configurable
     * depth and stencil attachments.
     *
     * @param width target width in pixels
     * @param height target height in pixels
     * @param colorFormat color attachment format
     * @param depthBufferEnabled whether to create a depth attachment
     * @param stencilBufferEnabled whether to create a stencil attachment
     */
    public RenderTargetDescriptor(
            int width,
            int height,
            TextureFormat colorFormat,
            boolean depthBufferEnabled,
            boolean stencilBufferEnabled) {

        if (width <= 0 || height <= 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Render target dimensions must be positive."
            );
        }

        this.width = width;
        this.height = height;
        this.colorFormat = Objects.requireNonNull(
                colorFormat,
                "colorFormat"
        );
        this.depthBufferEnabled = depthBufferEnabled;
        this.stencilBufferEnabled = stencilBufferEnabled;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public TextureFormat getColorFormat() {
        return colorFormat;
    }

    public boolean hasDepthBuffer() {
        return depthBufferEnabled;
    }

    public boolean hasStencilBuffer() {
        return stencilBufferEnabled;
    }
}
