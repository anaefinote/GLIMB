package glimb;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * GLIMB classic: GLIMB's techniques for hosts on old Java - Processing 1.5.1 on the desktop and
 * APDE on Android. It borrows the host's own GL context (the way GLGraphics borrows Processing's)
 * and works through a small {@link GL} adapter.
 *
 * <pre>
 *   // APDE / Processing for Android
 *   void settings() { fullScreen(P2D); Glimb.requestES3(); }
 *   Glimb glimb;
 *   void setup() { glimb = Glimb.android(); }
 *   void draw()  { glimb.begin(); ... GLIMB passes ... glimb.end(); }
 * </pre>
 *
 * What makes it GLIMB:
 * <ul>
 *   <li><b>Shadow state.</b> GLIMB remembers the program, texture bindings, framebuffer and
 *       vertex array it set, so it never asks the driver (no glGet stalls) and never re-binds
 *       what is already bound.</li>
 *   <li><b>Host state saved once.</b> {@link #begin()} reads the host's state once a frame and
 *       {@link #end()} puts it back, so the host's own renderer is untouched.</li>
 *   <li><b>One shader source, every dialect.</b> GLSL 1.20 shaders (the ones GLGraphics sketches
 *       use) are translated to GLSL ES 3.00, GLSL ES 1.00 or GLSL 3.30.</li>
 * </ul>
 *
 * Java 7 language level, no lambdas: it is dexed on the phone by APDE's dx 1.16.
 */
public class Glimb {

    /** The shader dialect of the context. */
    public enum Dialect {
        /** OpenGL ES 3.x: GLSL ES 3.00. */
        ES300,
        /** OpenGL ES 2.0: GLSL ES 1.00. */
        ES100,
        /** Desktop OpenGL 3.3+: GLSL 3.30. */
        GL330
    }

    public static final String VERSION = "0.1.0";

    private final GL gl;
    private final Dialect dialect;
    private final String versionString;
    private final String renderer;
    private final boolean floatRenderable;
    private final boolean float32Renderable;
    private final int maxUnits;

    // shadow state: what GLIMB knows is bound; -1 = unknown (forces a bind)
    private int currentProgram = -1;
    private int activeUnit = -1;
    private final int[] boundTexture;
    private int boundFramebuffer = -1;
    private int boundVertexArray = -1;
    private int vpX = -1, vpY = -1, vpW = -1, vpH = -1;

    // host state saved by begin()
    private boolean inside;
    private int hostProgram, hostActiveUnit, hostFramebuffer, hostVertexArray, hostArrayBuffer;
    private final int[] hostViewport = new int[4];
    private final int[] hostTexture;
    private final boolean[] hostTextureSaved;
    private boolean hostBlend, hostDepth, hostStencil, hostScissor, hostCull;

    // the full-screen triangle
    private int quadBuffer;
    private int quadArray;

    private long glCalls;

    public Glimb(GL gl) {
        if (gl == null) {
            throw new IllegalArgumentException("GL adapter cannot be null");
        }
        this.gl = gl;
        versionString = nz(gl.getString(GLC.VERSION));
        renderer = nz(gl.getString(GLC.RENDERER));
        int major = majorVersion(versionString);
        if (versionString.startsWith("OpenGL ES")) {
            dialect = major >= 3 ? Dialect.ES300 : Dialect.ES100;
        } else {
            dialect = Dialect.GL330;
        }
        String ext = nz(gl.getString(GLC.EXTENSIONS));
        // rendering into RGBA16F: core on desktop GL 3.0+; on ES it needs an extension
        floatRenderable = dialect == Dialect.GL330
                || ext.contains("GL_EXT_color_buffer_float")
                || ext.contains("GL_EXT_color_buffer_half_float");
        float32Renderable = dialect == Dialect.GL330 || ext.contains("GL_EXT_color_buffer_float");
        int units = gl.getInteger(GLC.MAX_COMBINED_TEXTURE_IMAGE_UNITS);
        maxUnits = Math.max(1, Math.min(units, 32));
        boundTexture = new int[maxUnits];
        hostTexture = new int[maxUnits];
        hostTextureSaved = new boolean[maxUnits];
        forgetState();
    }

    /**
     * For APDE / Processing for Android: ask Processing to create an OpenGL ES 3.0 context instead of
     * 2.0. Call it in settings(), before the surface exists. Does nothing outside Processing for
     * Android. Returns true if the request was set.
     */
    public static boolean requestES3() {
        try {
            Class<?> pgles = Class.forName("processing.opengl.PGLES");
            pgles.getField("version").setInt(null, 3);
            return true;
        } catch (Throwable notAndroidProcessing) {
            return false;
        }
    }

    /** GLIMB on Android: the current GLES context of the calling (GL) thread. */
    public static Glimb android() {
        GL gl = new glimb.android.AndroidGL();
        return new Glimb(traceErrors ? new TracingGL(gl) : gl);
    }

    private static boolean traceErrors;

    /**
     * Before {@link #android()}: check every GL call GLIMB makes and print the first ones that fail
     * (name, arguments, error). For tracking down a driver problem; slow.
     */
    public static void traceErrors(boolean on) {
        traceErrors = on;
    }

    // ------------------------------------------------------------------ info

    public GL gl() {
        return gl;
    }

    public Dialect dialect() {
        return dialect;
    }

    /** True on OpenGL ES 3.0+ and desktop GL 3.3+: integer textures and bit operations (integer RxGxBxA). */
    public boolean hasIntegerTextures() {
        return dialect != Dialect.ES100;
    }

    /** True if RGBA16F textures can be rendered into here. */
    public boolean canRenderToHalfFloat() {
        return floatRenderable && dialect != Dialect.ES100;
    }

    /** True if RGBA32F textures can be rendered into here (exact accumulation for merging). */
    public boolean canRenderToFloat32() {
        return float32Renderable && dialect != Dialect.ES100;
    }

    public String version() {
        return versionString;
    }

    public String renderer() {
        return renderer;
    }

    /** GL calls GLIMB has made (for measuring; GLIMB's aim is to keep this low). */
    public long glCalls() {
        return glCalls;
    }

    @Override
    public String toString() {
        return "GLIMB classic " + VERSION + " on " + renderer + " | " + versionString + " | " + dialect;
    }

    // ------------------------------------------------------------------ begin / end

    /**
     * Start GLIMB work inside the host's frame: saves the host's GL state once (a handful of
     * glGets, once a frame - never on the hot path) and switches off blending, depth, stencil,
     * scissor and culling for GLIMB's passes.
     */
    public void begin() {
        if (inside) {
            throw new IllegalStateException("Glimb.begin() called twice without end()");
        }
        if (gl instanceof TracingGL) {
            ((TracingGL) gl).checkHost("begin()");
        }
        inside = true;
        hostProgram = gl.getInteger(GLC.CURRENT_PROGRAM);
        hostActiveUnit = gl.getInteger(GLC.ACTIVE_TEXTURE) - GLC.TEXTURE0;
        hostFramebuffer = gl.getInteger(GLC.FRAMEBUFFER_BINDING);
        hostArrayBuffer = gl.getInteger(GLC.ARRAY_BUFFER_BINDING);
        hostVertexArray = dialect == Dialect.ES100 ? 0 : gl.getInteger(GLC.VERTEX_ARRAY_BINDING);
        gl.getIntegerv(GLC.VIEWPORT, hostViewport);
        hostBlend = gl.isEnabled(GLC.BLEND);
        hostDepth = gl.isEnabled(GLC.DEPTH_TEST);
        hostStencil = gl.isEnabled(GLC.STENCIL_TEST);
        hostScissor = gl.isEnabled(GLC.SCISSOR_TEST);
        hostCull = gl.isEnabled(GLC.CULL_FACE);
        for (int u = 0; u < maxUnits; u++) {
            hostTextureSaved[u] = false;
        }
        disableIf(hostBlend, GLC.BLEND);
        disableIf(hostDepth, GLC.DEPTH_TEST);
        disableIf(hostStencil, GLC.STENCIL_TEST);
        disableIf(hostScissor, GLC.SCISSOR_TEST);
        disableIf(hostCull, GLC.CULL_FACE);
        forgetState();
        currentProgram = hostProgram;
        activeUnit = hostActiveUnit;
        boundFramebuffer = hostFramebuffer;
        boundVertexArray = hostVertexArray;
        vpX = hostViewport[0];
        vpY = hostViewport[1];
        vpW = hostViewport[2];
        vpH = hostViewport[3];
    }

    /** Put back everything {@link #begin()} saved, so the host renderer continues as if GLIMB was never there. */
    public void end() {
        if (!inside) {
            throw new IllegalStateException("Glimb.end() without begin()");
        }
        for (int u = 0; u < maxUnits; u++) {
            if (hostTextureSaved[u] && boundTexture[u] != hostTexture[u]) {
                setActiveUnit(u);
                gl.bindTexture(GLC.TEXTURE_2D, hostTexture[u]);
                glCalls++;
            }
        }
        setActiveUnit(hostActiveUnit);
        if (currentProgram != hostProgram) {
            gl.useProgram(hostProgram);
            glCalls++;
        }
        if (boundFramebuffer != hostFramebuffer) {
            gl.bindFramebuffer(GLC.FRAMEBUFFER, hostFramebuffer);
            glCalls++;
        }
        if (dialect != Dialect.ES100 && boundVertexArray != hostVertexArray) {
            gl.bindVertexArray(hostVertexArray);
            glCalls++;
        }
        gl.bindBuffer(GLC.ARRAY_BUFFER, hostArrayBuffer);
        gl.viewport(hostViewport[0], hostViewport[1], hostViewport[2], hostViewport[3]);
        enableIf(hostBlend, GLC.BLEND);
        enableIf(hostDepth, GLC.DEPTH_TEST);
        enableIf(hostStencil, GLC.STENCIL_TEST);
        enableIf(hostScissor, GLC.SCISSOR_TEST);
        enableIf(hostCull, GLC.CULL_FACE);
        glCalls += 2;
        forgetState();
        inside = false;
    }

    public boolean isInside() {
        return inside;
    }

    /** For work outside a frame (creating textures in setup()): begins if needed; pass the result to {@link #leave}. */
    boolean enter() {
        if (inside) {
            return false;
        }
        begin();
        return true;
    }

    void leave(boolean began) {
        if (began) {
            end();
        }
    }

    private void disableIf(boolean on, int cap) {
        if (on) {
            gl.disable(cap);
            glCalls++;
        }
    }

    private void enableIf(boolean on, int cap) {
        if (on) {
            gl.enable(cap);
            glCalls++;
        }
    }

    /** Forget everything GLIMB thinks is bound (the next use binds again). */
    public void forgetState() {
        currentProgram = -1;
        activeUnit = -1;
        boundFramebuffer = -1;
        boundVertexArray = -1;
        vpX = vpY = vpW = vpH = -1;
        for (int u = 0; u < boundTexture.length; u++) {
            boundTexture[u] = -1;
        }
    }

    void requireInside() {
        if (!inside) {
            throw new IllegalStateException("GLIMB drawing must happen between glimb.begin() and glimb.end()");
        }
    }

    // ------------------------------------------------------------------ shadow-state binding (no glGet)

    void useProgram(int program) {
        if (currentProgram != program) {
            gl.useProgram(program);
            currentProgram = program;
            glCalls++;
        }
    }

    private void setActiveUnit(int unit) {
        if (activeUnit != unit) {
            gl.activeTexture(GLC.TEXTURE0 + unit);
            activeUnit = unit;
            glCalls++;
        }
    }

    void bindTextureUnit(int unit, int texture) {
        if (unit < 0 || unit >= maxUnits) {
            throw new IllegalArgumentException("texture unit " + unit + " out of range 0.." + (maxUnits - 1));
        }
        if (boundTexture[unit] != texture) {
            setActiveUnit(unit);
            if (inside && !hostTextureSaved[unit]) {
                // the host's binding on this unit, read once a frame the first time GLIMB touches it
                hostTexture[unit] = gl.getInteger(GLC.TEXTURE_BINDING_2D);
                hostTextureSaved[unit] = true;
            }
            gl.bindTexture(GLC.TEXTURE_2D, texture);
            boundTexture[unit] = texture;
            glCalls++;
        }
    }

    /** Bind a texture for creation/upload (unit 0), keeping the shadow state right. */
    void bindForEdit(int texture) {
        bindTextureUnit(0, texture);
    }

    void bindFramebuffer(int framebuffer) {
        if (boundFramebuffer != framebuffer) {
            gl.bindFramebuffer(GLC.FRAMEBUFFER, framebuffer);
            boundFramebuffer = framebuffer;
            glCalls++;
        }
    }

    private void viewport(int w, int h) {
        if (vpX != 0 || vpY != 0 || vpW != w || vpH != h) {
            gl.viewport(0, 0, w, h);
            vpX = 0;
            vpY = 0;
            vpW = w;
            vpH = h;
            glCalls++;
        }
    }

    /** A texture about to be drawn into must not be bound for sampling (feedback loop). */
    private void guardFeedback(int texture) {
        for (int u = 0; u < boundTexture.length; u++) {
            if (boundTexture[u] == texture) {
                throw new IllegalStateException("GLIMB: texture " + texture + " is bound on unit " + u
                        + " while being drawn into (feedback loop)");
            }
        }
    }

    void unbindTexture(int texture) {
        for (int u = 0; u < boundTexture.length; u++) {
            if (boundTexture[u] == texture) {
                setActiveUnit(u);
                gl.bindTexture(GLC.TEXTURE_2D, 0);
                boundTexture[u] = 0;
                glCalls++;
            }
        }
    }

    // ------------------------------------------------------------------ the full-screen pass

    /**
     * Draw one full-screen pass of {@code shader} into {@code target} (null = the host's
     * framebuffer at the viewport begin() found). Set the shader's uniforms and textures first.
     */
    public void pass(GlimbShader shader, GlimbTarget target) {
        requireInside();
        useProgram(shader.program());
        if (target != null) {
            guardFeedback(target.texture().id());
            bindFramebuffer(target.framebuffer());
            viewport(target.width(), target.height());
        } else {
            bindFramebuffer(hostFramebuffer);
            if (vpX != hostViewport[0] || vpY != hostViewport[1] || vpW != hostViewport[2] || vpH != hostViewport[3]) {
                gl.viewport(hostViewport[0], hostViewport[1], hostViewport[2], hostViewport[3]);
                vpX = hostViewport[0];
                vpY = hostViewport[1];
                vpW = hostViewport[2];
                vpH = hostViewport[3];
                glCalls++;
            }
        }
        bindQuad();
        gl.drawArrays(GLC.TRIANGLES, 0, 3);
        glCalls++;
    }

    /** Clear a target to a colour (null = the host's framebuffer). */
    public void clear(GlimbTarget target, float r, float g, float b, float a) {
        boolean began = enter();
        try {
            if (target != null) {
                bindFramebuffer(target.framebuffer());
                viewport(target.width(), target.height());
            } else {
                bindFramebuffer(hostFramebuffer);
            }
            gl.clearColor(r, g, b, a);
            gl.clear(GLC.COLOR_BUFFER_BIT);
            glCalls += 2;
        } finally {
            leave(began);
        }
    }

    private void bindQuad() {
        if (quadBuffer == 0) {
            createQuad();
        }
        if (quadArray != 0) {
            if (boundVertexArray != quadArray) {
                gl.bindVertexArray(quadArray);
                boundVertexArray = quadArray;
                glCalls++;
            }
        } else {
            // OpenGL ES 2.0: no vertex array objects, set the attributes every pass
            gl.bindBuffer(GLC.ARRAY_BUFFER, quadBuffer);
            setQuadAttributes();
            glCalls += 5;
        }
    }

    private void createQuad() {
        // one triangle covering the screen; texcoords reach 0..1 across the visible part
        float[] xyuv = { -1, -1, 0, 0, 3, -1, 2, 0, -1, 3, 0, 2 };
        FloatBuffer fb = ByteBuffer.allocateDirect(xyuv.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(xyuv).flip();
        quadArray = dialect == Dialect.ES100 ? 0 : gl.genVertexArray();
        if (quadArray != 0) {
            gl.bindVertexArray(quadArray);
            boundVertexArray = quadArray;
        }
        quadBuffer = gl.genBuffer();
        gl.bindBuffer(GLC.ARRAY_BUFFER, quadBuffer);
        gl.bufferData(GLC.ARRAY_BUFFER, fb, GLC.STATIC_DRAW);
        if (quadArray != 0) {
            setQuadAttributes();
        }
        glCalls += 8;
    }

    private void setQuadAttributes() {
        gl.vertexAttribPointer(0, 2, GLC.FLOAT, false, 16, 0);
        gl.vertexAttribPointer(1, 2, GLC.FLOAT, false, 16, 8);
        gl.enableVertexAttribArray(0);
        gl.enableVertexAttribArray(1);
    }

    /** Free GLIMB's own GL objects (shaders, textures and targets are freed by their own dispose()). */
    public void dispose() {
        if (quadArray != 0) {
            gl.deleteVertexArray(quadArray);
            quadArray = 0;
        }
        if (quadBuffer != 0) {
            gl.deleteBuffer(quadBuffer);
            quadBuffer = 0;
        }
        forgetState();
    }

    // ------------------------------------------------------------------ factories

    /** A shader from GLSL 1.20 sources (GLGraphics style); the vertex shader may be null for GLIMB's pass-through. */
    public GlimbShader shader(String vertex120, String fragment120) {
        return new GlimbShader(this, vertexSource(vertex120), fragmentSource120(fragment120));
    }

    /**
     * A shader whose fragment body is written for this context's modern dialect (GLSL 3.30 /
     * GLSL ES 3.00 without the #version line), e.g. integer-texture shaders. GLIMB adds the header.
     */
    public GlimbShader shaderNative(String fragmentBody) {
        if (dialect == Dialect.ES100) {
            throw new UnsupportedOperationException("This shader needs OpenGL ES 3.0 or desktop GL 3.3; the context is " + versionString);
        }
        return new GlimbShader(this, vertexSource(null), header() + fragmentBody);
    }

    public GlimbTexture texture(int width, int height, GlimbFormat format) {
        return new GlimbTexture(this, width, height, format);
    }

    public GlimbTarget target(int width, int height, GlimbFormat format) {
        return new GlimbTarget(this, width, height, format);
    }

    // ------------------------------------------------------------------ shader dialects

    String header() {
        switch (dialect) {
            case ES300:
                return "#version 300 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;\n";
            case ES100:
                return "#version 100\nprecision highp float;\n";
            default:
                return "#version 330 core\n";
        }
    }

    private String vertexSource(String vertex120) {
        if (vertex120 == null) {
            if (dialect == Dialect.ES100) {
                return header() + "attribute vec2 aPosition;\nattribute vec2 aTexCoord;\nvarying vec2 vTexCoord;\n"
                        + "void main() { vTexCoord = aTexCoord; gl_Position = vec4(aPosition, 0.0, 1.0); }\n";
            }
            return header() + "in vec2 aPosition;\nin vec2 aTexCoord;\nout vec2 vTexCoord;\n"
                    + "void main() { vTexCoord = aTexCoord; gl_Position = vec4(aPosition, 0.0, 1.0); }\n";
        }
        String s = stripVersion(vertex120);
        if (dialect == Dialect.ES100) {
            s = s.replaceAll("\\bgl_Vertex\\b", "vec4(aPosition, 0.0, 1.0)")
                    .replaceAll("\\bgl_MultiTexCoord0\\b", "vec4(aTexCoord, 0.0, 1.0)");
            return header() + "attribute vec2 aPosition;\nattribute vec2 aTexCoord;\n" + s;
        }
        s = s.replaceAll("\\battribute\\b", "in")
                .replaceAll("\\bvarying\\b", "out")
                .replaceAll("\\bgl_Vertex\\b", "vec4(aPosition, 0.0, 1.0)")
                .replaceAll("\\bgl_MultiTexCoord0\\b", "vec4(aTexCoord, 0.0, 1.0)");
        return header() + "in vec2 aPosition;\nin vec2 aTexCoord;\n" + s;
    }

    private String fragmentSource120(String fragment120) {
        String s = stripVersion(fragment120);
        if (dialect == Dialect.ES100) {
            return header() + s;                       // GLSL 1.20 fragment code is GLSL ES 1.00 plus precision
        }
        s = s.replaceAll("\\bvarying\\b", "in")
                .replaceAll("\\bgl_FragColor\\b", "glimbFragColor")
                .replaceAll("\\btexture2D\\s*\\(", "texture(");
        return header() + "out vec4 glimbFragColor;\n" + s;
    }

    private static String stripVersion(String s) {
        return s.replaceFirst("(?m)^\\s*#version[^\\n]*\\n?", "");
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    /** The first number in a GL_VERSION string ("OpenGL ES 3.2 V@0502" -> 3, "4.6.0 Build..." -> 4). */
    static int majorVersion(String v) {
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c >= '0' && c <= '9') {
                return c - '0';
            }
        }
        return 0;
    }

    void countCalls(int n) {
        glCalls += n;
    }
}
