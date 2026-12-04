package com.glmb.bench;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Compares two results.txt files (GLIMB's and Processing's, or two runs of either):
 * first whether both drew the same pictures, then the speed of each demo.
 * A speed comparison only counts when the pictures match.
 */
final class BenchCompare {

    private BenchCompare() {
    }

    static void compare(Path a, Path b) throws Exception {
        Map<String, String> ra = BenchFiles.readResults(a);
        Map<String, String> rb = BenchFiles.readResults(b);
        String na = ra.getOrDefault("program", "A"), nb = rb.getOrDefault("program", "B");
        StringBuilder o = new StringBuilder();
        line(o, "");
        line(o, "========== " + na + "  vs  " + nb + " ==========");
        line(o, String.format(Locale.ROOT, "%-10s %s | %s | Java %s", na, ra.get("gpu.renderer"), ra.get("gl.version"), ra.get("java")));
        line(o, String.format(Locale.ROOT, "%-10s %s | %s | Java %s", nb, rb.get("gpu.renderer"), rb.get("gl.version"), rb.get("java")));
        line(o, "");
        line(o, String.format(Locale.ROOT, "%-9s | %-16s | %16s | %16s | %8s | %s", "demo", "unit", na, nb, na + "/" + nb, "pictures"));
        line(o, "----------+------------------+------------------+------------------+----------+------------------------------");

        Set<String> demos = new LinkedHashSet<>();
        Set<String> variants = new LinkedHashSet<>();
        for (Map<String, String> r : new Map[] { ra, rb }) {
            for (String k : r.keySet()) {
                if (k.endsWith(".rate")) {
                    String d = k.substring(0, k.length() - 5);
                    boolean inBoth = ra.containsKey(k) && rb.containsKey(k);
                    (inBoth || d.indexOf('_') < 0 ? demos : variants).add(d);
                }
            }
        }
        int counted = 0, mismatched = 0;
        for (String d : demos) {
            String unit = ra.getOrDefault(d + ".rate_unit", rb.getOrDefault(d + ".rate_unit", ""));
            double va = num(ra.get(d + ".rate")), vb = num(rb.get(d + ".rate"));
            String pics = pictures(a, ra, d, b, rb, d);
            if (pics.startsWith("match")) {
                counted++;
            } else {
                mismatched++;
            }
            line(o, String.format(Locale.ROOT, "%-9s | %-16s | %16s | %16s | %8s | %s",
                    d, unit, fmt(va), fmt(vb), ratio(va, vb), pics));
        }

        // GLIMB + Karl: a variant demo (base_variant) that only one program ran is measured
        // against the other program's base demo - same work, same picture rule.
        if (!variants.isEmpty()) {
            line(o, "");
            line(o, "GLIMB + Karl variants (each against the other program's plain demo):");
            line(o, String.format(Locale.ROOT, "%-13s | %-16s | %16s | %16s | %8s | %s", "variant", "unit", "variant", "plain", "speed-up", "pictures"));
            line(o, "--------------+------------------+------------------+------------------+----------+------------------------------");
            for (String v : variants) {
                String base = v.substring(0, v.indexOf('_'));
                boolean inA = ra.containsKey(v + ".rate");
                Map<String, String> rv = inA ? ra : rb, rp = inA ? rb : ra;
                Path pv = inA ? a : b, pp = inA ? b : a;
                if (!rp.containsKey(base + ".rate")) {
                    continue;
                }
                double vv = num(rv.get(v + ".rate")), vp = num(rp.get(base + ".rate"));
                String who = rv.getOrDefault("program", "?") + " " + v.substring(v.indexOf('_') + 1) + " vs " + rp.getOrDefault("program", "?") + " " + base;
                line(o, String.format(Locale.ROOT, "%-13s | %-16s | %16s | %16s | %8s | %s   [%s]",
                        v, rv.getOrDefault(v + ".rate_unit", ""), fmt(vv), fmt(vp), ratio(vv, vp),
                        pictures(pv, rv, v, pp, rp, base), who));
            }
        }
        line(o, "");
        line(o, "Higher is faster. " + na + "/" + nb + " above 1.00x means " + na + " is faster.");
        if (mismatched > 0) {
            line(o, mismatched + " demo(s) drew different pictures: their speed is not a fair comparison until that is fixed.");
        } else {
            line(o, "All " + counted + " demos drew the same pictures, so every speed comparison is fair.");
        }
        Path report = a.toAbsolutePath().getParent().resolve("compare_" + na + "_vs_" + nb + ".txt");
        Files.writeString(report, o.toString(), StandardCharsets.UTF_8);
        line(new StringBuilder(), "");
        System.out.println("Saved: " + report);
    }

