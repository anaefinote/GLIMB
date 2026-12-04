package com.glmb.core;

/**
 * Texture filtering modes supported by GLMB.
 */
public enum TextureFilter {

    NEAREST(false),
    LINEAR(false),

    NEAREST_MIPMAP_NEAREST(true),
    LINEAR_MIPMAP_NEAREST(true),
    NEAREST_MIPMAP_LINEAR(true),
    LINEAR_MIPMAP_LINEAR(true);

    private final boolean mipmapsRequired;

    TextureFilter(boolean mipmapsRequired) {
        this.mipmapsRequired = mipmapsRequired;
    }

    /**
     * Returns whether this filter requires generated mipmaps.
     */
    public boolean requiresMipmaps() {
        return mipmapsRequired;
    }
}
