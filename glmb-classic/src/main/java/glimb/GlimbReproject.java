package glimb;

import java.util.Map;

/**
 * Reprojection: an animation whose frames inherit the samples of the frames before them. The
 * camera of every frame is known (it is in the clip), so each pixel of frame f finds where its
 * surface was in frame f-1, checks it is the same surface (depth), and continues that pixel's
 * running average there. Uncovered pixels (disocclusion, screen edge) start again from one sample.
 *
 * <p>Depth comes from the tracer itself: {@link #depthSource} returns the tracer with a small,
 * switched-off hook (inside {@code #ifdef GLIMB_DEPTH}), so the colour shader compiles to the same
 * code as before - and a copy with the switch on, which stops after the first hit and writes its
 * distance. Run that copy in its own GlimbPreviz with {@code traceSample(0, 0, true)}.
 *
 * <p>Depth output: r = distance; g + b = the same split for half floats (g exact in RGBA16F).
 */
public class GlimbReproject {

    /** The anchor in radiance(): the first trace of the primary ray. */
    static final String TRACE_ANCHOR = "traceRay(o, d, dep);";
    /** The anchor in main(): the tracer's output. */
    static final String OUTPUT_ANCHOR = "gl_FragColor = result;";

    /**
     * The tracer with the depth hook. {@code on} = false: the hook is present but switched off (the
     * colour code is unchanged); true: the depth tracer.
     */
    public static String depthSource(String raytrace, boolean on) {
        return depthSource(raytrace, on, "0.0");
    }

    /**
     * As {@link #depthSource(String, boolean)}, also recording which object the primary ray hit:
     * {@code idExpr} is a float expression of the tracer's own hit record (e.g. {@code "float(gId)"}),
     * written to the depth output's alpha. Ids let one moving object reproject along its own path
     * ({@link #object}) and let some kinds of surface keep a shorter history ({@link #shortHistory}).
     */
    public static String depthSource(String raytrace, boolean on, String idExpr) {
        int a = raytrace.indexOf(TRACE_ANCHOR);
        int b = raytrace.lastIndexOf(OUTPUT_ANCHOR);
        int v = raytrace.indexOf("#version");
        int radiance = raytrace.indexOf("radiance(vec3");
        if (a < 0 || b < 0 || radiance < 0 || a < radiance) {
            throw new IllegalArgumentException("no depth anchors: the tracer needs '" + TRACE_ANCHOR + "' in radiance() and '"
                    + OUTPUT_ANCHOR + "' in main()");
        }
        String out = raytrace.substring(0, a + TRACE_ANCHOR.length())
                + "\n#ifdef GLIMB_DEPTH\n    if (it == 0) { glimbPrimaryT = gTHit; glimbPrimaryId = " + idExpr + "; return vec3(0.0); }\n#endif\n"
                + raytrace.substring(a + TRACE_ANCHOR.length(), b)
                + "\n#ifdef GLIMB_DEPTH\n  float glimbHi = floor(glimbPrimaryT * 16.0) / 16.0;\n"
                + "  gl_FragColor = vec4(glimbPrimaryT, glimbHi, glimbPrimaryT - glimbHi, glimbPrimaryId);\n#else\n  "
                + OUTPUT_ANCHOR + "\n#endif\n"
                + raytrace.substring(b + OUTPUT_ANCHOR.length());
        // the global goes in front of radiance(); the switch after #version
        int r = out.indexOf("vec3 radiance(vec3");
        out = out.substring(0, r) + "#ifdef GLIMB_DEPTH\nfloat glimbPrimaryT = 40.0;\nfloat glimbPrimaryId = 0.0;\n#endif\n" + out.substring(r);
        if (on) {
            int line = v < 0 ? 0 : out.indexOf('\n', v) + 1;
            out = out.substring(0, line) + "#define GLIMB_DEPTH\n" + out.substring(line);
        }
        return out;
    }

