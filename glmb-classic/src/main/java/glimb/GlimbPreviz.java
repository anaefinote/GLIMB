package glimb;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Camcorder Previz's renderer on GLIMB classic - the part a phone runs to view a scene package:
 * trace one sample into a half-float running average (ping-pong), bloom (extract + 3 x horizontal
 * and vertical blur) with the package's own shaders, then the display pass into an RGBA8 picture.
 * The same passes, uniforms and order as Previz (and GLIMB's desktop PrevizRenderCore).
 *
 * Shaders are the package's GLSL 1.20 sources; GLIMB translates them for the context
 * (GLSL ES 3.00 on phones). Uniform values come as name -> numbers, typed from the shader's own
 * declarations. Must be used between glimb.begin() and glimb.end() (or it wraps itself).
 */
public class GlimbPreviz {

    private static final Pattern UNIFORM_DECL = Pattern.compile("(?m)^\\s*uniform\\s+(\\w+)\\s+([^;]+);");

    public final int width, height;

    private final Glimb glimb;
    private final GlimbShader trace, extract, blur, display;
    private final Map<String, String> traceTypes, displayTypes;
    private GlimbTarget accumCurr, accumPrev;
    private final GlimbTarget bloomA, bloomB, output;
    private int skipped;

    /** Per-sample values stay uniforms; everything else can travel in the parameter texture. */
    private static final java.util.Set<String> PER_SAMPLE = new java.util.HashSet<String>(java.util.Arrays.asList(
            "uN", "uFrame", "uMoving", "uPrev", "uResolution"));
    private final GlimbParams params;
    private GlimbTexture paramTexture;

    public GlimbPreviz(Glimb glimb, int width, int height,
                       String raytraceGlsl, String extractGlsl, String blurGlsl, String displayGlsl) {
        this(glimb, width, height, raytraceGlsl, extractGlsl, blurGlsl, displayGlsl, false);
    }

    /**
     * With {@code parameterTexture}, the scene's trace uniforms travel as exact-float pixels
     * (RxGxBxA, {@link GlimbParams}): set once as a texture, one row index per sample instead of a
     * uniform call per parameter. Needs OpenGL ES 3.0 / GL 3.3.
     */
    public GlimbPreviz(Glimb glimb, int width, int height,
                       String raytraceGlsl, String extractGlsl, String blurGlsl, String displayGlsl,
                       boolean parameterTexture) {
        this(glimb, width, height, raytraceGlsl, extractGlsl, blurGlsl, displayGlsl, parameterTexture, GlimbFormat.RGBA16F);
    }

    /**
     * {@code accumulation}: RGBA16F (Previz's own, as GLGraphics had it) or RGBA32F (exact: the
     * running average does not drift with half-float rounding - what merging contributions needs).
     */
    public GlimbPreviz(Glimb glimb, int width, int height,
                       String raytraceGlsl, String extractGlsl, String blurGlsl, String displayGlsl,
                       boolean parameterTexture, GlimbFormat accumulation) {
        if (!glimb.canRenderToHalfFloat()) {
            throw new UnsupportedOperationException("Previz accumulates in RGBA16F; this GPU cannot render into half floats ("
                    + glimb.version() + ")");
        }
        this.glimb = glimb;
        this.width = width;
        this.height = height;
        if (parameterTexture && !glimb.hasIntegerTextures()) {
            throw new UnsupportedOperationException("the parameter texture needs OpenGL ES 3.0 / GL 3.3");
        }
        params = parameterTexture ? new GlimbParams(raytraceGlsl, PER_SAMPLE) : null;
        trace = glimb.shader(null, params != null ? params.rewrite(raytraceGlsl) : raytraceGlsl);
        extract = glimb.shader(null, extractGlsl);
        blur = glimb.shader(null, blurGlsl);
        display = glimb.shader(null, displayGlsl);
        traceTypes = uniformTypes(raytraceGlsl);
        displayTypes = uniformTypes(displayGlsl);
        accumCurr = glimb.target(width, height, accumulation);
        accumPrev = glimb.target(width, height, accumulation);
        bloomA = glimb.target(width, height, GlimbFormat.RGBA16F);
        bloomB = glimb.target(width, height, GlimbFormat.RGBA16F);
        output = glimb.target(width, height, GlimbFormat.RGBA8);
        restart();
    }

    /** Start the accumulation again (new camera, new scene). */
    public void restart() {
        glimb.clear(accumCurr, 0, 0, 0, 0);
        glimb.clear(accumPrev, 0, 0, 0, 0);
    }

    /**
     * Warm start: begin from an accumulated picture (float RGBA, GL row order, e.g. a package's
     * accum_rgba.f32). Keep tracing with n = samples, samples + 1, ... and the average continues
     * from it - the picture looks finished at once and sharpens the longer it runs.
     */
    public void warmStart(java.nio.FloatBuffer accumulated) {
        accumPrev.texture().upload(accumulated);
    }

    /** The newest accumulation (after each sample). */
    public GlimbTarget accumulation() {
        return accumPrev;
    }

    public GlimbTarget bloom() {
        return bloomA;
    }

    /** The finished picture (RGBA8). */
    public GlimbTarget output() {
        return output;
    }

    /** Uniforms skipped because the driver removed them (unused in the shader). */
    public int skippedUniforms() {
        return skipped;
    }

    /** Set the scene: every trace uniform except the per-sample ones and samplers. */
    public void setScene(Map<String, double[]> traceUniforms) {
        boolean began = glimb.enter();
        try {
            if (params != null) {
                params.clearFrames();
                params.addFrame(traceUniforms);
                setParameterFrames(params);
                // anything the texture cannot carry (an array of unknown size, say) is still set as a uniform
                for (Iterator<Map.Entry<String, double[]>> it = traceUniforms.entrySet().iterator(); it.hasNext(); ) {
                    Map.Entry<String, double[]> e = it.next();
                    String n = e.getKey();
                    if (!params.carries(n) && !isSampler(n) && !PER_SAMPLE.contains(n)) {
                        apply(trace, traceTypes, n, e.getValue());
                    }
                }
                return;
            }
            for (Iterator<Map.Entry<String, double[]>> it = traceUniforms.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, double[]> e = it.next();
                String n = e.getKey();
                if (isSampler(n) || n.equals("uN") || n.equals("uFrame") || n.equals("uMoving")) {
                    continue;
                }
                apply(trace, traceTypes, n, e.getValue());
            }
            trace.set("uResolution", (float) width, (float) height, 1f);
        } finally {
            glimb.leave(began);
        }
    }

    /**
     * Parameter-texture mode: use these frames (one row each, e.g. an animated clip decoded from a
     * PNG) and show frame 0. Then {@link #selectFrame} picks a frame with one uniform.
     */
    public void setParameterFrames(GlimbParams frames) {
        if (params == null) {
            throw new IllegalStateException("this GlimbPreviz was made without the parameter texture");
        }
        boolean began = glimb.enter();
        try {
            if (paramTexture != null) {
                paramTexture.dispose();
            }
            paramTexture = frames.upload(glimb);
            trace.set("glimbRow", 0);
            trace.set("uResolution", (float) width, (float) height, 1f);
        } finally {
            glimb.leave(began);
        }
    }

    /** Parameter-texture mode: trace the scene as it is in row {@code frame}. */
    public void selectFrame(int frame) {
        trace.set("glimbRow", frame);
    }

    /** The parameter layout (parameter-texture mode), else null. */
    public GlimbParams parameters() {
        return params;
    }

    /** One trace sample: sample n of the running average, with Previz's frame seed. */
    public void traceSample(int n, int frame, boolean moving) {
        boolean began = glimb.enter();
        try {
            glimb.unbindTexture(accumCurr.texture().id());
            trace.set("uPrev", accumPrev.texture(), 1);
            if (paramTexture != null) {
                trace.set("glimbParams", paramTexture, 2);
            }
            trace.set("uN", (float) n).set("uFrame", (float) frame).set("uMoving", moving ? 1f : 0f);
            glimb.pass(trace, accumCurr);
            GlimbTarget t = accumCurr;
            accumCurr = accumPrev;
            accumPrev = t;
        } finally {
            glimb.leave(began);
        }
    }

    /** Previz's bloom: extract over the threshold, then 3 x (horizontal + vertical) box blur. */
    public void bloomPasses(float threshold, int radius) {
        boolean began = glimb.enter();
        try {
            glimb.unbindTexture(bloomA.texture().id());
            extract.set("uChannel0", accumPrev.texture(), 1).set("uThresh", threshold);
            glimb.pass(extract, bloomA);
            for (int i = 0; i < 3; i++) {
                blurPass(bloomB, bloomA, 1f / width, 0f, radius);
                blurPass(bloomA, bloomB, 0f, 1f / height, radius);
            }
        } finally {
            glimb.leave(began);
        }
    }

    private void blurPass(GlimbTarget dst, GlimbTarget src, float dx, float dy, int radius) {
        glimb.unbindTexture(dst.texture().id());
        blur.set("uChannel0", src.texture(), 1).set("uDir", dx, dy, 0f).set("uRad", (float) radius);
        glimb.pass(blur, dst);
    }

    /** The display pass (tone, grade, bloom mix) into the RGBA8 output. */
    public void displayPass(Map<String, double[]> displayUniforms) {
        boolean began = glimb.enter();
        try {
            for (Iterator<Map.Entry<String, double[]>> it = displayUniforms.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, double[]> e = it.next();
                if (!isSampler(e.getKey())) {
                    apply(display, displayTypes, e.getKey(), e.getValue());
                }
            }
            display.set("uTexel", 1f / width, 1f / height, 0f);
            glimb.unbindTexture(output.texture().id());
            display.set("uChannel0", accumPrev.texture(), 0).set("uChannel1", bloomA.texture(), 1);
            glimb.pass(display, output);
        } finally {
            glimb.leave(began);
        }
    }

    private static boolean isSampler(String n) {
        return n.equals("uPrev") || n.equals("uChannel0") || n.equals("uChannel1");
    }

    private void apply(GlimbShader s, Map<String, String> types, String name, double[] v) {
        if (!s.has(name)) {
            skipped++;
            return;
        }
        int bracket = name.indexOf('[');
        String type = types.get(bracket < 0 ? name : name.substring(0, bracket));
        if (type == null) {
            throw new IllegalStateException("No declaration found for uniform " + name);
        }
        if (type.equals("float")) {
            s.set(name, (float) v[0]);
        } else if (type.equals("vec2")) {
            s.set(name, (float) v[0], (float) v[1]);
        } else if (type.equals("vec3")) {
            s.set(name, (float) v[0], (float) v[1], (float) v[2]);
        } else if (type.equals("vec4")) {
            s.set(name, (float) v[0], (float) v[1], (float) v[2], (float) v[3]);
        } else if (type.equals("int") || type.equals("bool")) {
            s.set(name, (int) Math.round(v[0]));
        } else {
            throw new IllegalStateException("Uniform " + name + " has unsupported type " + type);
        }
    }

    /** uniform name -> GLSL type, from the shader's declarations (comments ignored). */
    static Map<String, String> uniformTypes(String glsl) {
        String src = glsl.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\\n]*", " ");
        Map<String, String> types = new LinkedHashMap<String, String>();
        Matcher m = UNIFORM_DECL.matcher(src);
        while (m.find()) {
            for (String part : m.group(2).split(",")) {
                String name = part.trim();
                int b = name.indexOf('[');
                if (b >= 0) {
                    name = name.substring(0, b).trim();
                }
                if (name.length() > 0) {
                    types.put(name, m.group(1));
                }
            }
        }
        return types;
    }

    public void dispose() {
        if (paramTexture != null) {
            paramTexture.dispose();
        }
        trace.dispose();
        extract.dispose();
        blur.dispose();
        display.dispose();
        accumCurr.dispose();
        accumPrev.dispose();
        bloomA.dispose();
        bloomB.dispose();
        output.dispose();
    }
}
