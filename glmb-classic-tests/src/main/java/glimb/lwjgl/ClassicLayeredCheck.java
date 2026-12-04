package glimb.lwjgl;

import static org.lwjgl.glfw.GLFW.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

import glimb.Glimb;
import glimb.GlimbFormat;
import glimb.GlimbLoop;
import glimb.GlimbParams;
import glimb.GlimbPreviz;
import glimb.GlimbShader;
import glimb.GlimbTarget;

/**
 * Layered (cel-style) animation - the way anime such as Ghost in the Shell is built - on the
 * ambient scene, on the phone's code path (OpenGL ES 3.0):
 *   - the background is a held painting: one layer, converged across the whole shot
 *   - the bird is a character layer animated on twos (each drawing held for 2 frames)
 *   - the bird's shadow is its own layer
 *   - GLIMB composites them every frame
 * The clip loops; drawings keep their samples between plays (loop refinement).
 *
 *   java ... glimb.lwjgl.ClassicLayeredCheck [output folder]
 */
public final class ClassicLayeredCheck {

    static final int W = ClassicAmbientCheck.W, H = ClassicAmbientCheck.H, F = ClassicAmbientCheck.F;
    static final int ON = Integer.getInteger("layered.on", 2);          // animated on twos
    static final int D = F / ON;                                        // drawings in the loop
    static final int REF = Integer.getInteger("ambient.ref", 64);

    private int passed, failed;
    private Path outDir;

    public static void main(String[] args) throws Exception {
        Path out = args.length > 0 ? Path.of(args[0]) : Path.of("classic_layered_out");
        System.exit(new ClassicLayeredCheck().run(out) == 0 ? 0 : 1);
    }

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
            window = glfwCreateWindow(64, 64, "GLIMB layered", 0, 0);
            glfwMakeContextCurrent(window);
            org.lwjgl.opengles.GLES.create(org.lwjgl.glfw.GLFW::glfwGetProcAddress);
            org.lwjgl.opengles.GLES.createCapabilities();
            Glimb glimb = new Glimb(new LwjglES3GL());
            Files.createDirectories(outDir);
            layered(glimb);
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

    /** A layer's clip: one row per drawing (the background: one row, the painting). */
    static GlimbParams clip(String src, int layer, int rows) {
        GlimbParams p = new GlimbParams(src, ClassicAmbientCheck.PER_SAMPLE);
        for (int d = 0; d < rows; d++) {
            Map<String, double[]> m = ClassicAmbientCheck.scene(d * ON);
            m.put("uLayer", new double[] { layer });
            p.addFrame(m);
        }
        return p;
    }

    private GlimbPreviz previz(Glimb glimb, String src, GlimbParams clip) throws Exception {
        String pass = ClassicAmbientCheck.resource("pass.glsl");
        GlimbPreviz p = new GlimbPreviz(glimb, W, H, src, pass, pass, pass, true, GlimbFormat.RGBA32F);
        p.setParameterFrames(clip);
        return p;
    }

    private static final String COMPOSITE =
            "in vec2 vTexCoord;\nuniform sampler2D uBg, uBird, uShadow;\nuniform float uShade;\nout vec4 glimbFragColor;\n"
          + "void main() {\n"
          + "  ivec2 p = ivec2(gl_FragCoord.xy);\n"
          + "  vec4 bg = texelFetch(uBg, p, 0), b = texelFetch(uBird, p, 0), s = texelFetch(uShadow, p, 0);\n"
          + "  glimbFragColor = vec4(bg.rgb * (1.0 - uShade * s.a) * (1.0 - b.a) + b.rgb, 1.0);\n"
          + "}\n";

