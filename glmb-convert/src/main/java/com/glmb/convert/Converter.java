package com.glmb.convert;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The GLIMB native converter pipeline: read -> analyse -> translate -> compile -> ready.
 * Each stage reports progress to a {@link Listener}, so a UI can show a real progress bar and turn
 * its Render button green (ready), amber (runs, but some APIs are not in GLIMB yet) or red (does not
 * compile) - and say exactly which tab and line.
 */
public final class Converter {

    public enum Stage { READ, ANALYSE, TRANSLATE, COMPILE, READY }

    public enum Status { GREEN, AMBER, RED }

    public interface Listener {
        void stage(Stage stage, int percent, String message);
    }

    /** Everything one conversion produced. */
    public static final class Outcome {
        public Status status;
        public SketchSource sketch;
        public Analyzer.Report report;
        public Translator.Result translation;
        public final List<SketchCompiler.Problem> errors = new ArrayList<>();
        public Path outDir;
        public long millis;

        public String className() {
            return translation == null ? null : translation.className();
        }
    }

    private final ApiCatalog catalog = new ApiCatalog();

    /** Converts a sketch folder; output (Java source, classes, report) goes to outDir. */
    public Outcome convert(Path sketchFolder, Path outDir, Listener listener) throws IOException {
        long t0 = System.nanoTime();
        Listener l = listener != null ? listener : (s, p, m) -> { };
        Outcome o = new Outcome();
        o.outDir = outDir;

        l.stage(Stage.READ, 5, "reading " + sketchFolder);
        o.sketch = SketchSource.read(sketchFolder);
        l.stage(Stage.READ, 15, o.sketch.tabs().size() + " tab(s), " + o.sketch.lineCount() + " lines");

        l.stage(Stage.TRANSLATE, 20, "translating like Processing's preprocessor");
        o.translation = new Translator().translate(o.sketch);

        l.stage(Stage.ANALYSE, 35, "checking every API against GLIMB");
        o.report = new Analyzer(catalog).analyze(o.sketch, new ArrayList<>(o.translation.imports()));
        l.stage(Stage.ANALYSE, 55, String.format("%.0f%% of the library APIs it uses are in GLIMB (%d missing)",
                o.report.coverage(), o.report.missing().size()));

        Files.createDirectories(outDir);
        Files.writeString(outDir.resolve(o.translation.className() + ".java"), o.translation.java(), StandardCharsets.UTF_8);

        l.stage(Stage.COMPILE, 60, "compiling");
        o.errors.addAll(SketchCompiler.compile(o.sketch, o.translation, outDir.resolve("classes")));
        l.stage(Stage.COMPILE, 95, o.errors.isEmpty() ? "compiled" : o.errors.size() + " compile error(s)");

        o.status = !o.errors.isEmpty() ? Status.RED : o.report.missing().isEmpty() ? Status.GREEN : Status.AMBER;
        o.millis = (System.nanoTime() - t0) / 1_000_000;
        Files.writeString(outDir.resolve("glimb_report.txt"), Reports.text(o), StandardCharsets.UTF_8);
        l.stage(Stage.READY, 100, o.status + " in " + o.millis + " ms");
        return o;
    }

    /** Runs a converted sketch (GREEN or AMBER) in this JVM, with its data/ folder. Returns when its window closes. */
    public static void run(Outcome o) throws Exception {
        if (o.status == Status.RED) {
            throw new IllegalStateException("The sketch did not compile; see the report");
        }
        System.setProperty("glimb.sketchDir", o.sketch.folder().toAbsolutePath().toString());
        URL classes = o.outDir.resolve("classes").toUri().toURL();
        try (URLClassLoader loader = new URLClassLoader(new URL[] { classes }, Converter.class.getClassLoader())) {
            Class<?> main = loader.loadClass(o.className());
            main.getMethod("main", String[].class).invoke(null, (Object) new String[0]);
        }
    }
}
