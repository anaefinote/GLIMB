package com.glmb.processing;

import java.awt.FileDialog;
import java.awt.Frame;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.glmb.backend.lwjgl.LwjglGraphicsBackend;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureUsage;
import com.glmb.graphics2d.GLMB2DCanvas;
import com.glmb.graphics2d.GLMB2DFont;
import com.glmb.graphics2d.GLMB2DGpuRenderer;
import com.glmb.graphics2d.GLMB2DRenderer;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;

/**
 * A Processing-style sketch running on GLMB.
 *
 * Processing turns a .pde into a Java class that extends PApplet; this is the same
 * idea on GLMB. A sketch extends PSketch and keeps its setup(), draw() and event
 * methods; the familiar functions (fill, rect, ellipse, beginShape, text,
 * pushMatrix, millis, constrain, nf, loadBytes, ...) are provided here and drawn
 * with GLMB 2D. GPU work (shaders, render targets) goes through {@link #backend}.
 *
 * Drawing: everything a frame draws is collected into one GLMB 2D canvas, rendered
 * at twice the sketch size (supersampled, so edges are smooth) and shown in the window.
 * Coordinates are the sketch's own: the window can be any size, the picture scales.
 *
 * Supported: the subset Processing sketches use for 2D page drawing. Rotation is
 * applied to shapes but not to text; one image texture per frame (canvas limit).
 */
public abstract class PSketch {

    // ---------------------------------------------------------------- constants (Processing's values)
    public static final float PI = (float) Math.PI;
    public static final float HALF_PI = PI / 2f;
    public static final float QUARTER_PI = PI / 4f;
    public static final float TWO_PI = PI * 2f;
    public static final float TAU = TWO_PI;
    public static final float DEG_TO_RAD = PI / 180f;
    public static final float RAD_TO_DEG = 180f / PI;

    public static final char CODED = 0xffff;
    public static final int UP = 38, DOWN = 40, LEFT = 37, RIGHT = 39;
    public static final int SHIFT = 16, CONTROL = 17, ALT = 18;
    public static final char BACKSPACE = 8, TAB = 9, ENTER = 10, RETURN = 13, ESC = 27, DELETE = 127;
    public static final int CENTER = 3, CORNER = 0, CORNERS = 1, RADIUS = 2;
    public static final int OPEN = 1, CLOSE = 2;
    public static final int ARROW = 0, CROSS = 1, TEXT = 2, WAIT = 3, HAND = 12, MOVE = 13;
    public static final int BASELINE = 0, TOP = 101, BOTTOM = 102;
    /** Image formats (Processing's values). */
    public static final int RGB = 1, ARGB = 2, ALPHA = 4;
    /** hint() options; GLIMB accepts them all (it draws without a depth buffer and smooths by supersampling). */
    public static final int ENABLE_OPENGL_2X_SMOOTH = 1, ENABLE_OPENGL_4X_SMOOTH = 2, ENABLE_NATIVE_FONTS = 3,
            DISABLE_DEPTH_TEST = 4, ENABLE_DEPTH_TEST = -4, ENABLE_DEPTH_SORT = 5, DISABLE_DEPTH_SORT = -5,
            DISABLE_OPENGL_ERROR_REPORT = 6, ENABLE_OPENGL_ERROR_REPORT = -6, ENABLE_ACCURATE_TEXTURES = 7,
            DISABLE_ACCURATE_TEXTURES = -7;
    /** Renderer names for size(); GLIMB renders all of them itself. */
    public static final String JAVA2D = "processing.core.PGraphicsJava2D", P2D = "processing.core.PGraphics2D",
            P3D = "processing.core.PGraphics3D", OPENGL = "processing.opengl.PGraphicsOpenGL";

    // ---------------------------------------------------------------- sketch state (Processing's field names)
    public int width = 100;
    public int height = 100;
    public int mouseX, mouseY, pmouseX, pmouseY;
    public boolean mousePressed;
    public int mouseButton;
    public boolean keyPressed;
    public char key;
    public int keyCode;
    public int frameCount;
    public float frameRate = 60;

    /** The GLMB backend: shaders, render targets and textures for the sketch's own GPU work. */
    protected LwjglGraphicsBackend backend;

    /** The renderer, as Processing's g. size(w, h, GLConstants.GLGRAPHICS) makes it GLIMB's GLGraphics-compatible renderer. */
    public PGraphics g;

    /** GLIMB's backend, for libraries running on the sketch (the GLGraphics-compatible layer). */
    public LwjglGraphicsBackend glimbBackend() {
        return backend;
    }

    // ---------------------------------------------------------------- what a sketch overrides
    public void setup() {
    }

    public void draw() {
    }

    public void mousePressed() {
    }

    public void mouseReleased() {
    }

    public void mouseDragged() {
    }

    public void mouseMoved() {
    }

    /** Wheel notches; positive = towards the user (Processing / AWT convention). */
    public void mouseWheel(int delta) {
    }

    public void keyPressed() {
    }

    public void keyReleased() {
    }

    public void focusLost() {
    }

    // ---------------------------------------------------------------- running
    private static final int SUPERSAMPLE = 2;
    private String title = "GLMB sketch";
    private boolean sized;
    private long window;
    private long startNanos;
    private int logicalW, logicalH;     // size() as requested
    private GLMB2DCanvas canvas;
    private GLMB2DGpuRenderer renderer2d;
    private final GLMB2DRenderer packer = new GLMB2DRenderer();
    private int heldKeys;

    // -Dglimb.stats=true: every 120 frames, print what a frame cost (CPU side) and what it drew
    private static final boolean STATS = Boolean.getBoolean("glimb.stats");
    private long statDraw, statSubmit, statFrames, statLastPrint = System.nanoTime();
    private int statTextCalls, statChars, statShapes;
    private int lastVertices, lastSegments;

