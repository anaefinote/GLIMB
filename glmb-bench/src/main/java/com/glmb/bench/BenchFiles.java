package com.glmb.bench;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

/**
 * The shared files: suite.txt, previz_scene.txt and shaders/, read from a bench folder
 * (-Dbench.dir, or ./bench) or else from the copy inside this jar. Also the results format,
 * which both benchmark programs write and read: one "key TAB value" per line, # for comments.
 */
final class BenchFiles {

    private final Path dir;

    BenchFiles() {
        String d = System.getProperty("bench.dir");
        Path p = d != null ? Path.of(d) : Path.of("bench");
        dir = Files.isRegularFile(p.resolve("suite.txt")) ? p : null;
    }

    String where() {
        return dir != null ? dir.toAbsolutePath().toString() : "(built into the jar)";
    }

    String text(String name) throws IOException {
        if (dir != null) {
            return Files.readString(dir.resolve(name), StandardCharsets.UTF_8);
        }
        try (InputStream in = BenchFiles.class.getResourceAsStream("/bench/" + name)) {
            if (in == null) {
                throw new IOException("Missing benchmark file " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    String shader(String name) throws IOException {
        return text("shaders/" + name);
    }

    /** The suite file: suite.txt, or the one named by -Dbench.suite (e.g. suite_ci.txt). */
    static String suiteName() {
        return System.getProperty("bench.suite", "suite.txt");
    }

    /** suite.txt: demo name -> its key=value settings, in file order. */
    Map<String, Map<String, String>> suite() throws IOException {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        for (String line : text(suiteName()).split("\r?\n")) {
            if (line.isBlank() || line.trim().startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t");
            Map<String, String> kv = new LinkedHashMap<>();
            for (int i = 1; i < f.length; i++) {
                int eq = f[i].indexOf('=');
                if (eq > 0) {
                    kv.put(f[i].substring(0, eq).trim(), f[i].substring(eq + 1).trim());
                }
            }
            out.put(f[0].trim(), kv);
        }
        return out;
    }

    /** previz_scene.txt lines for one pass: uniform name -> values; types come from the shader. */
    Map<String, double[]> scene(String pass) throws IOException {
        Map<String, double[]> out = new LinkedHashMap<>();
        for (String line : text("previz_scene.txt").split("\r?\n")) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t");
            if (!f[0].equals(pass)) {
                continue;
            }
            double[] v = new double[f.length - 3];
            for (int i = 0; i < v.length; i++) {
                v[i] = Double.parseDouble(f[3 + i]);
            }
            out.put(f[2], v);
        }
        return out;
    }

    // ------------------------------------------------------------------ results files

    static void writeResults(Path file, List<String[]> rows) throws IOException {
        StringBuilder b = new StringBuilder();
        b.append("# GLIMB benchmark results - key TAB value, one per line\n");
        for (String[] r : rows) {
            b.append(r[0]).append('\t').append(r[1]).append('\n');
        }
        Files.createDirectories(file.getParent());
        Files.writeString(file, b.toString(), StandardCharsets.UTF_8);
    }

    static Map<String, String> readResults(Path file) throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        for (String line : Files.readString(file, StandardCharsets.UTF_8).split("\r?\n")) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            int tab = line.indexOf('\t');
            if (tab > 0) {
                out.put(line.substring(0, tab), line.substring(tab + 1));
            }
        }
        return out;
    }

    static String[] row(String k, Object v) {
        return new String[] { k, String.valueOf(v) };
    }

    // ------------------------------------------------------------------ images

    /**
     * RGBA8 in GL row order (row 0 = bottom) to a PNG with GL's top row first, the rule both
     * programs use, so their PNGs compare pixel for pixel.
     */
    static byte[] png(byte[] rgba, int w, int h) throws IOException {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            int row = h - 1 - y;
            for (int x = 0; x < w; x++) {
                int o = (row * w + x) * 4;
                im.setRGB(x, y, ((rgba[o] & 255) << 16) | ((rgba[o + 1] & 255) << 8) | (rgba[o + 2] & 255));
            }
        }
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        ImageIO.write(im, "png", bo);
        return bo.toByteArray();
    }

    /** Float RGBA to 8-bit, clamped to 0..1 and rounded: the same rule in both programs. */
    static byte[] toBytes(float[] f) {
        byte[] b = new byte[f.length];
        for (int i = 0; i < f.length; i++) {
            float v = Math.max(0f, Math.min(1f, f[i]));
            b[i] = (byte) Math.round(v * 255f);
        }
        return b;
    }

    static int[] readPngRgb(Path file) throws IOException {
        BufferedImage im = ImageIO.read(file.toFile());
        if (im == null) {
            throw new IOException("Not an image: " + file);
        }
        int[] out = new int[2 + im.getWidth() * im.getHeight()];
        out[0] = im.getWidth();
        out[1] = im.getHeight();
        im.getRGB(0, 0, im.getWidth(), im.getHeight(), out, 2, im.getWidth());
        return out;
    }

    static String sha256(byte[] data) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder b = new StringBuilder();
            for (byte x : d) {
                b.append(String.format("%02x", x & 255));
            }
            return b.toString();
        } catch (Exception e) {
            return "?";
        }
    }

    static List<String[]> rows() {
        return new ArrayList<>();
    }
}
