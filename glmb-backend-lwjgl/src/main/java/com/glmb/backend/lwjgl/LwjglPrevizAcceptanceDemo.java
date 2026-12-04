package com.glmb.backend.lwjgl;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/**
 * Camcorder Previz acceptance test: re-renders a P-key capture on GLMB and
 * compares each stage of the pipeline with the sketch's own buffers.
 *
 *   java ... com.glmb.backend.lwjgl.LwjglPrevizAcceptanceDemo  path\to\glimb_capture_....zip  [output folder]
 *
 * It replays the sketch's sample sequence exactly: the capture records how many
 * samples were accumulated (S) and the last frame seed used, so sample i ran with
 * uN = i and uFrame = last - (S - 1) + i. The first sample after a change is taken
 * with uMoving = 1 (pixel centre, no jitter), as draw() does on the frame that
 * restarted the trace.
 *
 * Output (next to the capture unless a folder is given): glimb_render.png,
 * reference_render.png, diff_x8.png and report.txt.
 */
public final class LwjglPrevizAcceptanceDemo {

    private static final int FRAME_PERIOD = 3 * 3 * 112;    // uFrame = frameCounter % (AA * AA * 112) with AA = 3

    private static int passed;
    private static int failed;

    private LwjglPrevizAcceptanceDemo() {
    }

    public static void main(String[] args) throws Exception {
        String capture = args.length > 0 ? args[0] : System.getProperty("glimb.capture");
        if (capture == null || capture.isBlank()) {
            System.out.println("Usage: LwjglPrevizAcceptanceDemo <glimb_capture_....zip> [output folder]");
            System.out.println("   or: -Dglimb.capture=<glimb_capture_....zip>");
            System.out.println("FAILURE: no capture given.");
            throw new IllegalArgumentException("No capture given.");
        }
        Path zip = Path.of(capture);
        Path out = args.length > 1 ? Path.of(args[1]) : defaultOutput(zip);
        if (!run(zip, out)) {
            throw new IllegalStateException("Previz acceptance test failed.");
        }
    }

    public static Path defaultOutput(Path zip) {
        String name = zip.getFileName().toString().replaceFirst("\\.zip$", "");
        Path parent = zip.toAbsolutePath().getParent();
        return parent.resolve(name + "_glimb");
    }

