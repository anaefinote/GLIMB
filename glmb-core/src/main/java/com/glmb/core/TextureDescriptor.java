package com.glmb.core;

import java.util.Objects;

/**
 * Immutable description of a GLMB texture.
 */
public final class TextureDescriptor {

    private final int width;
    private final int height;
    private final TextureFormat format;
    private final TextureUsage usage;

    public TextureDescriptor(
            int width,
            int height,
            TextureFormat format,
            TextureUsage usage) {

        if (width <= 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Texture width must be greater than zero."
            );
        }

        if (height <= 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Texture height must be greater than zero."
            );
        }

        this.width = width;
        this.height = height;
        this.format = Objects.requireNonNull(format, "format");
        this.usage = Objects.requireNonNull(usage, "usage");
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public TextureFormat getFormat() {
        return format;
    }

    public TextureUsage getUsage() {
        return usage;
    }
}
