
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import com.glmb.core.BlendState;
import com.glmb.core.CullState;
import com.glmb.core.DepthState;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.IndexFormat;
import com.glmb.core.PrimitiveTopology;
import com.glmb.core.RenderPass;
import com.glmb.core.ScissorState;
import com.glmb.core.StencilState;
import com.glmb.core.VertexArray;
import com.glmb.core.Viewport;

public final class LwjglRenderPass implements RenderPass {

    private final LwjglGraphicsBackend backend;
    private final LwjglRenderTarget target;

    private int previousDrawFramebuffer;
    private int previousReadFramebuffer;

    private final int[] previousViewport = new int[4];

    private boolean previousScissorEnabled;
    private final int[] previousScissorBox = new int[4];

    private boolean previousBlendEnabled;

    private int previousSourceRGB;
    private int previousDestinationRGB;
    private int previousSourceAlpha;
    private int previousDestinationAlpha;

    private int previousBlendEquationRGB;
    private int previousBlendEquationAlpha;

    private boolean previousDepthEnabled;
    private int previousDepthFunction;
    private boolean previousDepthWriteEnabled;

    private boolean previousStencilEnabled;

    /*
     * Front-face stencil state.
     */
    private int previousStencilFunction;
    private int previousStencilReference;
    private int previousStencilValueMask;
    private int previousStencilWriteMask;
    private int previousStencilFail;
    private int previousStencilDepthFail;
    private int previousStencilDepthPass;

    /*
     * Back-face stencil state.
     */
    private int previousStencilBackFunction;
    private int previousStencilBackReference;
    private int previousStencilBackValueMask;
    private int previousStencilBackWriteMask;
    private int previousStencilBackFail;
    private int previousStencilBackDepthFail;
    private int previousStencilBackDepthPass;

    private boolean previousCullEnabled;
    private int previousCullFace;
    private int previousFrontFace;

    private boolean active;

    LwjglRenderPass(
            LwjglGraphicsBackend backend,
            LwjglRenderTarget target) {

        if (backend == null || target == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Backend and render target cannot be null."
            );
        }

        this.backend = backend;
        this.target = target;

        try (MemoryStack stack = MemoryStack.stackPush()) {

            IntBuffer drawFramebuffer = stack.mallocInt(1);
            IntBuffer readFramebuffer = stack.mallocInt(1);
            IntBuffer viewport = stack.mallocInt(4);
            IntBuffer scissorBox = stack.mallocInt(4);
            ByteBuffer depthWriteMask = stack.malloc(1);

            backend.gl().glGetIntegerv(
                    GL30.GL_DRAW_FRAMEBUFFER_BINDING,
                    drawFramebuffer
            );

            backend.gl().glGetIntegerv(
                    GL30.GL_READ_FRAMEBUFFER_BINDING,
                    readFramebuffer
            );

            backend.gl().glGetIntegerv(
                    GL11.GL_VIEWPORT,
                    viewport
            );

            backend.gl().glGetIntegerv(
                    GL11.GL_SCISSOR_BOX,
                    scissorBox
            );

            previousDrawFramebuffer = drawFramebuffer.get(0);
            previousReadFramebuffer = readFramebuffer.get(0);

            for (int i = 0; i < 4; i++) {
                previousViewport[i] = viewport.get(i);
                previousScissorBox[i] = scissorBox.get(i);
            }

            previousScissorEnabled =
                    backend.gl().glIsEnabled(GL11.GL_SCISSOR_TEST);

            previousBlendEnabled =
                    backend.gl().glIsEnabled(GL11.GL_BLEND);

            previousSourceRGB =
                    backend.gl().glGetInteger(GL14.GL_BLEND_SRC_RGB);

            previousDestinationRGB =
                    backend.gl().glGetInteger(GL14.GL_BLEND_DST_RGB);

            previousSourceAlpha =
                    backend.gl().glGetInteger(GL14.GL_BLEND_SRC_ALPHA);

            previousDestinationAlpha =
                    backend.gl().glGetInteger(GL14.GL_BLEND_DST_ALPHA);

            previousBlendEquationRGB =
                    backend.gl().glGetInteger(GL20.GL_BLEND_EQUATION_RGB);

            previousBlendEquationAlpha =
                    backend.gl().glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);

            previousDepthEnabled =
                    backend.gl().glIsEnabled(GL11.GL_DEPTH_TEST);

