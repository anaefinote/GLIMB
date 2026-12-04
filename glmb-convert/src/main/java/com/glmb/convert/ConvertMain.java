package com.glmb.convert;

import java.nio.file.Path;

/**
 * java -jar glimb-convert.jar <sketch folder> [--run] [--out <dir>]
 *
 * Converts a Processing 1.5.1 (+ GLGraphics) sketch to GLIMB, prints the progress and the report
 * (also saved as glimb_report.txt), and with --run starts it if it compiled.
 */
public final class ConvertMain {

    private ConvertMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            System.out.println("usage: java -jar glimb-convert.jar <sketch folder> [--run] [--out <dir>]");
            System.exit(2);
        }
        Path sketch = Path.of(args[0]).toAbsolutePath();
        Path out = null;
        boolean run = false;
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("--run")) {
                run = true;
            } else if (args[i].equals("--out") && i + 1 < args.length) {
                out = Path.of(args[++i]);
            }
        }
        if (out == null) {
            out = (java.nio.file.Files.isDirectory(sketch) ? sketch : sketch.getParent()).resolve("glimb");
        }
        Converter.Outcome o = new Converter().convert(sketch, out, (stage, pct, msg) ->
                System.out.printf("[%-20s] %3d%%  %-9s %s%n", "#".repeat(pct / 5), pct, stage, msg));
        System.out.println();
        System.out.print(Reports.text(o));
        System.out.println("Java source and classes: " + out.toAbsolutePath());
        if (run) {
            if (o.status == Converter.Status.RED) {
                System.out.println("Not running: it does not compile yet.");
                System.exit(1);
            }
            Converter.run(o);
        }
        System.exit(o.status == Converter.Status.RED ? 1 : 0);
    }
}