    private void layered(Glimb glimb) throws Exception {
        long t0 = System.nanoTime();
        String src = ClassicAmbientCheck.resource("ambient.glsl");
        GlimbPreviz bg = previz(glimb, src, clip(src, 1, 1));
        GlimbPreviz bird = previz(glimb, src, clip(src, 2, D));
        GlimbPreviz shadow = previz(glimb, src, clip(src, 3, D));
        GlimbShader comp = glimb.shaderNative(COMPOSITE);
        GlimbTarget out = glimb.target(W, H, GlimbFormat.RGBA32F);
        GlimbTarget bgRef = glimb.target(W, H, GlimbFormat.RGBA32F), birdRef = glimb.target(W, H, GlimbFormat.RGBA32F),
                shRef = glimb.target(W, H, GlimbFormat.RGBA32F);
        final int last = D - 1;                         // the drawing on screen in the last frame of the loop

        // what each layer costs (one pass each, software GPU)
        double tBg = time(glimb, bg, 0), tBird = time(glimb, bird, last), tSh = time(glimb, shadow, last);
        System.out.println(String.format(Locale.ROOT, "  one pass: background %.0f ms, bird %.0f ms, shadow %.0f ms (software GPU, %dx%d)",
                tBg * 1000, tBird * 1000, tSh * 1000, W, H));

        // the reference: every layer converged, composited
        accumulate(glimb, bg, 0, REF, 501);
        copyFrame(glimb, bg.accumulation(), bgRef);
        accumulate(glimb, bird, last, REF, 501);
        copyFrame(glimb, bird.accumulation(), birdRef);
        accumulate(glimb, shadow, last, REF, 501);
        copyFrame(glimb, shadow.accumulation(), shRef);
        float[] ref = composite(glimb, comp, out, bgRef, birdRef, shRef);
        float[] birdA = floats(birdRef.readFloat()), shA = floats(shRef.readFloat());
        int[] region = new int[W * H];
        int[] count = new int[3];
        for (int i = 0; i < region.length; i++) {
            region[i] = birdA[i * 4 + 3] > 0.5f ? 1 : shA[i * 4 + 3] > 0.05f ? 2 : 0;
            count[region[i]]++;
        }
        writePng(ref, "layered_reference.png");
        System.out.println(String.format(Locale.ROOT, "  last frame: background %d px, bird %d px, bird's shadow %d px", count[0], count[1], count[2]));
        check("the bird and its shadow are both in the shot", count[1] > 100 && count[2] > 100);

        // one sample of every layer: the starting point
        accumulate(glimb, bg, 0, 1, 7);
        copyFrame(glimb, bg.accumulation(), bgRef);
        accumulate(glimb, bird, last, 1, 7);
        copyFrame(glimb, bird.accumulation(), birdRef);
        accumulate(glimb, shadow, last, 1, 7);
        copyFrame(glimb, shadow.accumulation(), shRef);
        float[] one = composite(glimb, comp, out, bgRef, birdRef, shRef);
        bgRef.dispose();
        birdRef.dispose();
        shRef.dispose();
        System.out.println();
        System.out.println("  last frame vs every layer converged (" + REF + " samples)  all     background  bird    shadow");
        double[] p1 = row("1 sample of every layer", ref, one, region);

        // the shot plays: every frame traces one sample of each layer
        GlimbLoop.Storage store = Boolean.getBoolean("layered.exact") ? GlimbLoop.Storage.EXACT : GlimbLoop.Storage.PACKED;
        GlimbLoop birdLoop = new GlimbLoop(glimb, bird, D, store);
        GlimbLoop shadowLoop = new GlimbLoop(glimb, shadow, D, GlimbLoop.Storage.PACKED);
        glimb.begin();
        bg.selectFrame(0);
        bg.restart();
        glimb.end();
        int plays = Integer.getInteger("ambient.plays", 4);
        int bgSamples = 0;
        double[] first = null, prev = null, lastRow = null;
        boolean cleaner = true, birdCleaner = true;
        for (int play = 1; play <= plays; play++) {
            for (int f = 0; f < F; f++) {
                int d = f / ON;
                glimb.begin();
                bg.selectFrame(0);
                bg.traceSample(bgSamples, GlimbLoop.seed(0, bgSamples % 1008), false);   // the painting: one more sample
                glimb.end();
                bgSamples++;
                birdLoop.visit(d, 1);
                shadowLoop.visit(d, 1);
            }
            // the last frame of this play, composited
            GlimbTarget bgNow = glimb.target(W, H, GlimbFormat.RGBA32F), birdNow = glimb.target(W, H, GlimbFormat.RGBA32F),
                    shNow = glimb.target(W, H, GlimbFormat.RGBA32F);
            glimb.begin();
            copyInto(glimb, bg.accumulation(), bgNow);
            birdLoop.restore(last);
            copyInto(glimb, bird.accumulation(), birdNow);
            shadowLoop.restore(last);
            copyInto(glimb, shadow.accumulation(), shNow);
            glimb.end();
            if (Boolean.getBoolean("layered.debug")) {
                float[] bn = floats(birdNow.readFloat());
                double ea = 0, ec = 0, sa = 0, sr = 0, ga = 0, gr = 0;
                int n = 0;
                for (int i = 0; i < region.length; i++) {
                    if (region[i] == 1) {
                        n++;
                        sa += birdA[i * 4 + 3]; ga += bn[i * 4 + 3];
                        sr += birdA[i * 4]; gr += bn[i * 4];
                    }
                }
                System.out.println(String.format(Locale.ROOT, "    debug bird region: ref alpha %.3f got %.3f | ref red %.4f got %.4f", sa / n, ga / n, sr / n, gr / n));
            }
            float[] got = composite(glimb, comp, out, bgNow, birdNow, shNow);
            bgNow.dispose();
            birdNow.dispose();
            shNow.dispose();
            lastRow = row(String.format(Locale.ROOT, "play %d: background %d samples, drawing %d", play, bgSamples, birdLoop.samples(last)),
                    ref, got, region);
            if (first == null) {
                first = lastRow;
                writePng(got, "layered_first_play.png");
            } else {
                cleaner &= lastRow[0] > prev[0];
                birdCleaner &= lastRow[2] > prev[2];
            }
            prev = lastRow;
            if (play == plays) {
                writePng(got, "layered_after_" + plays + "_plays.png");
            }
        }
        birdLoop.dispose();
        shadowLoop.dispose();

        System.out.println();
        check("first play: the held background is >= 12 dB cleaner than one sample", first[1] >= p1[1] + 12);
        check("first play: the bird (held on twos) is cleaner than one sample", first[2] > p1[2]);
        check("first play: the whole frame is >= 8 dB cleaner than one sample", first[0] >= p1[0] + 8);
        check("every play makes the whole frame cleaner", cleaner);
        check("every play makes the bird cleaner", birdCleaner);
        check("after " + plays + " plays the bird is >= 6 dB cleaner than one sample", lastRow[2] >= p1[2] + 6);
        check("after " + plays + " plays the shadow is >= 6 dB cleaner than one sample", lastRow[3] >= p1[3] + 6);
        comp.dispose();
        out.dispose();
        bg.dispose();
        bird.dispose();
        shadow.dispose();
        System.out.println(String.format(Locale.ROOT, "  (all of it took %.0f s)", (System.nanoTime() - t0) / 1e9));
    }

