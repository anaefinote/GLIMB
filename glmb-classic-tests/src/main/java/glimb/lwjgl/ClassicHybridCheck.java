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
import glimb.GlimbReproject;
import glimb.GlimbShader;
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
            if (!Boolean.getBoolean("hybrid.skipLoop")) { merge(glimb, pkg); }
            if (!Boolean.getBoolean("hybrid.skipLoop")) { loop(glimb, pkg); }
            reproject(glimb, pkg);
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

    // ------------------------------------------------------------------ 3. reprojection

    private GlimbPreviz previzOf(Glimb glimb, GlimbPackage pkg, String trace, GlimbFormat acc) throws Exception {
        return new GlimbPreviz(glimb, pkg.width, pkg.height, trace, pkg.shader("bloom_extract.glsl"),
                pkg.shader("bloom_blur.glsl"), pkg.shader("display.glsl"), true, acc);
    }

    private void reproject(Glimb glimb, GlimbPackage pkg) throws Exception {
        String src = pkg.shader("raytrace.glsl");
        GlimbPreviz colour = previzOf(glimb, pkg, src, GlimbFormat.RGBA32F);
        GlimbPreviz hooked = previzOf(glimb, pkg, GlimbReproject.depthSource(src, false), GlimbFormat.RGBA32F);
        GlimbPreviz depth = previzOf(glimb, pkg, GlimbReproject.depthSource(src, true), GlimbFormat.RGBA16F);
        Map<String, double[]> scene = pkg.uniforms("raytrace");

        // the hook leaves the colour alone
        GlimbParams still = clip(pkg, new double[] { 0 });
        colour.setParameterFrames(still);
        hooked.setParameterFrames(still);
        float[] a = straight(glimb, colour, 0, 3), b = straight(glimb, hooked, 0, 3);
        check("depth hook in the tracer: colour is bit-identical (3 samples)", maxDiff(a, b) == 0);
        hooked.dispose();

        // depth is the distance to the first hit, carried exactly enough in a half float pair
        depth.setParameterFrames(still);
        glimb.begin();
        depth.selectFrame(0);
        depth.restart();
        depth.traceSample(0, 0, true);
        glimb.end();
        float[] d = floats(depth.accumulation().readFloat());
        GlimbPreviz depth32 = previzOf(glimb, pkg, GlimbReproject.depthSource(src, true), GlimbFormat.RGBA32F);
        depth32.setParameterFrames(still);
        glimb.begin();
        depth32.selectFrame(0);
        depth32.restart();
        depth32.traceSample(0, 0, true);
        glimb.end();
        float[] d32 = floats(depth32.accumulation().readFloat());
        depth32.dispose();
        double worst = 0, near = 1e9, far = 0;
        for (int i = 0; i < d.length; i += 4) {
            worst = Math.max(worst, Math.abs((d[i + 1] + d[i + 2]) - d32[i]) / Math.max(d32[i], 1e-3));
            near = Math.min(near, d32[i]);
            far = Math.max(far, d32[i]);
        }
        System.out.println(String.format(Locale.ROOT, "  depth %.3f .. %.3f; RGBA16F hi+lo vs float32: worst relative error %.2e", near, far, worst));
        check("depth in RGBA16F (hi + lo) within 1e-4 of the distance", worst < 1e-4);

        // A. a still camera: reprojection == a plain running average
        final int F = 16;
        GlimbReproject rp = new GlimbReproject(glimb, pkg.width, pkg.height, 32, GlimbFormat.RGBA16F);
        double[] zero = new double[F];
        run(glimb, rp, colour, depth, clip(pkg, zero), scene, zero, F);
        float[] plain = straightSeeds(glimb, colour, 0, F);
        double[] still16 = compare(plain, floats(rp.history().readFloat()));
        System.out.println(String.format(Locale.ROOT, "  still camera, 16 frames: reprojected vs plain running average %.2f dB (max diff %.6f)",
                still16[0], maxDiff(plain, floats(rp.history().readFloat()))));
        check("still camera: reprojection == the running average (>= 80 dB)", still16[0] >= 80);

        // B. a turntable, 1 sample a frame, 16 frames, 1 degree a frame
        double[] deg = new double[F];
        for (int f = 0; f < F; f++) {
            deg[f] = f;
        }
        GlimbParams orbitClip = clip(pkg, deg);
        int last = F - 1;
        colour.setParameterFrames(orbitClip);
        float[] ref = straightSeeds(glimb, colour, last, 64);
        float[] one = straightSeeds(glimb, colour, last, 1);
        float[] stillF = straightSeeds(glimb, colour, last, F);
        double pOne = compare(ref, one)[0], pStill = compare(ref, stillF)[0];
        System.out.println(String.format(Locale.ROOT, "  turntable, 16 frames x 1 sample, 1 deg a frame; last frame vs a 64-sample reference:"));
        System.out.println(String.format(Locale.ROOT, "    1 sample %.2f dB | 16 samples, still camera %.2f dB", pOne, pStill));
        double[] pRep = new double[3];
        for (GlimbReproject.Filter filter : GlimbReproject.Filter.values()) {
            rp.reset();
            rp.filter(filter);
            run(glimb, rp, colour, depth, orbitClip, scene, deg, F);
            float[] got = floats(rp.history().readFloat());
            float[] counts = floats(rp.count().readFloat());
            int full = 0, fresh = 0;
            for (int i = 0; i < counts.length; i += 4) {
                if (counts[i] >= F) full++;
                if (counts[i] <= 1) fresh++;
            }
            int px = counts.length / 4;
            pRep[filter.ordinal()] = compare(ref, got)[0];
            System.out.println(String.format(Locale.ROOT, "    reprojected, %-11s %.2f dB   (kept all 16: %.1f%%, started again: %.1f%%)",
                    filter, pRep[filter.ordinal()], 100.0 * full / px, 100.0 * fresh / px));
            if (filter == GlimbReproject.Filter.CATMULL_ROM) {
                writePng(rpPng(glimb, colour, rp), "reprojected_last_frame.png");
                if (Boolean.getBoolean("hybrid.dump")) {
                    dumpF(ref, "ref.f32"); dumpF(got, "got.f32"); dumpF(one, "one.f32"); dumpF(counts, "count.f32");
                }
            }
        }
        double bestCapP = 0;
        int bestCap = 0;
        StringBuilder caps = new StringBuilder("    reprojected, Catmull-Rom, history cap:");
        rp.filter(GlimbReproject.Filter.CATMULL_ROM);
        for (int c : new int[] { 3, 4, 6 }) {
            rp.reset();
            rp.cap(c);
            run(glimb, rp, colour, depth, orbitClip, scene, deg, F);
            double pc = compare(ref, floats(rp.history().readFloat()))[0];
            caps.append(String.format(Locale.ROOT, "  %d: %.2f", c, pc));
            if (pc > bestCapP) {
                bestCapP = pc;
                bestCap = c;
            }
        }
        rp.cap(32);
        System.out.println(caps + " dB");
        check("turntable: running reprojection with a small cap beats one sample by >= 2 dB", bestCapP >= pOne + 2);

        // gather: the last frame takes every frame's sample once, straight into its own view
        double[] pGather = new double[3];
        GlimbTarget[] samples = new GlimbTarget[F], depths = new GlimbTarget[F];
        for (int f = 0; f < F; f++) {
            samples[f] = glimb.target(pkg.width, pkg.height, GlimbFormat.RGBA32F);
            depths[f] = glimb.target(pkg.width, pkg.height, GlimbFormat.RGBA16F);
            glimb.begin();
            colour.selectFrame(f);
            colour.restart();
            colour.traceSample(f, GlimbLoop.seed(f, 0), false);
            depth.selectFrame(f);
            depth.restart();
            depth.traceSample(0, 0, true);
            copyInto(glimb, colour.accumulation(), samples[f]);
            copyInto(glimb, depth.accumulation(), depths[f]);
            glimb.end();
        }
        for (GlimbReproject.Filter filter : GlimbReproject.Filter.values()) {
            rp.filter(filter);
            glimb.begin();
            float[] camF = GlimbReproject.camera(orbit(scene, deg[last]));
            rp.gatherBegin(depths[last].texture(), camF);
            for (int f = 0; f < F; f++) {
                rp.gather(samples[f].texture(), f + 1, depths[f].texture(), GlimbReproject.camera(orbit(scene, deg[f])));
            }
            rp.gatherEnd();
            glimb.end();
            float[] got = floats(rp.history().readFloat());
            pGather[filter.ordinal()] = compare(ref, got)[0];
            System.out.println(String.format(Locale.ROOT, "    gathered,    %-11s %.2f dB", filter, pGather[filter.ordinal()]));
            if (filter == GlimbReproject.Filter.CATMULL_ROM) {
                writePng(rpPng(glimb, colour, rp), "gathered_last_frame.png");
                if (Boolean.getBoolean("hybrid.dump")) {
                    dumpF(got, "gather.f32");
                }
            }
        }
        // a window: borrow only from the nearest frames (reflections slide less)
        rp.filter(GlimbReproject.Filter.CATMULL_ROM);
        double bestWindow = 0;
        int bestW = 0;
        StringBuilder win = new StringBuilder("    gathered, Catmull-Rom, last W frames:");
        for (int w : new int[] { 2, 4, 6, 8, 12, 16 }) {
            glimb.begin();
            float[] camF = GlimbReproject.camera(orbit(scene, deg[last]));
            rp.gatherBegin(depths[last].texture(), camF);
            for (int f = F - w; f < F; f++) {
                rp.gather(samples[f].texture(), f + 1, depths[f].texture(), GlimbReproject.camera(orbit(scene, deg[f])));
            }
            rp.gatherEnd();
            glimb.end();
            double pw = compare(ref, floats(rp.history().readFloat()))[0];
            win.append(String.format(Locale.ROOT, "  W=%d %.2f", w, pw));
            if (pw > bestWindow) {
                bestWindow = pw;
                bestW = w;
            }
        }
        System.out.println(win + " dB");
        // the same window on a still camera, as the ceiling
        for (int f = 0; f < F; f++) {
            samples[f].dispose();
            depths[f].dispose();
        }
        int cr = GlimbReproject.Filter.CATMULL_ROM.ordinal();
        double bestGather = Math.max(pGather[0], Math.max(pGather[1], pGather[2]));
        check("turntable: gathering beats running reprojection", bestGather > pRep[cr]);
        System.out.println(String.format(Locale.ROOT, "    best window W=%d: %.2f dB (+%.2f dB over one sample)", bestW, bestWindow, bestWindow - pOne));
        check("turntable: gathering the nearest frames beats one sample by >= 3 dB", bestWindow >= pOne + 3);
        check("turntable: Catmull-Rom history is sharper than bilinear", pRep[cr] > pRep[GlimbReproject.Filter.BILINEAR.ordinal()]);
        check("turntable: reprojection (Catmull-Rom) beats one sample", pRep[cr] > pOne);
        rp.dispose();
        colour.dispose();
        depth.dispose();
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

    /** One sample a frame through the clip, reprojected. Frame f is sample f (its own seed). */
    private static void run(Glimb glimb, GlimbReproject rp, GlimbPreviz colour, GlimbPreviz depth, GlimbParams clip,
                            Map<String, double[]> scene, double[] deg, int frames) {
        colour.setParameterFrames(clip);
        depth.setParameterFrames(clip);
        for (int f = 0; f < frames; f++) {
            glimb.begin();
            colour.selectFrame(f);
            colour.restart();
            colour.traceSample(f, GlimbLoop.seed(f, 0), false);       // holds cur / (f + 1)
            depth.selectFrame(f);
            depth.restart();
            depth.traceSample(0, 0, true);
            rp.frame(colour.accumulation().texture(), f + 1, depth.accumulation().texture(), GlimbReproject.camera(orbit(scene, deg[f])));
            glimb.end();
        }
    }

    /** n samples of clip frame f, a plain running average; sample k uses seed(k, 0) as the reprojection run does. */
    private static float[] straightSeeds(Glimb glimb, GlimbPreviz p, int f, int n) {
        glimb.begin();
        p.selectFrame(f);
        p.restart();
        for (int k = 0; k < n; k++) {
            p.traceSample(k, GlimbLoop.seed(k, 0), false);
        }
        glimb.end();
        return floats(p.accumulation().readFloat());
    }

    private Path outDir;

    private static byte[] rpPng(Glimb glimb, GlimbPreviz colour, GlimbReproject rp) {
        float[] h = floats(rp.history().readFloat());
        int w = rp.width, ht = rp.height;
        int[] argb = new int[w * ht];
        for (int y = 0; y < ht; y++) {
            for (int x = 0; x < w; x++) {
                int i = ((ht - 1 - y) * w + x) * 4;
                int r = tone(h[i]), g = tone(h[i + 1]), b = tone(h[i + 2]);
                argb[y * w + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }
        try {
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, ht, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            img.setRGB(0, 0, w, ht, argb, 0, w);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(img, "png", bo);
            return bo.toByteArray();
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    private static int tone(float v) {
        double c = v / (1 + v);
        return (int) Math.max(0, Math.min(255, Math.round(Math.pow(c, 1 / 2.2) * 255)));
    }

    private void dumpF(float[] f, String name) throws java.io.IOException {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(f.length * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.asFloatBuffer().put(f);
        java.nio.file.Files.write(outDir.resolve(name), b.array());
    }

    private void writePng(byte[] png, String name) throws java.io.IOException {
        if (outDir != null) {
            java.nio.file.Files.createDirectories(outDir);
            java.nio.file.Files.write(outDir.resolve(name), png);
            System.out.println("  wrote " + outDir.resolve(name));
        }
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
