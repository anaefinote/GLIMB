package glimb;

/**
 * Merging accumulations - the maths the hive stands on. A running average over samples
 * k0..k1 (Previz's uN drives the random sequences, so each range of sample numbers is its own set of
 * samples) can be weighted back exactly, and averages over disjoint ranges combine into one:
 *
 *   merged = (avgA * nA + avgB * nB) / (nA + nB)
 *
 * in any order, from any number of devices. Previz's shader writes, after running samples
 * k0..k1 from black, raw = (1 / (k1 + 1)) * sum(samples); {@link #averageScale} turns that back into
 * the plain average of the range.
 */
public class GlimbMerge {

    private static final String MERGE_120 =
            "varying vec2 vTexCoord;\nuniform sampler2D uA;\nuniform sampler2D uB;\nuniform float uWa;\nuniform float uWb;\n"
          + "void main() { gl_FragColor = texture2D(uA, vTexCoord) * uWa + texture2D(uB, vTexCoord) * uWb; }\n";

    private final Glimb glimb;
    private final GlimbShader merge;

    public GlimbMerge(Glimb glimb) {
        this.glimb = glimb;
        merge = glimb.shader(null, MERGE_120);
    }

    /**
     * The factor that turns Previz's raw accumulation of samples firstIndex..lastIndex, run from
     * black, into the plain average of those samples.
     */
    public static float averageScale(int firstIndex, int lastIndex) {
        return (lastIndex + 1f) / (lastIndex - firstIndex + 1f);
    }

    /** dst = a * wa + b * wb (all RGBA16F). For two plain averages: wa = nA / (nA + nB), wb = nB / (nA + nB). */
    public void combine(GlimbTarget dst, GlimbTexture a, float wa, GlimbTexture b, float wb) {
        boolean began = glimb.enter();
        try {
            glimb.unbindTexture(dst.texture().id());
            merge.set("uA", a, 0).set("uB", b, 1).set("uWa", wa).set("uWb", wb);
            glimb.pass(merge, dst);
        } finally {
            glimb.leave(began);
        }
    }

    /** dst = average of two plain averages over nA and nB samples. */
    public void mergeAverages(GlimbTarget dst, GlimbTexture avgA, int nA, GlimbTexture avgB, int nB) {
        float n = nA + nB;
        combine(dst, avgA, nA / n, avgB, nB / n);
    }

    public void dispose() {
        merge.dispose();
    }
}