    private static final String SHADER =
            "in vec2 vTexCoord;\n"
          + "uniform sampler2D uSample, uHist, uCount, uDepthNow, uDepthPrev, uSum, uW;\n"
          + "uniform float uScale, uHas, uCap, uOut, uSplit, uTol, uFilter, uMode, uHistScale;\n"
          + "uniform vec3 uRes, uEyeN, uFwN, uRgN, uUpN, uTanN, uEyeP, uFwP, uRgP, uUpP, uTanP;\n"
          // one moving object: its id, and its pose (position, yaw about +y) in this frame and in the other
          + "uniform float uObjId, uObjAngN, uObjAngP, uShortA, uShortB, uCapShort;\n"
          + "uniform vec3 uObjPosN, uObjPosP;\n"
          + "vec3 rotY(vec3 v, float a) { float c = cos(a), s = sin(a); return vec3(c * v.x + s * v.z, v.y, -s * v.x + c * v.z); }\n"
          + "out vec4 glimbFragColor;\n"
          + "float depthAt(sampler2D t, ivec2 p) { vec4 d = texelFetch(t, p, 0); return uSplit > 0.5 ? d.g + d.b : d.r; }\n"
          // the tracer's primary ray through a pixel centre (GL pixel coordinates, y up), as raytrace.glsl's main()
          + "vec3 rayDir(vec2 pc, vec3 fw, vec3 rg, vec3 up, vec3 tn) {\n"
          + "  float sx = (2.0 * pc.x / uRes.x - 1.0) * tn.x;\n"
          + "  float sy = (1.0 - 2.0 * (uRes.y - pc.y) / uRes.y) * tn.y;\n"
          + "  vec3 d = fw + sx * rg + sy * up; return d / sqrt(dot(d, d));\n"
          + "}\n"
          // the history at a sub-pixel position: 0 nearest, 1 bilinear, 2 Catmull-Rom clamped to the 2x2 around it
          + "vec4 texH(ivec2 p) { return texelFetch(uHist, clamp(p, ivec2(0), ivec2(uRes.xy) - 1), 0); }\n"
          + "vec4 sampleHist(vec2 pp) {\n"
          + "  if (uFilter < 0.5) return texH(ivec2(pp));\n"
          + "  vec2 f = pp - 0.5; vec2 fl = floor(f); vec2 w = f - fl; ivec2 b = ivec2(fl);\n"
          + "  vec4 c00 = texH(b), c10 = texH(b + ivec2(1, 0)), c01 = texH(b + ivec2(0, 1)), c11 = texH(b + ivec2(1, 1));\n"
          + "  if (uFilter < 1.5) return mix(mix(c00, c10, w.x), mix(c01, c11, w.x), w.y);\n"
          + "  vec2 w0 = w * (-0.5 + w * (1.0 - 0.5 * w)), w1 = 1.0 + w * w * (-2.5 + 1.5 * w);\n"
          + "  vec2 w2 = w * (0.5 + w * (2.0 - 1.5 * w)), w3 = w * w * (-0.5 + 0.5 * w);\n"
          + "  vec4 s = vec4(0.0);\n"
          + "  for (int j = 0; j < 4; j++) {\n"
          + "    float wy = j == 0 ? w0.y : j == 1 ? w1.y : j == 2 ? w2.y : w3.y;\n"
          + "    vec4 row = texH(b + ivec2(-1, j - 1)) * w0.x + texH(b + ivec2(0, j - 1)) * w1.x + texH(b + ivec2(1, j - 1)) * w2.x + texH(b + ivec2(2, j - 1)) * w3.x;\n"
          + "    s += row * wy;\n"
          + "  }\n"
          + "  return clamp(s, min(min(c00, c10), min(c01, c11)), max(max(c00, c10), max(c01, c11)));\n"
          + "}\n"
          + "void main() {\n"
          + "  ivec2 p = ivec2(gl_FragCoord.xy);\n"
          + "  if (uMode > 1.5) { glimbFragColor = texelFetch(uSum, p, 0) / max(texelFetch(uW, p, 0).r, 1.0); return; }\n"
          + "  vec4 cur = uMode > 0.5 ? vec4(0.0) : texelFetch(uSample, p, 0) * uScale;\n"
          + "  float t = depthAt(uDepthNow, p);\n"
          + "  vec3 P = uEyeN + rayDir(gl_FragCoord.xy, uFwN, uRgN, uUpN, uTanN) * t;\n"
          + "  float id = texelFetch(uDepthNow, p, 0).a;\n"
          + "  vec3 P0 = P;\n"
          // a point on the moving object: where that point of the object was in the other frame
          + "  if (uObjId >= 0.0 && abs(id - uObjId) < 0.5) P = rotY(rotY(P - uObjPosN, -uObjAngN), uObjAngP) + uObjPosP;\n"
          + "  float n = 0.0; vec4 hist = vec4(0.0);\n"
          + "  if (uHas > 0.5) {\n"
          + "    vec3 q = P - uEyeP; float z = dot(q, uFwP);\n"
          + "    if (z > 1.0e-4) {\n"
          + "      vec2 pp = vec2((dot(q, uRgP) / z / uTanP.x + 1.0) * 0.5 * uRes.x, (dot(q, uUpP) / z / uTanP.y + 1.0) * 0.5 * uRes.y);\n"
          + "      if (pp.x >= 0.0 && pp.y >= 0.0 && pp.x < uRes.x && pp.y < uRes.y) {\n"
          + "        ivec2 q0 = ivec2(pp);\n"
          + "        float tp = depthAt(uDepthPrev, q0);\n"
          + "        vec3 Pp = uEyeP + rayDir(vec2(q0) + 0.5, uFwP, uRgP, uUpP, uTanP) * tp;\n"
          + "        if (length(Pp - P) <= uTol * t + 1.0e-4 && abs(texelFetch(uDepthPrev, q0, 0).a - id) < 0.5) {\n"
          + "          n = texelFetch(uCount, q0, 0).r;\n"
          + "          hist = sampleHist(pp) * uHistScale;\n"
          + "          if (uMode > 0.5) n = 1.0;\n"
          + "        }\n"
          + "      }\n"
          + "    }\n"
          + "  }\n"
          // gather: add the other frame's sample where it saw the same surface
          + "  if (uMode > 0.5) {\n"
          + "    glimbFragColor = uOut > 0.5 ? vec4(texelFetch(uW, p, 0).r + n, 0.0, 0.0, 1.0) : texelFetch(uSum, p, 0) + hist;\n"
          + "    return;\n"
          + "  }\n"
          + "  float capHere = (abs(id - uShortA) < 0.5 || abs(id - uShortB) < 0.5) ? uCapShort : uCap;\n"
          + "  float nn = min(n + 1.0, capHere);\n"
          + "  if (uOut > 0.5) glimbFragColor = vec4(nn, 0.0, 0.0, 1.0);\n"
          + "  else glimbFragColor = n < 0.5 ? cur : hist + (cur - hist) / nn;\n"
          + "}\n";
    private static final String COPY =
            "in vec2 vTexCoord;\nuniform sampler2D uChannel0;\nout vec4 glimbFragColor;\n"
          + "void main() { glimbFragColor = texelFetch(uChannel0, ivec2(gl_FragCoord.xy), 0); }\n";

