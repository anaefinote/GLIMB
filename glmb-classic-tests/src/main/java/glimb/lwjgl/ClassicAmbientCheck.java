package glimb.lwjgl;

import static org.lwjgl.glfw.GLFW.*;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import glimb.Glimb;
import glimb.GlimbFormat;
import glimb.GlimbLoop;
import glimb.GlimbParams;
import glimb.GlimbPreviz;
import glimb.GlimbReproject;
import glimb.GlimbShader;
import glimb.GlimbTarget;

/**
 * Hybrid animation on an ambient scene - a still camera, a bird flying a loop, grass in the wind,
 * drifting clouds (glimb/ambient/ambient.glsl, written to Previz's tracer contract) - on the
 * phone's code path (OpenGL ES 3.0). Measured per region: ground, bird, grass, sky.
 *
 *   java ... glimb.lwjgl.ClassicAmbientCheck [output folder]
 */
public final class ClassicAmbientCheck {

    static final int W = Integer.getInteger("ambient.width", 480), H = Integer.getInteger("ambient.height", 270);
    static final int F = Integer.getInteger("ambient.frames", 48);   // frames in the loop
    static final int REF = Integer.getInteger("ambient.ref", 64);
    static final String[] REGION = { "ground", "bird", "grass", "sky" };
    private static final Set<String> PER_SAMPLE = Set.of("uN", "uFrame", "uMoving", "uPrev", "uResolution");

    private int passed, failed;
    /** The control: the same clip with the wind and the bird stopped (only the sampling moves on). */
    static boolean frozen;
    private Path outDir;

