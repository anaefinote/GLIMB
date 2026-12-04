package com.glmb.backend.lwjgl;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.imageio.ImageIO;

/**
 * A capture made with the P key in CamcorderPreviz (GlimbCapture.pde):
 * the zip with settings.json, the float buffers, render.png and the
 * shader sources.
 *
 * Buffer layout: every array here is in OpenGL row order (row 0 first),
 * the same order GLMB's readPixels returns, so the two compare directly.
 * render.png was written flipped, so it is flipped back on load.
 */
public final class PrevizCapture {

    public final Map<String, byte[]> files = new LinkedHashMap<>();
    final Map<String, Object> settings;

    public final int width;
    public final int height;

    public final float[] referenceAccum;
    public final float[] referenceBloom;
    public final byte[] referenceRender;

    public PrevizCapture(Path zip) throws IOException {
        try (InputStream in = Files.newInputStream(zip);
             ZipInputStream zin = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (!e.isDirectory()) {
                    files.put(e.getName(), zin.readAllBytes());
                }
            }
        }

        byte[] json = require("settings.json");
        Object parsed = new Json(new String(json, StandardCharsets.UTF_8)).parse();
        @SuppressWarnings("unchecked")
        Map<String, Object> s = (Map<String, Object>) parsed;
        settings = s;

        Map<String, Object> accumInfo = map("buffers", "accum");
        width = ((Number) accumInfo.get("width")).intValue();
        height = ((Number) accumInfo.get("height")).intValue();

        referenceAccum = floats(require("accum_rgba.f32"), width * height * 4);
        referenceBloom = floats(require("bloom_rgba.f32"), width * height * 4);
        referenceRender = renderPng(require("render.png"));
    }

    byte[] require(String name) throws IOException {
        byte[] b = files.get(name);
        if (b == null) {
            throw new IOException("The capture has no " + name);
        }
        return b;
    }

    public String shaderSource(String fileName) throws IOException {
        return new String(require("source/data/" + fileName), StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> map(String... path) {
        Object o = settings;
        for (String key : path) {
            o = ((Map<String, Object>) o).get(key);
            if (o == null) {
                throw new IllegalStateException("settings.json has no " + String.join(".", path));
            }
        }
        return (Map<String, Object>) o;
    }

    public int intSetting(String... path) {
        String[] parent = java.util.Arrays.copyOf(path, path.length - 1);
        Object v = (parent.length == 0 ? settings : map(parent)).get(path[path.length - 1]);
        return ((Number) v).intValue();
    }

    /**
     * Uniform values of one shader program, each as double[] (one entry per component).
     * If the capture recorded exact float bits (capture format 2), those are used;
     * otherwise the JSON values, which settings.json rounds to 6 decimals.
     */
    @SuppressWarnings("unchecked")
    public Map<String, double[]> uniforms(String program) {
        Map<String, double[]> out = new LinkedHashMap<>();
        Map<String, Object> values = map("uniforms", program);
        Map<String, Object> bits = null;
        Object allBits = settings.get("uniform_bits");
        if (allBits instanceof Map && ((Map<String, Object>) allBits).get(program) instanceof Map) {
            bits = (Map<String, Object>) ((Map<String, Object>) allBits).get(program);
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

    public boolean hasExactUniformBits() {
        return settings.get("uniform_bits") instanceof Map;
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
        List<?> list = v instanceof List ? (List<?>) v : List.of(v);
        double[] d = new double[list.size()];
        for (int i = 0; i < d.length; i++) {
            d[i] = Float.intBitsToFloat((int) Long.parseLong((String) list.get(i), 16));
        }
        return d;
    }

    private static float[] floats(byte[] raw, int count) throws IOException {
        if (raw.length != count * 4) {
            throw new IOException("Float buffer is " + raw.length + " bytes, expected " + (count * 4));
        }
        float[] f = new float[count];
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(f);
        return f;
    }

    private byte[] renderPng(byte[] png) throws IOException {
        BufferedImage im = ImageIO.read(new ByteArrayInputStream(png));
        if (im == null || im.getWidth() != width || im.getHeight() != height) {
            throw new IOException("render.png is not " + width + "x" + height);
        }
        byte[] out = new byte[width * height * 4];
        for (int y = 0; y < height; y++) {
            int row = height - 1 - y;   // the PNG was flipped on save; flip back to GL row order
            for (int x = 0; x < width; x++) {
                int argb = im.getRGB(x, y);
                int o = (row * width + x) * 4;
                out[o] = (byte) (argb >> 16);
                out[o + 1] = (byte) (argb >> 8);
                out[o + 2] = (byte) argb;
                out[o + 3] = (byte) (argb >>> 24);
            }
        }
        return out;
    }

    /** RGBA8 in GL row order (row 0 = the picture's top in this pipeline) to a PNG, top row first. */
    public static byte[] toPng(byte[] rgba, int w, int h) throws IOException {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int o = (y * w + x) * 4;
                im.setRGB(x, y, ((rgba[o] & 255) << 16) | ((rgba[o + 1] & 255) << 8) | (rgba[o + 2] & 255));
            }
        }
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        ImageIO.write(im, "png", bo);
        return bo.toByteArray();
    }

    /** Minimal JSON reader for settings.json: objects, arrays, strings, numbers, booleans, null. */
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
            Map<String, Object> m = new LinkedHashMap<>();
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
            List<Object> a = new ArrayList<>();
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
