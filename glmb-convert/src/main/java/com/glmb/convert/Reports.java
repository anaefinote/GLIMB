package com.glmb.convert;

import java.util.LinkedHashMap;
import java.util.Map;

import com.glmb.convert.Analyzer.Finding;

/** The human-readable report of a conversion. */
final class Reports {

    private Reports() {
    }

    static String text(Converter.Outcome o) {
        StringBuilder b = new StringBuilder();
        b.append("GLIMB native converter - ").append(o.sketch.name()).append('\n');
        b.append("status: ").append(o.status).append("   (").append(o.millis).append(" ms)\n");
        b.append(String.format("GLIMB covers %.1f%% of the library APIs this sketch uses%n", o.report.coverage()));
        Map<String, int[]> perLib = new LinkedHashMap<>();
        Map<String, Boolean> symbols = o.report.symbols();
        for (Map.Entry<String, Boolean> e : symbols.entrySet()) {
            String lib = e.getKey().substring(0, e.getKey().indexOf(' '));
            int[] c = perLib.computeIfAbsent(lib, k -> new int[2]);
            c[1]++;
            if (e.getValue()) {
                c[0]++;
            }
        }
        for (Map.Entry<String, int[]> e : perLib.entrySet()) {
            b.append(String.format("  %-11s %3d of %3d%n", e.getKey(), e.getValue()[0], e.getValue()[1]));
        }
        b.append('\n');
        if (!o.report.missing().isEmpty()) {
            b.append("NOT IN GLIMB YET (first use of each):\n");
            Map<String, Finding> first = new LinkedHashMap<>();
            Map<String, Integer> count = new LinkedHashMap<>();
            for (Finding f : o.report.missing()) {
                String k = f.library() + " " + f.symbol();
                first.putIfAbsent(k, f);
                count.merge(k, 1, Integer::sum);
            }
            for (Map.Entry<String, Finding> e : first.entrySet()) {
                Finding f = e.getValue();
                b.append(String.format("  %-22s %-44s %s%s%n", f.where(), f.library() + " " + f.symbol(), f.detail(),
                        count.get(e.getKey()) > 1 ? "  (" + count.get(e.getKey()) + " uses)" : ""));
            }
            b.append('\n');
        }
        if (!o.errors.isEmpty()) {
            b.append("COMPILE ERRORS:\n");
            int n = 0;
            for (SketchCompiler.Problem p : o.errors) {
                b.append(String.format("  %-22s %s%n", p.where(), p.message()));
                if (++n == 60) {
                    b.append("  ... ").append(o.errors.size() - n).append(" more\n");
                    break;
                }
            }
            b.append('\n');
        }
        if (!o.translation.notes().isEmpty()) {
            b.append("TRANSLATION NOTES:\n");
            for (String s : o.translation.notes()) {
                b.append("  ").append(s).append('\n');
            }
        }
        return b.toString();
    }
}
