package glimb.lwjgl;

import static org.lwjgl.glfw.GLFW.*;

import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

import glimb.Glimb;
import glimb.GlimbFormat;
import glimb.GlimbLoop;
import glimb.GlimbParams;
import glimb.GlimbMerge;
import glimb.GlimbPackage;
import glimb.GlimbPreviz;
import glimb.GlimbTarget;

/**
 * Hybrid animation on the phone's code path (OpenGL ES 3.0), with the Previz capture:
 *   1. merge: accumulations over disjoint sample ranges (different devices) combine into the
 *      same picture as one long run - the maths of the hive
 *
 *   java ... glimb.lwjgl.ClassicHybridCheck <glimb_capture_....zip> [output folder]
 */
public final class ClassicHybridCheck {

    static final int PERIOD = 3 * 3 * 112;
    private int passed, failed;

    public static void main(String[] args) throws Exception {
        Path out = args.length > 1 ? Path.of(args[1]) : Path.of("classic_hybrid_out");
        System.exit(new ClassicHybridCheck().run(Path.of(args[0]), out) == 0 ? 0 : 1);
    }

    public int run(Path zip, Path outDir) throws Exception {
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
            window = glfwCreateWindow(64, 64, "GLIMB hybrid", 0, 0);
            glfwMakeContextCurrent(window);
            org.lwjgl.opengles.GLES.create(org.lwjgl.glfw.GLFW::glfwGetProcAddress);
            org.lwjgl.opengles.GLES.createCapabilities();
            GlimbPackage pkg;
            try (java.io.InputStream in = Files.newInputStream(zip)) {
                pkg = GlimbPackage.read(in);
            }
            Glimb glimb = new Glimb(new LwjglES3GL());
            Files.createDirectories(outDir);
            merge(glimb, pkg);
            loop(glimb, pkg);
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

    // ------------------------------------------------------------------ 1. merge

    private void merge(Glimb glimb, GlimbPackage pkg) throws Exception {
        // half floats: how far apart two orders of the same 90 samples drift (Previz's RGBA16F, as in Processing)
        GlimbPreviz h = previz(glimb, pkg, false);
        h.setScene(pkg.uniforms("raytrace"));
        int f0 = Math.floorMod(pkg.lastFrame - 89, PERIOD);
        float[] h90 = range(glimb, h, 0, 89, f0);
        GlimbMerge hm = new GlimbMerge(glimb);
        GlimbTarget ha = glimb.target(pkg.width, pkg.height, GlimbFormat.RGBA16F), hb = glimb.target(pkg.width, pkg.height, GlimbFormat.RGBA16F),
                hab = glimb.target(pkg.width, pkg.height, GlimbFormat.RGBA16F);
        contribute(glimb, h, hm, ha, 0, 44, f0);
        contribute(glimb, h, hm, hb, 45, 89, f0);
        hm.mergeAverages(hab, ha.texture(), 45, hb.texture(), 45);
        double[] hs = compare(h90, floats(hab.readFloat()));
        report("RGBA16F accumulation: 2 devices vs 1 device", hs);
        System.out.println("    (half floats round each running-average step; two sample orders drift apart by this much)");
        ha.dispose();
        hb.dispose();
        hab.dispose();
        hm.dispose();
        h.dispose();
        if (!glimb.canRenderToFloat32()) {
            check("merge needs RGBA32F accumulation; this GPU cannot render it", false);
            return;
        }
        final int N = 90;
        GlimbPreviz p = previz32(glimb, pkg);
        p.setScene(pkg.uniforms("raytrace"));
        GlimbMerge m = new GlimbMerge(glimb);
        int first = Math.floorMod(pkg.lastFrame - (N - 1), PERIOD);

        // one device, 90 samples
        float[] ref = range(glimb, p, 0, N - 1, first);
        // devices A and B: samples 0..44 and 45..89, each from black
        GlimbFormat F = GlimbFormat.RGBA32F;
        GlimbTarget a = glimb.target(pkg.width, pkg.height, F);
        GlimbTarget b = glimb.target(pkg.width, pkg.height, F);
        GlimbTarget c = glimb.target(pkg.width, pkg.height, F);
        GlimbTarget ab = glimb.target(pkg.width, pkg.height, F);
        GlimbTarget ba = glimb.target(pkg.width, pkg.height, F);
        GlimbTarget abc = glimb.target(pkg.width, pkg.height, F);
        contribute(glimb, p, m, a, 0, 44, first);
        contribute(glimb, p, m, b, 45, 89, first);
        m.mergeAverages(ab, a.texture(), 45, b.texture(), 45);
        m.mergeAverages(ba, b.texture(), 45, a.texture(), 45);
        float[] two = floats(ab.readFloat());
        double[] s2 = compare(ref, two);
        report("RGBA32F: 2 devices (0-44 + 45-89) vs 1 device", s2);
        check("merge of 2 devices = one long run (RGBA32F, PSNR >= 90 dB)", s2[0] >= 90);
        check("merge order does not matter (A+B == B+A exactly)", maxDiff(two, floats(ba.readFloat())) == 0);

        // three devices, 30 samples each
        contribute(glimb, p, m, a, 0, 29, first);
        contribute(glimb, p, m, b, 30, 59, first);
        contribute(glimb, p, m, c, 60, 89, first);
        m.mergeAverages(ab, a.texture(), 30, b.texture(), 30);
        m.mergeAverages(abc, ab.texture(), 60, c.texture(), 30);
        double[] s3 = compare(ref, floats(abc.readFloat()));
        report("RGBA32F: 3 devices (30 each) vs 1 device", s3);
        check("merge of 3 devices = one long run (RGBA32F, PSNR >= 90 dB)", s3[0] >= 90);

        // the merge adds information: 45 samples alone are noisier than the merged 90
        contribute(glimb, p, m, a, 0, 44, first);
        double[] half = compare(ref, floats(a.readFloat()));
        report("1 device with only 45 samples", half);
        check("the merged picture is cleaner than either half alone", s2[0] > half[0] + 3);
        for (GlimbTarget t : new GlimbTarget[] { a, b, c, ab, ba, abc }) {
            t.dispose();
        }
        m.dispose();
        p.dispose();
    }

    // ------------------------------------------------------------------ 2. loop refinement

    /** The scene with the camera orbited by {@code degrees} around the vertical axis through the body centre (uBC). */
    static Map<String, double[]> orbit(Map<String, double[]> scene, double degrees) {
        Map<String, double[]> m = new java.util.LinkedHashMap<>(scene);
        double a = Math.toRadians(degrees), cs = Math.cos(a), sn = Math.sin(a);
        double[] c = scene.get("uBC");
        for (String v : new String[] { "uEye", "uFw", "uRg", "uUp" }) {
            double[] x = scene.get(v).clone();
            boolean point = v.equals("uEye");
            double px = x[0] - (point ? c[0] : 0), pz = x[2] - (point ? c[2] : 0);
            x[0] = px * cs + pz * sn + (point ? c[0] : 0);
            x[2] = -px * sn + pz * cs + (point ? c[2] : 0);
            m.put(v, x);
        }
        return m;
    }

    static GlimbParams clip(GlimbPackage pkg, double[] degrees) throws Exception {
        GlimbParams clip = new GlimbParams(pkg.shader("raytrace.glsl"), java.util.Set.of("uN", "uFrame", "uMoving", "uPrev", "uResolution"));
        Map<String, double[]> scene = pkg.uniforms("raytrace");
        for (double d : degrees) {
            clip.addFrame(orbit(scene, d));
        }
        return clip;
    }

    private void loop(Glimb glimb, GlimbPackage pkg) throws Exception {
        final int K = 4, PASSES = 3, PER = 4;
        GlimbPreviz p = new GlimbPreviz(glimb, pkg.width, pkg.height, pkg.shader("raytrace.glsl"), pkg.shader("bloom_extract.glsl"),
                pkg.shader("bloom_blur.glsl"), pkg.shader("display.glsl"), true, GlimbFormat.RGBA32F);
        p.setParameterFrames(clip(pkg, new double[] { 0, 3, 6, 9 }));

        // references: each frame rendered straight, 12 samples (and frame 0 with 48)
        float[][] ref = new float[K][];
        for (int f = 0; f < K; f++) {
            ref[f] = straight(glimb, p, f, PASSES * PER);
        }
        float[] ref48 = straight(glimb, p, 0, 48);
        check("the clip really moves (frame 0 and frame 3 differ)", compare(ref[0], ref[3])[0] < 40);

        for (GlimbLoop.Storage storage : GlimbLoop.Storage.values()) {
            GlimbLoop loop = new GlimbLoop(glimb, p, K, storage);
            double[] cleaner = new double[PASSES];
            for (int pass = 0; pass < PASSES; pass++) {
                for (int f = 0; f < K; f++) {
                    loop.visit(f, PER);
                }
                glimb.begin();
                loop.restore(0);
                glimb.end();
                cleaner[pass] = compare(ref48, floats(p.accumulation().readFloat()))[0];
            }
            double worst = 99;
            double worstDiff = 0;
            for (int f = 0; f < K; f++) {
                glimb.begin();
                loop.restore(f);
                glimb.end();
                float[] got = floats(p.accumulation().readFloat());
                worst = Math.min(worst, compare(ref[f], got)[0]);
                worstDiff = Math.max(worstDiff, maxDiff(ref[f], got));
            }
            System.out.println(String.format(Locale.ROOT, "  %s storage, %.2f MB a frame: after 3 passes vs straight 12 samples: worst frame PSNR %.2f dB (max diff %.5f)",
                    storage, loop.bytesPerFrame() / 1048576.0, worst, worstDiff));
            System.out.println(String.format(Locale.ROOT, "    frame 0 vs a 48-sample reference after pass 1, 2, 3: %.2f, %.2f, %.2f dB",
                    cleaner[0], cleaner[1], cleaner[2]));
            if (storage == GlimbLoop.Storage.EXACT) {
                check("EXACT loop: 3 visits of 4 samples == 12 samples straight, bit for bit", worstDiff == 0);
            } else {
                check("PACKED loop (RxGxBxA, 6 bytes/pixel): 3 visits of 4 == 12 straight (PSNR >= 45 dB)", worst >= 45);
            }
            check(storage + " loop: the clip gets cleaner every pass", cleaner[1] > cleaner[0] && cleaner[2] > cleaner[1]);
            loop.dispose();
        }
        p.dispose();
    }

    /** Frame f of the clip rendered straight: samples 0..n-1 with the loop's seeds. */
    private static float[] straight(Glimb glimb, GlimbPreviz p, int f, int n) {
        glimb.begin();
        p.selectFrame(f);
        p.restart();
        for (int k = 0; k < n; k++) {
            p.traceSample(k, GlimbLoop.seed(f, k), false);
        }
        glimb.end();
        return floats(p.accumulation().readFloat());
    }

    /** Samples k0..k1 from black; returns the raw accumulation. */
    private static float[] range(Glimb glimb, GlimbPreviz p, int k0, int k1, int firstFrame) {
        glimb.begin();
        p.restart();
        for (int k = k0; k <= k1; k++) {
            p.traceSample(k, (firstFrame + k) % PERIOD, k == 0);
        }
        glimb.end();
        return floats(p.accumulation().readFloat());
    }

    /** A device's contribution: samples k0..k1 from black, stored as the plain average of those samples. */
    private static void contribute(Glimb glimb, GlimbPreviz p, GlimbMerge m, GlimbTarget store, int k0, int k1, int firstFrame) {
        glimb.begin();
        p.restart();
        for (int k = k0; k <= k1; k++) {
            p.traceSample(k, (firstFrame + k) % PERIOD, k == 0);
        }
        float s = GlimbMerge.averageScale(k0, k1);
        m.combine(store, p.accumulation().texture(), s, p.accumulation().texture(), 0f);
        glimb.end();
    }

    static GlimbPreviz previz32(Glimb glimb, GlimbPackage pkg) throws Exception {
        return new GlimbPreviz(glimb, pkg.width, pkg.height, pkg.shader("raytrace.glsl"), pkg.shader("bloom_extract.glsl"),
                pkg.shader("bloom_blur.glsl"), pkg.shader("display.glsl"), false, GlimbFormat.RGBA32F);
    }

    static GlimbPreviz previz(Glimb glimb, GlimbPackage pkg, boolean params) throws Exception {
        return new GlimbPreviz(glimb, pkg.width, pkg.height, pkg.shader("raytrace.glsl"), pkg.shader("bloom_extract.glsl"),
                pkg.shader("bloom_blur.glsl"), pkg.shader("display.glsl"), params);
    }

    // ------------------------------------------------------------------ helpers

    /** { PSNR dB (RGB, peak 1.0), mean abs diff, max abs diff } */
    static double[] compare(float[] ref, float[] got) {
        double sq = 0, sum = 0, max = 0;
        int n = 0;
        for (int i = 0; i < ref.length; i += 4) {
            for (int c = 0; c < 3; c++) {
                double d = Math.abs(ref[i + c] - got[i + c]);
                sq += d * d;
                sum += d;
                max = Math.max(max, d);
                n++;
            }
        }
        double mse = sq / n;
        return new double[] { mse == 0 ? 99 : 10 * Math.log10(1.0 / mse), sum / n, max };
    }

    static void report(String what, double[] s) {
        System.out.println(String.format(Locale.ROOT, "  %-46s PSNR %6.2f dB | mean diff %.6f | max diff %.4f", what, s[0], s[1], s[2]));
    }

    static double maxDiff(float[] a, float[] b) {
        double m = 0;
        for (int i = 0; i < a.length; i++) {
            m = Math.max(m, Math.abs(a[i] - b[i]));
        }
        return m;
    }

    static float[] floats(FloatBuffer f) {
        float[] out = new float[f.remaining()];
        f.get(out);
        return out;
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