    private final Glimb glimb;
    public final int width, height;
    private float cap;
    private final boolean split;
    private GlimbTarget histA, histB, countA, countB, depthA, depthB;
    private final GlimbShader shader, copy;
    private float[] prevCamera;
    private float tolerance = 0.02f;
    private Filter filter = Filter.CATMULL_ROM;

    /** How the history is read between pixels. Bilinear softens a little more every frame; Catmull-Rom keeps edges. */
    public enum Filter { NEAREST, BILINEAR, CATMULL_ROM }

    private float objectId = -1, shortA = -1, shortB = -1, capShort = 1;
    private float[] prevPose, gatherPose;

    /**
     * The one moving object: pixels whose depth id is {@code id} reproject along that object's own
     * motion (pass its pose, {x, y, z, yaw}, to {@link #frame} / {@link #gather}). Rigid motion only:
     * parts that bend (a bird's wings) fail the depth check and start again, which is safe.
     */
    public GlimbReproject object(int id) {
        objectId = id;
        return this;
    }

    /** Surfaces with these ids (e.g. grass in the wind, drifting clouds) keep at most {@code cap} samples. */
    public GlimbReproject shortHistory(int cap, int... ids) {
        capShort = cap;
        shortA = ids.length > 0 ? ids[0] : -1;
        shortB = ids.length > 1 ? ids[1] : -1;
        return this;
    }

    private void setObject(float[] now, float[] prev) {
        float[] n = now != null ? now : new float[4];
        float[] p = prev != null ? prev : n;
        shader.set("uObjId", now != null ? objectId : -1f).set("uShortA", shortA).set("uShortB", shortB).set("uCapShort", capShort)
              .set("uObjPosN", n[0], n[1], n[2]).set("uObjAngN", n[3])
              .set("uObjPosP", p[0], p[1], p[2]).set("uObjAngP", p[3]);
    }

