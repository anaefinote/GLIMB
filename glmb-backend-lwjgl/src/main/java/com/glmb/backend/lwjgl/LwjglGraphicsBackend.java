
package com.glmb.backend.lwjgl;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.GPUBuffer;
import com.glmb.core.GraphicsBackend;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.GraphicsFeature;
import com.glmb.core.GraphicsSupport;
import com.glmb.core.GLMBCapabilities;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;

import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.glfw.GLFW.*;

public final class LwjglGraphicsBackend implements GraphicsBackend {

    enum InitializationFailurePoint {
        AFTER_GLFW_INIT,
        AFTER_WINDOW_CREATION,
        AFTER_CONTEXT_CURRENT,
        AFTER_GL_CAPABILITIES,
        AFTER_CAPABILITY_DETECTION
    }

    private static final int WINDOW_WIDTH = 800;
    private static final int WINDOW_HEIGHT = 600;

    private static final int GL20_GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS =
            0x8B4D;

    private long windowHandle;

    private boolean glfwInitialized;
    private boolean initialized;

    private Thread contextThread;

    /**
     * OpenGL entry points used by every backend class.
     * Desktop OpenGL 3.3 core today; an OpenGL ES implementation
     * can be supplied without changing the backend logic.
     */
    private final GLFunctions gl = new DesktopGLFunctions();

    GLFunctions gl() {
        return gl;
    }

    private GLFWErrorCallback errorCallback;
    private GLFWErrorCallback previousErrorCallback;

    private GLMBCapabilities capabilities;

    private String gpuVendor;
    private String gpuRenderer;
    private String openGLVersion;

    private InitializationFailurePoint initializationFailurePoint;

    private final Set<LwjglTexture> textures =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private final Set<LwjglRenderTarget> renderTargets =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private final Set<LwjglShaderProgram> shaderPrograms =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private final Set<LwjglBuffer> buffers =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private final Set<LwjglVertexArray> vertexArrays =
            Collections.newSetFromMap(new IdentityHashMap<>());

    private LwjglRenderPass activeRenderPass;

    void setInitializationFailurePoint(
            InitializationFailurePoint failurePoint) {
        initializationFailurePoint = failurePoint;
    }

    private void checkInitializationFailurePoint(
            InitializationFailurePoint point) {

        if (initializationFailurePoint == point) {
            throw new IllegalStateException(
                    "INJECTED_INITIALIZATION_FAILURE:" + point
            );
        }
    }

    @Override
    public String getName() {
        return "GLMB LWJGL 3 Backend";
    }

    @Override
    public void initialize() {

        if (initialized
                || glfwInitialized
                || errorCallback != null
                || previousErrorCallback != null
                || windowHandle != MemoryUtil.NULL) {

            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "GLMB backend is already initialized or requires cleanup."
            );
        }

        try {
            errorCallback =
                    GLFWErrorCallback.createPrint(System.err);

            previousErrorCallback =
                    glfwSetErrorCallback(errorCallback);

            if (!glfwInit()) {
                throw new GraphicsException(
                        GraphicsError.INITIALIZATION_FAILED,
                        "Unable to initialize GLFW."
                );
            }

            glfwInitialized = true;

            checkInitializationFailurePoint(
                    InitializationFailurePoint.AFTER_GLFW_INIT
            );

            glfwDefaultWindowHints();

            glfwWindowHint(GLFW_VISIBLE, GLFW_TRUE);
            glfwWindowHint(GLFW_RESIZABLE, GLFW_TRUE);

            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);

            glfwWindowHint(
                    GLFW_OPENGL_PROFILE,
                    GLFW_OPENGL_CORE_PROFILE
            );

            windowHandle = glfwCreateWindow(
                    WINDOW_WIDTH,
                    WINDOW_HEIGHT,
                    "GLMB LWJGL Backend",
                    MemoryUtil.NULL,
                    MemoryUtil.NULL
            );

            if (windowHandle == MemoryUtil.NULL) {
                throw new GraphicsException(
                        GraphicsError.INITIALIZATION_FAILED,
                        "Failed to create GLFW window."
                );
            }

