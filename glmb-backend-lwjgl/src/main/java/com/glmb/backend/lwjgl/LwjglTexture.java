
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;

import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureUsage;
import com.glmb.core.TextureFilter;
import com.glmb.core.TextureSamplerDescriptor;
import com.glmb.core.TextureWrap;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

public final class LwjglTexture implements Texture {

    private static final int MAX_ERROR_DRAIN_ATTEMPTS = 16;

    enum FailurePoint {
        AFTER_GENERATION,
        AFTER_BINDING,
        AFTER_STORAGE_ALLOCATION,
        BEFORE_UPLOAD,
        BEFORE_DELETE
    }

    private static volatile FailurePoint failurePoint;

    private final LwjglGraphicsBackend backend;
    private final TextureDescriptor descriptor;
    private final boolean backendTracked;
    private final boolean renderTargetAttachment;

    private int textureId;
    private boolean valid;
    private boolean mipmapsGenerated;

    private TextureSamplerDescriptor samplerDescriptor =
            new TextureSamplerDescriptor(
                    TextureFilter.LINEAR,
                    TextureFilter.LINEAR,
                    TextureWrap.CLAMP_TO_EDGE,
                    TextureWrap.CLAMP_TO_EDGE
            );

    static void setFailurePoint(FailurePoint point) {
        failurePoint = point;
    }

    private static void checkFailurePoint(FailurePoint point) {
        if (failurePoint == point) {
            failurePoint = null;
            throw new GraphicsException(
                    GraphicsError.RESOURCE_CREATION_FAILED,
                    "Injected texture failure at " + point
            );
        }
    }

    LwjglTexture(
            LwjglGraphicsBackend backend,
            TextureDescriptor descriptor) {
        this(backend, descriptor, false, true);
    }

    static LwjglTexture createRenderTargetAttachment(
            LwjglGraphicsBackend backend,
            TextureDescriptor descriptor) {
        return new LwjglTexture(
                backend,
                descriptor,
                true,
                false
        );
    }

    private LwjglTexture(
            LwjglGraphicsBackend backend,
            TextureDescriptor descriptor,
            boolean renderTargetAttachment,
            boolean backendTracked) {

        if (backend == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Texture backend cannot be null."
            );
        }