    private static void accumulate(Glimb glimb, GlimbPreviz p, int row, int n, int seed0) {
        glimb.begin();
        p.selectFrame(row);
        p.restart();
        for (int k = 0; k < n; k++) {
            p.traceSample(k, (seed0 + k * 97) % 1008, false);
        }
        glimb.end();
    }

    private static double time(Glimb glimb, GlimbPreviz p, int row) {
        accumulate(glimb, p, row, 1, 3);
        floats(p.accumulation().readFloat());
        long t = System.nanoTime();
        accumulate(glimb, p, row, 4, 3);
        floats(p.accumulation().readFloat());
        return (System.nanoTime() - t) / 1e9 / 4;
    }

    private static float[] composite(Glimb glimb, GlimbShader comp, GlimbTarget out, GlimbTarget bg, GlimbTarget bird, GlimbTarget sh) {
        glimb.begin();
        comp.set("uBg", bg.texture(), 0).set("uBird", bird.texture(), 1).set("uShadow", sh.texture(), 2).set("uShade", 0.6f);
        glimb.pass(comp, out);
        glimb.end();
        return floats(out.readFloat());
    }

    private static GlimbShader copyShader;

    private static void copyFrame(Glimb glimb, GlimbTarget from, GlimbTarget to) {
        glimb.begin();
        copyInto(glimb, from, to);
        glimb.end();
    }

    private static void copyInto(Glimb glimb, GlimbTarget from, GlimbTarget to) {
        if (copyShader == null) {
            copyShader = glimb.shaderNative("in vec2 vTexCoord;\nuniform sampler2D uChannel0;\nout vec4 glimbFragColor;\n"
                    + "void main() { glimbFragColor = texelFetch(uChannel0, ivec2(gl_FragCoord.xy), 0); }\n");
        }
        copyShader.set("uChannel0", from.texture(), 0);
        glimb.pass(copyShader, to);
    }

    /** PSNR (RGB, peak 1): whole frame, background, bird, shadow. */
    private static double[] row(String what, float[] ref, float[] got, int[] region) {
        double[] sq = new double[4];
        long[] n = new long[4];
        for (int i = 0; i < region.length; i++) {
            for (int c = 0; c < 3; c++) {
                double d = ref[i * 4 + c] - got[i * 4 + c];
                sq[0] += d * d;
                n[0]++;
                sq[1 + region[i]] += d * d;
                n[1 + region[i]]++;
            }
        }
        double[] p = new double[4];
        StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, "  %-52s", what));
        for (int k = 0; k < 4; k++) {
            double mse = n[k] == 0 ? 0 : sq[k] / n[k];
            p[k] = mse == 0 ? 99 : 10 * Math.log10(1.0 / mse);
            sb.append(String.format(Locale.ROOT, k == 1 ? "%6.2f      " : "%6.2f  ", p[k]));
        }
        System.out.println(sb);
        return p;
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