    public static void main(String[] args) throws Exception {
        Path out = args.length > 0 ? Path.of(args[0]) : Path.of("classic_ambient_out");
        System.exit(new ClassicAmbientCheck().run(out) == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ the scene

    static String resource(String name) throws Exception {
        try (InputStream in = ClassicAmbientCheck.class.getResourceAsStream("/glimb/ambient/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The bird's pose in frame f: {x, y, z, yaw}; it flies a circle once per loop. */
    static float[] pose(int f) {
        if (Boolean.getBoolean("ambient.frozen") || frozen) {
            f = 0;
        }
        double a = 2 * Math.PI * f / F;
        return new float[] { (float) (1.5 * Math.cos(a)), (float) (1.25 + 0.12 * Math.sin(2 * a)), (float) (-0.6 + 1.5 * Math.sin(a)),
                (float) (-a - Math.PI / 2) };
    }

    static Map<String, double[]> scene(int f) {
        if (Boolean.getBoolean("ambient.frozen") || frozen) {
            f = 0;
        }
        Map<String, double[]> m = new LinkedHashMap<>();
        double[] eye = { 0, 1.1, 5.2 }, target = { 0, 0.7, 0 };
        double[] fw = norm(sub(target, eye));
        double[] rg = norm(cross(fw, new double[] { 0, 1, 0 }));
        double[] up = cross(rg, fw);
        double tx = Math.tan(Math.toRadians(25));
        m.put("uAA", new double[] { 4 });
        m.put("uEye", eye);
        m.put("uFw", fw);
        m.put("uRg", rg);
        m.put("uUp", up);
        m.put("uTan", new double[] { tx, tx * H / W, 0 });
        m.put("uSun", norm(new double[] { -0.6, 0.55, -0.6 }));
        m.put("uTime", new double[] { (double) f / F });
        float[] p = pose(f);
        m.put("uBirdP", new double[] { p[0], p[1], p[2] });
        m.put("uBirdA", new double[] { p[3] });
        m.put("uFlap", new double[] { 0.55 * Math.sin(2 * Math.PI * 3.0 * f / F) });
        return m;
    }

    static double[] sub(double[] a, double[] b) { return new double[] { a[0] - b[0], a[1] - b[1], a[2] - b[2] }; }
    static double[] cross(double[] u, double[] v) {
        return new double[] { u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0] };
    }
    static double[] norm(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new double[] { a[0] / l, a[1] / l, a[2] / l };
    }

    // ------------------------------------------------------------------ run

    public int run(Path outDir) throws Exception {
        this.outDir = outDir;
        org.lwjgl.system.Configuration.OPENGLES_EXPLICIT_INIT.set(true);
        if (!glfwInit()) {
            System.out.println("[FAIL] GLFW could not start");
            return 1;
        }
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CLIENT_API, GLFW_OPENGL_ES_API);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 0);
            window = glfwCreateWindow(64, 64, "GLIMB ambient", 0, 0);
            glfwMakeContextCurrent(window);
            org.lwjgl.opengles.GLES.create(org.lwjgl.glfw.GLFW::glfwGetProcAddress);
            org.lwjgl.opengles.GLES.createCapabilities();
            Glimb glimb = new Glimb(new LwjglES3GL());
            Files.createDirectories(outDir);
            ambient(glimb);
            glimb.dispose();
        } catch (Throwable t) {
            check("unexpected " + t, false);
            t.printStackTrace(System.out);
        } finally {
            if (window != 0) {
                glfwDestroyWindow(window);
            }
            glfwTerminate();
        }
        System.out.println();
        System.out.println("Tests passed: " + passed);
        System.out.println("Tests failed: " + failed);
        return failed;
    }

    private GlimbPreviz previz(Glimb glimb, String trace, GlimbFormat acc) throws Exception {
        String pass = resource("pass.glsl");
        return new GlimbPreviz(glimb, W, H, trace, pass, pass, pass, true, acc);
    }

    private void ambient(Glimb glimb) throws Exception {
        String src = resource("ambient.glsl");
        long t0 = System.nanoTime();
        GlimbPreviz colour = previz(glimb, src, GlimbFormat.RGBA32F);
        GlimbPreviz depth = previz(glimb, GlimbReproject.depthSource(src, true, "float(gId)"), GlimbFormat.RGBA16F);
        GlimbParams clip = new GlimbParams(src, PER_SAMPLE);
        for (int f = 0; f < F; f++) {
            clip.addFrame(scene(f));
        }
        colour.setParameterFrames(clip);
        depth.setParameterFrames(clip);

        // the hook leaves the colour alone
        GlimbPreviz hooked = previz(glimb, GlimbReproject.depthSource(src, false, "float(gId)"), GlimbFormat.RGBA32F);
        hooked.setParameterFrames(clip);
        float[] a = straight(glimb, colour, 3, 2, 0), b = straight(glimb, hooked, 3, 2, 0);
        hooked.dispose();
        check("depth + id hook in the scene's tracer: colour is bit-identical", ClassicHybridCheck.maxDiff(a, b) == 0);
        long t1 = System.nanoTime();
        System.out.println(String.format(Locale.ROOT, "  %dx%d, one sample takes about %.2f s here (software GPU)", W, H, (t1 - t0) / 1e9 / 4));

        // the last frame: its reference, its regions
        final int L = F - 1;
        float[] ref = straight(glimb, colour, L, REF, 501);
        writePng(ref, "ambient_reference.png");
        int[] region = regions(glimb, depth, L);
        lastRegion = region;
        int[] count = new int[4];
        for (int r : region) {
            count[r]++;
        }
        System.out.println(String.format(Locale.ROOT, "  last frame: ground %.1f%%, bird %.1f%%, grass %.1f%%, sky %.1f%% of the pixels",
                pct(count[0]), pct(count[1]), pct(count[2]), pct(count[3])));
        check("the bird is in the shot", count[1] > 100);

        // one sample a frame for the whole loop, kept (live reprojection and gathering use the same samples)
        GlimbTarget[] samples = new GlimbTarget[F], depths = new GlimbTarget[F];
        for (int f = 0; f < F; f++) {
            samples[f] = glimb.target(W, H, GlimbFormat.RGBA32F);
            depths[f] = glimb.target(W, H, GlimbFormat.RGBA16F);
            glimb.begin();
            colour.selectFrame(f);
            colour.restart();
            colour.traceSample(f, GlimbLoop.seed(f, 0), false);     // holds cur / (f + 1)
            depth.selectFrame(f);
            depth.restart();
            depth.traceSample(0, 0, true);
            copyInto(glimb, colour.accumulation(), samples[f]);
            copyInto(glimb, depth.accumulation(), depths[f]);
            glimb.end();
        }
        float[] one = new float[ref.length];
        float[] s = floats(samples[L].readFloat());
        for (int i = 0; i < s.length; i++) {
            one[i] = s[i] * (L + 1);
        }
        System.out.println();
        System.out.println("  last frame vs a " + REF + "-sample reference        all     ground  bird    grass   sky");
        double[] pOne = row("1 sample (no history)", ref, one, region);
        // how much the converged picture itself changes from frame to frame (the light moves, not only things)
        float[] refPrev = straight(glimb, colour, L - 1, REF, 501);
        float[] refPrev8 = straight(glimb, colour, Math.max(0, L - 8), REF, 501);
        double[] drift = row("(scene) converged frame L-1 vs L", ref, refPrev, region);
        row("(scene) converged frame L-8 vs L", ref, refPrev8, region);
        System.out.println("      (the light itself moves: grass shadows sway over the ground, the bird turns against the sun)");

        // live reprojection, three ways
        GlimbReproject rp = new GlimbReproject(glimb, W, H, 32, GlimbFormat.RGBA16F);
        double[] pCam = row("reprojected, camera only", ref, live(glimb, rp, samples, depths, false), region);
        rp.object(1);
        double[] pObj = row("  + the bird's own motion", ref, live(glimb, rp, samples, depths, true), region);
        rp.shortHistory(4, 2, 3);
        double[] pAll = row("  + grass and sky keep 4", ref, live(glimb, rp, samples, depths, true), region);
        writePng(floats(rp.history().readFloat()), "ambient_live_last_frame.png");

        // gathering the 4 nearest frames (baking / the hive)
        glimb.begin();
        rp.gatherBegin(depths[L].texture(), GlimbReproject.camera(scene(L)), pose(L));
        for (int f = L - 3; f <= L; f++) {
            rp.gather(samples[f].texture(), f + 1, depths[f].texture(), GlimbReproject.camera(scene(f)), pose(f));
        }
        rp.gatherEnd();
        glimb.end();
        double[] pGat = row("gathered, 4 nearest frames", ref, floats(rp.history().readFloat()), region);
        rp.dispose();
        for (int f = 0; f < F; f++) {
            samples[f].dispose();
            depths[f].dispose();
        }

        check("live hybrid beats one sample on the whole frame", pAll[0] > pOne[0]);
        check("ground: reprojection beats one sample", pAll[1] > pOne[1]);
        check("bird: following its own motion beats camera-only reprojection", pObj[2] > pCam[2]);
        check("sky: a short history beats a long one (clouds drift)", pAll[4] > pObj[4]);

        // loop refinement: the clip plays again and again; every frame keeps its samples
        System.out.println();
        GlimbLoop loop = new GlimbLoop(glimb, colour, F, GlimbLoop.Storage.PACKED);
        double[] prev = null, first = null;
        boolean cleaner = true;
        int plays = Integer.getInteger("ambient.plays", 4);
        double[] last = null;
        for (int play = 1; play <= plays; play++) {
            for (int f = 0; f < F; f++) {
                loop.visit(f, 1);
            }
            glimb.begin();
            loop.restore(L);
            glimb.end();
            float[] got = floats(colour.accumulation().readFloat());
            last = row(String.format(Locale.ROOT, "loop refinement, after play %d (PACKED)", play), ref, got, region);
            if (prev != null) {
                cleaner &= last[0] > prev[0];
            } else {
                first = last;
            }
            prev = last;
            if (play == plays) {
                writePng(got, "ambient_loop_after_" + plays + "_plays.png");
            }
        }
        loop.dispose();
        check("loop: the whole frame gets cleaner every play", cleaner);
        // the bird is ~500 pixels: play-to-play steps are within its noise, so judge it over all plays
        check("loop: the bird gets cleaner over the plays (last vs first >= 4 dB)", last[2] >= first[2] + 4);
        check("loop: after " + plays + " plays the bird is cleaner than any reprojection gives it",
                last[2] > Math.max(pObj[2], pGat[2]));
        check("loop: after " + plays + " plays the whole frame beats live reprojection",
                last[0] > Math.max(pAll[0], pGat[0]));
        frozenControl(glimb, colour, depth, src);
        colour.dispose();
        depth.dispose();
        System.out.println(String.format(Locale.ROOT, "  (all of it took %.0f s)", (System.nanoTime() - t0) / 1e9));
    }

    /** The control: wind and bird stopped. Then reprojection must keep everything (the method is right). */
    private void frozenControl(Glimb glimb, GlimbPreviz colour, GlimbPreviz depth, String src) throws Exception {
        System.out.println();
        frozen = true;
        try {
            final int N = 16;
            GlimbParams still = new GlimbParams(src, PER_SAMPLE);
            for (int f = 0; f < N; f++) {
                still.addFrame(scene(f));
            }
            colour.setParameterFrames(still);
            depth.setParameterFrames(still);
            float[] ref = straight(glimb, colour, 0, REF, 501);
            GlimbReproject rp = new GlimbReproject(glimb, W, H, 32, GlimbFormat.RGBA16F);
            GlimbTarget sample = glimb.target(W, H, GlimbFormat.RGBA32F);
            float[] one = null;
            for (int f = 0; f < N; f++) {
                glimb.begin();
                colour.selectFrame(f);
                colour.restart();
                colour.traceSample(f, GlimbLoop.seed(f, 0), false);
                copyInto(glimb, colour.accumulation(), sample);
                depth.selectFrame(f);
                depth.restart();
                depth.traceSample(0, 0, true);
                rp.frame(sample.texture(), f + 1, depth.accumulation().texture(), GlimbReproject.camera(scene(f)), null);
                glimb.end();
                if (f == N - 1) {
                    float[] s1 = floats(sample.readFloat());
                    one = new float[s1.length];
                    for (int i = 0; i < s1.length; i++) {
                        one[i] = s1[i] * N;
                    }
                }
            }
            int[] region = regions(glimb, depth, 0);
            System.out.println("  CONTROL, wind and bird stopped, 16 frames  all     ground  bird    grass   sky");
            double[] p1 = row("1 sample", ref, one, region);
            double[] pr = row("reprojected", ref, floats(rp.history().readFloat()), region);
            check("control (nothing moves): reprojection gains >= 8 dB everywhere but the sky",
                    pr[1] >= p1[1] + 8 && pr[2] >= p1[2] + 8 && pr[3] >= p1[3] + 8);
            sample.dispose();
            rp.dispose();
        } finally {
            frozen = false;
        }
    }

    private float[] live(Glimb glimb, GlimbReproject rp, GlimbTarget[] samples, GlimbTarget[] depths, boolean withPose) {
        rp.reset();
        for (int f = 0; f < F; f++) {
            glimb.begin();
            rp.frame(samples[f].texture(), f + 1, depths[f].texture(), GlimbReproject.camera(scene(f)), withPose ? pose(f) : null);
            glimb.end();
        }
        float[] c = floats(rp.count().readFloat());
        double[] sum = new double[4];
        int[] n = new int[4];
        for (int i = 0; i < lastRegion.length; i++) {
            sum[lastRegion[i]] += c[i * 4];
            n[lastRegion[i]]++;
        }
        System.out.println(String.format(Locale.ROOT, "      (samples kept, on average: ground %.1f, bird %.1f, grass %.1f, sky %.1f)",
                sum[0] / Math.max(1, n[0]), sum[1] / Math.max(1, n[1]), sum[2] / Math.max(1, n[2]), sum[3] / Math.max(1, n[3])));
        return floats(rp.history().readFloat());
    }

    private int[] lastRegion;

    /** n samples of frame f, a plain running average, with seeds that start at {@code seed0}. */
    private static float[] straight(Glimb glimb, GlimbPreviz p, int f, int n, int seed0) {
        glimb.begin();
        p.selectFrame(f);
        p.restart();
        for (int k = 0; k < n; k++) {
            p.traceSample(k, (seed0 + k * 97) % 1008, false);
        }
        glimb.end();
        return floats(p.accumulation().readFloat());
    }

    /** What each pixel of frame f shows (the depth tracer's id). */
    private static int[] regions(Glimb glimb, GlimbPreviz depth, int f) {
        glimb.begin();
        depth.selectFrame(f);
        depth.restart();
        depth.traceSample(0, 0, true);
        glimb.end();
        float[] d = floats(depth.accumulation().readFloat());
        int[] r = new int[d.length / 4];
        for (int i = 0; i < r.length; i++) {
            r[i] = Math.max(0, Math.min(3, Math.round(d[i * 4 + 3])));
        }
        return r;
    }

    /** PSNR (RGB, peak 1) over the whole frame and each region; prints a table row. */
    private static double[] row(String what, float[] ref, float[] got, int[] region) {
        double[] sq = new double[5];
        long[] n = new long[5];
        for (int i = 0; i < region.length; i++) {
            for (int c = 0; c < 3; c++) {
                double d = ref[i * 4 + c] - got[i * 4 + c];
                sq[0] += d * d;
                n[0]++;
                sq[1 + region[i]] += d * d;
                n[1 + region[i]]++;
            }
        }
        double[] p = new double[5];
        StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, "  %-44s", what));
        for (int k = 0; k < 5; k++) {
            double mse = n[k] == 0 ? 0 : sq[k] / n[k];
            p[k] = mse == 0 ? 99 : 10 * Math.log10(1.0 / mse);
            sb.append(String.format(Locale.ROOT, "%6.2f  ", p[k]));
        }
        System.out.println(sb);
        return p;
    }

    private static double pct(int c) {
        return 100.0 * c / (W * H);
    }

    private static GlimbShader copyShader;

    private static void copyInto(Glimb glimb, GlimbTarget from, GlimbTarget to) {
        if (copyShader == null) {
            copyShader = glimb.shaderNative("in vec2 vTexCoord;\nuniform sampler2D uChannel0;\nout vec4 glimbFragColor;\n"
                    + "void main() { glimbFragColor = texelFetch(uChannel0, ivec2(gl_FragCoord.xy), 0); }\n");
        }
        copyShader.set("uChannel0", from.texture(), 0);
        glimb.pass(copyShader, to);
    }

    static float[] floats(java.nio.FloatBuffer f) {
        return ClassicHybridCheck.floats(f);
    }

    private void writePng(float[] h, String name) throws java.io.IOException {
        int[] argb = new int[W * H];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int i = ((H - 1 - y) * W + x) * 4;
                argb[y * W + x] = 0xFF000000 | (tone(h[i]) << 16) | (tone(h[i + 1]) << 8) | tone(h[i + 2]);
            }
        }
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(W, H, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, W, H, argb, 0, W);
        javax.imageio.ImageIO.write(img, "png", outDir.resolve(name).toFile());
        System.out.println("  wrote " + outDir.resolve(name));
    }

    private static int tone(float v) {
        double c = Math.max(0, v) / (1 + Math.max(0, v));
        return (int) Math.max(0, Math.min(255, Math.round(Math.pow(c, 1 / 2.2) * 255)));
    }

    void check(String what, boolean ok) {
        System.out.println((ok ? "[PASS] " : "[FAIL] ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