        if (descriptor == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Texture descriptor cannot be null."
            );
        }

        // RGBA8, RGBA16F, RGBA32F, R11F_G11F_B10F and RGBA8UI are supported.
        // The format-specific storage and upload details are
        // selected by the helper methods below.

        if (renderTargetAttachment) {
            if (descriptor.getUsage() != TextureUsage.RENDER_TARGET
                    && descriptor.getUsage()
                    != TextureUsage.SAMPLED_AND_RENDER_TARGET) {
                throw new GraphicsException(
                        GraphicsError.INVALID_ARGUMENT,
                        "Framebuffer attachment texture must use "
                                + "RENDER_TARGET or "
                                + "SAMPLED_AND_RENDER_TARGET usage."
                );
            }
        } else if (descriptor.getUsage() != TextureUsage.SAMPLED) {
            throw new GraphicsException(
                    GraphicsError.UNSUPPORTED_FEATURE,
                    "LWJGL backend currently supports public "
                            + "SAMPLED texture creation only."
            );
        }

        this.backend = backend;
        this.descriptor = descriptor;
        this.renderTargetAttachment = renderTargetAttachment;
        this.backendTracked = backendTracked;

        if (descriptor.getFormat() == TextureFormat.RGBA8UI) {
            // integer textures are incomplete (read as zero) with LINEAR filtering
            samplerDescriptor = new TextureSamplerDescriptor(
                    TextureFilter.NEAREST,
                    TextureFilter.NEAREST,
                    TextureWrap.CLAMP_TO_EDGE,
                    TextureWrap.CLAMP_TO_EDGE
            );
        }

        create();
    }

    private int getBytesPerPixel() {
        return switch (descriptor.getFormat()) {
            case RGBA8 -> 4;
            case RGBA16F -> 8;
            case RGBA32F -> 16;
            case R11F_G11F_B10F -> 12;          // uploaded as RGB 32-bit floats
            case RGBA8UI -> 4;
        };
    }

    private int getGlInternalFormat() {
        return switch (descriptor.getFormat()) {
            case RGBA8 -> GL11.GL_RGBA8;
            case RGBA16F -> GL30.GL_RGBA16F;
            case RGBA32F -> GL30.GL_RGBA32F;
            case R11F_G11F_B10F -> GL30.GL_R11F_G11F_B10F;
            case RGBA8UI -> GL30.GL_RGBA8UI;
        };
    }

    private int getGlUploadType() {
        return switch (descriptor.getFormat()) {
            case RGBA8 -> GL11.GL_UNSIGNED_BYTE;
            case RGBA16F -> GL30.GL_HALF_FLOAT;
            case RGBA32F -> GL11.GL_FLOAT;
            case R11F_G11F_B10F -> GL11.GL_FLOAT;
            case RGBA8UI -> GL11.GL_UNSIGNED_BYTE;
        };
    }

    /** RGB for the packed float format, RGBA_INTEGER for RGBA8UI (both valid on desktop GL and OpenGL ES 3.0), RGBA for the rest. */
    private int getGlUploadFormat() {
        return switch (descriptor.getFormat()) {
            case R11F_G11F_B10F -> GL11.GL_RGB;
            case RGBA8UI -> GL30.GL_RGBA_INTEGER;
            default -> GL11.GL_RGBA;
        };
    }

    private void create() {

        backend.assertContextCurrent();

        int previousBinding = backend.gl().glGetInteger(
                GL11.GL_TEXTURE_BINDING_2D
        );

        int createdTexture = 0;
        Throwable failure = null;

        try {
            drainErrors();

            createdTexture = backend.gl().glGenTextures();

            checkGlErrors(
                    GraphicsError.RESOURCE_CREATION_FAILED,
                    "OpenGL texture generation failed."
            );

            if (createdTexture == 0) {
                throw new GraphicsException(
                        GraphicsError.RESOURCE_CREATION_FAILED,
                        "Failed to generate OpenGL texture."
                );
            }

            checkFailurePoint(FailurePoint.AFTER_GENERATION);

            backend.gl().glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    createdTexture
            );

            checkGlErrors(
                    GraphicsError.RESOURCE_CREATION_FAILED,
                    "OpenGL texture binding failed during creation."
            );

            checkFailurePoint(FailurePoint.AFTER_BINDING);

            applySamplerParameters(samplerDescriptor);

            backend.gl().glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    getGlInternalFormat(),
                    descriptor.getWidth(),
                    descriptor.getHeight(),
                    0,
                    getGlUploadFormat(),
                    getGlUploadType(),
                    0L
            );

            checkGlErrors(
                    GraphicsError.RESOURCE_CREATION_FAILED,
                    "OpenGL texture allocation failed."
            );

            checkFailurePoint(
                    FailurePoint.AFTER_STORAGE_ALLOCATION
            );

        } catch (RuntimeException | Error exception) {
            failure = exception;
        }

        boolean allocationSucceeded = failure == null;

        if (!allocationSucceeded && createdTexture != 0) {
            final int textureToDelete = createdTexture;

            failure = attemptGlCleanup(
                    failure,
                    () -> backend.gl().glDeleteTextures(textureToDelete),
                    "Failed to delete an unpublished OpenGL texture."
            );
        }

        failure = attemptGlCleanup(
                failure,
                () -> backend.gl().glBindTexture(
                        GL11.GL_TEXTURE_2D,
                        previousBinding
                ),
                "Failed to restore the previous texture binding."
        );

        if (allocationSucceeded && failure != null
                && createdTexture != 0) {

            final int textureToDelete = createdTexture;

            failure = attemptGlCleanup(
                    failure,
                    () -> backend.gl().glDeleteTextures(textureToDelete),
                    "Failed to delete a texture after restoration failure."
            );

            failure = attemptGlCleanup(
                    failure,
                    () -> backend.gl().glBindTexture(
                            GL11.GL_TEXTURE_2D,
                            previousBinding
                    ),
                    "Failed to retry texture binding restoration."
            );
        }

        if (failure != null) {
            throwFailure(failure);
        }

        textureId = createdTexture;
        valid = true;
    }

    @Override
    public TextureDescriptor getDescriptor() {
        return descriptor;
    }

    @Override
    public boolean isValid() {
        return valid;
    }

    @Override
    public void setSampler(TextureSamplerDescriptor sampler) {

        if (sampler == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Texture sampler descriptor cannot be null."
            );
        }

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot configure an invalid texture."
            );
        }

        if (sampler.getMinificationFilter().requiresMipmaps()
                && !mipmapsGenerated) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Mipmap filtering requires generated mipmaps. "
                            + "Call generateMipmaps() after uploading texture data."
            );
        }

        int previousBinding = backend.gl().glGetInteger(
                GL11.GL_TEXTURE_BINDING_2D
        );

        int oldMinFilter = 0;
        int oldMagFilter = 0;
        int oldWrapS = 0;
        int oldWrapT = 0;
        boolean parametersCaptured = false;
        Throwable failure = null;

        try {
            drainErrors();

            backend.gl().glBindTexture(GL11.GL_TEXTURE_2D, textureId);
            checkGlErrors(
                    GraphicsError.INTERNAL_ERROR,
                    "Failed to bind texture for sampler configuration."
            );

            oldMinFilter = backend.gl().glGetTexParameteri(
                    GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER);
            oldMagFilter = backend.gl().glGetTexParameteri(
                    GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER);
            oldWrapS = backend.gl().glGetTexParameteri(
                    GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S);
            oldWrapT = backend.gl().glGetTexParameteri(
                    GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T);
            parametersCaptured = true;

            applySamplerParameters(sampler);

            checkGlErrors(
                    GraphicsError.INTERNAL_ERROR,
                    "OpenGL texture sampler configuration failed."
            );

        } catch (RuntimeException | Error exception) {
            failure = exception;
        }

        if (failure != null && parametersCaptured) {
            final int restoreMin = oldMinFilter;
            final int restoreMag = oldMagFilter;
            final int restoreS = oldWrapS;
            final int restoreT = oldWrapT;

            failure = attemptGlCleanup(
                    failure,
                    () -> {
                        backend.gl().glBindTexture(GL11.GL_TEXTURE_2D, textureId);
                        backend.gl().glTexParameteri(
                                GL11.GL_TEXTURE_2D,
                                GL11.GL_TEXTURE_MIN_FILTER,
                                restoreMin
                        );
                        backend.gl().glTexParameteri(
                                GL11.GL_TEXTURE_2D,
                                GL11.GL_TEXTURE_MAG_FILTER,
                                restoreMag
                        );
                        backend.gl().glTexParameteri(
                                GL11.GL_TEXTURE_2D,
                                GL11.GL_TEXTURE_WRAP_S,
                                restoreS
                        );
                        backend.gl().glTexParameteri(
                                GL11.GL_TEXTURE_2D,
                                GL11.GL_TEXTURE_WRAP_T,
                                restoreT
                        );
                    },
                    "Failed to roll back texture sampler configuration."
            );
        }

        failure = attemptGlCleanup(
                failure,
                () -> backend.gl().glBindTexture(
                        GL11.GL_TEXTURE_2D,
                        previousBinding
                ),
                "Failed to restore texture binding after sampler configuration."
        );

        if (failure != null) {
            throwFailure(failure);
        }

        samplerDescriptor = sampler;
    }

    @Override
    public void generateMipmaps() {

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot generate mipmaps for an invalid texture."
            );
        }

        int previousBinding = backend.gl().glGetInteger(
                GL11.GL_TEXTURE_BINDING_2D
        );

        Throwable failure = null;
        boolean generationSucceeded = false;

        try {
            drainErrors();

            backend.gl().glBindTexture(GL11.GL_TEXTURE_2D, textureId);
            checkGlErrors(
                    GraphicsError.INTERNAL_ERROR,
                    "Failed to bind texture for mipmap generation."
            );

            backend.gl().glGenerateMipmap(GL11.GL_TEXTURE_2D);

            checkGlErrors(
                    GraphicsError.INTERNAL_ERROR,
                    "OpenGL mipmap generation failed."
            );

            generationSucceeded = true;

        } catch (RuntimeException | Error exception) {
            failure = exception;
        }

        failure = attemptGlCleanup(
                failure,
                () -> backend.gl().glBindTexture(
                        GL11.GL_TEXTURE_2D,
                        previousBinding
                ),
                "Failed to restore texture binding after mipmap generation."
        );

        if (generationSucceeded) {
            mipmapsGenerated = true;
        }

        if (failure != null) {
            throwFailure(failure);
        }
    }

    private void applySamplerParameters(
            TextureSamplerDescriptor sampler) {

        backend.gl().glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_MIN_FILTER,
                toGlMinificationFilter(sampler.getMinificationFilter())
        );

        backend.gl().glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_MAG_FILTER,
                toGlMagnificationFilter(sampler.getMagnificationFilter())
        );

        backend.gl().glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_WRAP_S,
                toGlWrap(sampler.getWrapS())
        );

        backend.gl().glTexParameteri(
                GL11.GL_TEXTURE_2D,
                GL11.GL_TEXTURE_WRAP_T,
                toGlWrap(sampler.getWrapT())
        );
    }

    private static int toGlMinificationFilter(TextureFilter filter) {
        return switch (filter) {
            case NEAREST -> GL11.GL_NEAREST;
            case LINEAR -> GL11.GL_LINEAR;
            case NEAREST_MIPMAP_NEAREST -> GL11.GL_NEAREST_MIPMAP_NEAREST;
            case LINEAR_MIPMAP_NEAREST -> GL11.GL_LINEAR_MIPMAP_NEAREST;
            case NEAREST_MIPMAP_LINEAR -> GL11.GL_NEAREST_MIPMAP_LINEAR;
            case LINEAR_MIPMAP_LINEAR -> GL11.GL_LINEAR_MIPMAP_LINEAR;
        };
    }

    private static int toGlMagnificationFilter(TextureFilter filter) {
        return switch (filter) {
            case NEAREST -> GL11.GL_NEAREST;
            case LINEAR -> GL11.GL_LINEAR;
            default -> throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Magnification filtering supports NEAREST or LINEAR only."
            );
        };
    }

    private static int toGlWrap(TextureWrap wrap) {
        return switch (wrap) {
            case REPEAT -> GL11.GL_REPEAT;
            case MIRRORED_REPEAT -> GL14.GL_MIRRORED_REPEAT;
            case CLAMP_TO_EDGE -> GL12.GL_CLAMP_TO_EDGE;
        };
    }

    @Override
    public void upload(ByteBuffer pixelData) {

        if (pixelData == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Texture pixel data cannot be null."
            );
        }

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot upload data to an invalid texture."
            );
        }

        long expectedSize =
                (long) descriptor.getWidth()
                        * descriptor.getHeight()
                        * getBytesPerPixel();

        if (expectedSize > Integer.MAX_VALUE) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Texture pixel data exceeds the supported "
                            + "ByteBuffer capacity."
            );
        }

        if (pixelData.remaining() != (int) expectedSize) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Incorrect texture pixel data size. Expected "
                            + expectedSize + " bytes but received "
                            + pixelData.remaining() + " bytes."
            );
        }

        int previousBinding = backend.gl().glGetInteger(
                GL11.GL_TEXTURE_BINDING_2D
        );

        ByteBuffer uploadData = pixelData.duplicate();
        ByteBuffer temporaryBuffer = null;

        Throwable failure = null;

        try {
            drainErrors();

            if (!uploadData.isDirect()) {
                try {
                    temporaryBuffer = MemoryUtil.memAlloc(
                            (int) expectedSize
                    );
                } catch (OutOfMemoryError allocationFailure) {
                    throw new GraphicsException(
                            GraphicsError.OUT_OF_MEMORY,
                            "Unable to allocate temporary native "
                                    + "memory for texture upload.",
                            allocationFailure
                    );
                }

                temporaryBuffer.put(uploadData);
                temporaryBuffer.flip();

                uploadData = temporaryBuffer;
            }

            backend.gl().glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    textureId
            );

            checkGlErrors(
                    GraphicsError.INTERNAL_ERROR,
                    "Failed to bind texture for upload."
            );

            checkFailurePoint(FailurePoint.BEFORE_UPLOAD);

            backend.gl().glTexSubImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    0,
                    0,
                    descriptor.getWidth(),
                    descriptor.getHeight(),
                    getGlUploadFormat(),
                    getGlUploadType(),
                    uploadData
            );

            checkGlErrors(
                    GraphicsError.RESOURCE_CREATION_FAILED,
                    "OpenGL texture upload failed."
            );

        } catch (RuntimeException | Error exception) {
            failure = exception;
        }

        failure = attemptGlCleanup(
                failure,
                () -> backend.gl().glBindTexture(
                        GL11.GL_TEXTURE_2D,
                        previousBinding
                ),
                "Failed to restore texture binding after upload."
        );

        if (temporaryBuffer != null) {
            final ByteBuffer bufferToFree = temporaryBuffer;

            failure = attemptCleanup(
                    failure,
                    () -> MemoryUtil.memFree(bufferToFree)
            );
        }

        if (failure != null) {
            throwFailure(failure);
        }

        mipmapsGenerated = false;
    }

    private void drainErrors() {

        int firstError = GL11.GL_NO_ERROR;
        int attempts = 0;

        while (attempts < MAX_ERROR_DRAIN_ATTEMPTS) {
            int error = backend.gl().glGetError();

            if (error == GL11.GL_NO_ERROR) {
                break;
            }

            if (firstError == GL11.GL_NO_ERROR) {
                firstError = error;
            }

            attempts++;
        }

        if (firstError != GL11.GL_NO_ERROR) {
            throw new GraphicsException(
                    GraphicsError.INTERNAL_ERROR,
                    "Pre-existing OpenGL error detected before "
                            + "texture operation. First error code: "
                            + firstError
                            + (attempts == MAX_ERROR_DRAIN_ATTEMPTS
                            ? ". Error drain limit reached."
                            : ".")
            );
        }
    }

    private void checkGlErrors(
            GraphicsError errorType,
            String message) {

        int firstError = GL11.GL_NO_ERROR;
        int attempts = 0;

        while (attempts < MAX_ERROR_DRAIN_ATTEMPTS) {
            int error = backend.gl().glGetError();

            if (error == GL11.GL_NO_ERROR) {
                break;
            }

            if (firstError == GL11.GL_NO_ERROR) {
                firstError = error;
            }

            attempts++;
        }

        if (firstError != GL11.GL_NO_ERROR) {
            throw new GraphicsException(
                    errorType,
                    message + " First OpenGL error code: "
                            + firstError
                            + (attempts == MAX_ERROR_DRAIN_ATTEMPTS
                            ? ". Error drain limit reached."
                            : ".")
            );
        }
    }

    private Throwable attemptGlCleanup(
            Throwable primary,
            Runnable cleanup,
            String errorMessage) {

        primary = attemptCleanup(primary, cleanup);

        try {
            checkGlErrors(
                    GraphicsError.INTERNAL_ERROR,
                    errorMessage
            );
        } catch (RuntimeException | Error checkFailure) {
            primary = combineFailures(primary, checkFailure);
        }

        return primary;
    }

    private static Throwable attemptCleanup(
            Throwable primary,
            Runnable cleanup) {

        try {
            cleanup.run();
        } catch (RuntimeException | Error cleanupFailure) {
            primary = combineFailures(primary, cleanupFailure);
        }

        return primary;
    }

    private static Throwable combineFailures(
            Throwable primary,
            Throwable additional) {

        if (primary == null) {
            return additional;
        }

        if (primary != additional) {
            primary.addSuppressed(additional);
        }

        return primary;
    }

    private static void throwFailure(Throwable failure) {

        if (failure instanceof RuntimeException runtimeException) {
            throw runtimeException;
        }

        if (failure instanceof Error error) {
            throw error;
        }

        throw new IllegalStateException(
                "Unexpected texture operation failure.",
                failure
        );
    }

    LwjglGraphicsBackend getBackend() {
        return backend;
    }

    int getTextureId() {

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Texture is not valid."
            );
        }

        backend.assertContextCurrent();

        return textureId;
    }

    void releaseFromRenderTarget() {

        if (!renderTargetAttachment) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Only render-target attachment textures can be "
                            + "released through a render target."
            );
        }

        release();
    }

    @Override
    public void close() {

        if (renderTargetAttachment) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "A render-target attachment is owned by its "
                            + "render target and cannot be closed directly."
            );
        }

        release();
    }

    private void release() {

        if (!valid) {
            return;
        }

        backend.assertContextCurrent();

        drainErrors();

        checkFailurePoint(FailurePoint.BEFORE_DELETE);

        backend.gl().glDeleteTextures(textureId);

        checkGlErrors(
                GraphicsError.INTERNAL_ERROR,
                "OpenGL texture deletion failed."
        );

        textureId = 0;
        valid = false;

        if (backendTracked) {
            backend.unregisterTexture(this);
        }
    }
}
