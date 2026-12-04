package com.glmb.core;

/**
 * Represents an offscreen rendering destination.
 *
 * The backend manages the native framebuffer and its
 * associated GPU resources. The core API exposes only
 * backend-independent operations and information.
 */
public interface RenderTarget extends AutoCloseable {

    /**
     * Returns the descriptor used to create this target.
     */
    RenderTargetDescriptor getDescriptor();

    /**
     * Returns the borrowed color texture associated with this target.
     *
     * The render target owns this texture and controls its lifetime.
     * Callers may use the texture while the render target is valid,
     * but must not close it independently.
     *
     * Closing this render target releases the texture.
     */
    Texture getColorTexture();

    /**
     * Begins a rendering pass targeting this destination.
     *
     * The returned pass must be closed to restore the
     * previous graphics state.
     */
    RenderPass beginPass();

    /**
     * Returns whether this target is currently valid.
     */
    boolean isValid();

    /**
     * Releases this target and its owned GPU resources.
     */
    @Override
    void close();
}