    /** @return true if every check passed */
    public static boolean run(Path zip, Path outDir) throws IOException {
        passed = 0;
        failed = 0;
        StringBuilder report = new StringBuilder();

        log(report, "");
        log(report, "==================================================");
        log(report, " CAMCORDER PREVIZ ON GLMB - ACCEPTANCE TEST");
        log(report, "==================================================");
        log(report, "Capture: " + zip.toAbsolutePath());

        PrevizCapture cap = new PrevizCapture(zip);
        imageWidth = cap.width;
        int samples = cap.intSetting("trace", "samples_accumulated");
        int bloomRadius = cap.intSetting("bloom", "radius");
        Map<String, double[]> traceU = cap.uniforms("raytrace");
        Map<String, double[]> extractU = cap.uniforms("bloom_extract");
        Map<String, double[]> displayU = cap.uniforms("display");
        int lastFrame = (int) Math.round(traceU.get("uFrame")[0]);
        float threshold = (float) extractU.get("uThresh")[0];

        log(report, "Picture: " + cap.width + " x " + cap.height + ", " + samples + " samples, frame seeds "
                + mod(lastFrame - (samples - 1), FRAME_PERIOD) + ".." + lastFrame);
        log(report, "Colourway: " + cap.map("look").get("colourway") + ", clip " + cap.map("animation").get("clip")
                + " at " + cap.map("animation").get("t") + " s");
        log(report, "Captured on: " + cap.map("gpu").get("renderer") + " / " + cap.map("gpu").get("version"));
        log(report, "Uniform values: " + (cap.hasExactUniformBits() ? "exact float bits" : "rounded to 6 decimals (capture format 1)"));

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        long t0 = System.nanoTime();
        try {
            backend.initialize();
            log(report, "GLMB backend: " + backend.getName());

            try (PrevizRenderCore core = new PrevizRenderCore(
                    backend,
                    cap.width,
                    cap.height,
                    cap.shaderSource("raytrace.glsl"),
                    cap.shaderSource("bloom_extract.glsl"),
                    cap.shaderSource("bloom_blur.glsl"),
                    cap.shaderSource("display.glsl"))) {

                check(report, "All four Previz shaders compile and link on GLMB", true);

                core.setScene(traceU);
                for (int i = 0; i < samples; i++) {
                    int frame = mod(lastFrame - (samples - 1) + i, FRAME_PERIOD);
                    core.traceSample(i, frame, i == 0);
                    if ((i + 1) % 15 == 0 || i == samples - 1) {
                        // a readback forces the GPU to finish, so progress is real and long runs do not queue up
                        ((LwjglRenderTarget) core.accumulation()).readPixelFloat(0, 0);
                        System.out.println("  traced " + (i + 1) + " / " + samples + " samples");
                    }
                }
                core.bloomPasses(threshold, bloomRadius);
                core.displayPass(displayU);
                log(report, "Uniforms the driver removed (skipped): " + core.skippedUniforms);

                float[] accum = ((LwjglRenderTarget) core.accumulation()).readPixelsFloat();
                float[] bloom = ((LwjglRenderTarget) core.bloom()).readPixelsFloat();
                byte[] render = ((LwjglRenderTarget) core.output()).readPixelsRGBA8();
                log(report, String.format(Locale.ROOT, "GPU time incl. readback: %.1f s", (System.nanoTime() - t0) / 1e9));

                log(report, "");
                log(report, "---------- STAGE 1: ACCUMULATED TRACE (RGBA16F) ----------");
                Stats a = compareFloat(cap.referenceAccum, accum, 1.0f / 255.0f);
                log(report, a.describe());
                check(report, "Trace accumulation matches (PSNR >= 40 dB)", a.psnr >= 40.0);
                check(report, "Trace accumulation: >= 97% of pixels within 1/255 (silhouettes and glints vary between GPUs)", a.withinTolerance >= 0.97);

                log(report, "");
                log(report, "---------- STAGE 2: BLOOM (extract + 3 x blur, RGBA16F) ----------");
                Stats b = compareFloat(cap.referenceBloom, bloom, 1.0f / 255.0f);
                log(report, b.describe());
                check(report, "Bloom matches (PSNR >= 40 dB)", b.psnr >= 40.0);

                log(report, "");
                log(report, "---------- STAGE 3: DISPLAY (RGBA8) ----------");
                Stats d = compareBytes(cap.referenceRender, render, 2);
                log(report, d.describe());
                check(report, "Final picture matches (PSNR >= 40 dB)", d.psnr >= 40.0);
                check(report, "Final picture: >= 99% of pixels within 2 levels", d.withinTolerance >= 0.99);

                Files.createDirectories(outDir);
                Files.write(outDir.resolve("glimb_render.png"), PrevizCapture.toPng(render, cap.width, cap.height));
                Files.write(outDir.resolve("reference_render.png"), PrevizCapture.toPng(cap.referenceRender, cap.width, cap.height));
                Files.write(outDir.resolve("diff_x8.png"), PrevizCapture.toPng(diffImage(cap.referenceRender, render, 8), cap.width, cap.height));
            }
        } catch (RuntimeException e) {
            failed++;
            log(report, "[FAIL] " + e);
            e.printStackTrace(System.out);
        } finally {
            if (backend.isInitialized()) {
                backend.shutdown();
            }
        }

        log(report, "");
        log(report, "========== PREVIZ ACCEPTANCE RESULTS ==========");
        log(report, "Tests passed: " + passed);
        log(report, "Tests failed: " + failed);
        log(report, "Tests total:  " + (passed + failed));
        log(report, failed == 0 ? "SUCCESS: GLMB reproduces the Camcorder Previz capture." : "FAILURE: see the stage results above.");
        log(report, "Pictures and this report: " + outDir.toAbsolutePath());
        log(report, "================================================");
        try {
            Files.createDirectories(outDir);
            Files.write(outDir.resolve("report.txt"), report.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            System.out.println("Could not write report.txt: " + e);
        }
        return failed == 0;
    }

    static final class Stats {
        String unit;
        double maxAbs;
        double meanAbs;
        double psnr;
        double withinTolerance;
        String tolerance;
        int worstX;
        int worstY;

        String describe() {
            return String.format(Locale.ROOT,
                    "max diff %.5f %s at (%d, %d) | mean diff %.6f | PSNR %.2f dB | %.3f%% of pixels within %s",
                    maxAbs, unit, worstX, worstY, meanAbs, psnr, withinTolerance * 100.0, tolerance);
        }
    }

    /** RGB only: alpha carries the frost mask in the trace and 1.0 in the bloom. Peak for PSNR = 1.0 (display white). */
    static Stats compareFloat(float[] ref, float[] got, float tol) {
        return compare(ref.length / 4, i -> ref[i], i -> got[i], 1.0, tol, "(HDR units)", String.format(Locale.ROOT, "%.4f", tol));
    }

    static Stats compareBytes(byte[] ref, byte[] got, int tolLevels) {
        return compare(ref.length / 4, i -> ref[i] & 255, i -> got[i] & 255, 255.0, tolLevels, "levels", tolLevels + " levels");
    }

    private interface Sampler {
        double at(int index);
    }

    private static int imageWidth;

    private static Stats compare(int pixels, Sampler ref, Sampler got, double peak, double tol, String unit, String tolText) {
        Stats s = new Stats();
        s.unit = unit;
        s.tolerance = tolText;
        double sumAbs = 0;
        double sumSq = 0;
        int within = 0;
        int worst = 0;
        for (int p = 0; p < pixels; p++) {
            double pixelMax = 0;
            for (int c = 0; c < 3; c++) {
                double d = Math.abs(ref.at(p * 4 + c) - got.at(p * 4 + c));
                if (Double.isNaN(d)) {
                    d = peak;
                }
                sumAbs += d;
                sumSq += d * d;
                pixelMax = Math.max(pixelMax, d);
            }
            if (pixelMax <= tol) {
                within++;
            }
            if (pixelMax > s.maxAbs) {
                s.maxAbs = pixelMax;
                worst = p;
            }
        }
        double mse = sumSq / (pixels * 3.0);
        s.meanAbs = sumAbs / (pixels * 3.0);
        s.psnr = mse == 0 ? 99.0 : 10.0 * Math.log10(peak * peak / mse);
        s.withinTolerance = within / (double) pixels;
        int w = imageWidth == 0 ? 1 : imageWidth;
        s.worstX = worst % w;
        s.worstY = worst / w;
        return s;
    }

    /** |ref - got| x gain, as an RGBA8 image (black = identical). */
    static byte[] diffImage(byte[] ref, byte[] got, int gain) {
        byte[] out = new byte[ref.length];
        for (int i = 0; i < ref.length; i += 4) {
            for (int c = 0; c < 3; c++) {
                out[i + c] = (byte) Math.min(255, Math.abs((ref[i + c] & 255) - (got[i + c] & 255)) * gain);
            }
            out[i + 3] = (byte) 255;
        }
        return out;
    }

    private static int mod(int a, int m) {
        return ((a % m) + m) % m;
    }

    private static void check(StringBuilder report, String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        log(report, (ok ? "[PASS] " : "[FAIL] ") + name);
    }

    private static void log(StringBuilder report, String line) {
        System.out.println(line);
        report.append(line).append(System.lineSeparator());
    }
}
