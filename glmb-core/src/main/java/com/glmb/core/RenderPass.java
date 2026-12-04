
package com.glmb.core;

/**
 * Represents an active rendering operation targeting
 * an offscreen render destination.
 *
 * <p>A render pass owns the temporary graphics state
 * required for rendering into its target.</p>
 */
public interface RenderPass extends AutoCloseable {

    /**
     * Clears the current render target's color attachment.
     *
     * Color components must be in the range 0.0 to 1.0.
     */
    void clear(
            float red,
            float green,
            float blue,
            float alpha
    );

    /**
     * Clears the current render target's depth attachment.
     *
     * Depth must be a finite value between 0.0 and 1.0.
     *
     * @param depth depth value to clear
     */
    void clearDepth(float depth);

    /**
     * Clears the current render target's stencil attachment.
     *
     * The supplied value is interpreted as a stencil-buffer
     * bit pattern. Bits outside the attachment's available
     * stencil bits have no effect.
     *
     * @param value stencil value to clear
     */
    void clearStencil(int value);

    /**
     * Sets the depth-testing configuration for subsequent draw calls.
     *
     * <p>The supplied state remains active until another depth
     * state is selected or the render pass ends.</p>
     *
     * @param depthState depth-testing configuration
     */
    void setDepthState(DepthState depthState);

    /**
     * Sets the stencil-testing configuration for subsequent draw calls.
     *
     * <p>The supplied state remains active until another stencil
     * state is selected or the render pass ends.</p>
     *
     * @param stencilState stencil-testing configuration
     */
    void setStencilState(StencilState stencilState);

    /**
     * Sets the blending configuration for subsequent draw calls.
     *
     * <p>The supplied state remains active until another blend
     * state is selected or the render pass ends.</p>
     *
     * @param blendState blending configuration
     */
    void setBlendState(BlendState blendState);

    /**
     * Sets the face-culling configuration for subsequent draw calls.
     *
     * <p>The supplied state remains active until another culling
     * state is selected or the render pass ends.</p>
     *
     * @param cullState face-culling configuration
     */
    void setCullState(CullState cullState);

    /**
     * Sets the viewport used for subsequent draw calls.
     *
     * <p>The viewport remains active until another viewport
     * is selected or the render pass ends.</p>
     *
     * @param viewport viewport configuration
     */
    void setViewport(Viewport viewport);

    /**
     * Sets the scissor-clipping configuration for subsequent draw calls.
     *
     * <p>The supplied state remains active until another scissor
     * state is selected or the render pass ends.</p>
     *
     * @param scissorState scissor-clipping configuration
     */
    void setScissorState(ScissorState scissorState);

    /**
     * Draws non-indexed geometry using the supplied vertex array.
     *
     * @param vertexArray configured vertex array
     * @param topology primitive topology
     * @param firstVertex index of the first vertex
     * @param vertexCount number of vertices to draw
     */
    void draw(
            VertexArray vertexArray,
            PrimitiveTopology topology,
            int firstVertex,
            int vertexCount
    );

    /**
     * Draws indexed geometry using the supplied vertex array.
     *
     * <p>The vertex array must contain an index buffer.
     * The index offset is measured in index elements,
     * not bytes.</p>
     *
     * @param vertexArray configured vertex array
     * @param topology primitive topology
     * @param indexFormat format of each index
     * @param firstIndex index of the first element
     * @param indexCount number of indices to draw
     */
    void drawIndexed(
            VertexArray vertexArray,
            PrimitiveTopology topology,
            IndexFormat indexFormat,
            int firstIndex,
            int indexCount
    );

    /**
     * Returns whether this pass is currently active.
     */
    boolean isActive();

    /**
     * Ends the pass and restores the previous graphics state.
     */
    @Override
    void close();
}