    /** The most samples a pixel keeps; older ones fade (a moving window). Small caps suit glossy scenes. */
    public GlimbReproject cap(int samples) {
        cap = samples;
        return this;
    }

    public GlimbReproject filter(Filter f) {
        filter = f;
        return this;
    }

    /**
     * @param cap the most samples a pixel keeps (beyond it the history fades: a moving average)
     * @param depthFormat the depth tracer's accumulation format: RGBA32F reads r, RGBA16F reads g + b
     */
    public GlimbReproject(Glimb glimb, int width, int height, int cap, GlimbFormat depthFormat) {
        this.glimb = glimb;
        this.width = width;
        this.height = height;
        this.cap = cap;
        this.split = depthFormat != GlimbFormat.RGBA32F;
        GlimbFormat hist = glimb.canRenderToFloat32() ? GlimbFormat.RGBA32F : GlimbFormat.RGBA16F;
        histA = glimb.target(width, height, hist);
        histB = glimb.target(width, height, hist);
        countA = glimb.target(width, height, GlimbFormat.R16F);
        countB = glimb.target(width, height, GlimbFormat.R16F);
        depthA = glimb.target(width, height, depthFormat);
        depthB = glimb.target(width, height, depthFormat);
        shader = glimb.shaderNative(SHADER);
        copy = glimb.shaderNative(COPY);
    }

    /** How far apart (relative to distance) two surface points may be and still count as the same surface. */
    public GlimbReproject tolerance(float t) {
        tolerance = t;
        return this;
    }

    /** Forget the history: the next frame starts every pixel again. */
    public void reset() {
        prevCamera = null;
        prevPose = null;
    }

    /** The camera of a scene: uEye, uFw, uRg, uUp, uTan (15 floats). */
    public static float[] camera(Map<String, double[]> scene) {
        float[] c = new float[15];
        String[] n = { "uEye", "uFw", "uRg", "uUp", "uTan" };
        for (int i = 0; i < 5; i++) {
            double[] v = scene.get(n[i]);
            for (int j = 0; j < 3; j++) {
                c[i * 3 + j] = j < v.length ? (float) v[j] : 0f;
            }
        }
        return c;
    }

    /**
     * Add one frame.
     *
     * @param sample a trace of this frame (a GlimbPreviz accumulation) that holds {@code 1/scale} of one sample:
     *               a sample n traced from black holds cur / (n + 1), so pass scale = n + 1
     * @param depth  this frame's depth (the depth tracer's accumulation)
     * @param camera {@link #camera} of this frame
     */
    public void frame(GlimbTexture sample, float scale, GlimbTexture depth, float[] camera) {
        frame(sample, scale, depth, camera, null);
    }

    /** As {@link #frame(GlimbTexture, float, GlimbTexture, float[])} with the moving object's pose in this frame. */
    public void frame(GlimbTexture sample, float scale, GlimbTexture depth, float[] camera, float[] pose) {
        boolean began = glimb.enter();
        try {
            setObject(pose, prevPose);
            shader.set("uSample", sample, 0).set("uHist", histB.texture(), 1).set("uCount", countB.texture(), 2)
                  .set("uDepthNow", depth, 3).set("uDepthPrev", depthB.texture(), 4);
            shader.set("uScale", scale).set("uHas", prevCamera != null ? 1f : 0f).set("uCap", cap)
                  .set("uSplit", split ? 1f : 0f).set("uTol", tolerance).set("uFilter", (float) filter.ordinal())
                  .set("uMode", 0f).set("uHistScale", 1f).set("uRes", (float) width, (float) height, 1f);
            float[] p = prevCamera != null ? prevCamera : camera;
            String[] n = { "uEye", "uFw", "uRg", "uUp", "uTan" };
            for (int i = 0; i < 5; i++) {
                shader.set(n[i] + "N", camera[i * 3], camera[i * 3 + 1], camera[i * 3 + 2]);
                shader.set(n[i] + "P", p[i * 3], p[i * 3 + 1], p[i * 3 + 2]);
            }
            glimb.unbindTexture(histA.texture().id());
            glimb.unbindTexture(countA.texture().id());
            glimb.unbindTexture(depthA.texture().id());
            shader.set("uOut", 1f);
            glimb.pass(shader, countA);
            shader.set("uOut", 0f);
            glimb.pass(shader, histA);
            copy.set("uChannel0", depth, 0);
            glimb.pass(copy, depthA);
            GlimbTarget t = histA; histA = histB; histB = t;
            t = countA; countA = countB; countB = t;
            t = depthA; depthA = depthB; depthB = t;
            prevCamera = camera.clone();
            prevPose = pose != null ? pose.clone() : null;
        } finally {
            glimb.leave(began);
        }
    }

