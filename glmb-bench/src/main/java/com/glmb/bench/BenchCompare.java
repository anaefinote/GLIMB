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
        for (Map<String, String> r : new Map[] { ra, rb }) {
            for (String k : r.keySet()) {
                if (k.endsWith(".rate")) {
                    demos.add(k.substring(0, k.length() - 5));
                }
            }
        }
        int counted = 0, mismatched = 0;
        for (String d : demos) {
            String unit = ra.getOrDefault(d + ".rate_unit", rb.getOrDefault(d + ".rate_unit", ""));
            double va = num(ra.get(d + ".rate")), vb = num(rb.get(d + ".rate"));
            String pics = pictures(a, ra, b, rb, d);
            boolean match = pics.startsWith("match");
            if (match) {
                counted++;
            } else {
                mismatched++;
            }
            String ratio = Double.isNaN(va) || Double.isNaN(vb) || vb == 0 ? "-" : String.format(Locale.ROOT, "%.2fx", va / vb);
            line(o, String.format(Locale.ROOT, "%-9s | %-16s | %16s | %16s | %8s | %s",
                    d, unit, fmt(va), fmt(vb), ratio, pics));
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
    private static String pictures(Path a, Map<String, String> ra, Path b, Map<String, String> rb, String d) {
        String ia = ra.get(d + ".image"), ib = rb.get(d + ".image");
        if (ia == null || ib == null) {
            return "no picture to compare";
        }
        try {
            int[] pa = BenchFiles.readPngRgb(a.toAbsolutePath().getParent().resolve(ia));
            int[] pb = BenchFiles.readPngRgb(b.toAbsolutePath().getParent().resolve(ib));
            if (pa[0] != pb[0] || pa[1] != pb[1]) {
                return "DIFFERENT SIZE " + pa[0] + "x" + pa[1] + " vs " + pb[0] + "x" + pb[1];
            }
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
            double psnr = mse == 0 ? 99.0 : 10 * Math.log10(255.0 * 255.0 / mse);
            double share = 100.0 * within / n;
            boolean match = psnr >= 35.0 && share >= 98.0;
            return String.format(Locale.ROOT, "%s (%.1f dB, %.2f%% within 2, max %d)", match ? "match" : "DIFFERENT", psnr, share, worst);
        } catch (Exception e) {
            return "could not compare: " + e.getMessage();
        }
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