            checkInitializationFailurePoint(
                    InitializationFailurePoint.AFTER_WINDOW_CREATION
            );

            glfwMakeContextCurrent(windowHandle);

            contextThread = Thread.currentThread();

            checkInitializationFailurePoint(
                    InitializationFailurePoint.AFTER_CONTEXT_CURRENT
            );

            glfwSwapInterval(1);

            GL.createCapabilities();

            checkInitializationFailurePoint(
                    InitializationFailurePoint.AFTER_GL_CAPABILITIES
            );

            gpuVendor = gl().glGetString(GL11.GL_VENDOR);
            gpuRenderer = gl().glGetString(GL11.GL_RENDERER);
            openGLVersion = gl().glGetString(GL11.GL_VERSION);

            detectCapabilities();

            checkInitializationFailurePoint(
                    InitializationFailurePoint.AFTER_CAPABILITY_DETECTION
            );

            initialized = true;

            initializationFailurePoint = null;

            System.out.println("GLMB LWJGL Backend initialized.");
            System.out.println("GPU Vendor: " + gpuVendor);
            System.out.println("GPU Renderer: " + gpuRenderer);
            System.out.println("OpenGL Version: " + openGLVersion);

        } catch (RuntimeException | Error failure) {
            rollbackInitialization(failure);
            throw failure;
        }
    }

    private void rollbackInitialization(Throwable primaryFailure) {

        initialized = false;
        capabilities = null;

        Throwable cleanupFailure = null;

        cleanupFailure = attemptCleanup(
                cleanupFailure,
                () -> GL.setCapabilities(null)
        );

        if (windowHandle != MemoryUtil.NULL) {

            cleanupFailure = attemptCleanup(
                    cleanupFailure,
                    () -> {
                        if (glfwGetCurrentContext() == windowHandle) {
                            glfwMakeContextCurrent(MemoryUtil.NULL);
                        }
                    }
            );

            cleanupFailure = attemptCleanup(
                    cleanupFailure,
                    () -> {
                        glfwDestroyWindow(windowHandle);
                        windowHandle = MemoryUtil.NULL;
                    }
            );
        }

        if (errorCallback != null) {
            cleanupFailure = restoreErrorCallback(cleanupFailure);
        }

        if (glfwInitialized) {
            cleanupFailure = attemptCleanup(
                    cleanupFailure,
                    () -> {
                        glfwTerminate();
                        glfwInitialized = false;
                        windowHandle = MemoryUtil.NULL;
                    }
            );
        }

        if (errorCallback != null && !glfwInitialized) {
            cleanupFailure = restoreErrorCallback(cleanupFailure);
        }

        if (!glfwInitialized
                && windowHandle == MemoryUtil.NULL) {
            contextThread = null;
        }

        gpuVendor = null;
        gpuRenderer = null;
        openGLVersion = null;

        activeRenderPass = null;

        if (cleanupFailure != null) {
            addSuppressedFailure(primaryFailure, cleanupFailure);
        }
    }

    private Throwable restoreErrorCallback(Throwable failure) {

        if (errorCallback == null) {
            return failure;
        }

        try {
            glfwSetErrorCallback(previousErrorCallback);

        } catch (Throwable restorationFailure) {

            if (failure == null) {
                return restorationFailure;
            }

            addSuppressedFailure(failure, restorationFailure);
            return failure;
        }

        GLFWErrorCallback callbackToFree = errorCallback;

        try {
            callbackToFree.free();

            errorCallback = null;
            previousErrorCallback = null;

        } catch (Throwable freeFailure) {

            if (failure == null) {
                return freeFailure;
            }

            addSuppressedFailure(failure, freeFailure);
        }

        return failure;
    }

    private Throwable attemptCleanup(
            Throwable existingFailure,
            Runnable cleanup) {

        try {
            cleanup.run();

        } catch (Throwable cleanupFailure) {

            if (existingFailure == null) {
                return cleanupFailure;
            }

            addSuppressedFailure(
                    existingFailure,
                    cleanupFailure
            );
        }

        return existingFailure;
    }

    private void addSuppressedFailure(
            Throwable primaryFailure,
            Throwable cleanupFailure) {

        if (primaryFailure != cleanupFailure) {
            primaryFailure.addSuppressed(cleanupFailure);
        }
    }

    private void throwCleanupFailure(Throwable failure) {

        if (failure instanceof RuntimeException runtimeException) {
            throw runtimeException;
        }

        if (failure instanceof Error error) {
            throw error;
        }

        throw new IllegalStateException(
                "GLMB backend cleanup failed.",
                failure
        );
    }

    private void detectCapabilities() {

        GLMBCapabilities.Builder builder =
                GLMBCapabilities.builder();

        builder.set(
                GraphicsFeature.TEXTURE_RGBA8,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.TEXTURE_RGBA16F,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.TEXTURE_RGBA32F,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.FLOAT_TEXTURE_SAMPLING,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.FLOAT_RENDER_TARGETS,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.OFFSCREEN_RENDERING,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.FRAMEBUFFER_OBJECTS,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.SHADER_PROGRAMS,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.VERTEX_BUFFERS,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.INDEX_BUFFERS,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.BLENDING,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.DEPTH_BUFFER,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.STENCIL_BUFFER,
                GraphicsSupport.SUPPORTED
        );

        int textureUnits = gl().glGetInteger(
                GL20_GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS
        );

        builder.set(
                GraphicsFeature.MULTIPLE_TEXTURE_UNITS,
                textureUnits > 1
                        ? GraphicsSupport.SUPPORTED
                        : GraphicsSupport.UNSUPPORTED
        );

        capabilities = builder.build();
    }

    /**
     * The LWJGL backend creates an OpenGL 3.3 core profile context.
     */
    @Override
    public com.glmb.core.ShaderLanguage getShaderLanguage() {
        return com.glmb.core.ShaderLanguage.GLSL_330_CORE;
    }

    @Override
    public GLMBCapabilities getCapabilities() {

        if (!initialized) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "GLMB backend is not initialized."
            );
        }

        return capabilities;
    }

    @Override
    public boolean isInitialized() {
        return initialized;
    }

    public String getGpuVendor() {
        return gpuVendor;
    }

    public String getGpuRenderer() {
        return gpuRenderer;
    }

    public String getOpenGLVersion() {
        return openGLVersion;
    }

    public long getWindowHandle() {
        assertContextCurrent();
        return windowHandle;
    }

    @Override
    public Texture createTexture(TextureDescriptor descriptor) {

        assertContextCurrent();

        LwjglTexture texture =
                new LwjglTexture(this, descriptor);

        textures.add(texture);

        return texture;
    }

    @Override
    public RenderTarget createRenderTarget(
            RenderTargetDescriptor descriptor) {

        assertContextCurrent();

        LwjglRenderTarget renderTarget =
                new LwjglRenderTarget(this, descriptor);

        renderTargets.add(renderTarget);

        return renderTarget;
    }

    @Override
    public ShaderProgram createShaderProgram(
            ShaderProgramDescriptor descriptor) {

        assertContextCurrent();

        LwjglShaderProgram shaderProgram =
                new LwjglShaderProgram(this, descriptor);

        shaderPrograms.add(shaderProgram);

        return shaderProgram;
    }

    @Override
    public GPUBuffer createBuffer(BufferDescriptor descriptor) {

        assertContextCurrent();

        LwjglBuffer buffer =
                new LwjglBuffer(this, descriptor);

        buffers.add(buffer);

        return buffer;
    }

    @Override
    public VertexArray createVertexArray(
            VertexArrayDescriptor descriptor) {

        assertContextCurrent();

        LwjglVertexArray vertexArray =
                new LwjglVertexArray(this, descriptor);

        vertexArrays.add(vertexArray);

        return vertexArray;
    }

    @Override
    public LwjglRenderPass beginRenderPass(RenderTarget target) {

        assertContextCurrent();

        if (!(target instanceof LwjglRenderTarget lwjglTarget)
                || lwjglTarget.getBackend() != this) {

            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Render target does not belong to this LWJGL backend."
            );
        }

        if (!lwjglTarget.isValid()) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot begin a pass on an invalid render target."
            );
        }

        if (activeRenderPass != null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Another GLMB render pass is already active."
            );
        }

        assertRenderTargetNotBoundForSampling(lwjglTarget);

        LwjglRenderPass pass =
                new LwjglRenderPass(this, lwjglTarget);

        activeRenderPass = pass;

        return pass;
    }

    void assertActiveRenderPass(LwjglRenderPass pass) {

        if (activeRenderPass != pass) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Render pass is not the active GLMB pass."
            );
        }
    }

    void endRenderPass(LwjglRenderPass pass) {

        assertContextCurrent();
        assertActiveRenderPass(pass);

        activeRenderPass = null;
    }

    /**
     * Rejects sampling the color attachment of the currently active
     * GLMB render pass.
     *
     * This check protects texture bindings made through GLMB while a
     * render pass is active. beginRenderPass also checks pre-existing
     * OpenGL texture-unit bindings before attaching a target for drawing.
     */
    void assertTextureCanBeSampled(LwjglTexture texture) {

        assertContextCurrent();

        if (activeRenderPass != null
                && activeRenderPass.isColorAttachment(texture)) {

            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Cannot sample a render target's color attachment "
                            + "while that render target is active for drawing."
            );
        }
    }

    /**
     * Prevents a render target from becoming the active draw destination
     * while its color attachment is already bound to any combined
     * OpenGL texture unit.
     *
     * The active texture unit is restored even when a binding is found
     * or an OpenGL query fails.
     */
    private void assertRenderTargetNotBoundForSampling(
            LwjglRenderTarget target) {

        LwjglTexture colorTexture =
                (LwjglTexture) target.getColorTexture();

        int colorTextureId = colorTexture.getTextureId();

        int maximumTextureUnits = gl().glGetInteger(
                GL20_GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS
        );

        int previousActiveTexture = gl().glGetInteger(
                GL13.GL_ACTIVE_TEXTURE
        );

        int conflictingTextureUnit = -1;
        Throwable failure = null;

        try {

            for (int textureUnit = 0;
                    textureUnit < maximumTextureUnits;
                    textureUnit++) {

                gl().glActiveTexture(
                        GL13.GL_TEXTURE0 + textureUnit
                );

                int boundTexture = gl().glGetInteger(
                        GL11.GL_TEXTURE_BINDING_2D
                );

                if (boundTexture == colorTextureId) {
                    conflictingTextureUnit = textureUnit;
                    break;
                }
            }

        } catch (Throwable exception) {

            failure = exception;

        } finally {

            failure = attemptCleanup(
                    failure,
                    () -> gl().glActiveTexture(previousActiveTexture)
            );
        }

        if (failure != null) {
            throwCleanupFailure(failure);
        }

        if (conflictingTextureUnit >= 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Cannot begin a render pass because its color "
                            + "attachment is already bound for sampling "
                            + "on texture unit " + conflictingTextureUnit + "."
            );
        }
    }

    void assertCanCloseRenderTarget(LwjglRenderTarget target) {

        if (activeRenderPass != null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Cannot close a render target while a render pass is active."
            );
        }
    }

    void assertContextCurrent() {

        if (!initialized) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "GLMB backend is not initialized."
            );
        }

        if (Thread.currentThread() != contextThread) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "OpenGL operation attempted from a thread "
                            + "that does not own the GLMB context."
            );
        }

        if (glfwGetCurrentContext() != windowHandle) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "GLMB OpenGL context is not current."
            );
        }
    }

    void assertBufferCanClose(LwjglBuffer buffer) {

        assertContextCurrent();

        for (LwjglVertexArray vertexArray : vertexArrays) {

            if (!vertexArray.isValid()) {
                continue;
            }

            VertexArrayDescriptor descriptor =
                    vertexArray.getDescriptor();

            if (descriptor.getVertexBuffer() == buffer
                    || descriptor.getIndexBuffer() == buffer) {

                throw new GraphicsException(
                        GraphicsError.INVALID_STATE,
                        "Cannot close a GPU buffer while an active "
                                + "vertex array references it. "
                                + "Close the vertex array first."
                );
            }
        }
    }

    void unregisterTexture(LwjglTexture texture) {
        textures.remove(texture);
    }

    void unregisterRenderTarget(LwjglRenderTarget renderTarget) {
        renderTargets.remove(renderTarget);
    }

    void unregisterShaderProgram(
            LwjglShaderProgram shaderProgram) {
        shaderPrograms.remove(shaderProgram);
    }

    void unregisterBuffer(LwjglBuffer buffer) {
        buffers.remove(buffer);
    }

    void unregisterVertexArray(LwjglVertexArray vertexArray) {
        vertexArrays.remove(vertexArray);
    }

    public int getActiveTextureCount() {
        return textures.size();
    }

    public int getActiveRenderTargetCount() {
        return renderTargets.size();
    }

    public int getActiveShaderProgramCount() {
        return shaderPrograms.size();
    }

    public int getActiveBufferCount() {
        return buffers.size();
    }

    public int getActiveVertexArrayCount() {
        return vertexArrays.size();
    }

    @Override
    public void shutdown() {

        if (initialized) {

            assertContextCurrent();

            if (activeRenderPass != null) {
                throw new GraphicsException(
                        GraphicsError.INVALID_STATE,
                        "Cannot shut down the backend while a render pass is active."
                );
            }

            for (LwjglShaderProgram shaderProgram :
                    shaderPrograms.toArray(new LwjglShaderProgram[0])) {
                shaderProgram.close();
            }

            if (!shaderPrograms.isEmpty()) {
                throw new IllegalStateException(
                        "Some GLMB shader programs could not be released."
                );
            }

            for (LwjglVertexArray vertexArray :
                    vertexArrays.toArray(new LwjglVertexArray[0])) {
                vertexArray.close();
            }

            if (!vertexArrays.isEmpty()) {
                throw new IllegalStateException(
                        "Some GLMB vertex arrays could not be released."
                );
            }

            for (LwjglBuffer buffer :
                    buffers.toArray(new LwjglBuffer[0])) {
                buffer.close();
            }

            if (!buffers.isEmpty()) {
                throw new IllegalStateException(
                        "Some GLMB buffers could not be released."
                );
            }

            for (LwjglRenderTarget renderTarget :
                    renderTargets.toArray(new LwjglRenderTarget[0])) {
                renderTarget.close();
            }

            if (!renderTargets.isEmpty()) {
                throw new IllegalStateException(
                        "Some GLMB render targets could not be released."
                );
            }

            for (LwjglTexture texture :
                    textures.toArray(new LwjglTexture[0])) {
                texture.close();
            }

            if (!textures.isEmpty()) {
                throw new IllegalStateException(
                        "Some GLMB textures could not be released."
                );
            }
        }

        initialized = false;
        capabilities = null;

        Throwable cleanupFailure = null;

        cleanupFailure = attemptCleanup(
                cleanupFailure,
                () -> GL.setCapabilities(null)
        );

        if (windowHandle != MemoryUtil.NULL) {

            cleanupFailure = attemptCleanup(
                    cleanupFailure,
                    () -> {
                        if (glfwGetCurrentContext() == windowHandle) {
                            glfwMakeContextCurrent(MemoryUtil.NULL);
                        }
                    }
            );

            cleanupFailure = attemptCleanup(
                    cleanupFailure,
                    () -> {
                        glfwDestroyWindow(windowHandle);
                        windowHandle = MemoryUtil.NULL;
                    }
            );
        }

        if (glfwInitialized) {
            cleanupFailure = attemptCleanup(
                    cleanupFailure,
                    () -> {
                        glfwTerminate();
                        glfwInitialized = false;
                        windowHandle = MemoryUtil.NULL;
                    }
            );
        }

        if (errorCallback != null) {
            cleanupFailure = restoreErrorCallback(cleanupFailure);
        }

        if (!glfwInitialized
                && windowHandle == MemoryUtil.NULL) {

            contextThread = null;

            gpuVendor = null;
            gpuRenderer = null;
            openGLVersion = null;

            activeRenderPass = null;
        }

        if (cleanupFailure != null) {
            throwCleanupFailure(cleanupFailure);
        }

        System.out.println("GLMB LWJGL Backend shut down.");
    }
}