    /**
     * Gather (for baking and the hive, where every frame's samples exist): frame F takes each other
     * frame's raw sample straight into its own view, so every sample is resampled once instead of
     * once per frame in between. Call {@link #gatherBegin}, then {@link #gather} for each frame
     * (F's own included), then {@link #gatherEnd}; the average is then {@link #history()}.
     */
    public void gatherBegin(GlimbTexture depth, float[] camera) {
        gatherBegin(depth, camera, null);
    }

    public void gatherBegin(GlimbTexture depth, float[] camera, float[] pose) {
        gatherPose = pose != null ? pose.clone() : null;
        boolean began = glimb.enter();
        try {
            glimb.clear(histB, 0, 0, 0, 0);
            glimb.clear(countB, 0, 0, 0, 0);
            gatherDepth = depth;
            gatherCamera = camera.clone();
        } finally {
            glimb.leave(began);
        }
    }

    /** Add frame j's sample ({@code 1/scale} of one sample, as in {@link #frame}) seen from frame F. */
    public void gather(GlimbTexture sample, float scale, GlimbTexture depth, float[] camera) {
        gather(sample, scale, depth, camera, null);
    }

    public void gather(GlimbTexture sample, float scale, GlimbTexture depth, float[] camera, float[] pose) {
        boolean began = glimb.enter();
        try {
            setCommon(gatherCamera, camera);
            setObject(gatherPose, pose);
            shader.set("uHist", sample, 1).set("uDepthNow", gatherDepth, 3).set("uDepthPrev", depth, 4)
                  .set("uSum", histB.texture(), 5).set("uW", countB.texture(), 6)
                  .set("uMode", 1f).set("uHas", 1f).set("uHistScale", scale);
            glimb.unbindTexture(histA.texture().id());
            glimb.unbindTexture(countA.texture().id());
            shader.set("uOut", 1f);
            glimb.pass(shader, countA);
            shader.set("uOut", 0f);
            glimb.pass(shader, histA);
            GlimbTarget t = histA; histA = histB; histB = t;
            t = countA; countA = countB; countB = t;
        } finally {
            glimb.leave(began);
        }
    }

    public void gatherEnd() {
        boolean began = glimb.enter();
        try {
            shader.set("uSum", histB.texture(), 5).set("uW", countB.texture(), 6).set("uMode", 2f);
            glimb.unbindTexture(histA.texture().id());
            glimb.pass(shader, histA);
            GlimbTarget t = histA; histA = histB; histB = t;   // count() keeps the weights
            prevCamera = null;
        } finally {
            glimb.leave(began);
        }
    }

    private GlimbTexture gatherDepth;
    private float[] gatherCamera;

    private void setCommon(float[] now, float[] prev) {
        shader.set("uCap", cap).set("uSplit", split ? 1f : 0f).set("uTol", tolerance).set("uFilter", (float) filter.ordinal())
              .set("uRes", (float) width, (float) height, 1f);
        String[] n = { "uEye", "uFw", "uRg", "uUp", "uTan" };
        for (int i = 0; i < 5; i++) {
            shader.set(n[i] + "N", now[i * 3], now[i * 3 + 1], now[i * 3 + 2]);
            shader.set(n[i] + "P", prev[i * 3], prev[i * 3 + 1], prev[i * 3 + 2]);
        }
    }

    /** The reprojected accumulation of the newest frame (RGBA: colour + Previz's frost radius). */
    public GlimbTarget history() {
        return histB;
    }

    /** Samples each pixel of the newest frame holds (red). */
    public GlimbTarget count() {
        return countB;
    }

    public void dispose() {
        histA.dispose(); histB.dispose(); countA.dispose(); countB.dispose(); depthA.dispose(); depthB.dispose();
        shader.dispose(); copy.dispose();
    }
}
