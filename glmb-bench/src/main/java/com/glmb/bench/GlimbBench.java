package com.glmb.bench;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.glmb.backend.lwjgl.LwjglGraphicsBackend;
import com.glmb.backend.lwjgl.PrevizRenderCore;
import com.glmb.backend.lwjgl.PrevizShaderTranslator;
import com.glmb.core.BlendState;
import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GPUBuffer;
import com.glmb.core.PrimitiveTopology;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.TextureFilter;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureSamplerDescriptor;
import com.glmb.core.TextureWrap;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

/**
 * The GLIMB side of the GLIMB vs Processing 1.5.1 + GLGraphics benchmark.
 *
 *   java -jar glimb-bench.jar                      run the suite, write bench_results\GLIMB_<time>\results.txt + PNGs
 *   java -jar glimb-bench.jar compare A.txt B.txt  compare two results files (either program's), pictures and speed
 *
 * Every demo reads its settings from suite.txt and its shaders from shaders/ (the same files the
 * Processing sketch reads). Each run is timed from glFinish() to glFinish(): no window, no vsync.
 */
public final class GlimbBench {

    private static final String PROGRAM = "GLIMB";

    private final BenchFiles files = new BenchFiles();
    private LwjglGraphicsBackend backend;
    private final List<String[]> rows = BenchFiles.rows();
    private Path outDir;

    public static void main(String[] args) throws Exception {
        if (args.length >= 3 && args[0].equalsIgnoreCase("compare")) {
            BenchCompare.compare(Path.of(args[1]), Path.of(args[2]));
            return;
        }
        new GlimbBench().run(args.length > 0 ? Path.of(args[0]) : null);
    }

    private void run(Path out) throws Exception {
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
        outDir = out != null ? out : Path.of("bench_results", PROGRAM + "_" + stamp);
        Files.createDirectories(outDir);

        backend = new LwjglGraphicsBackend();
        backend.initialize();
        try {
            rows.add(BenchFiles.row("program", PROGRAM));
            rows.add(BenchFiles.row("program.detail", backend.getName()));
            rows.add(BenchFiles.row("date", stamp));
            rows.add(BenchFiles.row("gpu.vendor", backend.getGpuVendor()));
            rows.add(BenchFiles.row("gpu.renderer", backend.getGpuRenderer()));
            rows.add(BenchFiles.row("gl.version", backend.getOpenGLVersion()));
            rows.add(BenchFiles.row("java", System.getProperty("java.version") + " " + System.getProperty("java.vm.name") + " " + System.getProperty("os.arch")));
            rows.add(BenchFiles.row("os", System.getProperty("os.name") + " " + System.getProperty("os.version")));
            rows.add(BenchFiles.row("suite.dir", files.where()));

            System.out.println();
            System.out.println("========== GLIMB BENCHMARK ==========");
            System.out.println("GPU: " + backend.getGpuRenderer() + " | " + backend.getOpenGLVersion());
            System.out.println("Suite: " + files.where());

            rows.add(BenchFiles.row("suite", BenchFiles.suiteName()));
            for (Map.Entry<String, Map<String, String>> demo : files.suite().entrySet()) {
                String name = demo.getKey();
                Map<String, String> p = demo.getValue();
                System.out.println();
                System.out.println("--- " + name + " " + p);
                try {
                    switch (name) {
                        case "trace" -> trace(p);
                        case "bloom4k" -> bloom4k(p, Bloom.REFERENCE);
                        case "bloom4k_r11f" -> bloom4k(p, Bloom.R11F);
                        case "bloom4k_karl" -> bloom4k(p, Bloom.KARL);
                        case "bloom4k_tight" -> bloom4k(p, Bloom.TIGHT);
                        case "bloom4k_karlint" -> bloom4k(p, Bloom.KARL_INT);
                        case "uniforms" -> uniforms(p);
                        case "draws" -> draws(p);
                        default -> System.out.println("(unknown demo, skipped)");
                    }
                } catch (RuntimeException e) {
                    System.out.println("[FAIL] " + name + ": " + e);
                    e.printStackTrace(System.out);
                    rows.add(BenchFiles.row(name + ".error", e.toString().replace('\t', ' ').replace('\n', ' ')));
                    problems.add(name + " failed: " + e);
                }
                if ("match".equals(p.get("expect"))) {
                    String verdict = value(name + ".vs_bloom4k");
                    if (verdict == null || !verdict.startsWith("match")) {
                        problems.add(name + " picture should match bloom4k: " + verdict);
                    }
                }
            }
        } finally {
            if (backend.isInitialized()) {
                backend.shutdown();
            }
        }
        Path results = outDir.resolve("results.txt");
        BenchFiles.writeResults(results, rows);
        System.out.println();
        System.out.println("Results: " + results.toAbsolutePath());
        System.out.println("Compare with the Processing results:  java -jar glimb-bench.jar compare " + results + " <Processing results.txt>");
        if (!problems.isEmpty()) {
            System.out.println();
            for (String pr : problems) {
                System.out.println("[FAIL] " + pr);
            }
            if (Boolean.getBoolean("bench.strict")) {
                System.exit(1);                      // -Dbench.strict=true: the GitHub check fails
            }
        } else {
            System.out.println("All demos ran" + (Boolean.getBoolean("bench.strict") ? " and every expected picture matched." : "."));
        }
    }

