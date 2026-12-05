package com.glmb.convert;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.glmb.convert.ApiCatalog.Library;

/**
 * Finds every library API a sketch uses - Processing functions, variables and constants,
 * GLGraphics classes and their methods, raw JOGL gl.* calls - and checks each against what GLIMB
 * actually has ({@link ApiCatalog}). Works on the sketch's code only (strings and comments masked).
 */
public final class Analyzer {

    /** One use of a library symbol. */
    public record Finding(Library library, String symbol, String where, int line, boolean supported, String detail) {
    }

    /** The result: every finding, plus per-symbol and per-library summaries. */
    public static final class Report {
        public final List<Finding> findings = new ArrayList<>();

        /** Distinct library symbols (Processing, GLGraphics, JOGL) -> supported? */
        public Map<String, Boolean> symbols() {
            Map<String, Boolean> m = new LinkedHashMap<>();
            for (Finding f : findings) {
                if (f.library() == Library.PROCESSING || f.library() == Library.GLGRAPHICS || f.library() == Library.JOGL) {
                    m.merge(f.library() + " " + f.symbol(), f.supported(), Boolean::logicalAnd);
                }
            }
            return m;
        }

        /** Share of distinct library symbols GLIMB supports, 0..100. */
        public double coverage() {
            Map<String, Boolean> s = symbols();
            if (s.isEmpty()) {
                return 100;
            }
            long ok = s.values().stream().filter(b -> b).count();
            return 100.0 * ok / s.size();
        }

        public List<Finding> missing() {
            List<Finding> out = new ArrayList<>();
            for (Finding f : findings) {
                if (!f.supported()) {
                    out.add(f);
                }
            }
            return out;
        }
    }

    private static final Set<String> KEYWORDS = Set.of("if", "for", "while", "switch", "catch", "return", "synchronized",
            "super", "this", "new", "else", "do", "try", "throw", "case", "assert", "instanceof", "class", "interface",
            "extends", "implements", "import", "package", "void", "int", "float", "double", "long", "short", "byte",
            "char", "boolean", "final", "static", "public", "private", "protected", "abstract", "native", "volatile",
            "transient", "throws", "finally", "break", "continue", "default", "enum", "null", "true", "false", "color");

    private static final Pattern IDENT_CALL = Pattern.compile("(?<![\\w.$])([A-Za-z_]\\w*)\\s*\\(");
    private static final Pattern NEW_CALL = Pattern.compile("\\bnew\\s+([A-Za-z_][\\w.]*)\\s*\\(");
    private static final Pattern MEMBER = Pattern.compile("(?<![\\w.$])([A-Za-z_]\\w*)\\s*\\.\\s*([A-Za-z_]\\w*)\\s*(\\()?");
    private static final Pattern CLASS_DECL = Pattern.compile("\\b(?:class|interface|enum)\\s+([A-Za-z_]\\w*)");
    private static final Pattern METHOD_DECL = Pattern.compile(
            "([A-Za-z_][\\w<>\\[\\],. ]*?)\\s+([A-Za-z_]\\w*)\\s*\\([^;{}()]*(?:\\([^)]*\\)[^;{}()]*)*\\)\\s*(?:throws\\s+[\\w., ]+)?\\{");
    private static final Pattern VAR_DECL = Pattern.compile(
            "(?<![\\w.])([A-Za-z_][\\w.]*)(?:\\s*<[^<>;()]*>)?((?:\\s*\\[\\s*\\])*)\\s+([A-Za-z_]\\w*)\\s*(?=[=;,)\\[:])");
    private static final Pattern CAST = Pattern.compile("\\(\\s*([A-Z]\\w*)\\s*\\)\\s*[A-Za-z_(]");
    private static final Pattern HEX_COLOR = Pattern.compile("#[0-9A-Fa-f]{6}\\b");
    private static final Pattern CONVERSION = Pattern.compile("(?<![\\w.$])(int|float|boolean|char|byte)\\s*\\(");
    private static final Pattern NEXT_DECLARATOR = Pattern.compile("\\s*([A-Za-z_]\\w*)\\s*(?:\\[\\s*\\])*\\s*(?=[=,;])");
    private static final Pattern PRIMITIVE_DECL = Pattern.compile(
            "\\b(?:int|float|double|long|short|byte|char|boolean|String|color)(?:\\s*\\[\\s*\\])*\\s+([A-Za-z_]\\w*)\\s*(?:\\[\\s*\\])*(?=\\s*[=;,)])");
    private static final Pattern PARAM = Pattern.compile("[(,]\\s*(?:final\\s+)?[A-Za-z_][\\w.]*(?:<[^<>()]*>)?(?:\\s*\\[\\s*\\])*\\s+([A-Za-z_]\\w*)\\s*(?=[,)])");
    private static final Pattern BARE_IDENT = Pattern.compile("(?<![\\w.$])([A-Za-z_]\\w*)(?![\\w$])(?!\\s*\\()");

