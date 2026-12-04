package glimb;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * A GLIMB scene package, version 1: the zip Camcorder Previz's P-key capture writes. What a viewer
 * needs from it: settings.json (every uniform, the trace and bloom settings) and the shaders in
 * source/data/. Optional: accum_rgba.f32 with its sample count - a <b>warm start</b> (the viewer
 * begins from an already-accumulated picture and keeps refining it).
 *
 * Packages are data only - shaders and numbers, never code. {@link #verify()} checks every source
 * file against the SHA-256 recorded in settings.json.
 *
 * Java 7, no Android or desktop dependencies: it reads from any InputStream (a file, the sketch's
 * data folder, a download).
 */
public class GlimbPackage {

    private final Map<String, byte[]> files = new LinkedHashMap<String, byte[]>();
    private final Map<String, Object> settings;

    public final int width, height;
    /** Samples accumulated in the package's warm-start buffer (0 if it has none). */
    public final int samples;
    public final int bloomRadius;
    public final float bloomThreshold;
    /** The frame seed of the last sample (Previz's uFrame). */
    public final int lastFrame;

    public static GlimbPackage read(InputStream in) throws IOException {
        return new GlimbPackage(in);
    }

    @SuppressWarnings("unchecked")
    private GlimbPackage(InputStream in) throws IOException {
        if (in == null) {
            throw new IOException("GlimbPackage: no package (the file was not found)");
        }
        ZipInputStream zin = new ZipInputStream(in);
        try {
            ZipEntry e;
            byte[] buf = new byte[65536];
            while ((e = zin.getNextEntry()) != null) {
                if (e.isDirectory()) {
                    continue;
                }
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                int n;
                while ((n = zin.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                }
                files.put(e.getName(), bo.toByteArray());
            }
        } finally {
            zin.close();
        }
        byte[] json = require("settings.json");
        settings = (Map<String, Object>) new Json(new String(json, "UTF-8")).parse();
        Map<String, Object> trace = map("trace");
        width = num(trace.get("render_w"));
        height = num(trace.get("render_h"));
        samples = files.containsKey("accum_rgba.f32") ? num(trace.get("samples_accumulated")) : 0;
        Map<String, Object> bloom = map("bloom");
        bloomRadius = num(bloom.get("radius"));
        bloomThreshold = (float) uniforms("bloom_extract").get("uThresh")[0];
        lastFrame = (int) Math.round(uniforms("raytrace").get("uFrame")[0]);
    }

    private static int num(Object o) {
        return ((Number) o).intValue();
    }

    private byte[] require(String name) throws IOException {
        byte[] b = files.get(name);
        if (b == null) {
            throw new IOException("GlimbPackage: the package has no " + name);
        }
        return b;
    }

    /** A shader from source/data/ (e.g. "raytrace.glsl"). */
    public String shader(String fileName) throws IOException {
        return new String(require("source/data/" + fileName), "UTF-8");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> map(String... path) {
        Object o = settings;
        for (String key : path) {
            o = ((Map<String, Object>) o).get(key);
            if (o == null) {
                throw new IllegalStateException("settings.json has no " + join(path));
            }
        }
        return (Map<String, Object>) o;
    }

    private static String join(String[] p) {
        StringBuilder b = new StringBuilder();
        for (String s : p) {
            b.append(b.length() == 0 ? "" : ".").append(s);
        }
        return b.toString();
    }

    /** A program's uniforms (exact float bits where the package recorded them). */
    @SuppressWarnings("unchecked")
    public Map<String, double[]> uniforms(String program) {
        Map<String, double[]> out = new LinkedHashMap<String, double[]>();
        Map<String, Object> values = map("uniforms", program);
        Map<String, Object> bits = null;
        Object all = settings.get("uniform_bits");
        if (all instanceof Map && ((Map<String, Object>) all).get(program) instanceof Map) {
            bits = (Map<String, Object>) ((Map<String, Object>) all).get(program);
        }
        for (Map.Entry<String, Object> e : values.entrySet()) {
            if (e.getKey().startsWith("_")) {
                continue;
            }
            Object exact = bits == null ? null : bits.get(e.getKey());
            out.put(e.getKey(), exact != null ? fromBits(exact) : numbers(e.getValue()));
        }
        return out;
    }

    /** True if the package carries an accumulated picture to start from. */
    public boolean hasWarmStart() {
        return samples > 0;
    }

    /** The warm-start accumulation: float RGBA, bottom row first (GL order). */
    public FloatBuffer warmAccumulation() throws IOException {
        byte[] raw = require("accum_rgba.f32");
        if (raw.length != width * height * 16) {
            throw new IOException("accum_rgba.f32 is " + raw.length + " bytes, expected " + (width * height * 16));
        }
        FloatBuffer f = ByteBuffer.allocateDirect(raw.length).order(ByteOrder.nativeOrder()).asFloatBuffer();
        f.put(ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()).flip();
        return f;
    }

    /**
     * Checks every file listed in settings.json's source_sha256 against its SHA-256. Returns the
     * problems (empty = the package is intact).
     */
    @SuppressWarnings("unchecked")
    public List<String> verify() {
        List<String> problems = new ArrayList<String>();
        Object o = settings.get("source_sha256");
        if (!(o instanceof Map)) {
            problems.add("the package records no SHA-256 for its sources");
            return problems;
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Map.Entry<String, Object> e : ((Map<String, Object>) o).entrySet()) {
                String name = e.getKey();
                byte[] b = files.get(name);
                if (b == null) {
                    b = files.get("source/" + name);
                }
                if (b == null) {
                    b = files.get("source/data/" + name);
                }
                if (b == null) {
                    problems.add(name + ": missing");
                    continue;
                }
                String hex = hex(md.digest(b));
                if (!hex.equalsIgnoreCase(String.valueOf(e.getValue()))) {
                    problems.add(name + ": SHA-256 does not match");
                }
            }
        } catch (Exception ex) {
            problems.add("cannot check: " + ex);
        }
        return problems;
    }

    private static String hex(byte[] d) {
        StringBuilder b = new StringBuilder();
        for (byte x : d) {
            b.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        }
        return b.toString();
    }

    public String describe() {
        Map<String, Object> look = settings.get("look") instanceof Map ? map("look") : null;
        return width + " x " + height + (look != null ? ", colourway " + look.get("colourway") : "")
                + (samples > 0 ? ", warm start " + samples + " samples" : ", no warm start");
    }

    private static double[] numbers(Object v) {
        if (v instanceof Number) {
            return new double[] { ((Number) v).doubleValue() };
        }
        List<?> list = (List<?>) v;
        double[] d = new double[list.size()];
        for (int i = 0; i < d.length; i++) {
            d[i] = ((Number) list.get(i)).doubleValue();
        }
        return d;
    }

    private static double[] fromBits(Object v) {
        List<?> list;
        if (v instanceof List) {
            list = (List<?>) v;
        } else {
            List<Object> one = new ArrayList<Object>();
            one.add(v);
            list = one;
        }
        double[] d = new double[list.size()];
        for (int i = 0; i < d.length; i++) {
            d[i] = Float.intBitsToFloat((int) Long.parseLong((String) list.get(i), 16));
        }
        return d;
    }

    /** A minimal JSON reader (objects, arrays, strings, numbers, true/false/null). */
    static final class Json {
        private final String s;
        private int i;

        Json(String s) {
            this.s = s;
        }

        Object parse() {
            Object v = value();
            ws();
            if (i != s.length()) {
                throw error("trailing characters");
            }
            return v;
        }

        private Object value() {
            ws();
            if (i >= s.length()) {
                throw error("unexpected end");
            }
            char c = s.charAt(i);
            if (c == '{') {
                return object();
            }
            if (c == '[') {
                return array();
            }
            if (c == '"') {
                return string();
            }
            if (s.startsWith("true", i)) {
                i += 4;
                return Boolean.TRUE;
            }
            if (s.startsWith("false", i)) {
                i += 5;
                return Boolean.FALSE;
            }
            if (s.startsWith("null", i)) {
                i += 4;
                return null;
            }
            return number();
        }

        private Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            i++;
            ws();
            if (s.charAt(i) == '}') {
                i++;
                return m;
            }
            while (true) {
                ws();
                String k = string();
                ws();
                expect(':');
                m.put(k, value());
                ws();
                if (s.charAt(i) == ',') {
                    i++;
                    continue;
                }
                expect('}');
                return m;
            }
        }

        private List<Object> array() {
            List<Object> a = new ArrayList<Object>();
            i++;
            ws();
            if (s.charAt(i) == ']') {
                i++;
                return a;
            }
            while (true) {
                a.add(value());
                ws();
                if (s.charAt(i) == ',') {
                    i++;
                    continue;
                }
                expect(']');
                return a;
            }
        }

        private String string() {
            expect('"');
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') {
                    return b.toString();
                }
                if (c != '\\') {
                    b.append(c);
                    continue;
                }
                char e = s.charAt(i++);
                switch (e) {
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'u':
                        b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                        break;
                    default: b.append(e);
                }
            }
        }

        private Double number() {
            int start = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
            if (start == i) {
                throw error("unexpected character '" + s.charAt(i) + "'");
            }
            return Double.valueOf(s.substring(start, i));
        }

        private void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        private void expect(char c) {
            if (i >= s.length() || s.charAt(i) != c) {
                throw error("expected '" + c + "'");
            }
            i++;
        }

        private IllegalStateException error(String what) {
            return new IllegalStateException("settings.json: " + what + " at character " + i);
        }
    }
}
