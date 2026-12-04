package glimb;

import java.io.IOException;
import java.util.Map;

/**
 * GLIMB Mobile's viewer for a Previz scene package: like a browser showing a page. Each frame it
 * traces as many samples as fit the frame budget (adapting to the GPU), updates bloom and the
 * picture, and draws it letterboxed onto the host's screen. Once the picture has converged it stops
 * tracing (no heat, no battery) and just shows it.
 *
 * Warm start (if the package carries an accumulated picture): the first frame already shows it,
 * and tracing continues from there. Cold start: from black, sample by sample.
 *
 * Call {@link #frame} between glimb.begin() and glimb.end(), once per host frame.
 */
public class GlimbViewer {

    private static final int FRAME_PERIOD = 3 * 3 * 112;
    private static final String SHOW_120 =
            "varying vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform vec4 uRect;\n"
          + "void main() {\n"
          + "  vec2 uv = (vTexCoord - uRect.xy) / uRect.zw;\n"
          + "  if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);\n"
          + "  else gl_FragColor = vec4(texture2D(uChannel0, uv).rgb, 1.0);\n"
          + "}\n";

    private final Glimb glimb;
    private final GlimbPackage pkg;
    private final GlimbPreviz previz;
    private final GlimbShader show;
    private final Map<String, double[]> displayUniforms;

    private int samples;            // samples in the running average
    private int traced;             // samples traced by this viewer (for the rate)
    private int perFrame = 1;
    private int target = 512;
    private boolean warm;
    private boolean pictureDirty = true;
    private double tracingMillis;     // wall-clock time of frames that traced (the GPU's real pace)

    public GlimbViewer(Glimb glimb, GlimbPackage pkg, boolean warmStart) throws IOException {
        this.glimb = glimb;
        this.pkg = pkg;
        previz = new GlimbPreviz(glimb, pkg.width, pkg.height,
                pkg.shader("raytrace.glsl"), pkg.shader("bloom_extract.glsl"),
                pkg.shader("bloom_blur.glsl"), pkg.shader("display.glsl"));
        previz.setScene(pkg.uniforms("raytrace"));
        displayUniforms = pkg.uniforms("display");
        show = glimb.shader(null, SHOW_120);
        restart(warmStart);
    }

    /** Start again: warm (from the package's picture) or cold (from black). */
    public void restart(boolean warmStart) throws IOException {
        warm = warmStart && pkg.hasWarmStart();
        previz.restart();
        if (warm) {
            previz.warmStart(pkg.warmAccumulation());
            samples = pkg.samples;
        } else {
            samples = 0;
        }
        traced = 0;
        tracingMillis = 0;
        pictureDirty = true;
    }

    /**
     * One host frame: trace within the budget, refresh the picture if it changed, draw it
     * letterboxed into the host's framebuffer (screenW x screenH). lastFrameMillis is how long the
     * previous host frame took - the budget adapts to keep the host near 30 fps.
     */
    public void frame(int screenW, int screenH, float lastFrameMillis) {
        glimb.requireInside();
        if (lastFrameMillis > 0 && traced > 0 && samples <= target) {
            tracingMillis += lastFrameMillis;               // the previous frame traced; its wall time is the GPU's pace
        }
        if (lastFrameMillis > 0) {
            if (lastFrameMillis < 28 && perFrame < 32) {
                perFrame++;
            } else if (lastFrameMillis > 40 && perFrame > 1) {
                perFrame = Math.max(1, perFrame * 3 / 4);
            }
        }
        if (samples < target) {
            int n = Math.min(perFrame, target - samples);
            for (int i = 0; i < n; i++) {
                previz.traceSample(samples, (pkg.lastFrame + 1 + traced) % FRAME_PERIOD, !warm && samples == 0);
                samples++;
                traced++;
            }
            pictureDirty = true;
        }
        if (pictureDirty) {
            previz.bloomPasses(pkg.bloomThreshold, pkg.bloomRadius);
            previz.displayPass(displayUniforms);
            pictureDirty = false;
        }
        // letterbox: keep the picture's aspect inside the screen
        float pa = (float) pkg.width / pkg.height, sa = (float) screenW / Math.max(1, screenH);
        float w = pa > sa ? 1f : pa / sa, h = pa > sa ? sa / pa : 1f;
        show.set("uChannel0", previz.output().texture(), 0).set("uRect", (1f - w) / 2f, (1f - h) / 2f, w, h);
        glimb.pass(show, null);
    }

    /** Samples in the picture now. */
    public int samples() {
        return samples;
    }

    /** True when the picture has converged and tracing has stopped. */
    public boolean converged() {
        return samples >= target;
    }

    public void setTargetSamples(int n) {
        target = Math.max(1, n);
    }

    public int samplesPerFrame() {
        return perFrame;
    }

    /** Samples per second of wall-clock time while tracing (what the device really delivers). */
    public float samplesPerSecond() {
        return tracingMillis <= 0 ? 0 : (float) (traced / (tracingMillis / 1000.0));
    }

    public boolean isWarm() {
        return warm;
    }

    public GlimbPreviz previz() {
        return previz;
    }

    public void dispose() {
        show.dispose();
        previz.dispose();
    }
}
