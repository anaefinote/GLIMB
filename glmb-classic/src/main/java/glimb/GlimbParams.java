package glimb;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scene parameters as pixels - RxGxBxA used as one exact 32-bit number: each parameter value is a
 * float32 whose four bytes are the R, G, B and A of one RGBA8 texel. One row per frame, so a whole
 * animated clip is one image (and one PNG, see {@link GlimbPng}), uploaded once. Per sample the
 * shader needs one row index instead of hundreds of uniform calls.
 *
 * The layout comes from the shader itself: every plain (non-array, non-sampler) uniform it
 * declares, minus the ones the caller keeps as uniforms (per-sample values like uN, uFrame).
 * {@link #rewrite} turns those uniforms into globals filled from the parameter texture at the top
 * of main(); the rest of the shader is untouched. Needs OpenGL ES 3.0 / GL 3.3 (integer textures,
 * texelFetch, uintBitsToFloat).
 */
public class GlimbParams {

    /** One parameter: its GLSL type, where its floats start in a row, floats per element, elements (1 unless an array). */
    public static final class Slot {
        public final String name, type;
        public final int offset, size, count;

        Slot(String name, String type, int offset, int size, int count) {
            this.name = name;
            this.type = type;
            this.offset = offset;
            this.size = size;
            this.count = count;
        }

        public boolean isArray() {
            return count > 1 || count == -1;
        }
    }

    private static final Pattern UNIFORM_DECL = Pattern.compile("(?m)^(\\s*)uniform\\s+(\\w+)\\s+([^;]+);");
    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void\\s*)?\\)\\s*\\{");

    private final Map<String, Slot> slots = new LinkedHashMap<String, Slot>();
    private final int texels;
    private final List<float[]> rows = new ArrayList<float[]>();

    private static final Pattern ARRAY = Pattern.compile("(\\w+)\\s*\\[\\s*(\\w+)\\s*\\]");

    /**
     * The parameter layout of a GLSL 1.20 shader: its float/int/bool/vec uniforms and fixed-size
     * arrays of them (size a number, a #define or a const int), except {@code keep}.
     */
    public GlimbParams(String glsl120, Set<String> keep) {
        String src = stripComments(glsl120);
        int offset = 0;
        Matcher m = UNIFORM_DECL.matcher(src);
        while (m.find()) {
            String type = m.group(2);
            int size = sizeOf(type);
            if (size == 0) {
                continue;                                    // samplers, matrices, structs: stay uniforms
            }
            for (String part : m.group(3).split(",")) {
                String name = part.trim();
                int count = 1;
                Matcher a = ARRAY.matcher(name);
                if (a.matches()) {
                    name = a.group(1);
                    count = constant(src, a.group(2));
                    if (count <= 0) {
                        continue;                            // size we cannot resolve: stays a uniform
                    }
                } else if (name.indexOf('[') >= 0) {
                    continue;
                }
                if (name.length() == 0 || name.indexOf('=') >= 0 || keep.contains(name)) {
                    continue;                                // initialised uniforms stay uniforms
                }
                slots.put(name, new Slot(name, type, offset, size, count));
                offset += size * count;
            }
        }
        texels = offset;
    }

    /** An array size: a number, or a #define / const int of one. -1 if unknown. */
    private static int constant(String src, String token) {
        if (token.matches("\\d+")) {
            return Integer.parseInt(token);
        }
        Matcher d = Pattern.compile("(?m)^\\s*#define\\s+" + token + "\\s+(\\d+)\\b").matcher(src);
        if (d.find()) {
            return Integer.parseInt(d.group(1));
        }
        Matcher c = Pattern.compile("\\bconst\\s+int\\s+" + token + "\\s*=\\s*(\\d+)\\s*;").matcher(src);
        return c.find() ? Integer.parseInt(c.group(1)) : -1;
    }

    private static int sizeOf(String type) {
        if (type.equals("float") || type.equals("int") || type.equals("bool")) {
            return 1;
        }
        if (type.equals("vec2")) {
            return 2;
        }
        if (type.equals("vec3")) {
            return 3;
        }
        if (type.equals("vec4")) {
            return 4;
        }
        return 0;
    }

    public Map<String, Slot> slots() {
        return Collections.unmodifiableMap(slots);
    }

    /** Texels (floats) per row. */
    public int texels() {
        return texels;
    }

    public int frames() {
        return rows.size();
    }

    /** True if this value (plain name or name[i]) travels in the parameter texture. */
    public boolean carries(String uniformName) {
        int b = uniformName.indexOf('[');
        return slots.containsKey(b > 0 ? uniformName.substring(0, b) : uniformName);
    }

    /** Removes every frame (the layout stays). */
    public void clearFrames() {
        rows.clear();
    }

    /** Adds one frame (a row) from name -> values; parameters missing from the map stay 0. Returns its row index. */
    public int addFrame(Map<String, double[]> values) {
        float[] row = new float[Math.max(1, texels)];
        for (Map.Entry<String, double[]> e : values.entrySet()) {
            String key = e.getKey();
            int element = 0;
            int b = key.indexOf('[');
            if (b > 0 && key.endsWith("]")) {
                element = Integer.parseInt(key.substring(b + 1, key.length() - 1).trim());
                key = key.substring(0, b);
            }
            Slot s = slots.get(key);
            if (s == null || element >= s.count) {
                continue;
            }
            double[] v = e.getValue();
            int base = s.offset + element * s.size;
            for (int i = 0; i < s.size && i < v.length; i++) {
                if (s.type.equals("int") || s.type.equals("bool")) {
                    row[base + i] = Float.intBitsToFloat((int) Math.round(v[i]));   // ints travel as their own bits
                } else {
                    row[base + i] = (float) v[i];
                }
            }
        }
        rows.add(row);
        return rows.size() - 1;
    }

    /** The frames as an RGBA8 image: one row per frame, one texel per float (R = lowest byte). */
    public GlimbPng.Image toImage() {
        int w = Math.max(1, texels), h = Math.max(1, rows.size());
        byte[] px = new byte[w * h * 4];
        for (int y = 0; y < rows.size(); y++) {
            float[] row = rows.get(y);
            for (int x = 0; x < w; x++) {
                int bits = Float.floatToRawIntBits(row[x]);
                int o = (y * w + x) * 4;
                px[o] = (byte) bits;
                px[o + 1] = (byte) (bits >>> 8);
                px[o + 2] = (byte) (bits >>> 16);
                px[o + 3] = (byte) (bits >>> 24);
            }
        }
        return new GlimbPng.Image(w, h, px);
    }

    /** Frames back from an image made by {@link #toImage} (for this same shader layout). */
    public void addFrames(GlimbPng.Image im) {
        if (im.width != Math.max(1, texels)) {
            throw new IllegalArgumentException("parameter image is " + im.width + " texels wide; this shader needs " + texels);
        }
        for (int y = 0; y < im.height; y++) {
            float[] row = new float[im.width];
            for (int x = 0; x < im.width; x++) {
                int o = (y * im.width + x) * 4;
                int bits = (im.rgba[o] & 255) | ((im.rgba[o + 1] & 255) << 8) | ((im.rgba[o + 2] & 255) << 16) | ((im.rgba[o + 3] & 255) << 24);
                row[x] = Float.intBitsToFloat(bits);
            }
            rows.add(row);
        }
    }

    /** All frames as an RGBA8UI texture (row r = frame r). Upload once; select a frame with glimbRow. */
    public GlimbTexture upload(Glimb glimb) {
        GlimbPng.Image im = toImage();
        GlimbTexture t = glimb.texture(im.width, im.height, GlimbFormat.RGBA8UI);
        ByteBuffer b = ByteBuffer.allocateDirect(im.rgba.length).order(ByteOrder.nativeOrder());
        b.put(im.rgba).flip();
        t.upload(b);
        return t;
    }

    /**
     * The shader with every parameter uniform replaced by a global read from the parameter texture
     * at the top of main(). Adds {@code uniform highp usampler2D glimbParams; uniform int glimbRow;}.
     */
    public String rewrite(String glsl120) {
        StringBuilder decls = new StringBuilder();
        Matcher m = UNIFORM_DECL.matcher(glsl120);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String type = m.group(2);
            List<String> stay = new ArrayList<String>(), moved = new ArrayList<String>();
            for (String part : m.group(3).split(",")) {
                String decl = part.trim();
                Matcher a = ARRAY.matcher(decl);
                String name = a.matches() ? a.group(1) : decl;
                (slots.containsKey(name) ? moved : stay).add(decl);
            }
            StringBuilder rep = new StringBuilder();
            if (!stay.isEmpty()) {
                rep.append(m.group(1)).append("uniform ").append(type).append(' ').append(join(stay)).append(';');
            }
            if (!moved.isEmpty()) {
                rep.append(stay.isEmpty() ? m.group(1) : " ").append(type).append(' ').append(join(moved)).append(";   // GLIMB: from the parameter texture");
            }
            m.appendReplacement(out, Matcher.quoteReplacement(rep.toString()));
        }
        m.appendTail(out);
        String body = out.toString();

        decls.append("uniform highp usampler2D glimbParams;\nuniform int glimbRow;\n");
        decls.append("float glimbP(int i) {\n  uvec4 b = texelFetch(glimbParams, ivec2(i, glimbRow), 0);\n");
        decls.append("  return uintBitsToFloat(b.r | (b.g << 8) | (b.b << 16) | (b.a << 24));\n}\n");
        decls.append("int glimbPI(int i) {\n  uvec4 b = texelFetch(glimbParams, ivec2(i, glimbRow), 0);\n");
        decls.append("  return int(b.r | (b.g << 8) | (b.b << 16) | (b.a << 24));\n}\n");
        StringBuilder load = new StringBuilder("\n  // GLIMB: scene parameters, one row of the parameter texture\n");
        for (Slot s : slots.values()) {
            if (s.count > 1) {
                String i = "glimbI";
                load.append("  for (int ").append(i).append(" = 0; ").append(i).append(" < ").append(s.count).append("; ").append(i).append("++) ")
                    .append(s.name).append('[').append(i).append("] = ").append(element(s, s.offset + " + " + s.size + " * " + i)).append(";\n");
                continue;
            }
            load.append("  ").append(s.name).append(" = ");
            if (s.type.equals("float")) {
                load.append("glimbP(").append(s.offset).append(");\n");
            } else if (s.type.equals("int")) {
                load.append("glimbPI(").append(s.offset).append(");\n");
            } else if (s.type.equals("bool")) {
                load.append("glimbPI(").append(s.offset).append(") != 0;\n");
            } else {
                load.append(s.type).append('(');
                for (int i = 0; i < s.size; i++) {
                    load.append(i == 0 ? "" : ", ").append("glimbP(").append(s.offset + i).append(')');
                }
                load.append(");\n");
            }
        }
        Matcher mm = MAIN.matcher(body);
        if (!mm.find()) {
            throw new IllegalArgumentException("GlimbParams.rewrite: the shader has no void main() {");
        }
        // helper functions go right before main (after every declaration they use)
        return body.substring(0, mm.start()) + decls + body.substring(mm.start(), mm.end()) + load + body.substring(mm.end());
    }

    /** GLSL for one element of a slot whose first float is at the index expression {@code at}. */
    private static String element(Slot s, String at) {
        if (s.type.equals("float")) {
            return "glimbP(" + at + ")";
        }
        if (s.type.equals("int")) {
            return "glimbPI(" + at + ")";
        }
        if (s.type.equals("bool")) {
            return "(glimbPI(" + at + ") != 0)";
        }
        StringBuilder b = new StringBuilder(s.type).append('(');
        for (int k = 0; k < s.size; k++) {
            b.append(k == 0 ? "" : ", ").append("glimbP(").append(at).append(" + ").append(k).append(')');
        }
        return b.append(')').toString();
    }

    private static String join(List<String> names) {
        StringBuilder b = new StringBuilder();
        for (String n : names) {
            b.append(b.length() == 0 ? "" : ", ").append(n);
        }
        return b.toString();
    }

    private static String stripComments(String s) {
        return s.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\\n]*", " ");
    }
}
