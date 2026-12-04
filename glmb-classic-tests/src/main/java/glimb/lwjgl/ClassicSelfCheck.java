package glimb.lwjgl;

import static org.lwjgl.glfw.GLFW.*;

import java.io.InputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import glimb.GL;
import glimb.GLC;
import glimb.Glimb;
import glimb.GlimbBloom;
import glimb.GlimbFormat;
import glimb.GlimbShader;
import glimb.GlimbTarget;
import glimb.GlimbTexture;

/**
 * GLIMB classic self-check on a real OpenGL ES 3.0 context (LWJGL standing in for Android's GLES30).
 * Prints [PASS]/[FAIL]/[SKIP] lines and "Tests failed: N".
 *
 *   1. Java 7 bytecode and no lambdas in glimb.jar (what APDE's dx 1.16 accepts)
 *   2. dialect detection and shader translation
 *   3. GLIMB's uniform path: one GL call per uniform, no glGet
 *   4. the host's GL state is exactly as it was after begin()/end(), and after setup-time creation
 *   5. the feedback guard
 *   6. bloom in every mode against a CPU reference of the same maths
 */
public final class ClassicSelfCheck {

    private int failed, passed, skipped;
    private final List<String> log = new ArrayList<>();

    public static void main(String[] args) {
        int f = new ClassicSelfCheck().run();
        System.exit(f == 0 ? 0 : 1);
    }