    private void stats(long t0, long t1, long t2) {
        statDraw += t1 - t0;
        statSubmit += t2 - t1;
        statFrames++;
        if (statFrames == 120) {
            double wall = (System.nanoTime() - statLastPrint) / 1e6 / statFrames;
            System.out.printf(java.util.Locale.ROOT,
                    "[stats] %.1f fps | per frame: draw() %.2f ms (sketch logic + GPU passes + building the 2D page), 2D submit+present %.2f ms | "
                            + "2D page: %d vertices = %d triangles, %d draw calls, %d text calls / %d glyphs, %d shapes%n",
                    1000.0 / wall, statDraw / 1e6 / statFrames, statSubmit / 1e6 / statFrames,
                    lastVertices, lastVertices / 3, lastSegments, statTextCalls / statFrames, statChars / statFrames, statShapes / statFrames);
            statDraw = statSubmit = statFrames = 0;
            statTextCalls = statChars = statShapes = 0;
            statLastPrint = System.nanoTime();
        }
    }
    private final List<Runnable> events = new ArrayList<>();

    // ---------------------------------------------------------------- AWT wheel listeners (Processing 1.5.1 sketches add one)
    private final List<java.awt.event.MouseWheelListener> wheelListeners = new ArrayList<>();
    private java.awt.Component wheelSource;

    /**
     * Processing 1.5.1 has no mouseWheel() hook, so sketches add an AWT listener. GLIMB delivers the
     * wheel to the listeners instead of calling mouseWheel(int) (so a sketch that does both gets each
     * notch once).
     */
    public void addMouseWheelListener(java.awt.event.MouseWheelListener l) {
        wheelListeners.add(l);
    }

    private void deliverWheel(int notches) {
        if (wheelSource == null) {
            wheelSource = new java.awt.Canvas();
        }
        java.awt.event.MouseWheelEvent e = new java.awt.event.MouseWheelEvent(wheelSource,
                java.awt.event.MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0, mouseX, mouseY, 0, false,
                java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, notches);
        for (java.awt.event.MouseWheelListener l : new ArrayList<>(wheelListeners)) {
            l.mouseWheelMoved(e);
        }
    }

    /** Opens the window, runs setup() once and draw() every frame until the window is closed. */
    public static void run(PSketch sketch, String title) {
        sketch.title = title;
        sketch.runLoop();
    }

    private void runLoop() {
        backend = new LwjglGraphicsBackend();
        backend.initialize();
        try {
            window = backend.getWindowHandle();
            GLFW.glfwSetWindowTitle(window, title);
            installCallbacks();
            startNanos = System.nanoTime();
            g = new PGraphics(this);
            setup();
            if (!sized) {
                size(width, height);
            }
            while (!GLFW.glfwWindowShouldClose(window)) {
                GLFW.glfwPollEvents();
                List<Runnable> now = new ArrayList<>(events);
                events.clear();
                for (Runnable r : now) {
                    r.run();
                }
                long t0 = System.nanoTime();
                beginFrame();
                draw();
                long t1 = System.nanoTime();
                endFrame();
                if (STATS) {
                    stats(t0, t1, System.nanoTime());
                }
                frameCount++;
                pmouseX = mouseX;
                pmouseY = mouseY;
            }
        } finally {
            closeGraphics();
            backend.shutdown();
        }
    }

    /** Sets the sketch size and fits the window to it (scaled for the monitor, kept on screen). */
    public void size(int w, int h, Object... renderer) {
        if (renderer.length > 0 && String.valueOf(renderer[0]).contains("glgraphics")) {
            if (!(g instanceof com.glmb.compat.glgraphics.GLGraphics)) {
                width = w;
                height = h;
                g = new com.glmb.compat.glgraphics.GLGraphics(this);
            }
        }
        if (g != null) {
            g.width = w;
            g.height = h;
        }
        sized = true;
        logicalW = w;
        logicalH = h;
        width = w;
        height = h;
        float[] sx = new float[1], sy = new float[1];
        GLFW.glfwGetWindowContentScale(window, sx, sy);
        float scale = Math.max(1f, sx[0]);
        int ww = Math.round(w * scale), wh = Math.round(h * scale);
        long monitor = GLFW.glfwGetPrimaryMonitor();
        if (monitor != 0) {
            int[] mx = new int[1], my = new int[1], mw = new int[1], mh = new int[1];
            GLFW.glfwGetMonitorWorkarea(monitor, mx, my, mw, mh);
            if (mw[0] > 0 && mh[0] > 0) {
                float fit = Math.min(1f, Math.min((mw[0] - 20f) / ww, (mh[0] - 60f) / wh));
                if (fit < 1f) {
                    ww = Math.round(ww * Math.max(fit, 0.3f));
                    wh = Math.round(wh * Math.max(fit, 0.3f));
                }
                GLFW.glfwSetWindowSize(window, ww, wh);
                GLFW.glfwSetWindowPos(window, mx[0] + (mw[0] - ww) / 2, my[0] + Math.max(30, (mh[0] - wh) / 2));
                return;
            }
        }
        GLFW.glfwSetWindowSize(window, ww, wh);
    }

    public void frameRate(float fps) {
        // the window presents with vsync; a sketch asking for 60 gets the display rate
    }

    public void hint(int which) {
    }

    public void smooth() {
    }

    public void noSmooth() {
    }

    public void exit() {
        GLFW.glfwSetWindowShouldClose(window, true);
    }

    // ---------------------------------------------------------------- frame: 2D drawing state
    private int fillColor = 0xFFFFFFFF;
    private int strokeColor = 0xFF000000;
    private boolean doFill = true;
    private boolean doStroke = true;
    private float strokeW = 1;
    private int ellipseMode = CENTER;
    private int rectMode = CORNER;
    private int backgroundColor = 0xFFC8C8C8;
    private PFont currentFont;
    private float textSize = 12;
    private Texture frameImage;
    private final List<float[]> shape = new ArrayList<>();
    private float[] m = { 1, 0, 0, 0, 1, 0 };                 // a, b, tx / c, d, ty: x' = a x + b y + tx, y' = c x + d y + ty
    private final Deque<float[]> matrixStack = new ArrayDeque<>();