    private final ApiCatalog catalog;

    public Analyzer(ApiCatalog catalog) {
        this.catalog = catalog;
    }

    public Report analyze(SketchSource sketch, List<String> imports) {
        String code = HEX_COLOR.matcher(Lexer.mask(sketch.joined())).replaceAll(r -> " ".repeat(r.group().length()));
        Report r = new Report();

        // ---- what the sketch defines itself
        Set<String> sketchTypes = new HashSet<>();
        Matcher m = CLASS_DECL.matcher(code);
        while (m.find()) {
            sketchTypes.add(m.group(1));
        }
        // ... and in its .java tabs (e.g. TetherSend.java), which compile with it
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.list(sketch.folder())) {
            for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) files.filter(x -> x.getFileName().toString().endsWith(".java"))::iterator) {
                Matcher jm = CLASS_DECL.matcher(java.nio.file.Files.readString(f));
                while (jm.find()) {
                    sketchTypes.add(jm.group(1));
                }
            }
        } catch (java.io.IOException ignored) {
        }
        Set<String> sketchMethods = new HashSet<>();
        m = METHOD_DECL.matcher(code);
        while (m.find()) {
            String type = m.group(1).trim();
            String last = type.contains(" ") ? type.substring(type.lastIndexOf(' ') + 1) : type;
            if (!KEYWORDS.contains(m.group(2)) && !last.equals("new") && !last.equals("return") && !last.equals("else")) {
                sketchMethods.add(m.group(2));
            }
        }
        // variables: name -> type (scope ignored; good enough for library calls). Arrays are remembered
        // so arr.length / arr[i] are not taken for library members.
        Map<String, String> varType = new HashMap<>();
        Set<String> arrays = new HashSet<>();
        Set<String> declared = new HashSet<>();
        Map<String, String> qualified = new HashMap<>();
        m = VAR_DECL.matcher(code);
        while (m.find()) {
            String type = m.group(1);
            if (KEYWORDS.contains(type) && !isPrimitive(type)) {
                continue;
            }
            boolean array = !m.group(2).isBlank();
            List<String> names = new ArrayList<>();
            names.add(m.group(3));
            // more names in the same declaration: Type a, b = 1, c[];
            int i = m.end(), depth = 0;
            while (i < code.length()) {
                char c = code.charAt(i);
                if (c == '(' || c == '{' || c == '[') {
                    depth++;
                } else if (c == ')' || c == '}' || c == ']') {
                    if (depth == 0) {
                        break;
                    }
                    depth--;
                } else if (c == ';' && depth == 0) {
                    break;
                } else if (c == ',' && depth == 0) {
                    Matcher n = NEXT_DECLARATOR.matcher(code).region(i + 1, code.length());
                    if (n.lookingAt()) {
                        names.add(n.group(1));
                    }
                }
                i++;
            }
            for (String name : names) {
                declared.add(name);
                if (!isPrimitive(type)) {
                    varType.put(name, simple(type));
                    if (type.contains(".")) {
                        qualified.put(simple(type), type);
                    }
                }
                if (array) {
                    arrays.add(name);
                }
            }
        }
        // primitive and String declarations (for bare-identifier checks), with their extra declarators
        Matcher pd = PRIMITIVE_DECL.matcher(code);
        while (pd.find()) {
            declared.add(pd.group(1));
            int i = pd.end(), depth = 0;
            while (i < code.length()) {
                char c = code.charAt(i);
                if (c == '(' || c == '{' || c == '[') {
                    depth++;
                } else if (c == ')' || c == '}' || c == ']') {
                    if (depth == 0) {
                        break;
                    }
                    depth--;
                } else if (c == ';' && depth == 0) {
                    break;
                } else if (c == ',' && depth == 0) {
                    Matcher n = NEXT_DECLARATOR.matcher(code).region(i + 1, code.length());
                    if (n.lookingAt()) {
                        declared.add(n.group(1));
                    }
                }
                i++;
            }
        }
        // parameters: (Type name, Type name)
        Matcher pp = PARAM.matcher(code);
        while (pp.find()) {
            declared.add(pp.group(1));
        }

        // ---- types used: declarations, casts, new
        Set<String> typeUses = new HashSet<>();
        for (String t : varType.values()) {
            typeUses.add(t);
        }
        m = CAST.matcher(code);
        while (m.find()) {
            Library lib = catalog.libraryOf(m.group(1), sketchTypes, imports);
            if (lib == Library.PROCESSING || lib == Library.GLGRAPHICS || lib == Library.JOGL) {
                typeUses.add(m.group(1));                   // (GLGraphics) g
            }
        }
        Map<String, Integer> firstUse = new HashMap<>();
        m = Pattern.compile("(?<![\\w.])([A-Z]\\w*)\\b").matcher(code);
        while (m.find()) {
            firstUse.putIfAbsent(m.group(1), m.start());
        }
        for (String t : typeUses) {
            if (qualified.containsKey(t) && javaClassExists(qualified.get(t))) {
                continue;                                   // java.awt.Font, java.math.BigDecimal written out in full
            }
            Library lib = catalog.libraryOf(t, sketchTypes, imports);
            if (lib == Library.SKETCH || lib == Library.JAVA) {
                continue;
            }
            int pos = firstUse.getOrDefault(t, 0);
            int line = Lexer.lineOf(code, pos);
            if (lib == Library.UNKNOWN) {
                r.findings.add(new Finding(lib, t, sketch.where(line), line, false, "unknown type (not in the sketch, Java, Processing, GLGraphics or JOGL)"));
            } else {
                Class<?> c = catalog.resolve(t, lib, imports);
                r.findings.add(new Finding(lib, t, sketch.where(line), line, c != null, c != null ? "type" : "type not in GLIMB yet"));
            }
        }

        // ---- new Type(...)
        m = NEW_CALL.matcher(code);
        while (m.find()) {
            String t = simple(m.group(1));
            Library lib = catalog.libraryOf(t, sketchTypes, imports);
            if (lib != Library.PROCESSING && lib != Library.GLGRAPHICS && lib != Library.JOGL) {
                continue;
            }
            int arity = arity(code, m.end() - 1);
            int line = Lexer.lineOf(code, m.start());
            Class<?> c = catalog.resolve(t, lib, imports);
            boolean ok = c != null && ApiCatalog.hasConstructor(c, arity);
            r.findings.add(new Finding(lib, "new " + t + "(" + arity + " args)", sketch.where(line), line, ok,
                    c == null ? "type not in GLIMB yet" : ok ? "constructor" : "no constructor taking " + arity + " arguments"));
        }

        // ---- bare calls: a call with no receiver is the sketch's own method or Processing's
        m = IDENT_CALL.matcher(code);
        while (m.find()) {
            String name = m.group(1);
            if (KEYWORDS.contains(name) || sketchMethods.contains(name) || sketchTypes.contains(name) || isNewOrDecl(code, m.start())) {
                continue;
            }
            if (Character.isUpperCase(name.charAt(0)) && catalog.libraryOf(name, sketchTypes, imports) != Library.UNKNOWN) {
                continue;                                   // a constructor call handled above, or a cast-like form
            }
            int arity = arity(code, m.end() - 1);
            int line = Lexer.lineOf(code, m.start());
            boolean ok = ApiCatalog.hasMethod(catalog.sketchBase(), name, arity);
            String detail = ok ? "function" : ApiCatalog.hasMethodName(catalog.sketchBase(), name)
                    ? "GLIMB has " + name + "() but not with " + arity + " arguments" : "function not in GLIMB yet";
            r.findings.add(new Finding(Library.PROCESSING, name + "(" + arity + ")", sketch.where(line), line, ok, detail));
        }

        // ---- Processing's conversions: int(x) float(x) ... become parseInt(x) parseFloat(x) ...
        m = CONVERSION.matcher(code);
        while (m.find()) {
            String t = m.group(1);
            int before = prevNonSpace(code, m.start());
            if (before == ')' ) {
                continue;
            }
            String fn = "parse" + Character.toUpperCase(t.charAt(0)) + t.substring(1);
            int arity = arity(code, m.end() - 1);
            int line = Lexer.lineOf(code, m.start());
            boolean ok = ApiCatalog.hasMethod(catalog.sketchBase(), fn, arity);
            r.findings.add(new Finding(Library.PROCESSING, t + "(" + arity + ")", sketch.where(line), line, ok,
                    ok ? "conversion (" + fn + ")" : "conversion " + t + "() not in GLIMB yet"));
        }

        // ---- receiver.member and receiver.member(...)
        m = MEMBER.matcher(code);
        while (m.find()) {
            String recv = m.group(1), member = m.group(2);
            boolean call = m.group(3) != null;
            String type;
            if (member.equals("class") || (arrays.contains(recv) && (member.equals("length") || member.equals("clone")))) {
                continue;
            }
            if (varType.containsKey(recv)) {
                type = varType.get(recv);
            } else if (Character.isUpperCase(recv.charAt(0))) {
                type = recv;                                // static use: GL.GL_QUADS, GLConstants.GLGRAPHICS
            } else if (recv.equals("g") && !declared.contains("g")) {
                type = "PGraphics";
            } else {
                continue;
            }
            Library lib = catalog.libraryOf(type, sketchTypes, imports);
            if (lib != Library.PROCESSING && lib != Library.GLGRAPHICS && lib != Library.JOGL) {
                continue;
            }
            int line = Lexer.lineOf(code, m.start());
            Class<?> c = catalog.resolve(type, lib, imports);
            String sym = type + (call ? "." + member + "(" + arity(code, m.end() - 1) + ")" : "." + member);
            boolean ok;
            String detail;
            if (c == null) {
                ok = false;
                detail = "type not in GLIMB yet";
            } else if (call) {
                int arity = arity(code, m.end() - 1);
                ok = ApiCatalog.hasMethod(c, member, arity);
                detail = ok ? "method" : ApiCatalog.hasMethodName(c, member) ? "exists, but not with " + arity + " arguments" : "method not in GLIMB yet";
            } else {
                ok = ApiCatalog.hasField(c, member);
                detail = ok ? "field/constant" : "field/constant not in GLIMB yet";
            }
            r.findings.add(new Finding(lib, sym, sketch.where(line), line, ok, detail));
        }

        // ---- bare Processing variables and constants the sketch did not declare
        Set<String> sketchConstants = new HashSet<>(declared);
        m = BARE_IDENT.matcher(code);
        while (m.find()) {
            String name = m.group(1);
            if (KEYWORDS.contains(name) || sketchConstants.contains(name) || sketchTypes.contains(name)) {
                continue;
            }
            boolean upperConst = name.length() > 1 && name.equals(name.toUpperCase()) && Character.isLetter(name.charAt(0));
            if (!upperConst && !ApiCatalog.PROCESSING_VARIABLES.contains(name)) {
                continue;
            }
            if (upperConst && catalog.libraryOf(name, sketchTypes, imports) != Library.UNKNOWN) {
                continue;                                   // a type such as GL used as a qualifier
            }
            int prev = prevNonSpace(code, m.start());
            if (prev == '.') {
                continue;
            }
            int line = Lexer.lineOf(code, m.start());
            boolean ok = ApiCatalog.hasField(catalog.sketchBase(), name);
            r.findings.add(new Finding(Library.PROCESSING, name, sketch.where(line), line, ok, ok ? "variable/constant" : "variable/constant not in GLIMB yet"));
        }
        return r;
    }

    private static boolean javaClassExists(String name) {
        try {
            Class.forName(name, false, Analyzer.class.getClassLoader());
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private static boolean isPrimitive(String t) {
        return Set.of("int", "float", "double", "long", "short", "byte", "char", "boolean", "void", "color").contains(t);
    }

    private static String simple(String type) {
        int dot = type.lastIndexOf('.');
        return dot < 0 ? type : type.substring(dot + 1);
    }

    /** Is the identifier at pos the name in a declaration (void foo(...) {) rather than a call? */
    private static boolean isNewOrDecl(String code, int pos) {
        int i = pos - 1;
        while (i >= 0 && Character.isWhitespace(code.charAt(i))) {
            i--;
        }
        if (i < 0) {
            return false;
        }
        char c = code.charAt(i);
        if (Character.isJavaIdentifierPart(c) || c == ']' || c == '>') {
            int e = i;
            while (i >= 0 && (Character.isJavaIdentifierPart(code.charAt(i)) || code.charAt(i) == '[' || code.charAt(i) == ']'
                    || code.charAt(i) == '<' || code.charAt(i) == '>')) {
                i--;
            }
            String word = code.substring(i + 1, e + 1);
            return !Set.of("return", "else", "throw", "case", "do", "new").contains(word.replaceAll("[\\[\\]<>]", ""));
        }
        return false;
    }

    private static int prevNonSpace(String code, int pos) {
        int i = pos - 1;
        while (i >= 0 && Character.isWhitespace(code.charAt(i))) {
            i--;
        }
        return i < 0 ? -1 : code.charAt(i);
    }

    /** Number of arguments of the call whose '(' is at openParen. */
    static int arity(String code, int openParen) {
        int depth = 0, commas = 0;
        boolean any = false;
        for (int i = openParen; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
                if (depth == 0) {
                    return any ? commas + 1 : 0;
                }
            } else if (depth == 1) {
                if (c == ',') {
                    commas++;
                } else if (!Character.isWhitespace(c)) {
                    any = true;
                }
            } else if (depth > 1) {
                any = true;
            }
        }
        return any ? commas + 1 : 0;
    }
}
