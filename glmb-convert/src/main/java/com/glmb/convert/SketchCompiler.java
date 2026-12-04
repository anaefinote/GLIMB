package com.glmb.convert;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/** Compiles the translated sketch in-process with the JDK's compiler; errors point at the sketch's tabs. */
final class SketchCompiler {

    record Problem(String where, String message) {
    }

    private SketchCompiler() {
    }

    /** Compiles into outDir; returns the errors (empty = success). */
    static List<Problem> compile(SketchSource sketch, Translator.Result t, Path outDir) throws IOException {
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        if (javac == null) {
            throw new IOException("No Java compiler here: run the converter with a JDK (17+), not a JRE");
        }
        Files.createDirectories(outDir);
        JavaFileObject src = new SimpleJavaFileObject(URI.create("string:///" + t.className() + ".java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignore) {
                return t.java();
            }
        };
        DiagnosticCollector<JavaFileObject> diags = new DiagnosticCollector<>();
        List<String> options = List.of("-d", outDir.toString(), "-cp", System.getProperty("java.class.path"),
                "--release", "17", "-encoding", "UTF-8", "-nowarn", "-proc:none");
        try (StandardJavaFileManager fm = javac.getStandardFileManager(diags, Locale.ROOT, StandardCharsets.UTF_8)) {
            javac.getTask(null, fm, diags, options, null, List.of(src)).call();
        }
        List<Problem> out = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> d : diags.getDiagnostics()) {
            if (d.getKind() != Diagnostic.Kind.ERROR) {
                continue;
            }
            int javaLine = (int) d.getLineNumber();
            int line = t.sketchLine(javaLine, sketch.lineCount());
            String where = line > 0 ? sketch.where(line) : "(generated line " + javaLine + ")";
            out.add(new Problem(where, d.getMessage(Locale.ROOT).replace('\n', ' ')));
        }
        return out;
    }

    static String classPathFor(Path outDir) {
        return outDir.toAbsolutePath() + File.pathSeparator + System.getProperty("java.class.path");
    }
}
