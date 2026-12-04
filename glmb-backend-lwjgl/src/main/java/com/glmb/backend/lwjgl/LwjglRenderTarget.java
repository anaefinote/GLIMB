
package com.glmb.backend.lwjgl;

import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureUsage;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

public final class LwjglRenderTarget implements RenderTarget {

    private final LwjglGraphicsBackend backend;
    private final RenderTargetDescriptor descriptor;

    private LwjglTexture colorTexture;

    private int framebufferId;
    private int depthStencilRenderbufferId;

    private boolean valid;

    LwjglRenderTarget(
            LwjglGraphicsBackend backend,
            RenderTargetDescriptor descriptor) {

        if (backend == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Render target backend cannot be null."
            );
        }

        if (descriptor == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Render target descriptor cannot be null."
            );
        }

        // RGBA8, RGBA16F and RGBA32F color attachments are supported.
        // LwjglTexture selects the matching storage format.

        this.backend = backend;
        this.descriptor = descriptor;

        create();
    }

    private void create() {

        backend.assertContextCurrent();

        int previousFramebuffer = backend.gl().glGetInteger(
                GL30.GL_FRAMEBUFFER_BINDING
        );

        int previousRenderbuffer = backend.gl().glGetInteger(
                GL30.GL_RENDERBUFFER_BINDING
        );

        int createdFramebuffer = 0;
        int createdDepthStencilRenderbuffer = 0;

        LwjglTexture createdColorTexture = null;
        RuntimeException failure = null;

        try {

            TextureDescriptor textureDescriptor =
                    new TextureDescriptor(
                            descriptor.getWidth(),
                            descriptor.getHeight(),
                            descriptor.getColorFormat(),
                            TextureUsage.SAMPLED_AND_RENDER_TARGET
                    );

            createdColorTexture =
                    LwjglTexture.createRenderTargetAttachment(
                            backend,
                            textureDescriptor
                    );

            createdFramebuffer = backend.gl().glGenFramebuffers();

            if (createdFramebuffer == 0) {
                throw new GraphicsException(
                        GraphicsError.RESOURCE_CREATION_FAILED,
                        "Failed to generate OpenGL framebuffer."
                );
            }

            backend.gl().glBindFramebuffer(
                    GL30.GL_FRAMEBUFFER,
                    createdFramebuffer
            );

            backend.gl().glFramebufferTexture2D(
                    GL30.GL_FRAMEBUFFER,
                    GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D,
                    createdColorTexture.getTextureId(),
                    0
            );

            boolean hasDepth = descriptor.hasDepthBuffer();
            boolean hasStencil = descriptor.hasStencilBuffer();

            if (hasDepth || hasStencil) {

                createdDepthStencilRenderbuffer =
                        backend.gl().glGenRenderbuffers();

                if (createdDepthStencilRenderbuffer == 0) {
                    throw new GraphicsException(
                            GraphicsError.RESOURCE_CREATION_FAILED,
                            "Failed to generate OpenGL depth/stencil renderbuffer."
                    );
                }

                backend.gl().glBindRenderbuffer(
                        GL30.GL_RENDERBUFFER,
                        createdDepthStencilRenderbuffer
                );

                int internalFormat;
                int attachment;

                if (hasDepth && hasStencil) {

                    internalFormat = GL30.GL_DEPTH24_STENCIL8;
                    attachment = GL30.GL_DEPTH_STENCIL_ATTACHMENT;

                } else if (hasDepth) {

                    internalFormat = GL30.GL_DEPTH_COMPONENT24;
                    attachment = GL30.GL_DEPTH_ATTACHMENT;

                } else {

                    internalFormat = GL30.GL_STENCIL_INDEX8;
                    attachment = GL30.GL_STENCIL_ATTACHMENT;
                }

                backend.gl().glRenderbufferStorage(
                        GL30.GL_RENDERBUFFER,
                        internalFormat,
                        descriptor.getWidth(),
                        descriptor.getHeight()
                );

                backend.gl().glFramebufferRenderbuffer(
                        GL30.GL_FRAMEBUFFER,
                        attachment,
                        GL30.GL_RENDERBUFFER,
                        createdDepthStencilRenderbuffer
                );
            }

            int status = backend.gl().glCheckFramebufferStatus(
                    GL30.GL_FRAMEBUFFER
            );

            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new GraphicsException(
                        GraphicsError.RESOURCE_CREATION_FAILED,
                        "OpenGL framebuffer is incomplete. Status: 0x"
                                + Integer.toHexString(status)
                );
            }

        } catch (RuntimeException exception) {

            failure = exception;
        }

        /*
         * Restore both bindings independently.
         */
        failure = attemptCleanup(
                failure,
                () -> backend.gl().glBindRenderbuffer(
                        GL30.GL_RENDERBUFFER,
                        previousRenderbuffer
                )
        );

        failure = attemptCleanup(
                failure,
                () -> backend.gl().glBindFramebuffer(
                        GL30.GL_FRAMEBUFFER,
                        previousFramebuffer
                )
        );

        /*
         * Publish only after allocation and state restoration
         * have completed successfully.
         */
        if (failure != null) {

            if (createdFramebuffer != 0) {

                int framebufferToDelete = createdFramebuffer;

                failure = attemptCleanup(
                        failure,
                        () -> backend.gl().glDeleteFramebuffers(
                                framebufferToDelete
                        )
                );
            }

            if (createdDepthStencilRenderbuffer != 0) {

                int renderbufferToDelete =
                        createdDepthStencilRenderbuffer;

                failure = attemptCleanup(
                        failure,
                        () -> backend.gl().glDeleteRenderbuffers(
                                renderbufferToDelete
                        )
                );
            }

            if (createdColorTexture != null) {

                LwjglTexture textureToRelease = createdColorTexture;

                failure = attemptCleanup(
                        failure,
                        textureToRelease::releaseFromRenderTarget
                );
            }

            throw failure;
        }

        framebufferId = createdFramebuffer;
        depthStencilRenderbufferId =
                createdDepthStencilRenderbuffer;
        colorTexture = createdColorTexture;
        valid = true;
    }

    private static RuntimeException attemptCleanup(
            RuntimeException primary,
            Runnable cleanup) {

        try {

            cleanup.run();

        } catch (RuntimeException cleanupFailure) {

            return appendFailure(primary, cleanupFailure);
        }

        return primary;
    }

    private static RuntimeException appendFailure(
            RuntimeException primary,
            RuntimeException additional) {

        if (primary == null) {
            return additional;
        }

        if (primary != additional) {
            primary.addSuppressed(additional);
        }

        return primary;
    }

    private void clearPreviousErrors() {

        for (int i = 0; i < 16; i++) {

            if (backend.gl().glGetError() == GL11.GL_NO_ERROR) {
                return;
            }
        }
    }

    private void checkDeletionError(String resourceName) {

        int error = backend.gl().glGetError();

        if (error != GL11.GL_NO_ERROR) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "OpenGL failed to delete "
                            + resourceName
                            + ". Error code: 0x"
                            + Integer.toHexString(error)
            );
        }
    }

    private void deleteFramebuffer(int id) {

        clearPreviousErrors();

        backend.gl().glDeleteFramebuffers(id);

        checkDeletionError("framebuffer");
    }

    private void deleteRenderbuffer(int id) {

        clearPreviousErrors();

        backend.gl().glDeleteRenderbuffers(id);

        checkDeletionError("renderbuffer");
    }

    @Override
    public RenderTargetDescriptor getDescriptor() {
        return descriptor;
    }

    @Override
    public Texture getColorTexture() {

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Render target is not valid."
            );
        }

        return colorTexture;
    }

    @Override
    public RenderPass beginPass() {

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot begin a pass on an invalid render target."
            );
        }

        return backend.beginRenderPass(this);
    }

    @Override
    public boolean isValid() {
        return valid;
    }

    /**
     * Reads one pixel as 8-bit RGBA values (0-255).
     */
    int[] readPixel(int x, int y) {
        return readPixelData(
                x,
                y,
                1,
                1,
                GL11.GL_UNSIGNED_BYTE,
                4,
                pixel -> new int[] {
                        pixel.get(0) & 0xFF,
                        pixel.get(1) & 0xFF,
                        pixel.get(2) & 0xFF,
                        pixel.get(3) & 0xFF
                }
        );
    }

    /**
     * Reads one pixel as floating-point RGBA values.
     * Float targets return their stored values unclamped.
     */
    float[] readPixelFloat(int x, int y) {
        return readPixelData(
                x,
                y,
                1,
                1,
                GL11.GL_FLOAT,
                4 * Float.BYTES,
                pixel -> new float[] {
                        pixel.getFloat(0),
                        pixel.getFloat(4),
                        pixel.getFloat(8),
                        pixel.getFloat(12)
                }
        );
    }

    /**
     * Reads the whole target as floating-point RGBA, in one call.
     * Returns width * height * 4 floats, rows bottom first (OpenGL order).
     */
    float[] readPixelsFloat() {
        int w = descriptor.getWidth();
        int h = descriptor.getHeight();
        return readPixelData(
                0,
                0,
                w,
                h,
                GL11.GL_FLOAT,
                w * h * 4 * Float.BYTES,
                pixels -> {
                    float[] out = new float[w * h * 4];
                    pixels.asFloatBuffer().get(out);
                    return out;
                }
        );
    }

    /**
     * Reads the whole target as 8-bit RGBA, in one call.
     * Returns width * height * 4 bytes, rows bottom first (OpenGL order).
     */
    byte[] readPixelsRGBA8() {
        int w = descriptor.getWidth();
        int h = descriptor.getHeight();
        return readPixelData(
                0,
                0,
                w,
                h,
                GL11.GL_UNSIGNED_BYTE,
                w * h * 4,
                pixels -> {
                    byte[] out = new byte[w * h * 4];
                    pixels.get(out);
                    return out;
                }
        );
    }

    private <T> T readPixelData(
            int x,
            int y,
            int width,
            int height,
            int glType,
            int byteCount,
            java.util.function.Function<ByteBuffer, T> decoder) {

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot read pixels from an invalid render target."
            );
        }

        if (x < 0 || width < 1 || x + width > descriptor.getWidth()
                || y < 0 || height < 1 || y + height > descriptor.getHeight()) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Pixel coordinates are outside the render target."
            );
        }

        int previousReadFramebuffer = backend.gl().glGetInteger(
                GL30.GL_READ_FRAMEBUFFER_BINDING
        );

        int previousPackAlignment = backend.gl().glGetInteger(
                GL11.GL_PACK_ALIGNMENT
        );

        int previousTargetReadBuffer = 0;

        boolean targetFramebufferBound = false;
        boolean targetReadBufferCaptured = false;

        T result = null;
        RuntimeException failure = null;

        try {

            // Heap-backed direct buffer: a whole target is far larger than the LWJGL stack.
            ByteBuffer pixel = org.lwjgl.BufferUtils.createByteBuffer(byteCount);

            backend.gl().glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    framebufferId
            );

            targetFramebufferBound = true;

            /*
             * GL_READ_BUFFER is framebuffer-associated state.
             * Save the target's existing selection so that reading
             * a pixel does not leave the target modified.
             */
            previousTargetReadBuffer = backend.gl().glGetInteger(
                    GL11.GL_READ_BUFFER
            );

            targetReadBufferCaptured = true;

            backend.gl().glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);

            backend.gl().glPixelStorei(
                    GL11.GL_PACK_ALIGNMENT,
                    1
            );

            backend.gl().glReadPixels(
                    x,
                    y,
                    width,
                    height,
                    GL11.GL_RGBA,
                    glType,
                    pixel
            );

            result = decoder.apply(pixel);

        } catch (RuntimeException exception) {

            failure = exception;
        }

        /*
         * Restore the target's read-buffer selection while
         * the target framebuffer is still bound.
         */
        if (targetFramebufferBound && targetReadBufferCaptured) {

            int readBufferToRestore = previousTargetReadBuffer;

            failure = attemptCleanup(
                    failure,
                    () -> backend.gl().glReadBuffer(readBufferToRestore)
            );
        }

        /*
         * Restore framebuffer binding and pack alignment
         * independently. Either restoration must still be
         * attempted if the other one fails.
         */
        failure = attemptCleanup(
                failure,
                () -> backend.gl().glBindFramebuffer(
                        GL30.GL_READ_FRAMEBUFFER,
                        previousReadFramebuffer
                )
        );

        failure = attemptCleanup(
                failure,
                () -> backend.gl().glPixelStorei(
                        GL11.GL_PACK_ALIGNMENT,
                        previousPackAlignment
                )
        );

        if (failure != null) {
            throw failure;
        }

        return result;
    }

    int getFramebufferId() {

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Render target is not valid."
            );
        }

        backend.assertContextCurrent();

        return framebufferId;
    }

    /**
     * Returns the shared depth/stencil renderbuffer.
     *
     * @throws GraphicsException if the target has no depth attachment
     */
    int getDepthRenderbufferId() {

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Render target is not valid."
            );
        }

        if (!descriptor.hasDepthBuffer()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Render target does not have a depth buffer."
            );
        }

        backend.assertContextCurrent();

        return depthStencilRenderbufferId;
    }

    /**
     * Returns the shared depth/stencil renderbuffer.
     *
     * @throws GraphicsException if the target has no stencil attachment
     */
    int getStencilRenderbufferId() {

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Render target is not valid."
            );
        }

        if (!descriptor.hasStencilBuffer()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Render target does not have a stencil buffer."
            );
        }

        backend.assertContextCurrent();

        return depthStencilRenderbufferId;
    }

    LwjglGraphicsBackend getBackend() {
        return backend;
    }

    @Override
    public void close() {

        if (framebufferId == 0
                && depthStencilRenderbufferId == 0
                && colorTexture == null) {
            return;
        }

        backend.assertContextCurrent();
        backend.assertCanCloseRenderTarget(this);

        /*
         * Once closure starts, the target is no longer usable.
         * Any failed resource release remains referenced so that
         * a later close() can retry it.
         */
        valid = false;

        RuntimeException failure = null;

        if (framebufferId != 0) {

            int idToDelete = framebufferId;

            try {

                deleteFramebuffer(idToDelete);
                framebufferId = 0;

            } catch (RuntimeException exception) {

                failure = appendFailure(failure, exception);
            }
        }

        if (depthStencilRenderbufferId != 0) {

            int idToDelete = depthStencilRenderbufferId;

            try {

                deleteRenderbuffer(idToDelete);
                depthStencilRenderbufferId = 0;

            } catch (RuntimeException exception) {

                failure = appendFailure(failure, exception);
            }
        }

        if (colorTexture != null) {

            try {

                colorTexture.releaseFromRenderTarget();
                colorTexture = null;

            } catch (RuntimeException exception) {

                failure = appendFailure(failure, exception);
            }
        }

        /*
         * Keep the target registered while any owned resource
         * remains, so backend shutdown cannot overlook it.
         */
        if (framebufferId == 0
                && depthStencilRenderbufferId == 0
                && colorTexture == null) {

            backend.unregisterRenderTarget(this);
        }

        if (failure != null) {
            throw failure;
        }
    }
}
