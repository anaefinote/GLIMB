package glimb.lwjgl;

import static org.lwjgl.glfw.GLFW.*;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

import com.glmb.backend.lwjgl.PrevizCapture;

import glimb.Glimb;
import glimb.GlimbPackage;
import glimb.GlimbFormat;
import glimb.GlimbPreviz;
import glimb.GlimbTarget;
import glimb.GlimbViewer;

/**
 * The "basic theorem" on the phone's code path: a Camcorder Previz scene package (the P-key
 * capture) rendered by GLIMB classic's GlimbPreviz on an OpenGL ES 3.0 context, compared stage by
 * stage with the picture Processing 1.5.1 + GLGraphics made.
 *
 *   java ... glimb.lwjgl.ClassicPrevizCheck <glimb_capture_....zip> [output folder]
 */
public final class ClassicPrevizCheck {

    private static final int FRAME_PERIOD = 3 * 3 * 112;
    private int passed, failed;

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.out.println("usage: ClassicPrevizCheck <glimb_capture_....zip> [output folder]");
            System.exit(2);
        }
        Path out = args.length > 1 ? Path.of(args[1]) : Path.of("classic_previz_out");
        System.exit(new ClassicPrevizCheck().run(Path.of(args[0]), out) == 0 ? 0 : 1);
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
            window = glfwCreateWindow(64, 64, "GLIMB classic Previz", 0, 0);
            if (window == 0) {
                System.out.println("[FAIL] no OpenGL ES 3.0 context");
                return 1;
            }
            glfwMakeContextCurrent(window);
            org.lwjgl.opengles.GLES.create(org.lwjgl.glfw.GLFW::glfwGetProcAddress);
            org.lwjgl.opengles.GLES.createCapabilities();
            render(zip, outDir);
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
        System.out.println("Tests passed: " + passed);
        System.out.println("Tests failed: " + failed);
        return failed;
    }

    private void render(Path zip, Path outDir) throws Exception {
        PrevizCapture cap = new PrevizCapture(zip);                 // the references (Processing's buffers)
        GlimbPackage pkg;
        try (java.io.InputStream in = Files.newInputStream(zip)) {
            pkg = GlimbPackage.read(in);                             // what the phone reads (Java 7)
        }
        int samples = cap.intSetting("trace", "samples_accumulated");
        Map<String, double[]> traceU = pkg.uniforms("raytrace");
        Map<String, double[]> displayU = pkg.uniforms("display");
        int lastFrame = pkg.lastFrame;
        check("package read by GLIMB classic's Java 7 reader (" + pkg.describe() + ")",
                pkg.width == cap.width && pkg.height == cap.height && pkg.samples == samples);
        check("package intact: every source file matches its SHA-256", pkg.verify().isEmpty());
        check("a changed shader is caught by the SHA-256 check", tampered(zip));

        Glimb glimb = new Glimb(new LwjglES3GL());
        System.out.println(glimb);
        System.out.println("Package: " + zip.getFileName() + "  " + pkg.describe() + ", captured on " + cap.map("gpu").get("renderer"));
        long t0 = System.nanoTime();
        GlimbPreviz previz = new GlimbPreviz(glimb, pkg.width, pkg.height,
                pkg.shader("raytrace.glsl"), pkg.shader("bloom_extract.glsl"),
                pkg.shader("bloom_blur.glsl"), pkg.shader("display.glsl"));
        check("all four Previz shaders compile as GLSL ES 3.00 and link (GLIMB classic)", true);
        glimb.begin();
        previz.setScene(traceU);
        for (int i = 0; i < samples; i++) {
            previz.traceSample(i, Math.floorMod(lastFrame - (samples - 1) + i, FRAME_PERIOD), i == 0);
            if ((i + 1) % 15 == 0) {
                glimb.gl().finish();
            }
        }
        previz.bloomPasses(pkg.bloomThreshold, pkg.bloomRadius);
        previz.displayPass(displayU);
        glimb.end();
        float[] accum = floats(previz.accumulation().readFloat());
        float[] bloom = floats(previz.bloom().readFloat());
        byte[] render = bytes(previz.output().readRGBA8());
        double secs = (System.nanoTime() - t0) / 1e9;
        System.out.println(String.format(Locale.ROOT, "Rendered cold in %.1f s (%.1f samples/s on this GPU), %d uniforms skipped by the driver",
                secs, samples / secs, previz.skippedUniforms()));

        double[] a = compare(cap.referenceAccum, accum, 1.0, 1f / 255f);
        report("trace accumulation (RGBA16F)", a, "HDR");
        check("trace accumulation matches (PSNR >= 40 dB)", a[0] >= 40);
        check("trace accumulation: >= 97% within 1/255", a[1] >= 97);
        double[] b = compare(cap.referenceBloom, bloom, 1.0, 1f / 255f);
        report("bloom (RGBA16F)", b, "HDR");
        check("bloom matches (PSNR >= 40 dB)", b[0] >= 40);
        float[] refR = new float[cap.referenceRender.length], gotR = new float[render.length];
        for (int i = 0; i < refR.length; i++) {
            refR[i] = cap.referenceRender[i] & 255;
            gotR[i] = render[i] & 255;
        }
        double[] d = compare(refR, gotR, 255.0, 2f);
        report("final picture (RGBA8)", d, "levels");
        check("final picture matches Processing (PSNR >= 40 dB)", d[0] >= 40);
        check("final picture: >= 99% of pixels within 2 levels", d[1] >= 99);
        // warm start: begin from the package's 90-sample picture, add 30 more samples
        GlimbPreviz warm = new GlimbPreviz(glimb, pkg.width, pkg.height,
                pkg.shader("raytrace.glsl"), pkg.shader("bloom_extract.glsl"),
                pkg.shader("bloom_blur.glsl"), pkg.shader("display.glsl"));
        glimb.begin();
        warm.setScene(traceU);
        warm.warmStart(pkg.warmAccumulation());
        long w0 = System.nanoTime();
        for (int i = 0; i < 30; i++) {
            warm.traceSample(samples + i, Math.floorMod(lastFrame + 1 + i, FRAME_PERIOD), false);
        }
        warm.bloomPasses(pkg.bloomThreshold, pkg.bloomRadius);
        warm.displayPass(displayU);
        glimb.end();
        byte[] warmRender = bytes(warm.output().readRGBA8());
        float[] warmR = new float[warmRender.length];
        for (int i = 0; i < warmR.length; i++) {
            warmR[i] = warmRender[i] & 255;
        }
        double[] wr = compare(refR, warmR, 255.0, 2f);
        report("warm start + 30 samples", wr, "levels");
        System.out.println(String.format(Locale.ROOT, "  (warm: the first frame already shows %d samples; 30 more took %.1f s)", samples, (System.nanoTime() - w0) / 1e9));
        check("warm start: continuing from the package's picture stays on it (PSNR >= 40 dB)", wr[0] >= 40);
        warm.dispose();

        // the viewer, as GLIMB Mobile runs it: a 400x300 "phone screen", 8 host frames
        GlimbTarget screen = glimb.target(400, 300, GlimbFormat.RGBA8);
        glimb.gl().bindFramebuffer(org.lwjgl.opengles.GLES20.GL_FRAMEBUFFER, screen.framebuffer());   // the host's framebuffer
        org.lwjgl.opengles.GLES20.glViewport(0, 0, 400, 300);
        GlimbViewer viewer = new GlimbViewer(glimb, pkg, true);
        viewer.setTargetSamples(pkg.samples + 6);
        int frames = 0;
        long last = System.nanoTime();
        while (!viewer.converged() && frames < 50) {
            long now = System.nanoTime();
            glimb.begin();
            viewer.frame(400, 300, frames == 0 ? 0 : (now - last) / 1e6f);
            glimb.end();
            glimb.gl().finish();
            last = now;
            frames++;
        }
        check("viewer: warm start converges and stops tracing (" + viewer.samples() + " samples in " + frames + " frames)",
                viewer.converged() && viewer.samples() == pkg.samples + 6);
        glimb.gl().bindFramebuffer(org.lwjgl.opengles.GLES20.GL_FRAMEBUFFER, screen.framebuffer());
        ByteBuffer shot = screen.readRGBA8();
        // 624x390 (1.6:1) in 400x300 (1.33:1): letterbox bars top and bottom (rows 0..24 and 275..299)
        boolean barBlack = (shot.get((2 * 400 + 200) * 4) & 255) < 4 && (shot.get((297 * 400 + 200) * 4) & 255) < 4;
        int centre = (150 * 400 + 200) * 4;
        boolean picture = (shot.get(centre) & 255) + (shot.get(centre + 1) & 255) + (shot.get(centre + 2) & 255) > 60;
        check("viewer: picture letterboxed onto the screen (bars black, picture in the middle)", barBlack && picture);
        byte[] shotBytes = new byte[400 * 300 * 4];
        shot.get(shotBytes);
        viewer.dispose();
        screen.dispose();

        Files.createDirectories(outDir);
        Files.write(outDir.resolve("glimb_viewer_screen.png"), PrevizCapture.toPng(shotBytes, 400, 300));
        Files.write(outDir.resolve("glimb_classic_warm_120.png"), PrevizCapture.toPng(warmRender, cap.width, cap.height));
        Files.write(outDir.resolve("glimb_classic_render.png"), PrevizCapture.toPng(render, cap.width, cap.height));
        Files.write(outDir.resolve("processing_reference.png"), PrevizCapture.toPng(cap.referenceRender, cap.width, cap.height));
        System.out.println("Pictures: " + outDir.toAbsolutePath());
        previz.dispose();
        glimb.dispose();
    }

    /** A copy of the package with one byte of a shader changed must fail verify(). */
    private static boolean tampered(Path zip) throws Exception {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(Files.newInputStream(zip));
             java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(bo)) {
            java.util.zip.ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                if (e.getName().endsWith(".f32") || e.getName().endsWith(".png")) {
                    continue;                                        // not needed for the check
                }
                byte[] b = in.readAllBytes();
                if (e.getName().equals("source/data/display.glsl")) {
                    b[b.length / 2] ^= 1;
                }
                out.putNextEntry(new java.util.zip.ZipEntry(e.getName()));
                out.write(b);
                out.closeEntry();
            }
        }
        GlimbPackage p = GlimbPackage.read(new java.io.ByteArrayInputStream(bo.toByteArray()));
        return p.verify().size() == 1 && p.verify().get(0).contains("display.glsl");
    }

    /** { PSNR dB, % of pixels with every RGB channel within tol, max abs diff } over RGB. */
    private static double[] compare(float[] ref, float[] got, double peak, float tol) {
        int n = ref.length / 4, within = 0;
        double sq = 0, max = 0;
        for (int p = 0; p < n; p++) {
            boolean ok = true;
            for (int c = 0; c < 3; c++) {
                double diff = Math.abs(ref[p * 4 + c] - got[p * 4 + c]);
                sq += diff * diff;
                max = Math.max(max, diff);
                ok &= diff <= tol + 1e-6;
            }
            if (ok) {
                within++;
            }
        }
        double mse = sq / (n * 3.0);
        return new double[] { mse == 0 ? 99 : 10 * Math.log10(peak * peak / mse), 100.0 * within / n, max };
    }

    private static void report(String what, double[] s, String unit) {
        System.out.println(String.format(Locale.ROOT, "  %-30s PSNR %6.2f dB | %7.3f%% within tolerance | max diff %.4f %s", what, s[0], s[1], s[2], unit));
    }

    private static float[] floats(FloatBuffer b) {
        float[] f = new float[b.remaining()];
        b.get(f);
        return f;
    }

    private static byte[] bytes(ByteBuffer b) {
        byte[] r = new byte[b.remaining()];
        b.get(r);
        return r;
    }

    private void check(String what, boolean ok) {
        System.out.println((ok ? "[PASS] " : "[FAIL] ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }

    private void fail(String what) {
        check(what, false);
    }
}
