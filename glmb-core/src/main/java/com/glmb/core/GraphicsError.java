package com.glmb.core;

/**
 * Standardized graphics errors shared by all GLMB backends.
 */
public enum GraphicsError {

    INITIALIZATION_FAILED,
    BACKEND_UNAVAILABLE,

    UNSUPPORTED_FEATURE,
    UNSUPPORTED_FORMAT,

    RESOURCE_CREATION_FAILED,
    RESOURCE_NOT_READY,
    RESOURCE_ALREADY_DISPOSED,

    SHADER_COMPILATION_FAILED,
    SHADER_LINK_FAILED,

    INVALID_ARGUMENT,
    INVALID_STATE,

    DEVICE_LOST,
    CONTEXT_LOST,

    OUT_OF_MEMORY,
    INTERNAL_ERROR
}