            previousDepthFunction =
                    backend.gl().glGetInteger(GL11.GL_DEPTH_FUNC);

            backend.gl().glGetBooleanv(
                    GL11.GL_DEPTH_WRITEMASK,
                    depthWriteMask
            );

            previousDepthWriteEnabled =
                    depthWriteMask.get(0) != 0;

            /*
             * Capture the complete stencil configuration.
             *
             * Front and back faces are captured separately so that
             * closing a GLMB pass can restore arbitrary external
             * OpenGL stencil configuration without losing it.
             */
            previousStencilEnabled =
                    backend.gl().glIsEnabled(GL11.GL_STENCIL_TEST);

            previousStencilFunction =
                    backend.gl().glGetInteger(GL11.GL_STENCIL_FUNC);

            previousStencilReference =
                    backend.gl().glGetInteger(GL11.GL_STENCIL_REF);

            previousStencilValueMask =
                    backend.gl().glGetInteger(GL11.GL_STENCIL_VALUE_MASK);

            previousStencilWriteMask =
                    backend.gl().glGetInteger(GL11.GL_STENCIL_WRITEMASK);

            previousStencilFail =
                    backend.gl().glGetInteger(GL11.GL_STENCIL_FAIL);

            previousStencilDepthFail =
                    backend.gl().glGetInteger(GL11.GL_STENCIL_PASS_DEPTH_FAIL);

            previousStencilDepthPass =
                    backend.gl().glGetInteger(GL11.GL_STENCIL_PASS_DEPTH_PASS);

            previousStencilBackFunction =
                    backend.gl().glGetInteger(GL20.GL_STENCIL_BACK_FUNC);

            previousStencilBackReference =
                    backend.gl().glGetInteger(GL20.GL_STENCIL_BACK_REF);

            previousStencilBackValueMask =
                    backend.gl().glGetInteger(GL20.GL_STENCIL_BACK_VALUE_MASK);

            previousStencilBackWriteMask =
                    backend.gl().glGetInteger(GL20.GL_STENCIL_BACK_WRITEMASK);

            previousStencilBackFail =
                    backend.gl().glGetInteger(GL20.GL_STENCIL_BACK_FAIL);

            previousStencilBackDepthFail =
                    backend.gl().glGetInteger(GL20.GL_STENCIL_BACK_PASS_DEPTH_FAIL);

            previousStencilBackDepthPass =
                    backend.gl().glGetInteger(GL20.GL_STENCIL_BACK_PASS_DEPTH_PASS);

            previousCullEnabled =
                    backend.gl().glIsEnabled(GL11.GL_CULL_FACE);

            previousCullFace =
                    backend.gl().glGetInteger(GL11.GL_CULL_FACE_MODE);

            previousFrontFace =
                    backend.gl().glGetInteger(GL11.GL_FRONT_FACE);

