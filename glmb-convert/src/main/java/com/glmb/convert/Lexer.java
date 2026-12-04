package com.glmb.convert;

import java.util.function.UnaryOperator;

/**
 * Separates Java/Processing code from string literals, char literals and comments, so rewriting
 * and analysis only ever touch code.
 */
final class Lexer {

    private Lexer() {
    }

    /**
     * The source with every comment, and the inside of every string and char literal, replaced by
     * spaces (newlines kept; a literal keeps its quotes so it still counts as an argument):
     * positions and lines unchanged.
     */
    static String mask(String src) {
        StringBuilder b = new StringBuilder(src.length());
        int i = 0, n = src.length();
        while (i < n) {
            int j = skipNonCode(src, i);
            if (j == i) {
                b.append(src.charAt(i));
                i++;
            } else {
                char open = src.charAt(i);
                boolean literal = open == '"' || open == '\'';
                for (int k = i; k < j; k++) {
                    char c = src.charAt(k);
                    boolean quote = literal && (k == i || (k == j - 1 && c == open));
                    b.append(c == '\n' ? '\n' : quote ? c : ' ');
                }
                i = j;
            }
        }
        return b.toString();
    }

    /** Applies {@code code} to every run of code, leaving strings, chars and comments exactly as they are. */
    static String rewriteCode(String src, UnaryOperator<String> code) {
        StringBuilder out = new StringBuilder(src.length() + 64);
        int i = 0, n = src.length(), start = 0;
        while (i < n) {
            int j = skipNonCode(src, i);
            if (j == i) {
                i++;
            } else {
                if (i > start) {
                    out.append(code.apply(src.substring(start, i)));
                }
                out.append(src, i, j);
                i = start = j;
            }
        }
        if (start < n) {
            out.append(code.apply(src.substring(start)));
        }
        return out.toString();
    }

    /** If a string, char or comment starts at i, the index just after it; else i. */
    private static int skipNonCode(String s, int i) {
        int n = s.length();
        char c = s.charAt(i);
        if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
            int j = s.indexOf('\n', i);
            return j < 0 ? n : j;
        }
        if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
            int j = s.indexOf("*/", i + 2);
            return j < 0 ? n : j + 2;
        }
        if (c == '"' || c == '\'') {
            int j = i + 1;
            while (j < n && s.charAt(j) != c && s.charAt(j) != '\n') {
                j += s.charAt(j) == '\\' ? 2 : 1;
            }
            return Math.min(n, j + 1);
        }
        return i;
    }

    /** 1-based line number of a position. */
    static int lineOf(String s, int pos) {
        int line = 1;
        for (int i = 0; i < pos && i < s.length(); i++) {
            if (s.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }
}
