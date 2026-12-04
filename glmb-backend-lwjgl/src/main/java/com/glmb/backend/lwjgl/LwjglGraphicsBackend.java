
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

    /*
     * Shadow state, so hot paths need not ask the driver (a glGet makes the driver stop and answer):
     * the program GLMB last bound, the highest texture unit GLMB has bound a texture to, and the
     * number of combined texture units (read once when capabilities are detected).
     */
    private int trackedProgram;
    private int highestTextureUnitUsed;
    private int maxCombinedTextureUnits = 16;

    /** Called when a vertex array is deleted, so an active pass stops assuming it is bound. */
    void vertexArrayDeleted(int id) {
        if (activeRenderPass != null) {
            activeRenderPass.forgetVertexArray(id);
        }
    }

    int trackedProgram() {
        return trackedProgram;
    }

    void noteProgram(int programId) {
        trackedProgram = programId;
    }

    // ---------------------------------------------------------------- raw-GL interop
    // For code that issues its own GL calls on GLIMB's context (the GLGraphics-compatible layer):
    // the GL names of GLIMB objects, and a way to say "raw GL ran - do not trust the tracked state".

    /** The OpenGL texture name of a GLIMB texture. */
    public int glTextureName(Texture texture) {
        return ((LwjglTexture) texture).getTextureId();
    }

    /** The OpenGL framebuffer name of a GLIMB render target. */
    public int glFramebufferName(com.glmb.core.RenderTarget target) {
        return ((LwjglRenderTarget) target).getFramebufferId();
    }

    /** Raw GL used this texture unit: the feedback guard must check it from now on. */
    public void noteExternalTextureUnit(int unit) {
        noteTextureUnit(unit);
    }

    /** Raw GL may have changed the current program: the next check asks the driver once. */
    public void externalStateChanged() {
        trackedProgram = -1;
    }

    void noteTextureUnit(int unit) {
        if (unit > highestTextureUnitUsed) {
            highestTextureUnitUsed = unit;
        }
    }

    private Thread contextThread;

    /**
     * Which OpenGL API this backend opens: desktop GL 3.3 core or ES 3.0.
     */
    private final GLApi api;

    /**
     * OpenGL entry points used by every backend class, matching {@link #api}.
     */
    private final GLFunctions gl;

    /**
     * Creates a backend for the API selected by the {@value GLApi#PROPERTY}
     * system property (desktop OpenGL 3.3 core unless set to "gles").
     */
    public LwjglGraphicsBackend() {
        this(GLApi.fromSystemProperty());
    }

    /**
     * Creates a backend for the given OpenGL API.
     */
    public LwjglGraphicsBackend(GLApi api) {
        this.api = java.util.Objects.requireNonNull(api, "api");
        this.gl = api == GLApi.GLES_30
                ? new ESGLFunctions()
                : new DesktopGLFunctions();
        if (api == GLApi.GLES_30) {
            // Must be set before anything touches the GLES class.
            org.lwjgl.system.Configuration.OPENGLES_EXPLICIT_INIT.set(true);
        }
    }

    private static boolean glesFunctionsLoaded;

    /**
     * Makes LWJGL's OpenGL ES bindings look up their functions through GLFW
     * (glfwGetProcAddress) instead of a separate libGLESv2 library.
     *
     * GLFW creates ES contexts through the normal desktop driver
     * (WGL_EXT_create_context_es2_profile on Windows,
     * GLX_EXT_create_context_es2_profile on Linux), and Windows has no system
     * libGLESv2.dll, so asking GLFW is the loader that matches the context.
     * Needs the context to be current.
     */
    private static synchronized void loadGlesFunctionsFromGlfw() {
        if (glesFunctionsLoaded) {
            return;
        }
        try {
            org.lwjgl.opengles.GLES.create(org.lwjgl.glfw.GLFW::glfwGetProcAddress);
        } catch (RuntimeException | LinkageError e) {
            throw new GraphicsException(
                    GraphicsError.INITIALIZATION_FAILED,
                    "Unable to load OpenGL ES functions from the platform OpenGL driver.",
                    e
            );
        }
        glesFunctionsLoaded = true;
    }

    GLFunctions gl() {
        return gl;
    }

    /**
     * The backend whose context is current on each thread.
     */
    private static final ThreadLocal<LwjglGraphicsBackend> CONTEXT_OWNER =
            new ThreadLocal<>();

    /**
     * GL functions of the backend whose context is current on this thread.
     *
     * For verification code (the self-check demos) that queries OpenGL
     * state directly: going through here instead of LWJGL's static GL
     * classes keeps those checks working on both desktop GL and ES.
     */
    static GLFunctions contextGL() {
        LwjglGraphicsBackend owner = CONTEXT_OWNER.get();
        if (owner == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "No GLMB backend context is current on this thread."
            );
        }
        return owner.gl;
    }

    public GLApi getApi() {
        return api;
    }

    private boolean isGLES() {
        return api == GLApi.GLES_30;
    }

    /**
     * Adapts shader source to this backend's dialect at compile time.
     *
     * On OpenGL ES, a leading "#version 330 core" line is replaced by the
     * GLSL ES 3.00 header (with fragment precision qualifiers), so shaders
     * written for desktop GL 3.3 compile unchanged where the two dialects
     * agree. Desktop sources and sources already declaring another version
     * pass through untouched.
     */
    private void clearCapabilities() {
        if (isGLES()) {
            org.lwjgl.opengles.GLES.setCapabilities(null);
        } else {
            GL.setCapabilities(null);
        }
    }

    String adaptShaderSource(String source, boolean fragment) {

        if (!isGLES()) {
            return source;
        }

        String trimmed = source.stripLeading();
        String desktopHeader = "#version 330 core";

        if (!trimmed.startsWith(desktopHeader)) {
            return source;
        }

        int lineEnd = trimmed.indexOf('\n');
        String body = lineEnd < 0 ? "" : trimmed.substring(lineEnd + 1);

        com.glmb.core.ShaderLanguage language =
                com.glmb.core.ShaderLanguage.GLSL_ES_300;

        return (fragment
                ? language.getFragmentHeader()
                : language.getVertexHeader()) + body;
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
        return isGLES()
                ? "GLMB LWJGL 3 Backend (OpenGL ES 3.0)"
                : "GLMB LWJGL 3 Backend";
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

            if (isGLES()) {
                glfwWindowHint(GLFW_CLIENT_API, GLFW_OPENGL_ES_API);
                glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
                glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 0);
            } else {
                glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
                glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 3);

                glfwWindowHint(
                        GLFW_OPENGL_PROFILE,
                        GLFW_OPENGL_CORE_PROFILE
                );
            }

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

            CONTEXT_OWNER.set(this);
            trackedProgram = 0;
            highestTextureUnitUsed = 0;

            contextThread = Thread.currentThread();

            checkInitializationFailurePoint(
                    InitializationFailurePoint.AFTER_CONTEXT_CURRENT
            );

            glfwSwapInterval(1);

            if (isGLES()) {
                loadGlesFunctionsFromGlfw();
                org.lwjgl.opengles.GLES.createCapabilities();
            } else {
                GL.createCapabilities();
            }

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
                () -> clearCapabilities()
        );

        if (windowHandle != MemoryUtil.NULL) {

            cleanupFailure = attemptCleanup(
                    cleanupFailure,
                    () -> {
                        if (glfwGetCurrentContext() == windowHandle) {
                            glfwMakeContextCurrent(MemoryUtil.NULL);
                            CONTEXT_OWNER.remove();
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

        // Desktop GL 3.3 core: float sampling, filtering and float colour
        // attachments are all core. OpenGL ES 3.0: RGBA32F is not linearly
        // filterable without OES_texture_float_linear, and float colour
        // attachments need EXT_color_buffer_float.
        boolean floatLinear = true;
        boolean floatRenderable = true;

        if (isGLES()) {
            org.lwjgl.opengles.GLESCapabilities es =
                    org.lwjgl.opengles.GLES.getCapabilities();
            floatLinear = es.GL_OES_texture_float_linear;
            floatRenderable = es.GL_EXT_color_buffer_float;
        }

        builder.set(
                GraphicsFeature.FLOAT_TEXTURE_SAMPLING,
                floatLinear
                        ? GraphicsSupport.SUPPORTED
                        : GraphicsSupport.SUPPORTED_WITH_RESTRICTIONS
        );

        builder.set(
                GraphicsFeature.FLOAT_RENDER_TARGETS,
                floatRenderable
                        ? GraphicsSupport.SUPPORTED
                        : GraphicsSupport.UNSUPPORTED
        );

        // Packed 4-byte HDR colour: core and renderable on desktop GL 3.0+;
        // on ES 3.0 it samples everywhere but renders only with
        // EXT_color_buffer_float.
        // Integer colour textures are core and renderable in GL 3.0+ and ES 3.0.
        builder.set(
                GraphicsFeature.TEXTURE_RGBA8UI,
                GraphicsSupport.SUPPORTED
        );

        builder.set(
                GraphicsFeature.TEXTURE_R11F_G11F_B10F,
                floatRenderable
                        ? GraphicsSupport.SUPPORTED
                        : GraphicsSupport.SUPPORTED_WITH_RESTRICTIONS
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
        maxCombinedTextureUnits = Math.max(1, textureUnits);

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
        return isGLES()
                ? com.glmb.core.ShaderLanguage.GLSL_ES_300
                : com.glmb.core.ShaderLanguage.GLSL_330_CORE;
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

    /** Waits until the GPU has finished everything issued so far (glFinish): for timing. */
    public void finish() {
        assertContextCurrent();
        gl.glFinish();
    }

    /** Reads a whole render target as float RGBA, rows bottom first (OpenGL order). */
    public float[] readPixelsFloat(com.glmb.core.RenderTarget target) {
        assertContextCurrent();
        return ((LwjglRenderTarget) target).readPixelsFloat();
    }

    /** Reads a whole render target as 8-bit RGBA, rows bottom first (OpenGL order). */
    public byte[] readPixelsRGBA8(com.glmb.core.RenderTarget target) {
        assertContextCurrent();
        return ((LwjglRenderTarget) target).readPixelsRGBA8();
    }

    /**
     * Shows a render target in the window: blits its colour to the default
     * framebuffer, scaled to the window's framebuffer size (linear filtering,
     * so a target rendered at 2x is supersampled down), then swaps buffers.
     * Framebuffer bindings are restored afterwards.
     */
    public void presentToWindow(com.glmb.core.RenderTarget target) {
        assertContextCurrent();
        if (!(target instanceof LwjglRenderTarget)) {
            throw new GraphicsException(GraphicsError.INVALID_ARGUMENT, "Not a render target of this backend.");
        }
        LwjglRenderTarget t = (LwjglRenderTarget) target;
        int[] fbw = new int[1], fbh = new int[1];
        org.lwjgl.glfw.GLFW.glfwGetFramebufferSize(windowHandle, fbw, fbh);
        if (fbw[0] > 0 && fbh[0] > 0) {
            int previousRead = gl.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING);
            int previousDraw = gl.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            try {
                gl.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, t.getFramebufferId());
                gl.glReadBuffer(org.lwjgl.opengl.GL30.GL_COLOR_ATTACHMENT0);
                gl.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, 0);
                gl.glBlitFramebuffer(
                        0, 0, t.getDescriptor().getWidth(), t.getDescriptor().getHeight(),
                        0, 0, fbw[0], fbh[0],
                        GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            } finally {
                gl.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, previousRead);
                gl.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
            }
        }
        org.lwjgl.glfw.GLFW.glfwSwapBuffers(windowHandle);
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

        int previousActiveTexture = gl().glGetInteger(
                GL13.GL_ACTIVE_TEXTURE
        );

        // Only the units that can hold it: every unit up to the highest one GLMB has bound
        // a texture to, and the active unit (where raw GL code binds). Not all 96-192 units.
        int activeUnit = previousActiveTexture - GL13.GL_TEXTURE0;
        int maximumTextureUnits = Math.min(
                maxCombinedTextureUnits,
                Math.max(highestTextureUnitUsed, activeUnit) + 1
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
                () -> clearCapabilities()
        );

        if (windowHandle != MemoryUtil.NULL) {

            cleanupFailure = attemptCleanup(
                    cleanupFailure,
                    () -> {
                        if (glfwGetCurrentContext() == windowHandle) {
                            glfwMakeContextCurrent(MemoryUtil.NULL);
                            CONTEXT_OWNER.remove();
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
