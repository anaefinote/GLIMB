package com.glmb.core;

/**
 * Graphics features that a GLMB backend can report.
 */
public enum GraphicsFeature {

    OFFSCREEN_RENDERING,

    TEXTURE_RGBA8,
    TEXTURE_RGBA16F,
    TEXTURE_RGBA32F,

    FLOAT_TEXTURE_SAMPLING,
    FLOAT_RENDER_TARGETS,

    DEPTH_BUFFER,
    STENCIL_BUFFER,

    MULTIPLE_TEXTURE_UNITS,
    SHADER_PROGRAMS,

    VERTEX_BUFFERS,
    INDEX_BUFFERS,

    BLENDING,
    FRAMEBUFFER_OBJECTS,

    CONTEXT_RECOVERY,
    ASYNCHRONOUS_READBACK
}
