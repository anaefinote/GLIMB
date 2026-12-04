package com.glmb.core;

/**
 * Defines the pixel formats supported by GLMB textures.
 */
public enum TextureFormat {

    RGBA8,

    RGBA16F,

    RGBA32F,

    /**
     * Packed HDR colour: 11-bit float red and green, 10-bit float blue,
     * no alpha, 4 bytes per texel (half of RGBA16F). Renderable and
     * filterable on desktop GL 3.0+; on OpenGL ES 3.0 rendering into it
     * needs EXT_color_buffer_float. Pixel uploads are RGB 32-bit floats
     * (12 bytes per texel).
     */
    R11F_G11F_B10F
}