    public int run() {
        org.lwjgl.system.Configuration.OPENGLES_EXPLICIT_INIT.set(true);
        if (!glfwInit()) {
            System.out.println("[FAIL] GLFW could not start (no display?)");
            System.out.println("Tests failed: 1");
            return 1;
        }
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CLIENT_API, GLFW_OPENGL_ES_API);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 0);
            window = glfwCreateWindow(256, 192, "GLIMB classic self-check", 0, 0);
            if (window == 0) {
                System.out.println("[FAIL] no OpenGL ES 3.0 context available");
                System.out.println("Tests failed: 1");
                return 1;
            }
            glfwMakeContextCurrent(window);
            org.lwjgl.opengles.GLES.create(org.lwjgl.glfw.GLFW::glfwGetProcAddress);
            org.lwjgl.opengles.GLES.createCapabilities();
            checks();
        } catch (Throwable t) {
            fail("unexpected " + t);
            t.printStackTrace(System.out);
        } finally {
            if (window != 0) {
                glfwDestroyWindow(window);
            }
            glfwTerminate();
        }
        System.out.println();
        System.out.println("Passed: " + passed + "  Skipped: " + skipped);
        System.out.println("Tests failed: " + failed);
        return failed;
    }

    // ------------------------------------------------------------------

    private void checks() throws Exception {
        bytecode();

        GL raw = new LwjglES3GL();
        Glimb glimb = new Glimb(raw);
        System.out.println(glimb);
        check("OpenGL ES 3 context detected as ES300", glimb.dialect() == Glimb.Dialect.ES300);
        check("integer textures available (PACKED_INT possible)", glimb.hasIntegerTextures());

        // translation: a GLGraphics-style GLSL 1.20 shader compiles here
        GlimbShader s = glimb.shader(null, "#version 120\nvarying vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform float uGain;\n"
                + "void main() { gl_FragColor = texture2D(uChannel0, vTexCoord) * uGain; }\n");
        check("GLSL 1.20 shader translated to GLSL ES 3.00 and linked", s.program() != 0);

        uniformPath();
        hostState(glimb);
        feedbackGuard(glimb);
        bloom(glimb);
        s.dispose();
        glimb.dispose();
    }

    /** glimb.jar must be Java 7 bytecode (major 51) with no lambdas, or APDE's dx 1.16 rejects it. */
    private void bytecode() throws Exception {
        String[] classes = { "Glimb", "GlimbShader", "GlimbTexture", "GlimbTarget", "GlimbBloom", "GlimbFormat", "GL", "GLC", "android/AndroidGL" };
        int worst = 0;
        boolean lambdas = false;
        for (String c : classes) {
            try (InputStream in = Glimb.class.getResourceAsStream("/glimb/" + c + ".class")) {
                byte[] b = in.readAllBytes();
                worst = Math.max(worst, ((b[6] & 255) << 8) | (b[7] & 255));
                String text = new String(b, StandardCharsets.ISO_8859_1);
                lambdas |= text.contains("LambdaMetafactory") || text.contains("StringConcatFactory");
            }
        }
        check("glimb.jar is Java 7 bytecode (class version " + worst + " <= 51)", worst <= 51);
        check("glimb.jar has no lambdas or invokedynamic string concatenation", !lambdas);
    }

    /** Counts every call into the adapter. */
    private static final class Counting {
        int calls, gets;
        final GL gl;

        Counting(GL real) {
            InvocationHandler h = (proxy, m, a) -> {
                calls++;
                if (m.getName().startsWith("get") || m.getName().equals("isEnabled")) {
                    gets++;
                }
                try {
                    return m.invoke(real, a);
                } catch (java.lang.reflect.InvocationTargetException e) {
                    throw e.getCause();
                }
            };
            gl = (GL) Proxy.newProxyInstance(GL.class.getClassLoader(), new Class<?>[] { GL.class }, h);
        }
    }

    private void uniformPath() {
        Counting c = new Counting(new LwjglES3GL());
        Glimb glimb = new Glimb(c.gl);
        GlimbShader s = glimb.shader(null, "varying vec2 vTexCoord;\nuniform float uA;\nuniform vec3 uB;\n"
                + "void main() { gl_FragColor = vec4(uB * uA, 1.0); }\n");
        GlimbTarget t = glimb.target(8, 8, GlimbFormat.RGBA8);
        glimb.begin();
        s.set("uA", 0.5f).set("uB", 1f, 2f, 3f);          // first use: program bind + location lookups
        glimb.pass(s, t);                                   // first pass: framebuffer, viewport, quad set-up
        int calls0 = c.calls, gets0 = c.gets;
        for (int i = 0; i < 100; i++) {
            s.set("uA", i / 100f);
            s.set("uB", i, i, i);
        }
        int perUniform = (c.calls - calls0);
        int getsInLoop = c.gets - gets0;
        int calls1 = c.calls;
        for (int i = 0; i < 100; i++) {
            glimb.pass(s, t);
        }
        int perPass = c.calls - calls1;
        glimb.end();
        check("uniform set = 1 GL call (200 sets made " + perUniform + " calls)", perUniform == 200);
        check("no glGet while setting uniforms (" + getsInLoop + ")", getsInLoop == 0);
        check("repeat pass = 1 GL call, the draw (100 passes made " + perPass + " calls)", perPass == 100);
        s.dispose();
        t.dispose();
        glimb.dispose();
    }

    /** The host's state (program, framebuffer, viewport, texture units, enables) must survive GLIMB. */
    private void hostState(Glimb glimb) {
        GL gl = glimb.gl();
        // a "host renderer" state, like Processing's
        GlimbShader hostShader = glimb.shader(null, "varying vec2 vTexCoord;\nvoid main() { gl_FragColor = vec4(1.0); }\n");
        GlimbTarget hostTarget = glimb.target(32, 32, GlimbFormat.RGBA8);
        GlimbTexture hostTex = glimb.texture(4, 4, GlimbFormat.RGBA8);
        gl.useProgram(hostShader.program());
        gl.bindFramebuffer(GLC.FRAMEBUFFER, hostTarget.framebuffer());
        gl.viewport(1, 2, 30, 28);
        gl.activeTexture(GLC.TEXTURE0 + 1);
        gl.bindTexture(GLC.TEXTURE_2D, hostTex.id());
        gl.activeTexture(GLC.TEXTURE0 + 3);
        gl.enable(GLC.BLEND);
        gl.enable(GLC.DEPTH_TEST);
        int[] before = snapshot(gl);

        // setup-time creation outside begin()/end() must not disturb it either
        GlimbTexture made = glimb.texture(16, 16, GlimbFormat.RGBA16F);
        GlimbTarget madeTarget = glimb.target(16, 16, GlimbFormat.RGBA8);
        int[] afterCreate = snapshot(gl);
        check("creating textures/targets in setup() leaves the host's GL state untouched", java.util.Arrays.equals(before, afterCreate));

        GlimbBloom bloom = new GlimbBloom(glimb, 64, 48, GlimbBloom.Mode.AUTO);
        glimb.begin();
        bloom.apply(made, 0.5f, 3, 2);
        bloom.resolve(madeTarget, 1f);
        glimb.end();
        int[] after = snapshot(gl);
        check("after begin() ... bloom ... end() the host's GL state is exactly as before", java.util.Arrays.equals(before, after));
        if (!java.util.Arrays.equals(before, after)) {
            System.out.println("    before " + java.util.Arrays.toString(before));
            System.out.println("    after  " + java.util.Arrays.toString(after));
        }
        gl.disable(GLC.BLEND);
        gl.disable(GLC.DEPTH_TEST);
        gl.useProgram(0);
        gl.bindFramebuffer(GLC.FRAMEBUFFER, 0);
        gl.activeTexture(GLC.TEXTURE0);
        bloom.dispose();
        made.dispose();
        madeTarget.dispose();
        hostShader.dispose();
        hostTarget.dispose();
        hostTex.dispose();
    }

    private static int[] snapshot(GL gl) {
        int[] vp = new int[4];
        gl.getIntegerv(GLC.VIEWPORT, vp);
        int active = gl.getInteger(GLC.ACTIVE_TEXTURE);
        int[] units = new int[4];
        for (int u = 0; u < 4; u++) {
            gl.activeTexture(GLC.TEXTURE0 + u);
            units[u] = gl.getInteger(GLC.TEXTURE_BINDING_2D);
        }
        gl.activeTexture(active);
        return new int[] { gl.getInteger(GLC.CURRENT_PROGRAM), gl.getInteger(GLC.FRAMEBUFFER_BINDING),
                vp[0], vp[1], vp[2], vp[3], active, units[0], units[1], units[2], units[3],
                gl.getInteger(GLC.VERTEX_ARRAY_BINDING), gl.getInteger(GLC.ARRAY_BUFFER_BINDING),
                gl.isEnabled(GLC.BLEND) ? 1 : 0, gl.isEnabled(GLC.DEPTH_TEST) ? 1 : 0,
                gl.isEnabled(GLC.STENCIL_TEST) ? 1 : 0, gl.isEnabled(GLC.SCISSOR_TEST) ? 1 : 0,
                gl.isEnabled(GLC.CULL_FACE) ? 1 : 0 };
    }

    private void feedbackGuard(Glimb glimb) {
        GlimbShader s = glimb.shader(null, "varying vec2 vTexCoord;\nuniform sampler2D uChannel0;\n"
                + "void main() { gl_FragColor = texture2D(uChannel0, vTexCoord); }\n");
        GlimbTarget t = glimb.target(8, 8, GlimbFormat.RGBA8);
        glimb.begin();
        boolean threw = false;
        try {
            s.set("uChannel0", t.texture(), 0);
            glimb.pass(s, t);
        } catch (IllegalStateException expected) {
            threw = true;
        }
        glimb.end();
        check("drawing into a texture that is bound for sampling is refused (feedback loop)", threw);
        s.dispose();
        t.dispose();
    }

    // ------------------------------------------------------------------ bloom vs CPU

    private static final int W = 96, H = 64, RADIUS = 3, ITER = 3;
    private static final float THRESH = 0.9f, SCALE = 0.25f;

    private void bloom(Glimb glimb) {
        float[] hdr = new float[W * H * 4];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int i = (y * W + x) * 4;
                // bright spots up to ~4.0 on a dim field, deterministic
                double spot = Math.max(0, 1 - Math.hypot((x % 16) - 7.5, (y % 16) - 7.5) / 5.0);
                double h = ((x / 16) * 0.618 + (y / 16) * 0.414) % 1.0;
                hdr[i] = (float) (0.05 + spot * (0.5 + 3.5 * h));
                hdr[i + 1] = (float) (0.05 + spot * 2.0 * (1 - h));
                hdr[i + 2] = (float) (0.05 + spot * 1.5);
                hdr[i + 3] = 1f;
            }
        }
        float[] ref = cpuBloom(hdr);
        GlimbTexture src = glimb.texture(W, H, GlimbFormat.RGBA16F);
        FloatBuffer fb = ByteBuffer.allocateDirect(hdr.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(hdr).flip();
        src.upload(fb);
        GlimbTarget out = glimb.target(W, H, GlimbFormat.RGBA8);

        GlimbBloom auto = new GlimbBloom(glimb, 8, 8, GlimbBloom.Mode.AUTO);
        check("AUTO bloom picks PACKED_INT on OpenGL ES 3.0", auto.mode() == GlimbBloom.Mode.PACKED_INT);
        auto.dispose();

        for (GlimbBloom.Mode mode : new GlimbBloom.Mode[] { GlimbBloom.Mode.HALF, GlimbBloom.Mode.PACKED_FLOAT, GlimbBloom.Mode.PACKED_INT }) {
            if (mode == GlimbBloom.Mode.HALF && !glimb.canRenderToHalfFloat()) {
                skip("bloom HALF: this GPU cannot render into RGBA16F (that is what PACKED modes are for)");
                continue;
            }
            GlimbBloom bloom = new GlimbBloom(glimb, W, H, mode);
            glimb.begin();
            bloom.apply(src, THRESH, RADIUS, ITER);
            bloom.resolve(out, SCALE);
            glimb.end();
            ByteBuffer px = out.readRGBA8();
            int worst = 0, within1 = 0, lit = 0;
            for (int p = 0; p < W * H; p++) {
                int m = 0;
                for (int c = 0; c < 3; c++) {
                    int gpu = px.get(p * 4 + c) & 255;
                    int cpu = Math.round(Math.max(0f, Math.min(1f, ref[p * 4 + c] * SCALE)) * 255f);
                    m = Math.max(m, Math.abs(gpu - cpu));
                    if (cpu > 8) {
                        lit++;
                    }
                }
                worst = Math.max(worst, m);
                if (m <= 1) {
                    within1++;
                }
            }
            double share = 100.0 * within1 / (W * H);
            check(String.format("bloom %s matches the CPU reference (worst %d levels, %.2f%% within 1, %d lit channels)",
                    mode, worst, share, lit), worst <= 3 && share >= 99.0 && lit > 100);
            bloom.dispose();
        }
        src.dispose();
        out.dispose();
    }

    /** The same maths on the CPU: extract, then ITER x (horizontal + vertical) box blur, edges clamped. */
    private static float[] cpuBloom(float[] hdr) {
        float[] a = new float[W * H * 3];
        for (int p = 0; p < W * H; p++) {
            for (int c = 0; c < 3; c++) {
                a[p * 3 + c] = Math.max(halfRound(hdr[p * 4 + c]) - THRESH, 0f);
            }
        }
        float[] b = new float[a.length];
        for (int it = 0; it < ITER; it++) {
            blur(a, b, 1, 0);
            blur(b, a, 0, 1);
        }
        float[] out = new float[W * H * 4];
        for (int p = 0; p < W * H; p++) {
            for (int c = 0; c < 3; c++) {
                out[p * 4 + c] = a[p * 3 + c];
            }
        }
        return out;
    }

    private static void blur(float[] src, float[] dst, int dx, int dy) {
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                for (int c = 0; c < 3; c++) {
                    float s = 0;
                    for (int k = -RADIUS; k <= RADIUS; k++) {
                        int xx = Math.min(W - 1, Math.max(0, x + dx * k));
                        int yy = Math.min(H - 1, Math.max(0, y + dy * k));
                        s += src[(yy * W + xx) * 3 + c];
                    }
                    dst[(y * W + x) * 3 + c] = s / (2 * RADIUS + 1);
                }
            }
        }
    }

    /** The source is stored as half floats on the GPU; round the CPU input the same way. */
    private static float halfRound(float v) {
        int bits = Float.floatToIntBits(v);
        bits = (bits + 0x1000) & ~0x1FFF;            // round the 23-bit mantissa to half's 10 bits (normal range)
        return Float.intBitsToFloat(bits);
    }

    private void check(String what, boolean ok) {
        System.out.println((ok ? "[PASS] " : "[FAIL] ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }

    private void skip(String what) {
        System.out.println("[SKIP] " + what);
        skipped++;
    }

    private void fail(String what) {
        check(what, false);
    }
}