    private void beginFrame() {
        float[] fw = new float[1];
        int[] ww = new int[1], wh = new int[1];
        GLFW.glfwGetWindowSize(window, ww, wh);
        if (ww[0] > 0 && wh[0] > 0) {
            // the sketch keeps its width; its height follows the window's shape, so a shorter window scrolls instead of squashing
            height = Math.max(1, Math.round(logicalW * (wh[0] / (float) ww[0])));
        }
        width = logicalW;
        int tw = width * SUPERSAMPLE, th = height * SUPERSAMPLE;
        if (renderer2d == null || renderer2d.getWidth() != tw || renderer2d.getHeight() != th) {
            if (renderer2d != null) {
                renderer2d.close();
            }
            renderer2d = new GLMB2DGpuRenderer(backend, tw, th, 600_000);
            canvas = new GLMB2DCanvas(tw, th);
        }
        canvas.beginFrame();
        m = new float[] { SUPERSAMPLE, 0, 0, 0, SUPERSAMPLE, 0 };
        matrixStack.clear();
        frameImage = null;
        fillColor = 0xFFFFFFFF;
        strokeColor = 0xFF000000;
        doFill = true;
        doStroke = true;
        strokeW = 1;
    }

    private void endFrame() {
        ensureFontAtlas();
        GLMB2DRenderer.RenderPacket packet = packer.prepare(canvas.finish());
        if (STATS) {
            lastVertices = packet.vertexCount();
            lastSegments = packet.segments().size();
        }
        renderer2d.render(packet, frameImage, fontTexture,
                ((backgroundColor >> 16) & 255) / 255f, ((backgroundColor >> 8) & 255) / 255f,
                (backgroundColor & 255) / 255f, 1f);
        backend.presentToWindow(renderer2d.getRenderTarget());
    }

    private void closeGraphics() {
        if (renderer2d != null) {
            renderer2d.close();
        }
        if (fontTexture != null) {
            fontTexture.close();
        }
    }

    // ---------------------------------------------------------------- colour
    /** Processing's colour rules: one int <= 255 with no alpha bits is a grey level, otherwise ARGB. */
    private static int asColor(int c) {
        if ((c & 0xFF000000) == 0 && c >= 0 && c <= 255) {
            return 0xFF000000 | (c << 16) | (c << 8) | c;
        }
        return c;
    }

    public final int color(int gray) {
        return asColor(gray);
    }

    public final int color(float gray) {
        int g = clampByte(gray);
        return 0xFF000000 | (g << 16) | (g << 8) | g;
    }

    public final int color(float gray, float alpha) {
        int g = clampByte(gray);
        return (clampByte(alpha) << 24) | (g << 16) | (g << 8) | g;
    }

