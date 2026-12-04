package glimb;

/**
 * Loop refinement: an animated clip whose every frame keeps its own accumulation between visits,
 * so the clip gets cleaner every time it plays. Each visit restores the frame's accumulation,
 * traces a few more samples (continuing its running average and its sample numbers), and stores
 * it again.
 *
 * Storage per frame:
 * <ul>
 *   <li>{@link Storage#EXACT} - RGBA32F, 16 bytes a pixel: restoring and storing change nothing.</li>
 *   <li>{@link Storage#PACKED} - colour as RxGxBxA in RGBA8UI (9+9+9-bit mantissas, shared
 *       exponent) plus the alpha (Previz's frost radius) as one half float: 6 bytes a pixel.</li>
 * </ul>
 * The GlimbPreviz must use the parameter texture, holding the clip (one row per frame).
 */
public class GlimbLoop {

    public enum Storage { EXACT, PACKED }

    private static final int PERIOD = 3 * 3 * 112;

    private static final String PACK_RGB =
            "in vec2 vTexCoord;\nuniform sampler2D uChannel0;\nout uvec4 glimbFragColor;\n" + GlimbBloom.KARL_INT
          + "void main() { glimbFragColor = karlPack(texelFetch(uChannel0, ivec2(gl_FragCoord.xy), 0).rgb); }\n";
    private static final String PACK_ALPHA =
            "in vec2 vTexCoord;\nuniform sampler2D uChannel0;\nout vec4 glimbFragColor;\n"
          + "void main() { glimbFragColor = vec4(texelFetch(uChannel0, ivec2(gl_FragCoord.xy), 0).a, 0.0, 0.0, 1.0); }\n";
    private static final String UNPACK =
            "in vec2 vTexCoord;\nuniform highp usampler2D uChannel0;\nuniform sampler2D uChannel1;\nout vec4 glimbFragColor;\n" + GlimbBloom.KARL_INT
          + "void main() { ivec2 p = ivec2(gl_FragCoord.xy); glimbFragColor = vec4(karlUnpack511(texelFetch(uChannel0, p, 0)) * (1.0 / 511.0), texelFetch(uChannel1, p, 0).r); }\n";
    /** texelFetch, not texture(): a filtered read at a texel centre can blend neighbours by a rounding error. */
    private static final String COPY =
            "in vec2 vTexCoord;\nuniform sampler2D uChannel0;\nout vec4 glimbFragColor;\n"
          + "void main() { glimbFragColor = texelFetch(uChannel0, ivec2(gl_FragCoord.xy), 0); }\n";

    private final Glimb glimb;
    private final GlimbPreviz previz;
    private final Storage storage;
    private final GlimbTarget[] colour, alpha;
    private final int[] samples;
    private final GlimbShader packRgb, packAlpha, unpack, copy;

    public GlimbLoop(Glimb glimb, GlimbPreviz previz, int frames, Storage storage) {
        if (previz.parameters() == null) {
            throw new IllegalArgumentException("GlimbLoop needs a GlimbPreviz with the parameter texture (the clip)");
        }
        this.glimb = glimb;
        this.previz = previz;
        this.storage = storage;
        colour = new GlimbTarget[frames];
        alpha = new GlimbTarget[frames];
        samples = new int[frames];
        for (int f = 0; f < frames; f++) {
            if (storage == Storage.EXACT) {
                colour[f] = glimb.target(previz.width, previz.height, GlimbFormat.RGBA32F);
            } else {
                colour[f] = glimb.target(previz.width, previz.height, GlimbFormat.RGBA8UI);
                alpha[f] = glimb.target(previz.width, previz.height, GlimbFormat.R16F);
            }
        }
        boolean packed = storage == Storage.PACKED;
        packRgb = packed ? glimb.shaderNative(PACK_RGB) : null;
        packAlpha = packed ? glimb.shaderNative(PACK_ALPHA) : null;
        unpack = packed ? glimb.shaderNative(UNPACK) : null;
        copy = glimb.shaderNative(COPY);
    }

    /** The random seed (Previz's uFrame) of sample k of clip frame f - the same on every device and every visit. */
    public static int seed(int frame, int k) {
        return (frame * 97 + k) % PERIOD;
    }

    /** Bytes of storage per clip frame. */
    public long bytesPerFrame() {
        return (long) previz.width * previz.height * (storage == Storage.EXACT ? 16 : 6);
    }

    public int samples(int frame) {
        return samples[frame];
    }

    /** Visit a frame: restore its accumulation, trace {@code count} more samples, store it. */
    public void visit(int frame, int count) {
        boolean began = glimb.enter();
        try {
            previz.selectFrame(frame);
            restore(frame);
            int n = samples[frame];
            for (int k = n; k < n + count; k++) {
                previz.traceSample(k, seed(frame, k), false);
            }
            store(frame);
            samples[frame] = n + count;
        } finally {
            glimb.leave(began);
        }
    }

    /** Put a frame's accumulation into the renderer (for showing it: then bloomPasses and displayPass). */
    public void restore(int frame) {
        boolean began = glimb.enter();
        try {
            GlimbTarget acc = previz.accumulation();
            glimb.unbindTexture(acc.texture().id());
            if (samples[frame] == 0) {
                glimb.clear(acc, 0, 0, 0, 0);
            } else if (storage == Storage.EXACT) {
                copy.set("uChannel0", colour[frame].texture(), 0);
                glimb.pass(copy, acc);
            } else {
                unpack.set("uChannel0", colour[frame].texture(), 0).set("uChannel1", alpha[frame].texture(), 1);
                glimb.pass(unpack, acc);
            }
        } finally {
            glimb.leave(began);
        }
    }

    private void store(int frame) {
        GlimbTexture acc = previz.accumulation().texture();
        glimb.unbindTexture(colour[frame].texture().id());
        if (storage == Storage.EXACT) {
            copy.set("uChannel0", acc, 0);
            glimb.pass(copy, colour[frame]);
        } else {
            glimb.unbindTexture(alpha[frame].texture().id());
            packRgb.set("uChannel0", acc, 0);
            glimb.pass(packRgb, colour[frame]);
            packAlpha.set("uChannel0", acc, 0);
            glimb.pass(packAlpha, alpha[frame]);
        }
    }

    public void dispose() {
        for (int f = 0; f < colour.length; f++) {
            colour[f].dispose();
            if (alpha[f] != null) {
                alpha[f].dispose();
            }
        }
        copy.dispose();
        if (packRgb != null) {
            packRgb.dispose();
            packAlpha.dispose();
            unpack.dispose();
        }
    }
}