            try {

                backend.gl().glBindFramebuffer(
                        GL30.GL_DRAW_FRAMEBUFFER,
                        target.getFramebufferId()
                );

                backend.gl().glViewport(
                        0,
                        0,
                        target.getDescriptor().getWidth(),
                        target.getDescriptor().getHeight()
                );

                active = true;

            } catch (RuntimeException exception) {

                restoreAllState(exception);

                throw exception;
            }
        }
    }

    @Override
    public void clear(
            float red,
            float green,
            float blue,
            float alpha) {

        ensureActive();

        validateColor(red);
        validateColor(green);
        validateColor(blue);
        validateColor(alpha);

        boolean scissorEnabled =
                backend.gl().glIsEnabled(GL11.GL_SCISSOR_TEST);

        try (MemoryStack stack = MemoryStack.stackPush()) {

            ByteBuffer previousColorMask = stack.malloc(4);

            backend.gl().glGetBooleanv(
                    GL11.GL_COLOR_WRITEMASK,
                    previousColorMask
            );

            FloatBuffer clearColor = stack.floats(
                    red,
                    green,
                    blue,
                    alpha
            );

            executeWithRestoration(
                    () -> {
                        backend.gl().glDisable(GL11.GL_SCISSOR_TEST);

                        backend.gl().glColorMask(
                                true,
                                true,
                                true,
                                true
                        );

                        backend.gl().glClearBufferfv(
                                GL11.GL_COLOR,
                                0,
                                clearColor
                        );
                    },
                    () -> backend.gl().glColorMask(
                            previousColorMask.get(0) != 0,
                            previousColorMask.get(1) != 0,
                            previousColorMask.get(2) != 0,
                            previousColorMask.get(3) != 0
                    ),
                    () -> restoreScissorEnabled(scissorEnabled)
            );
        }
    }

    @Override
    public void clearDepth(float depth) {

        ensureActive();

        validateDepth(depth);

        if (!target.getDescriptor().hasDepthBuffer()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Cannot clear depth because the render target has no depth buffer."
            );
        }

        boolean scissorEnabled =
                backend.gl().glIsEnabled(GL11.GL_SCISSOR_TEST);

        try (MemoryStack stack = MemoryStack.stackPush()) {

            ByteBuffer previousDepthMask = stack.malloc(1);

            backend.gl().glGetBooleanv(
                    GL11.GL_DEPTH_WRITEMASK,
                    previousDepthMask
            );

            FloatBuffer clearValue = stack.floats(depth);

            executeWithRestoration(
                    () -> {
                        backend.gl().glDisable(GL11.GL_SCISSOR_TEST);
                        backend.gl().glDepthMask(true);

                        backend.gl().glClearBufferfv(
                                GL11.GL_DEPTH,
                                0,
                                clearValue
                        );
                    },
                    () -> backend.gl().glDepthMask(
                            previousDepthMask.get(0) != 0
                    ),
                    () -> restoreScissorEnabled(scissorEnabled)
            );
        }
    }

    @Override
    public void clearStencil(int value) {

        ensureActive();

        if (!target.getDescriptor().hasStencilBuffer()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Cannot clear stencil because the render target has no stencil buffer."
            );
        }

        boolean scissorEnabled =
                backend.gl().glIsEnabled(GL11.GL_SCISSOR_TEST);

        int previousFrontWriteMask =
                backend.gl().glGetInteger(GL11.GL_STENCIL_WRITEMASK);

        int previousBackWriteMask =
                backend.gl().glGetInteger(GL20.GL_STENCIL_BACK_WRITEMASK);

        try (MemoryStack stack = MemoryStack.stackPush()) {

            IntBuffer clearValue = stack.ints(value);

            executeWithRestoration(
                    () -> {
                        /*
                         * A stencil clear must cover the complete attachment,
                         * independently of the caller's scissor rectangle
                         * and front/back stencil write masks.
                         */
                        backend.gl().glDisable(GL11.GL_SCISSOR_TEST);

                        backend.gl().glStencilMaskSeparate(
                                GL11.GL_FRONT,
                                -1
                        );

                        backend.gl().glStencilMaskSeparate(
                                GL11.GL_BACK,
                                -1
                        );

                        backend.gl().glClearBufferiv(
                                GL11.GL_STENCIL,
                                0,
                                clearValue
                        );
                    },
                    () -> backend.gl().glStencilMaskSeparate(
                            GL11.GL_FRONT,
                            previousFrontWriteMask
                    ),
                    () -> backend.gl().glStencilMaskSeparate(
                            GL11.GL_BACK,
                            previousBackWriteMask
                    ),
                    () -> restoreScissorEnabled(scissorEnabled)
            );
        }
    }

    @Override
    public void setDepthState(DepthState depthState) {

        ensureActive();

        if (depthState == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Depth state cannot be null."
            );
        }

        if (depthState.isEnabled()
                && !target.getDescriptor().hasDepthBuffer()) {

            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Cannot enable depth testing on a render target without a depth buffer."
            );
        }

        backend.gl().glDepthFunc(
                getOpenGLDepthComparison(
                        depthState.getComparison()
                )
        );

        backend.gl().glDepthMask(
                depthState.isWriteEnabled()
        );

        if (depthState.isEnabled()) {
            backend.gl().glEnable(GL11.GL_DEPTH_TEST);
        } else {
            backend.gl().glDisable(GL11.GL_DEPTH_TEST);
        }
    }

    @Override
    public void setStencilState(StencilState stencilState) {

        ensureActive();

        if (stencilState == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Stencil state cannot be null."
            );
        }

        if (stencilState.isEnabled()
                && !target.getDescriptor().hasStencilBuffer()) {

            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Cannot enable stencil testing on a render target without a stencil buffer."
            );
        }

        int comparison = getOpenGLStencilComparison(
                stencilState.getComparison()
        );

        int operationFail = getOpenGLStencilOperation(
                stencilState.getStencilFail()
        );

        int operationDepthFail = getOpenGLStencilOperation(
                stencilState.getDepthFail()
        );

        int operationDepthPass = getOpenGLStencilOperation(
                stencilState.getDepthPass()
        );

        /*
         * GLMB currently exposes one stencil configuration for
         * both faces. Separate OpenGL calls make that behavior
         * explicit and deterministic.
         */
        backend.gl().glStencilFuncSeparate(
                GL11.GL_FRONT_AND_BACK,
                comparison,
                stencilState.getReference(),
                stencilState.getReadMask()
        );

        backend.gl().glStencilMaskSeparate(
                GL11.GL_FRONT_AND_BACK,
                stencilState.getWriteMask()
        );

        backend.gl().glStencilOpSeparate(
                GL11.GL_FRONT_AND_BACK,
                operationFail,
                operationDepthFail,
                operationDepthPass
        );

        if (stencilState.isEnabled()) {
            backend.gl().glEnable(GL11.GL_STENCIL_TEST);
        } else {
            backend.gl().glDisable(GL11.GL_STENCIL_TEST);
        }
    }

    @Override
    public void setBlendState(BlendState blendState) {

        ensureActive();

        if (blendState == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Blend state cannot be null."
            );
        }

        if (!blendState.isEnabled()) {
            backend.gl().glDisable(GL11.GL_BLEND);
            return;
        }

        validateBlendFactors(blendState);

        backend.gl().glBlendFuncSeparate(
                getOpenGLBlendFactor(
                        blendState.getSourceColorFactor()
                ),
                getOpenGLBlendFactor(
                        blendState.getDestinationColorFactor()
                ),
                getOpenGLBlendFactor(
                        blendState.getSourceAlphaFactor()
                ),
                getOpenGLBlendFactor(
                        blendState.getDestinationAlphaFactor()
                )
        );

        backend.gl().glBlendEquationSeparate(
                getOpenGLBlendOperation(
                        blendState.getColorOperation()
                ),
                getOpenGLBlendOperation(
                        blendState.getAlphaOperation()
                )
        );

        backend.gl().glEnable(GL11.GL_BLEND);
    }

    @Override
    public void setCullState(CullState cullState) {

        ensureActive();

        if (cullState == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Cull state cannot be null."
            );
        }

        backend.gl().glCullFace(
                getOpenGLCullFace(cullState.getFace())
        );

        backend.gl().glFrontFace(
                getOpenGLFrontFace(cullState.getWinding())
        );

        if (cullState.isEnabled()) {
            backend.gl().glEnable(GL11.GL_CULL_FACE);
        } else {
            backend.gl().glDisable(GL11.GL_CULL_FACE);
        }
    }

    @Override
    public void setViewport(Viewport viewport) {

        ensureActive();

        if (viewport == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Viewport cannot be null."
            );
        }

        backend.gl().glViewport(
                viewport.getX(),
                viewport.getY(),
                viewport.getWidth(),
                viewport.getHeight()
        );
    }

    @Override
    public void setScissorState(ScissorState scissorState) {

        ensureActive();

        if (scissorState == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Scissor state cannot be null."
            );
        }

        backend.gl().glScissor(
                scissorState.getX(),
                scissorState.getY(),
                scissorState.getWidth(),
                scissorState.getHeight()
        );

        if (scissorState.isEnabled()) {
            backend.gl().glEnable(GL11.GL_SCISSOR_TEST);
        } else {
            backend.gl().glDisable(GL11.GL_SCISSOR_TEST);
        }
    }

    private void validateBlendFactors(BlendState blendState) {

        if (blendState.getDestinationColorFactor()
                    == BlendState.Factor.SOURCE_ALPHA_SATURATE
                || blendState.getSourceAlphaFactor()
                    == BlendState.Factor.SOURCE_ALPHA_SATURATE
                || blendState.getDestinationAlphaFactor()
                    == BlendState.Factor.SOURCE_ALPHA_SATURATE) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "SOURCE_ALPHA_SATURATE is only valid as the source color blend factor in OpenGL."
            );
        }
    }

    @Override
    public void draw(
            VertexArray vertexArray,
            PrimitiveTopology topology,
            int firstVertex,
            int vertexCount) {

        ensureActive();

        validateDrawArguments(
                vertexArray,
                topology,
                firstVertex,
                vertexCount
        );

        LwjglVertexArray lwjglVertexArray =
                (LwjglVertexArray) vertexArray;

        LwjglBuffer vertexBuffer =
                (LwjglBuffer) lwjglVertexArray.getDescriptor()
                        .getVertexBuffer();

        validateVertexBuffer(vertexBuffer);

        long requiredBytes =
                ((long) firstVertex + vertexCount)
                        * lwjglVertexArray.getDescriptor()
                                .getLayout()
                                .getStride();

        long bufferSize = vertexBuffer.getDescriptor()
                .getSizeInBytes();

        if (requiredBytes > bufferSize) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex draw range exceeds the vertex buffer size."
            );
        }

        useVertexArray(lwjglVertexArray.getVertexArrayId());

            backend.gl().glDrawArrays(
                    getOpenGLTopology(topology),
                    firstVertex,
                    vertexCount
            );
    }

    @Override
    public void drawIndexed(
            VertexArray vertexArray,
            PrimitiveTopology topology,
            IndexFormat indexFormat,
            int firstIndex,
            int indexCount) {

        ensureActive();

        validateDrawArguments(
                vertexArray,
                topology,
                firstIndex,
                indexCount
        );

        if (indexFormat == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Index format cannot be null."
            );
        }

        LwjglVertexArray lwjglVertexArray =
                (LwjglVertexArray) vertexArray;

        LwjglBuffer vertexBuffer =
                (LwjglBuffer) lwjglVertexArray.getDescriptor()
                        .getVertexBuffer();

        validateVertexBuffer(vertexBuffer);

        if (!lwjglVertexArray.getDescriptor().hasIndexBuffer()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Indexed drawing requires an index buffer."
            );
        }

        LwjglBuffer indexBuffer =
                (LwjglBuffer) lwjglVertexArray.getDescriptor()
                        .getIndexBuffer();

        if (!indexBuffer.isValid()
                || indexBuffer.getBackend() != backend) {

            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Index buffer is invalid or belongs to another backend."
            );
        }

        long indexByteOffset =
                (long) firstIndex * indexFormat.getByteSize();

        long requiredBytes =
                indexByteOffset
                        + (long) indexCount * indexFormat.getByteSize();

        long bufferSize = indexBuffer.getDescriptor()
                .getSizeInBytes();

        if (requiredBytes > bufferSize) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Index draw range exceeds the index buffer size."
            );
        }

        useVertexArray(lwjglVertexArray.getVertexArrayId());

            backend.gl().glDrawElements(
                    getOpenGLTopology(topology),
                    indexCount,
                    getOpenGLIndexType(indexFormat),
                    indexByteOffset
            );
    }

    /*
     * The vertex array binding is saved once per pass (at its first draw), changed only when a draw
     * uses a different vertex array, and restored when the pass closes: one glGet per pass instead of
     * a query, a bind and a restoring bind on every draw.
     */
    private int vaoAtBegin = -1;
    private int boundVao;

    private void useVertexArray(int id) {
        if (vaoAtBegin < 0) {
            vaoAtBegin = backend.gl().glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
            boundVao = vaoAtBegin;
        }
        if (boundVao != id) {
            backend.gl().glBindVertexArray(id);
            boundVao = id;
        }
    }

    /** A vertex array was deleted: OpenGL unbinds it (and may reuse its name), so stop assuming it is bound. */
    void forgetVertexArray(int id) {
        if (boundVao == id) {
            boundVao = 0;
        }
        if (vaoAtBegin == id) {
            vaoAtBegin = 0;
        }
    }

    private void validateVertexBuffer(LwjglBuffer vertexBuffer) {

        if (!vertexBuffer.isValid()
                || vertexBuffer.getBackend() != backend) {

            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Vertex buffer is invalid or belongs to another backend."
            );
        }
    }

    private void validateDrawArguments(
            VertexArray vertexArray,
            PrimitiveTopology topology,
            int first,
            int count) {

        if (vertexArray == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex array cannot be null."
            );
        }

        if (topology == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Primitive topology cannot be null."
            );
        }

        if (!(vertexArray instanceof LwjglVertexArray lwjglVertexArray)
                || lwjglVertexArray.getBackend() != backend) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Vertex array belongs to another backend."
            );
        }

        if (!lwjglVertexArray.isValid()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Vertex array is no longer valid."
            );
        }

        if (first < 0 || count <= 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Draw offsets must be non-negative and counts must be positive."
            );
        }

        if (topology == PrimitiveTopology.LINES && count % 2 != 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Line drawing requires an even number of vertices or indices."
            );
        }

        if (topology == PrimitiveTopology.TRIANGLES && count % 3 != 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Triangle drawing requires a multiple of three vertices or indices."
            );
        }
    }

    private int getOpenGLTopology(PrimitiveTopology topology) {

        return switch (topology) {
            case POINTS -> GL11.GL_POINTS;
            case LINES -> GL11.GL_LINES;
            case TRIANGLES -> GL11.GL_TRIANGLES;
        };
    }

    private int getOpenGLIndexType(IndexFormat indexFormat) {

        return switch (indexFormat) {
            case UINT16 -> GL11.GL_UNSIGNED_SHORT;
            case UINT32 -> GL11.GL_UNSIGNED_INT;
        };
    }

    private int getOpenGLCullFace(CullState.Face face) {

        return switch (face) {
            case FRONT -> GL11.GL_FRONT;
            case BACK -> GL11.GL_BACK;
            case FRONT_AND_BACK -> GL11.GL_FRONT_AND_BACK;
        };
    }

    private int getOpenGLFrontFace(CullState.Winding winding) {

        return switch (winding) {
            case CLOCKWISE -> GL11.GL_CW;
            case COUNTER_CLOCKWISE -> GL11.GL_CCW;
        };
    }

    private int getOpenGLDepthComparison(
            DepthState.Comparison comparison) {

        return switch (comparison) {
            case NEVER -> GL11.GL_NEVER;
            case LESS -> GL11.GL_LESS;
            case EQUAL -> GL11.GL_EQUAL;
            case LESS_EQUAL -> GL11.GL_LEQUAL;
            case GREATER -> GL11.GL_GREATER;
            case NOT_EQUAL -> GL11.GL_NOTEQUAL;
            case GREATER_EQUAL -> GL11.GL_GEQUAL;
            case ALWAYS -> GL11.GL_ALWAYS;
        };
    }

    private int getOpenGLStencilComparison(
            StencilState.Comparison comparison) {

        return switch (comparison) {
            case NEVER -> GL11.GL_NEVER;
            case LESS -> GL11.GL_LESS;
            case EQUAL -> GL11.GL_EQUAL;
            case LESS_EQUAL -> GL11.GL_LEQUAL;
            case GREATER -> GL11.GL_GREATER;
            case NOT_EQUAL -> GL11.GL_NOTEQUAL;
            case GREATER_EQUAL -> GL11.GL_GEQUAL;
            case ALWAYS -> GL11.GL_ALWAYS;
        };
    }

    private int getOpenGLStencilOperation(
            StencilState.Operation operation) {

        return switch (operation) {
            case KEEP -> GL11.GL_KEEP;
            case ZERO -> GL11.GL_ZERO;
            case REPLACE -> GL11.GL_REPLACE;
            case INCREMENT_CLAMP -> GL11.GL_INCR;
            case DECREMENT_CLAMP -> GL11.GL_DECR;
            case INVERT -> GL11.GL_INVERT;
            case INCREMENT_WRAP -> GL14.GL_INCR_WRAP;
            case DECREMENT_WRAP -> GL14.GL_DECR_WRAP;
        };
    }

    private int getOpenGLBlendFactor(BlendState.Factor factor) {

        return switch (factor) {
            case ZERO -> GL11.GL_ZERO;
            case ONE -> GL11.GL_ONE;
            case SOURCE_COLOR -> GL11.GL_SRC_COLOR;
            case ONE_MINUS_SOURCE_COLOR -> GL11.GL_ONE_MINUS_SRC_COLOR;
            case DESTINATION_COLOR -> GL11.GL_DST_COLOR;
            case ONE_MINUS_DESTINATION_COLOR -> GL11.GL_ONE_MINUS_DST_COLOR;
            case SOURCE_ALPHA -> GL11.GL_SRC_ALPHA;
            case ONE_MINUS_SOURCE_ALPHA -> GL11.GL_ONE_MINUS_SRC_ALPHA;
            case DESTINATION_ALPHA -> GL11.GL_DST_ALPHA;
            case ONE_MINUS_DESTINATION_ALPHA -> GL11.GL_ONE_MINUS_DST_ALPHA;
            case SOURCE_ALPHA_SATURATE -> GL11.GL_SRC_ALPHA_SATURATE;
        };
    }

    private int getOpenGLBlendOperation(BlendState.Operation operation) {

        return switch (operation) {
            case ADD -> GL14.GL_FUNC_ADD;
            case SUBTRACT -> GL14.GL_FUNC_SUBTRACT;
            case REVERSE_SUBTRACT -> GL14.GL_FUNC_REVERSE_SUBTRACT;
            case MIN -> GL14.GL_MIN;
            case MAX -> GL14.GL_MAX;
        };
    }

    private void validateColor(float value) {

        if (!Float.isFinite(value)
                || value < 0.0f
                || value > 1.0f) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Clear color components must be finite values between 0.0 and 1.0."
            );
        }
    }

    private void validateDepth(float value) {

        if (!Float.isFinite(value)
                || value < 0.0f
                || value > 1.0f) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Depth clear value must be finite and between 0.0 and 1.0."
            );
        }
    }

    private void restoreScissorEnabled(boolean enabled) {

        if (enabled) {
            backend.gl().glEnable(GL11.GL_SCISSOR_TEST);
        } else {
            backend.gl().glDisable(GL11.GL_SCISSOR_TEST);
        }
    }

    private void ensureActive() {

        if (!active) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Render pass is no longer active."
            );
        }

        backend.assertActiveRenderPass(this);
    }

    /*
     * Runs an operation and then attempts every restoration action.
     *
     * If the operation fails, that exception remains primary.
     * Restoration failures are attached as suppressed exceptions.
     * Every restoration action is attempted even if an earlier one fails.
     */
    private void executeWithRestoration(
            Runnable operation,
            Runnable... restorations) {

        RuntimeException failure = null;

        try {
            operation.run();
        } catch (RuntimeException exception) {
            failure = exception;
        }

        for (Runnable restoration : restorations) {
            failure = attemptRestore(failure, restoration);
        }

        if (failure != null) {
            throw failure;
        }
    }

    /*
     * Attempts one restoration operation without preventing
     * the remaining restoration operations from running.
     *
     * The first failure is retained. Later failures are
     * attached to it as suppressed exceptions.
     */
    private RuntimeException attemptRestore(
            RuntimeException failure,
            Runnable restoration) {

        try {

            restoration.run();

        } catch (RuntimeException exception) {

            if (failure == null) {
                failure = exception;
            } else if (failure != exception) {
                failure.addSuppressed(exception);
            }
        }

        return failure;
    }

    /*
     * Restores every captured state component independently.
     */
    private RuntimeException restoreAllState(
            RuntimeException failure) {

        // Restore draw framebuffer binding.
        failure = attemptRestore(
                failure,
                () -> backend.gl().glBindFramebuffer(
                        GL30.GL_DRAW_FRAMEBUFFER,
                        previousDrawFramebuffer
                )
        );

        // Restore read framebuffer binding.
        failure = attemptRestore(
                failure,
                () -> backend.gl().glBindFramebuffer(
                        GL30.GL_READ_FRAMEBUFFER,
                        previousReadFramebuffer
                )
        );

        // Restore viewport.
        failure = attemptRestore(
                failure,
                () -> backend.gl().glViewport(
                        previousViewport[0],
                        previousViewport[1],
                        previousViewport[2],
                        previousViewport[3]
                )
        );

        // Restore scissor rectangle.
        failure = attemptRestore(
                failure,
                () -> backend.gl().glScissor(
                        previousScissorBox[0],
                        previousScissorBox[1],
                        previousScissorBox[2],
                        previousScissorBox[3]
                )
        );

        // Restore scissor enable state.
        failure = attemptRestore(
                failure,
                () -> restoreScissorEnabled(previousScissorEnabled)
        );

        // Restore RGB and alpha blend factors.
        failure = attemptRestore(
                failure,
                () -> backend.gl().glBlendFuncSeparate(
                        previousSourceRGB,
                        previousDestinationRGB,
                        previousSourceAlpha,
                        previousDestinationAlpha
                )
        );

        // Restore RGB and alpha blend equations.
        failure = attemptRestore(
                failure,
                () -> backend.gl().glBlendEquationSeparate(
                        previousBlendEquationRGB,
                        previousBlendEquationAlpha
                )
        );

        // Restore blend enable state.
        failure = attemptRestore(
                failure,
                () -> {
                    if (previousBlendEnabled) {
                        backend.gl().glEnable(GL11.GL_BLEND);
                    } else {
                        backend.gl().glDisable(GL11.GL_BLEND);
                    }
                }
        );

        // Restore depth comparison function.
        failure = attemptRestore(
                failure,
                () -> backend.gl().glDepthFunc(previousDepthFunction)
        );

        // Restore depth write mask.
        failure = attemptRestore(
                failure,
                () -> backend.gl().glDepthMask(previousDepthWriteEnabled)
        );

        // Restore depth-test enable state.
        failure = attemptRestore(
                failure,
                () -> {
                    if (previousDepthEnabled) {
                        backend.gl().glEnable(GL11.GL_DEPTH_TEST);
                    } else {
                        backend.gl().glDisable(GL11.GL_DEPTH_TEST);
                    }
                }
        );

        /*
         * Restore front-face stencil configuration.
         */
        failure = attemptRestore(
                failure,
                () -> backend.gl().glStencilFuncSeparate(
                        GL11.GL_FRONT,
                        previousStencilFunction,
                        previousStencilReference,
                        previousStencilValueMask
                )
        );

        failure = attemptRestore(
                failure,
                () -> backend.gl().glStencilMaskSeparate(
                        GL11.GL_FRONT,
                        previousStencilWriteMask
                )
        );

        failure = attemptRestore(
                failure,
                () -> backend.gl().glStencilOpSeparate(
                        GL11.GL_FRONT,
                        previousStencilFail,
                        previousStencilDepthFail,
                        previousStencilDepthPass
                )
        );

        /*
         * Restore back-face stencil configuration.
         */
        failure = attemptRestore(
                failure,
                () -> backend.gl().glStencilFuncSeparate(
                        GL11.GL_BACK,
                        previousStencilBackFunction,
                        previousStencilBackReference,
                        previousStencilBackValueMask
                )
        );

        failure = attemptRestore(
                failure,
                () -> backend.gl().glStencilMaskSeparate(
                        GL11.GL_BACK,
                        previousStencilBackWriteMask
                )
        );

        failure = attemptRestore(
                failure,
                () -> backend.gl().glStencilOpSeparate(
                        GL11.GL_BACK,
                        previousStencilBackFail,
                        previousStencilBackDepthFail,
                        previousStencilBackDepthPass
                )
        );

        // Restore stencil-test enable state.
        failure = attemptRestore(
                failure,
                () -> {
                    if (previousStencilEnabled) {
                        backend.gl().glEnable(GL11.GL_STENCIL_TEST);
                    } else {
                        backend.gl().glDisable(GL11.GL_STENCIL_TEST);
                    }
                }
        );

        // Restore cull-face selection.
        failure = attemptRestore(
                failure,
                () -> backend.gl().glCullFace(previousCullFace)
        );

        // Restore front-face winding.
        failure = attemptRestore(
                failure,
                () -> backend.gl().glFrontFace(previousFrontFace)
        );

        // Restore culling enable state.
        failure = attemptRestore(
                failure,
                () -> {
                    if (previousCullEnabled) {
                        backend.gl().glEnable(GL11.GL_CULL_FACE);
                    } else {
                        backend.gl().glDisable(GL11.GL_CULL_FACE);
                    }
                }
        );

        return failure;
    }

    /**
     * Returns whether the supplied texture is this pass's color
     * attachment. Texture identity is used because render-target
     * attachments are borrowed texture objects owned by the target.
     */
    boolean isColorAttachment(LwjglTexture texture) {

        return texture != null
                && target.getColorTexture() == texture;
    }

    @Override
    public boolean isActive() {
        return active;
    }

    @Override
    public void close() {

        if (!active) {
            return;
        }

        ensureActive();

        RuntimeException failure = null;
        if (vaoAtBegin >= 0 && boundVao != vaoAtBegin) {
            try {
                backend.gl().glBindVertexArray(vaoAtBegin);
            } catch (RuntimeException exception) {
                failure = exception;
            }
        }
        failure = restoreAllState(failure);

        // Mark the pass inactive even if restoration failed.
        active = false;

        // Always attempt to release the backend's active-pass
        // registration after attempting state restoration.
        try {

            backend.endRenderPass(this);

        } catch (RuntimeException exception) {

            if (failure == null) {
                failure = exception;
            } else if (failure != exception) {
                failure.addSuppressed(exception);
            }
        }

        if (failure != null) {
            throw failure;
        }
    }
}