    public final int color(float r, float g, float b) {
        return 0xFF000000 | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b);
    }

    public final int color(float r, float g, float b, float a) {
        return (clampByte(a) << 24) | (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b);
    }

    public final float red(int c) {
        return (c >> 16) & 255;
    }

    public final float green(int c) {
        return (c >> 8) & 255;
    }

    public final float blue(int c) {
        return c & 255;
    }

    public final float alpha(int c) {
        return (c >>> 24) & 255;
    }

    private static int clampByte(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }

    public void background(int c) {
        backgroundColor = asColor(c);
        canvas.beginFrame();                       // background() clears everything drawn so far this frame
        frameImage = null;
    }

    public void background(float r, float g, float b) {
        background(color(r, g, b));
    }

    public void fill(int c) {
        fillColor = asColor(c);
        doFill = true;
    }

    public void fill(float gray) {
        fill(color(gray));
    }

    public void fill(int c, float alpha) {
        int base = asColor(c);
        fillColor = (clampByte(alpha) << 24) | (base & 0xFFFFFF);
        doFill = true;
    }

    public void fill(float r, float g, float b) {
        fill(color(r, g, b));
    }

    public void fill(float r, float g, float b, float a) {
        fill(color(r, g, b, a));
    }

    public void noFill() {
        doFill = false;
    }

    public void stroke(int c) {
        strokeColor = asColor(c);
        doStroke = true;
    }

    public void stroke(float gray) {
        stroke(color(gray));
    }

    public void stroke(float r, float g, float b) {
        stroke(color(r, g, b));
    }

    public void stroke(float r, float g, float b, float a) {
        stroke(color(r, g, b, a));
    }

    public void noStroke() {
        doStroke = false;
    }

    public void strokeWeight(float w) {
        strokeW = w;
    }

    public void ellipseMode(int mode) {
        ellipseMode = mode;
    }

    public void rectMode(int mode) {
        rectMode = mode;
    }

    private static GLMB2DCanvas.Color c2d(int argb) {
        return new GLMB2DCanvas.Color(((argb >> 16) & 255) / 255f, ((argb >> 8) & 255) / 255f,
                (argb & 255) / 255f, ((argb >>> 24) & 255) / 255f);
    }

    // ---------------------------------------------------------------- transforms
    public void pushMatrix() {
        matrixStack.push(m.clone());
    }

    public void popMatrix() {
        m = matrixStack.pop();
    }

    public void translate(float x, float y) {
        m[2] += m[0] * x + m[1] * y;
        m[5] += m[3] * x + m[4] * y;
    }

    public void scale(float s) {
        scale(s, s);
    }

    public void scale(float sx, float sy) {
        m[0] *= sx;
        m[3] *= sx;
        m[1] *= sy;
        m[4] *= sy;
    }

    public void rotate(float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        float a0 = m[0], b0 = m[1], c0 = m[3], d0 = m[4];
        m[0] = a0 * c + b0 * s;
        m[1] = -a0 * s + b0 * c;
        m[3] = c0 * c + d0 * s;
        m[4] = -c0 * s + d0 * c;
    }

    private float tx(float x, float y) {
        return m[0] * x + m[1] * y + m[2];
    }

    private float ty(float x, float y) {
        return m[3] * x + m[4] * y + m[5];
    }

    // ---------------------------------------------------------------- shapes
    private void tri(float x1, float y1, float x2, float y2, float x3, float y3, GLMB2DCanvas.Color c) {
        canvas.triangle(tx(x1, y1), ty(x1, y1), tx(x2, y2), ty(x2, y2), tx(x3, y3), ty(x3, y3), c);
    }

    /** A filled polygon as a fan from its first point (fine for convex and star-shaped outlines). */
    private void fan(List<float[]> pts, int argb) {
        GLMB2DCanvas.Color c = c2d(argb);
        for (int i = 1; i + 1 < pts.size(); i++) {
            float[] a = pts.get(0), b = pts.get(i), d = pts.get(i + 1);
            tri(a[0], a[1], b[0], b[1], d[0], d[1], c);
        }
    }

    /** A thick segment as two triangles (butt ends), in sketch coordinates. */
    private void segment(float x1, float y1, float x2, float y2, float w, int argb) {
        float dx = x2 - x1, dy = y2 - y1, len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-6f) {
            return;
        }
        float nx = -dy / len * w / 2, ny = dx / len * w / 2;
        GLMB2DCanvas.Color c = c2d(argb);
        tri(x1 + nx, y1 + ny, x2 + nx, y2 + ny, x2 - nx, y2 - ny, c);
        tri(x1 + nx, y1 + ny, x2 - nx, y2 - ny, x1 - nx, y1 - ny, c);
    }

    private void outline(List<float[]> pts, boolean closed) {
        int n = pts.size();
        for (int i = 0; i + 1 < n; i++) {
            segment(pts.get(i)[0], pts.get(i)[1], pts.get(i + 1)[0], pts.get(i + 1)[1], strokeW, strokeColor);
        }
        if (closed && n > 2) {
            segment(pts.get(n - 1)[0], pts.get(n - 1)[1], pts.get(0)[0], pts.get(0)[1], strokeW, strokeColor);
        }
    }

    private void polygon(List<float[]> pts, boolean closed) {
        statShapes++;
        if (doFill) {
            fan(pts, fillColor);
        }
        if (doStroke) {
            outline(pts, closed);
        }
    }

    public void rect(float x, float y, float w, float h) {
        if (rectMode == CENTER) {
            x -= w / 2;
            y -= h / 2;
        } else if (rectMode == CORNERS) {
            w -= x;
            h -= y;
        }
        polygon(List.of(new float[] { x, y }, new float[] { x + w, y }, new float[] { x + w, y + h }, new float[] { x, y + h }), true);
    }

    public void ellipse(float x, float y, float w, float h) {
        statShapes++;
        float cx = x, cy = y, rx = w / 2, ry = h / 2;
        if (ellipseMode == CORNER) {
            cx = x + rx;
            cy = y + ry;
        } else if (ellipseMode == RADIUS) {
            rx = w;
            ry = h;
        }
        int n = Math.max(16, Math.min(64, (int) (Math.max(rx, ry) * Math.abs(m[0]) * 0.8f)));
        List<float[]> pts = new ArrayList<>(n + 1);
        pts.add(new float[] { cx, cy });
        for (int i = 0; i <= n; i++) {
            float a = TWO_PI * i / n;
            pts.add(new float[] { cx + (float) Math.cos(a) * rx, cy + (float) Math.sin(a) * ry });
        }
        if (doFill) {
            fan(pts, fillColor);
        }
        if (doStroke) {
            outline(pts.subList(1, pts.size()), false);
        }
    }

    public void line(float x1, float y1, float x2, float y2) {
        if (doStroke) {
            segment(x1, y1, x2, y2, strokeW, strokeColor);
        }
    }

    public void triangle(float x1, float y1, float x2, float y2, float x3, float y3) {
        polygon(List.of(new float[] { x1, y1 }, new float[] { x2, y2 }, new float[] { x3, y3 }), true);
    }

    public void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4) {
        polygon(List.of(new float[] { x1, y1 }, new float[] { x2, y2 }, new float[] { x3, y3 }, new float[] { x4, y4 }), true);
    }

    public void beginShape() {
        shape.clear();
    }

    public void vertex(float x, float y) {
        shape.add(new float[] { x, y });
    }

    public void endShape() {
        endShape(OPEN);
    }

    public void endShape(int mode) {
        statShapes++;
        List<float[]> pts = new ArrayList<>(shape);
        if (doFill && pts.size() > 2) {
            fan(pts, fillColor);
        }
        if (doStroke) {
            outline(pts, mode == CLOSE);
        }
        shape.clear();
    }

    // ---------------------------------------------------------------- images
    /** Draws a GLMB texture (one image texture per frame). */
    public void image(Texture texture, float x, float y, float w, float h) {
        if (texture == null) {
            return;
        }
        if (frameImage != null && frameImage != texture) {
            throw new IllegalStateException("PSketch draws one image texture per frame");
        }
        frameImage = texture;
        canvas.image(tx(x, y), ty(x, y), w * m[0], h * m[4], 0, 0, 1, 1, GLMB2DCanvas.Color.WHITE);
    }

    // ---------------------------------------------------------------- the window's pixels
    /** After loadPixels(): the window's last finished frame, ARGB, width x height, rows top to bottom. */
    public int[] pixels;

    /**
     * Reads the window's last finished frame into {@link #pixels}. In GLIMB the picture is put together when
     * draw() ends, so during draw() this is the previous frame, complete (one frame behind) - right for saving
     * or sending frames (e.g. ANA DROP TETHER). Drawing into pixels (updatePixels) is not supported.
     */
    public void loadPixels() {
        if (pixels == null || pixels.length != width * height) {
            pixels = new int[width * height];
        }
        if (renderer2d == null) {
            return;
        }
        int tw = renderer2d.getWidth(), th = renderer2d.getHeight();
        int fbo = backend.glFramebufferName(renderer2d.getRenderTarget());
        int prevRead = org.lwjgl.opengl.GL11C.glGetInteger(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER_BINDING);
        ByteBuffer buf = org.lwjgl.system.MemoryUtil.memAlloc(tw * th * 4);
        try {
            org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER, fbo);
            org.lwjgl.opengl.GL11C.glPixelStorei(org.lwjgl.opengl.GL11C.GL_PACK_ALIGNMENT, 1);
            org.lwjgl.opengl.GL11C.glReadPixels(0, 0, tw, th, org.lwjgl.opengl.GL11C.GL_RGBA, org.lwjgl.opengl.GL11C.GL_UNSIGNED_BYTE, buf);
            org.lwjgl.opengl.GL30C.glBindFramebuffer(org.lwjgl.opengl.GL30C.GL_READ_FRAMEBUFFER, prevRead);
            int ss = Math.max(1, tw / Math.max(1, width));
            float inv = 1f / (ss * ss);
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int r = 0, g = 0, b = 0;
                    for (int j = 0; j < ss; j++) {
                        int row = th - 1 - (y * ss + j);                 // GL rows run bottom-up
                        if (row < 0) {
                            continue;
                        }
                        for (int i = 0; i < ss; i++) {
                            int col = Math.min(tw - 1, x * ss + i);
                            int o = (row * tw + col) * 4;
                            r += buf.get(o) & 255;
                            g += buf.get(o + 1) & 255;
                            b += buf.get(o + 2) & 255;
                        }
                    }
                    pixels[y * width + x] = 0xFF000000 | (Math.round(r * inv) << 16) | (Math.round(g * inv) << 8) | Math.round(b * inv);
                }
            }
        } finally {
            org.lwjgl.system.MemoryUtil.memFree(buf);
            backend.externalStateChanged();
        }
    }

    public PImage createImage(int w, int h, int format) {
        return new PImage(w, h, format);
    }

    /** Loads a PNG/JPEG/GIF/BMP from the data folder (or a path). */
    public PImage loadImage(String name) {
        try (InputStream in = createInput(name)) {
            java.awt.image.BufferedImage im = in == null ? null : javax.imageio.ImageIO.read(in);
            if (im == null) {
                System.err.println("loadImage: cannot read " + name);
                return null;
            }
            PImage p = new PImage(im.getWidth(), im.getHeight(), im.getColorModel().hasAlpha() ? ARGB : RGB);
            im.getRGB(0, 0, p.width, p.height, p.pixels, 0, p.width);
            return p;
        } catch (IOException e) {
            System.err.println("loadImage: " + e);
            return null;
        }
    }

    /** Draws an image at its own size. */
    public void image(PImage img, float x, float y) {
        if (img != null) {
            image(img, x, y, img.width, img.height);
        }
    }

    /** Draws an image (its pixels are uploaded to the GPU only when they changed). */
    public void image(PImage img, float x, float y, float w, float h) {
        if (img == null) {
            return;
        }
        Texture texture = img.gpuTexture(backend);
        if (img instanceof com.glmb.compat.glgraphics.GLTexture) {
            image(texture, x, y, w, h);                       // a GPU texture: already the right way up
            return;
        }
        // a PImage is uploaded with GL's rows (bottom-up), so it is drawn with v running 1 -> 0
        if (frameImage != null && frameImage != texture) {
            throw new IllegalStateException("PSketch draws one image texture per frame");
        }
        frameImage = texture;
        canvas.image(tx(x, y), ty(x, y), w * m[0], h * m[4], 0, 1, 1, 0, GLMB2DCanvas.Color.WHITE);
    }

    // ---------------------------------------------------------------- fonts and text
    /** A font made from a TTF in the sketch's data folder; drawn as SDF text at any size. */
    public static final class PFont {
        final int index;
        final float size;
        final java.awt.Font awt;

        PFont(int index, float size, java.awt.Font awt) {
            this.index = index;
            this.size = size;
            this.awt = awt;
        }

        /** Advance of c as a fraction of the font size, like Processing's PFont.width(). */
        public float width(char c) {
            return (float) awt.deriveFont(1000f).getStringBounds(String.valueOf(c),
                    new java.awt.font.FontRenderContext(null, true, true)).getWidth() / 1000f;
        }

        public float getSize() {
            return size;
        }
    }

    private static final float ATLAS_PT = 42f;
    private final Map<String, Integer> fontIndex = new LinkedHashMap<>();
    private final List<GLMB2DFont> fontsRaw = new ArrayList<>();
    private final List<java.awt.Font> fontsAwt = new ArrayList<>();
    private List<GLMB2DFont> fontsStacked;
    private Texture fontTexture;

    public PFont createFont(String name, float size) {
        return createFont(name, size, true);
    }

    public PFont createFont(String name, float size, boolean smooth) {
        Integer idx = fontIndex.get(name);
        if (idx == null) {
            java.awt.Font awt;
            try (InputStream in = createInput(name)) {
                awt = in != null
                        ? java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, in)
                        : new java.awt.Font(name, java.awt.Font.PLAIN, 12);
            } catch (Exception e) {
                awt = new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 12);
            }
            idx = fontsRaw.size();
            fontsRaw.add(GLMB2DFont.create(awt.deriveFont(ATLAS_PT)));
            fontsAwt.add(awt);
            fontIndex.put(name, idx);
            fontsStacked = null;
        }
        return new PFont(idx, size, fontsAwt.get(idx));
    }

    private void ensureFontAtlas() {
        if (fontsStacked != null || fontsRaw.isEmpty()) {
            return;
        }
        GLMB2DFont.Stack stack = GLMB2DFont.stack(fontsRaw);
        if (fontTexture != null) {
            fontTexture.close();
        }
        fontTexture = backend.createTexture(new TextureDescriptor(stack.width(), stack.height(), TextureFormat.RGBA8, TextureUsage.SAMPLED));
        fontTexture.upload(stack.pixels());
        fontsStacked = stack.fonts();
    }

    public void textFont(PFont f) {
        currentFont = f;
        textSize = f.size;
    }

    public void textFont(PFont f, float size) {
        currentFont = f;
        textSize = size;
    }

    public void textSize(float s) {
        textSize = s;
    }

    public void text(char c, float x, float y) {
        text(String.valueOf(c), x, y);
    }

    public void text(int v, float x, float y) {
        text(String.valueOf(v), x, y);
    }

    public void text(float v, float x, float y) {
        text(nfDefault(v), x, y);
    }

    /** Left-aligned text with its baseline at y, in the current fill colour. */
    public void text(String s, float x, float y) {
        if (currentFont == null || s == null) {
            return;
        }
        ensureFontAtlas();
        GLMB2DFont f = fontsStacked.get(currentFont.index);
        statTextCalls++;
        statChars += s.length();
        float scale = textSize / ATLAS_PT * (float) Math.sqrt(Math.abs(m[0] * m[4] - m[1] * m[3]));
        canvas.text(s, tx(x, y), ty(x, y), f, c2d(fillColor), 0f, scale);
    }

    public float textWidth(String s) {
        if (currentFont == null) {
            return 0;
        }
        return (float) currentFont.awt.deriveFont(textSize).getStringBounds(s,
                new java.awt.font.FontRenderContext(null, true, true)).getWidth();
    }

    // ---------------------------------------------------------------- cursor
    private final Map<Integer, Long> cursors = new HashMap<>();
    private int currentCursor = -1;

    public void cursor(int kind) {
        if (kind == currentCursor) {
            return;
        }
        currentCursor = kind;
        int shape = kind == HAND ? GLFW.GLFW_POINTING_HAND_CURSOR
                : kind == MOVE ? GLFW.GLFW_RESIZE_ALL_CURSOR
                : kind == CROSS ? GLFW.GLFW_CROSSHAIR_CURSOR
                : kind == TEXT ? GLFW.GLFW_IBEAM_CURSOR
                : GLFW.GLFW_ARROW_CURSOR;
        long c = cursors.computeIfAbsent(shape, GLFW::glfwCreateStandardCursor);
        GLFW.glfwSetCursor(window, c);
    }

    public void cursor() {
        cursor(ARROW);
    }

    public void noCursor() {
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_HIDDEN);
    }

    // ---------------------------------------------------------------- input
    private float[] toSketch(double wx, double wy) {
        int[] ww = new int[1], wh = new int[1];
        GLFW.glfwGetWindowSize(window, ww, wh);
        float sx = ww[0] > 0 ? width / (float) ww[0] : 1f;
        float sy = wh[0] > 0 ? height / (float) wh[0] : 1f;
        return new float[] { (float) wx * sx, (float) wy * sy };
    }

    private void installCallbacks() {
        GLFW.glfwSetCursorPosCallback(window, (w, x, y) -> events.add(() -> {
            float[] p = toSketch(x, y);
            mouseX = Math.round(p[0]);
            mouseY = Math.round(p[1]);
            if (mousePressed) {
                mouseDragged();
            } else {
                mouseMoved();
            }
        }));
        GLFW.glfwSetMouseButtonCallback(window, (w, button, action, mods) -> events.add(() -> {
            mouseButton = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? RIGHT : button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE ? CENTER : LEFT;
            if (action == GLFW.GLFW_PRESS) {
                mousePressed = true;
                mousePressed();
            } else if (action == GLFW.GLFW_RELEASE) {
                mousePressed = false;
                mouseReleased();
            }
        }));
        GLFW.glfwSetScrollCallback(window, (w, dx, dy) -> events.add(() -> {
            int notches = (int) Math.round(-dy);
            if (notches == 0 && dy != 0) {
                notches = dy > 0 ? -1 : 1;
            }
            if (notches != 0) {
                if (wheelListeners.isEmpty()) {
                    mouseWheel(notches);
                } else {
                    deliverWheel(notches);
                }
            }
        }));
        GLFW.glfwSetKeyCallback(window, (w, k, scancode, action, mods) -> events.add(() -> keyEvent(k, action)));
        GLFW.glfwSetCharCallback(window, (w, codepoint) -> events.add(() -> {
            key = (char) codepoint;
            keyCode = Character.toUpperCase(key);
            keyPressed = true;
            keyPressed();
        }));
        GLFW.glfwSetWindowFocusCallback(window, (w, focused) -> events.add(() -> {
            if (!focused) {
                heldKeys = 0;
                keyPressed = false;
                mousePressed = false;
                focusLost();
            }
        }));
    }

    private void keyEvent(int k, int action) {
        if (action == GLFW.GLFW_REPEAT) {
            action = GLFW.GLFW_PRESS;
            heldKeys--;                       // a repeat is not a new key held down
        }
        if (action == GLFW.GLFW_PRESS) {
            heldKeys++;
        } else if (action == GLFW.GLFW_RELEASE) {
            heldKeys = Math.max(0, heldKeys - 1);
        }
        keyPressed = heldKeys > 0;
        int coded = switch (k) {
            case GLFW.GLFW_KEY_LEFT -> LEFT;
            case GLFW.GLFW_KEY_RIGHT -> RIGHT;
            case GLFW.GLFW_KEY_UP -> UP;
            case GLFW.GLFW_KEY_DOWN -> DOWN;
            case GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT -> SHIFT;
            case GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL -> CONTROL;
            case GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT -> ALT;
            default -> -1;
        };
        char special = switch (k) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> ENTER;
            case GLFW.GLFW_KEY_BACKSPACE -> BACKSPACE;
            case GLFW.GLFW_KEY_TAB -> TAB;
            case GLFW.GLFW_KEY_ESCAPE -> ESC;
            case GLFW.GLFW_KEY_DELETE -> DELETE;
            default -> 0;
        };
        if (coded < 0 && special == 0) {
            return;                           // printable keys arrive through the char callback
        }
        if (coded >= 0) {
            key = CODED;
            keyCode = coded;
        } else {
            key = special;
            keyCode = special;
        }
        if (action == GLFW.GLFW_PRESS) {
            keyPressed();
            if (key == ESC) {
                exit();                      // as in Processing, Esc quits
            }
        } else if (action == GLFW.GLFW_RELEASE) {
            keyReleased();
        }
    }

    // ---------------------------------------------------------------- time
    public int millis() {
        return (int) ((System.nanoTime() - startNanos) / 1_000_000L);
    }

    public static int second() {
        return Calendar.getInstance().get(Calendar.SECOND);
    }

    public static int minute() {
        return Calendar.getInstance().get(Calendar.MINUTE);
    }

    public static int hour() {
        return Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
    }

    public static int day() {
        return Calendar.getInstance().get(Calendar.DAY_OF_MONTH);
    }

    public static int month() {
        return Calendar.getInstance().get(Calendar.MONTH) + 1;
    }

    public static int year() {
        return Calendar.getInstance().get(Calendar.YEAR);
    }

    // ---------------------------------------------------------------- maths (Processing's float versions)
    public static float abs(float n) {
        return Math.abs(n);
    }

    public static int abs(int n) {
        return Math.abs(n);
    }

    public static float sq(float n) {
        return n * n;
    }

    public static float sqrt(float n) {
        return (float) Math.sqrt(n);
    }

    public static float pow(float a, float b) {
        return (float) Math.pow(a, b);
    }

    public static float exp(float a) {
        return (float) Math.exp(a);
    }

    public static float log(float a) {
        return (float) Math.log(a);
    }

    public static float sin(float a) {
        return (float) Math.sin(a);
    }

    public static float cos(float a) {
        return (float) Math.cos(a);
    }

    public static float tan(float a) {
        return (float) Math.tan(a);
    }

    public static float asin(float a) {
        return (float) Math.asin(a);
    }

    public static float acos(float a) {
        return (float) Math.acos(a);
    }

    public static float atan(float a) {
        return (float) Math.atan(a);
    }

    public static float atan2(float y, float x) {
        return (float) Math.atan2(y, x);
    }

    public static float degrees(float r) {
        return r * RAD_TO_DEG;
    }

    public static float radians(float d) {
        return d * DEG_TO_RAD;
    }

    public static int floor(float n) {
        return (int) Math.floor(n);
    }

    public static int ceil(float n) {
        return (int) Math.ceil(n);
    }

    public static int round(float n) {
        return Math.round(n);
    }

    public static float min(float a, float b) {
        return Math.min(a, b);
    }

    public static int min(int a, int b) {
        return Math.min(a, b);
    }

    public static float min(float a, float b, float c) {
        return Math.min(a, Math.min(b, c));
    }

    public static int min(int a, int b, int c) {
        return Math.min(a, Math.min(b, c));
    }

    public static float max(float a, float b) {
        return Math.max(a, b);
    }

    public static int max(int a, int b) {
        return Math.max(a, b);
    }

    public static float max(float a, float b, float c) {
        return Math.max(a, Math.max(b, c));
    }

    public static int max(int a, int b, int c) {
        return Math.max(a, Math.max(b, c));
    }

    public static float max(float[] list) {
        float r = -Float.MAX_VALUE;
        for (float v : list) {
            r = Math.max(r, v);
        }
        return r;
    }

    public static float constrain(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static int constrain(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public static float norm(float v, float lo, float hi) {
        return (v - lo) / (hi - lo);
    }

    public static float map(float v, float a, float b, float c, float d) {
        return c + (d - c) * ((v - a) / (b - a));
    }

    public static float mag(float a, float b) {
        return (float) Math.sqrt(a * a + b * b);
    }

    public static float mag(float a, float b, float c) {
        return (float) Math.sqrt(a * a + b * b + c * c);
    }

    public static float dist(float x1, float y1, float x2, float y2) {
        return mag(x2 - x1, y2 - y1);
    }

    public static float dist(float x1, float y1, float z1, float x2, float y2, float z2) {
        return mag(x2 - x1, y2 - y1, z2 - z1);
    }

    private final Random random = new Random();

    public float random(float high) {
        return random.nextFloat() * high;
    }

    public float random(float low, float high) {
        return low + random.nextFloat() * (high - low);
    }

    public void randomSeed(long seed) {
        random.setSeed(seed);
    }

    // ---------------------------------------------------------------- strings and arrays
    public static String str(int v) {
        return String.valueOf(v);
    }

    public static String str(float v) {
        return nfDefault(v);
    }

    public static String str(boolean v) {
        return String.valueOf(v);
    }

    public static String str(char v) {
        return String.valueOf(v);
    }

    private static String nfDefault(float v) {
        return String.valueOf(v);
    }

    public static String nf(int v, int digits) {
        String s = String.valueOf(Math.abs(v));
        StringBuilder b = new StringBuilder();
        if (v < 0) {
            b.append('-');
        }
        for (int i = s.length(); i < digits; i++) {
            b.append('0');
        }
        return b.append(s).toString();
    }

    public static String nf(float v, int left, int right) {
        String s = String.format(java.util.Locale.ROOT, "%." + right + "f", Math.abs(v));
        int dot = s.indexOf('.');
        int intLen = dot < 0 ? s.length() : dot;
        StringBuilder b = new StringBuilder();
        if (v < 0) {
            b.append('-');
        }
        for (int i = intLen; i < left; i++) {
            b.append('0');
        }
        return b.append(s).toString();
    }

    public static String hex(int v) {
        return hex(v, 8);
    }

    public static String hex(int v, int digits) {
        String s = Integer.toHexString(v).toUpperCase();
        if (s.length() >= digits) {
            return s.substring(s.length() - digits);
        }
        StringBuilder b = new StringBuilder();
        for (int i = s.length(); i < digits; i++) {
            b.append('0');
        }
        return b.append(s).toString();
    }

    public static String hex(byte v) {
        return hex(v & 0xFF, 2);
    }

    public static String trim(String s) {
        return s == null ? null : s.trim();
    }

    public static String[] split(String s, char delim) {
        return split(s, String.valueOf(delim));
    }

    public static String[] split(String s, String delim) {
        List<String> out = new ArrayList<>();
        int start = 0, i;
        while ((i = s.indexOf(delim, start)) >= 0) {
            out.add(s.substring(start, i));
            start = i + delim.length();
        }
        out.add(s.substring(start));
        return out.toArray(new String[0]);
    }

    public static String[] splitTokens(String s) {
        return splitTokens(s, " \t\n\r\f ");
    }

    public static String[] splitTokens(String s, String delims) {
        java.util.StringTokenizer t = new java.util.StringTokenizer(s, delims);
        String[] out = new String[t.countTokens()];
        for (int i = 0; i < out.length; i++) {
            out[i] = t.nextToken();
        }
        return out;
    }

    public static String join(String[] parts, String sep) {
        return String.join(sep, parts);
    }

    public static void arrayCopy(Object src, Object dst) {
        System.arraycopy(src, 0, dst, 0, java.lang.reflect.Array.getLength(src));
    }

    public static void arrayCopy(Object src, Object dst, int length) {
        System.arraycopy(src, 0, dst, 0, length);
    }

    public static void arrayCopy(Object src, int srcPos, Object dst, int dstPos, int length) {
        System.arraycopy(src, srcPos, dst, dstPos, length);
    }

    public static void println(Object o) {
        System.out.println(o);
    }

    public static void println() {
        System.out.println();
    }

    public static void print(Object o) {
        System.out.print(o);
    }

    // ---------------------------------------------------------------- files
    /** The sketch folder (-Dglimb.sketchDir, or the working directory). */
    public String sketchPath() {
        return System.getProperty("glimb.sketchDir", System.getProperty("user.dir"));
    }

    /** Folder for sketchPath()/saveBytes(): -Dglimb.sketchDir, or the working directory. */
    public String sketchPath(String name) {
        String dir = System.getProperty("glimb.sketchDir", System.getProperty("user.dir"));
        File f = new File(name);
        return f.isAbsolute() ? name : new File(dir, name).getPath();
    }

    /** data/ first from the sketch folder, then from the sketch's resources (/data/...). */
    // ---------------------------------------------------------------- Processing's int(), float() ... (the converter writes parseInt(), parseFloat() ...)
    public static int parseInt(String s) { return parseInt(s, 0); }
    public static int parseInt(String s, int otherwise) {
        try { return Integer.parseInt(s.trim()); } catch (Exception e) {
            try { return (int) Float.parseFloat(s.trim()); } catch (Exception e2) { return otherwise; }
        }
    }
    public static int parseInt(float f) { return (int) f; }
    public static int parseInt(double d) { return (int) d; }
    public static int parseInt(char c) { return c; }
    public static int parseInt(byte b) { return b & 0xFF; }
    public static int parseInt(boolean b) { return b ? 1 : 0; }
    public static int[] parseInt(String[] a) { int[] o = new int[a.length]; for (int i = 0; i < a.length; i++) o[i] = parseInt(a[i]); return o; }
    public static int[] parseInt(float[] a) { int[] o = new int[a.length]; for (int i = 0; i < a.length; i++) o[i] = (int) a[i]; return o; }
    public static float parseFloat(String s) { return parseFloat(s, Float.NaN); }
    public static float parseFloat(String s, float otherwise) {
        try { return Float.parseFloat(s.trim()); } catch (Exception e) { return otherwise; }
    }
    public static float parseFloat(int i) { return i; }
    public static float parseFloat(double d) { return (float) d; }
    public static float[] parseFloat(String[] a) { float[] o = new float[a.length]; for (int i = 0; i < a.length; i++) o[i] = parseFloat(a[i]); return o; }
    public static float[] parseFloat(int[] a) { float[] o = new float[a.length]; for (int i = 0; i < a.length; i++) o[i] = a[i]; return o; }
    public static boolean parseBoolean(String s) { return s != null && s.trim().equalsIgnoreCase("true"); }
    public static boolean parseBoolean(int i) { return i != 0; }
    public static char parseChar(int i) { return (char) i; }
    public static char parseChar(byte b) { return (char) (b & 0xFF); }
    public static byte parseByte(int i) { return (byte) i; }
    public static byte parseByte(char c) { return (byte) c; }
    public static byte parseByte(float f) { return (byte) f; }

    public InputStream createInput(String name) {
        try {
            File f = new File(name);
            if (f.isAbsolute() && f.isFile()) {
                return Files.newInputStream(f.toPath());
            }
            File local = new File(sketchPath("data"), name);
            if (local.isFile()) {
                return Files.newInputStream(local.toPath());
            }
        } catch (IOException e) {
            return null;
        }
        return getClass().getResourceAsStream("/data/" + name);
    }

    public byte[] loadBytes(String name) {
        try (InputStream in = createInput(name)) {
            if (in == null) {
                File f = new File(sketchPath(name));
                return f.isFile() ? Files.readAllBytes(f.toPath()) : null;
            }
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            in.transferTo(bo);
            return bo.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    public String[] loadStrings(String name) {
        byte[] b = loadBytes(name);
        return b == null ? null : new String(b, java.nio.charset.StandardCharsets.UTF_8).split("\r?\n");
    }

    public void saveBytes(String path, byte[] data) {
        try {
            Path p = Path.of(sketchPath(path));
            if (p.getParent() != null) {
                Files.createDirectories(p.getParent());
            }
            Files.write(p, data);
        } catch (IOException e) {
            throw new RuntimeException("saveBytes(" + path + ") failed: " + e.getMessage(), e);
        }
    }

    public void saveStrings(String path, String[] lines) {
        saveBytes(path, String.join(System.lineSeparator(), lines).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** A native file dialog (blocks until the user chooses); null if cancelled. */
    public String selectInput() {
        return selectInput("Select a file...");
    }

    public String selectInput(String prompt) {
        FileDialog d = new FileDialog((Frame) null, prompt, FileDialog.LOAD);
        d.setDirectory(sketchPath(""));
        d.setVisible(true);
        String file = d.getFile();
        String dir = d.getDirectory();
        d.dispose();
        return file == null ? null : new File(dir, file).getPath();
    }

    /** A Processing-style byte reader for texture pixels: unused helper kept for sketches that upload images. */
    protected static ByteBuffer direct(byte[] b) {
        ByteBuffer bb = ByteBuffer.allocateDirect(b.length);
        bb.put(b).flip();
        return bb;
    }
}