    private final List<String> problems = new ArrayList<>();

    private String value(String key) {
        for (String[] r : rows) {
            if (r[0].equals(key)) {
                return r[1];
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ timing

    private interface Work {
        void run();
    }

    /** One warm-up run, then 'runs' timed runs, each bracketed by glFinish(). Records ms per run and the median. */
    private double timeRuns(String name, int runs, Work work) {
        backend.finish();
        work.run();                                   // warm-up: shader compile/link paths, first-use costs
        backend.finish();
        double[] ms = new double[runs];
        for (int r = 0; r < runs; r++) {
            backend.finish();
            long t0 = System.nanoTime();
            work.run();
            backend.finish();
            ms[r] = (System.nanoTime() - t0) / 1e6;
            System.out.printf(Locale.ROOT, "  run %d: %.2f ms%n", r + 1, ms[r]);
        }
        double[] sorted = ms.clone();
        Arrays.sort(sorted);
        double median = runs % 2 == 1 ? sorted[runs / 2] : (sorted[runs / 2 - 1] + sorted[runs / 2]) / 2;
        StringBuilder list = new StringBuilder();
        for (double m : ms) {
            list.append(list.length() == 0 ? "" : ",").append(String.format(Locale.ROOT, "%.3f", m));
        }
        rows.add(BenchFiles.row(name + ".runs_ms", list));
        rows.add(BenchFiles.row(name + ".median_ms", String.format(Locale.ROOT, "%.3f", median)));
        rows.add(BenchFiles.row(name + ".best_ms", String.format(Locale.ROOT, "%.3f", sorted[0])));
        return median;
    }

    private void rate(String name, double perRun, double medianMs, String unit) {
        double r = perRun / (medianMs / 1000.0);
        rows.add(BenchFiles.row(name + ".rate", String.format(Locale.ROOT, "%.2f", r)));
        rows.add(BenchFiles.row(name + ".rate_unit", unit));
        System.out.printf(Locale.ROOT, "  median %.2f ms -> %.2f %s%n", medianMs, r, unit);
    }

    private void image(String name, byte[] rgba, int w, int h) throws RuntimeException {
        try {
            byte[] png = BenchFiles.png(rgba, w, h);
            Files.write(outDir.resolve(name + ".png"), png);
            rows.add(BenchFiles.row(name + ".image", name + ".png"));
            rows.add(BenchFiles.row(name + ".image_size", w + "x" + h));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static int i(Map<String, String> p, String k) {
        return Integer.parseInt(p.get(k));
    }

    private static float f(Map<String, String> p, String k) {
        return Float.parseFloat(p.get(k));
    }

    // ------------------------------------------------------------------ GL helpers

    /** GLSL 1.20 shaders (the ones Processing shares) are translated; GLIMB-native GLSL 3.30 bodies go in as they are. */
    private ShaderProgram program(String vert120, String frag) {
        boolean legacy = frag.contains("#version 120");
        return backend.createShaderProgram(ShaderProgramDescriptor.forLanguage(
                backend.getShaderLanguage(),
                PrevizShaderTranslator.vertexBody(vert120),
                legacy ? PrevizShaderTranslator.fragmentBody(frag) : frag));
    }

    /** Vertex attribute 0 = position xy, 1 = texcoord xy, one triangle list. */
    private final List<AutoCloseable> owned = new ArrayList<>();

    private VertexArray mesh(float[] xyuv) {
        GPUBuffer vb = backend.createBuffer(new BufferDescriptor((long) xyuv.length * Float.BYTES, BufferUsage.VERTEX));
        ByteBuffer b = ByteBuffer.allocateDirect(xyuv.length * Float.BYTES).order(ByteOrder.nativeOrder());
        for (float v : xyuv) {
            b.putFloat(v);
        }
        b.flip();
        vb.upload(0L, b);
        VertexArray va = backend.createVertexArray(new VertexArrayDescriptor(vb, null, new VertexLayout(
                List.of(new VertexAttribute(0, VertexFormat.FLOAT32X2, 0),
                        new VertexAttribute(1, VertexFormat.FLOAT32X2, 2 * Float.BYTES)),
                4 * Float.BYTES)));
        owned.add(va);
        owned.add(vb);
        return va;
    }

    /** pass.vert drew a -1..1 quad with texcoords 0..1; this triangle covers it with the same values at every pixel. */
    private VertexArray fullScreen() {
        return mesh(new float[] { -1, -1, 0, 0, 3, -1, 2, 0, -1, 3, 0, 2 });
    }

    private void closeOwned() {
        for (int k = owned.size() - 1; k >= 0; k--) {
            try {
                owned.get(k).close();
            } catch (Exception ignored) {
                // best effort
            }
        }
        owned.clear();
    }

    private RenderTarget target(int w, int h, TextureFormat f) {
        RenderTarget t = backend.createRenderTarget(new RenderTargetDescriptor(w, h, f));
        owned.add(t);
        return t;
    }

    // ------------------------------------------------------------------ demo 1: Previz trace

    private void trace(Map<String, String> p) throws Exception {
        int w = i(p, "width"), h = i(p, "height"), samples = i(p, "samples"), first = i(p, "firstFrame"), runs = i(p, "runs");
        try (PrevizRenderCore core = new PrevizRenderCore(backend, w, h,
                files.shader("raytrace.glsl"), files.shader("bloom_extract.glsl"),
                files.shader("bloom_blur.glsl"), files.shader("display.glsl"))) {
            Map<String, double[]> scene = files.scene("raytrace");
            double median = timeRuns("trace", runs, () -> {
                for (int s = 0; s < samples; s++) {
                    core.setScene(scene);                    // the whole scene every sample, as the sketch's uploadScene() does
                    core.traceSample(s, (first + s) % (3 * 3 * 112), s == 0);
                }
            });
            rate("trace", samples, median, "samples/s");
            rows.add(BenchFiles.row("trace.mpix_samples_per_s", String.format(Locale.ROOT, "%.2f", (double) samples * w * h / (median / 1000.0) / 1e6)));
            core.bloomPasses(f(p, "bloomThreshold"), i(p, "bloomRadius"));
            core.displayPass(files.scene("display"));
            image("trace", backend.readPixelsRGBA8(core.output()), w, h);
        }
    }

    // ------------------------------------------------------------------ demo 2: bloom at 4K

    /**
     * How the bloom chain stores its intermediate images. The source pattern is always RGBA16F
     * (that is what the tracer hands to bloom); only the extract/blur targets change.
     *   REFERENCE  RGBA16F, 8 bytes a texel - what Processing/GLGraphics does
     *   R11F       GLIMB + Karl: the GPU's own packed float format, 4 bytes, same shaders
     *   KARL       GLIMB + Karl: RxGxBxA - 9+9+9-bit mantissas and a shared 5-bit exponent
     *              packed by the shader into the 32 bits of an RGBA8 texel, 4 bytes (float maths, GLSL 1.20)
     *   TIGHT      control: RGBA16F with the blur loop running exactly -r..r instead of scanning -31..31
     *   KARL_INT   GLIMB + Karl: the same RxGxBxA layout in an RGBA8UI texel, unpacked with integer
     *              shifts and masks (no exp2/log2), tight loop - native GLSL 3.30
     */
    private enum Bloom { REFERENCE, R11F, KARL, TIGHT, KARL_INT }

    /** The reference picture (RGBA8 bytes) of the plain bloom4k demo, to check the variants against. */
    private byte[] bloomReference;

    private void bloom4k(Map<String, String> p, Bloom variant) throws Exception {
        String name = switch (variant) {
            case REFERENCE -> "bloom4k";
            case R11F -> "bloom4k_r11f";
            case KARL -> "bloom4k_karl";
            case TIGHT -> "bloom4k_tight";
            case KARL_INT -> "bloom4k_karlint";
        };
        int w = i(p, "width"), h = i(p, "height"), iters = i(p, "iterations"), radius = i(p, "radius"), runs = i(p, "runs");
        float thresh = f(p, "threshold");
        String vert = files.shader("pass.vert");
        boolean karl = variant == Bloom.KARL || variant == Bloom.KARL_INT;
        ShaderProgram pattern = program(vert, files.shader("bench_pattern.glsl"));
        ShaderProgram extract = program(vert, files.shader(switch (variant) {
            case KARL -> "bloom_extract_karl.glsl";
            case KARL_INT -> "bloom_extract_karli.glsl";
            default -> "bloom_extract.glsl";
        }));
        ShaderProgram blur = program(vert, files.shader(switch (variant) {
            case KARL -> "bloom_blur_karl.glsl";
            case KARL_INT -> "bloom_blur_karli.glsl";
            case TIGHT -> "bloom_blur_tight.glsl";
            default -> "bloom_blur.glsl";
        }));
        owned.add(pattern);
        owned.add(extract);
        owned.add(blur);
        TextureFormat chain = switch (variant) {
            case REFERENCE, TIGHT -> TextureFormat.RGBA16F;
            case R11F -> TextureFormat.R11F_G11F_B10F;
            case KARL -> TextureFormat.RGBA8;
            case KARL_INT -> TextureFormat.RGBA8UI;
        };
        VertexArray quad = fullScreen();
        RenderTarget src = target(w, h, TextureFormat.RGBA16F);
        RenderTarget a = target(w, h, chain);
        RenderTarget b = target(w, h, chain);
        if (karl) {
            // packed bytes must never be blended by the sampler; every tap is on a texel centre anyway
            TextureSamplerDescriptor nearest = new TextureSamplerDescriptor(
                    TextureFilter.NEAREST, TextureFilter.NEAREST, TextureWrap.CLAMP_TO_EDGE, TextureWrap.CLAMP_TO_EDGE);
            a.getColorTexture().setSampler(nearest);
            b.getColorTexture().setSampler(nearest);
        }
        rows.add(BenchFiles.row(name + ".chain_format", chain + (karl ? " (RxGxBxA packed)" : "")));
        try {
            pass(src, pattern, quad, null);
            double median = timeRuns(name, runs, () -> {
                for (int k = 0; k < iters; k++) {
                    pass(a, extract, quad, sp -> {
                        sp.setTexture("uChannel0", 1, src.getColorTexture());
                        sp.setFloat("uThresh", thresh);
                    });
                    for (int j = 0; j < 3; j++) {
                        blurPass(blur, quad, b, a, 1f / w, 0f, radius);
                        blurPass(blur, quad, a, b, 0f, 1f / h, radius);
                    }
                }
            });
            rate(name, iters, median, "bloom chains/s");
            rows.add(BenchFiles.row(name + ".gpix_per_s", String.format(Locale.ROOT, "%.3f", 7.0 * iters * w * h / (median / 1000.0) / 1e9)));

            RenderTarget readable = a;
            if (karl) {
                // not timed: unpack to float so the picture is made by exactly the same rule as the others
                ShaderProgram unpack = program(vert, files.shader(variant == Bloom.KARL_INT ? "karl_unpacki.glsl" : "karl_unpack.glsl"));
                owned.add(unpack);
                readable = target(w, h, TextureFormat.RGBA16F);
                pass(readable, unpack, quad, sp -> sp.setTexture("uChannel0", 1, a.getColorTexture()));
            }
            byte[] picture = BenchFiles.toBytes(backend.readPixelsFloat(readable));
            if (variant == Bloom.REFERENCE) {
                bloomReference = picture;
            } else {
                for (int i = 3; i < picture.length; i += 4) {
                    picture[i] = (byte) 255;           // R11F has no alpha channel; the picture is RGB either way
                }
                if (bloomReference != null) {
                    String verdict = BenchCompare.verdict(BenchCompare.difference(picture, bloomReference, w, h));
                    rows.add(BenchFiles.row(name + ".vs_bloom4k", verdict));
                    System.out.println("  picture vs bloom4k (RGBA16F): " + verdict);
                }
            }
            image(name, picture, w, h);
        } finally {
            closeOwned();
        }
    }

    private void blurPass(ShaderProgram blur, VertexArray quad, RenderTarget dst, RenderTarget src, float dx, float dy, int radius) {
        pass(dst, blur, quad, sp -> {
            sp.setTexture("uChannel0", 1, src.getColorTexture());
            sp.setVector3("uDir", dx, dy, 0f);
            if (sp.hasUniform("uRadI")) {
                sp.setInt("uRadI", radius);              // tight-loop shaders take the radius as an int
            } else {
                sp.setFloat("uRad", (float) radius);
            }
        });
    }

    private void pass(RenderTarget dst, ShaderProgram prog, VertexArray quad, java.util.function.Consumer<ShaderProgram> uniforms) {
        prog.bind();
        try (RenderPass pass = dst.beginPass()) {
            pass.setBlendState(BlendState.DISABLED);
            if (uniforms != null) {
                uniforms.accept(prog);
            }
            pass.draw(quad, PrimitiveTopology.TRIANGLES, 0, 3);
        } finally {
            prog.unbind();
        }
    }

    // ------------------------------------------------------------------ demo 3: uniform-heavy passes

    private void uniforms(Map<String, String> p) throws Exception {
        int w = i(p, "width"), h = i(p, "height"), passes = i(p, "passes"), runs = i(p, "runs");
        ShaderProgram prog = program(files.shader("pass.vert"), files.shader("bench_uniforms.glsl"));
        owned.add(prog);
        VertexArray quad = fullScreen();
        RenderTarget t = target(w, h, TextureFormat.RGBA8);
        String[] names = new String[256];
        for (int k = 0; k < 256; k++) {
            names[k] = String.format("u%03d", k);
        }
        try {
            double median = timeRuns("uniforms", runs, () -> {
                for (int q = 0; q < passes; q++) {
                    final int pass = q;
                    pass(t, prog, quad, sp -> {
                        for (int k = 0; k < 256; k++) {
                            sp.setFloat(names[k], ((pass * 256 + k) % 1000) / 1000f);
                        }
                    });
                }
            });
            rate("uniforms", (double) passes * 256, median, "uniforms/s");
            rows.add(BenchFiles.row("uniforms.passes_per_s", String.format(Locale.ROOT, "%.1f", passes / (median / 1000.0))));
            image("uniforms", backend.readPixelsRGBA8(t), w, h);
        } finally {
            closeOwned();
        }
    }

    // ------------------------------------------------------------------ demo 4: many small draws

    private void draws(Map<String, String> p) throws Exception {
        int w = i(p, "width"), h = i(p, "height"), count = i(p, "count"), runs = i(p, "runs");
        ShaderProgram prog = program(files.shader("bench_quad.vert"), files.shader("bench_quad.glsl"));
        owned.add(prog);
        // the unit quad 0..1 as two triangles (the Processing sketch draws it with GL_QUADS)
        VertexArray quad = mesh(new float[] { 0, 0, 0, 0, 1, 0, 1, 0, 1, 1, 1, 1, 0, 0, 0, 0, 1, 1, 1, 1, 0, 1, 0, 1 });
        RenderTarget t = target(w, h, TextureFormat.RGBA8);
        try {
            double median = timeRuns("draws", runs, () -> {
                prog.bind();
                try (RenderPass pass = t.beginPass()) {
                    pass.setBlendState(BlendState.DISABLED);
                    pass.clear(0f, 0f, 0f, 1f);
                    for (int k = 0; k < count; k++) {
                        prog.setVector3("uRect", -1f + 2f * frac(k * 0.7548776662f), -1f + 2f * frac(k * 0.5698402910f), 0.05f);   // R2 sequence: even spread
                        prog.setVector3("uColor", frac(k * 0.137f), frac(k * 0.271f), frac(k * 0.419f));
                        pass.draw(quad, PrimitiveTopology.TRIANGLES, 0, 6);
                    }
                } finally {
                    prog.unbind();
                }
            });
            rate("draws", count, median, "draws/s");
            image("draws", backend.readPixelsRGBA8(t), w, h);
        } finally {
            closeOwned();
        }
    }

    /** The fractional part, the same way in both programs. */
    static float frac(float v) {
        return v - (float) Math.floor(v);
    }
}