    /** Same picture? PSNR and the share of pixels within 2 levels, on RGB. */
    private static String pictures(Path a, Map<String, String> ra, String da, Path b, Map<String, String> rb, String db) {
        String ia = ra.get(da + ".image"), ib = rb.get(db + ".image");
        if (ia == null || ib == null) {
            return "no picture to compare";
        }
        try {
            int[] pa = BenchFiles.readPngRgb(a.toAbsolutePath().getParent().resolve(ia));
            int[] pb = BenchFiles.readPngRgb(b.toAbsolutePath().getParent().resolve(ib));
            if (pa[0] != pb[0] || pa[1] != pb[1]) {
                return "DIFFERENT SIZE " + pa[0] + "x" + pa[1] + " vs " + pb[0] + "x" + pb[1];
            }
            return verdict(difference(pa, pb));
        } catch (Exception e) {
            return "could not compare: " + e.getMessage();
        }
    }

    /** { psnr dB, % of pixels within 2 levels, worst level difference } between two [w, h, rgb...] images. */
    static double[] difference(int[] pa, int[] pb) {
        int n = pa[0] * pa[1];
        double sq = 0;
        int within = 0, worst = 0;
        for (int i = 2; i < n + 2; i++) {
            int m = 0;
            for (int s = 0; s <= 16; s += 8) {
                int diff = Math.abs(((pa[i] >> s) & 255) - ((pb[i] >> s) & 255));
                sq += diff * diff;
                m = Math.max(m, diff);
            }
            if (m <= 2) {
                within++;
            }
            worst = Math.max(worst, m);
        }
        double mse = sq / (n * 3.0);
        return new double[] { mse == 0 ? 99.0 : 10 * Math.log10(255.0 * 255.0 / mse), 100.0 * within / n, worst };
    }

    /** The same measure for two RGBA8 byte pictures of the same size. */
    static double[] difference(byte[] a, byte[] b, int w, int h) {
        return difference(rgb(a, w, h), rgb(b, w, h));
    }

    private static int[] rgb(byte[] rgba, int w, int h) {
        int[] out = new int[2 + w * h];
        out[0] = w;
        out[1] = h;
        for (int i = 0; i < w * h; i++) {
            out[2 + i] = ((rgba[4 * i] & 255) << 16) | ((rgba[4 * i + 1] & 255) << 8) | (rgba[4 * i + 2] & 255);
        }
        return out;
    }

    static boolean matches(double[] d) {
        return d[0] >= 35.0 && d[1] >= 98.0;
    }

    static String verdict(double[] d) {
        return String.format(Locale.ROOT, "%s (%.1f dB, %.2f%% within 2, max %d)", matches(d) ? "match" : "DIFFERENT", d[0], d[1], (int) d[2]);
    }

    private static String ratio(double va, double vb) {
        return Double.isNaN(va) || Double.isNaN(vb) || vb == 0 ? "-" : String.format(Locale.ROOT, "%.2fx", va / vb);
    }

    private static double num(String s) {
        try {
            return s == null ? Double.NaN : Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static String fmt(double v) {
        if (Double.isNaN(v)) {
            return "-";
        }
        return v >= 1e6 ? String.format(Locale.ROOT, "%.3fM", v / 1e6) : String.format(Locale.ROOT, "%.1f", v);
    }

    private static void line(StringBuilder o, String s) {
        System.out.println(s);
        o.append(s).append(System.lineSeparator());
    }
}
