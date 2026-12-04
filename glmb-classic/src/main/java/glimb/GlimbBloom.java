package glimb;

/**
 * Bloom: extract the over-bright energy of an HDR image, then blur it with N x (horizontal +
 * vertical) box blurs. Same maths as Camcorder Previz's bloom and the GLIMB benchmark.
 *
 * Modes (what the blur chain is stored in):
 * <ul>
 *   <li>{@link Mode#HALF} - RGBA16F, 8 bytes a texel: the reference. Needs a GPU that renders into half floats.</li>
 *   <li>{@link Mode#PACKED_FLOAT} - RxGxBxA in RGBA8, 4 bytes a texel, unpacked with float maths.
 *       Works on every GPU, OpenGL ES 2.0 included - HDR bloom without float render targets.</li>
 *   <li>{@link Mode#PACKED_INT} - RxGxBxA in RGBA8UI, 4 bytes a texel, unpacked with integer shifts
 *       and masks. OpenGL ES 3.0 / GL 3.3. The fastest on bandwidth-limited GPUs (laptops, phones).</li>
 *   <li>{@link Mode#AUTO} - PACKED_INT where possible, else PACKED_FLOAT.</li>
 * </ul>
 * RxGxBxA (Karl's packing): 9-bit mantissas for R, G and B and one shared 5-bit exponent in the
 * 32 bits of one texel: value = q / 511 * 2^e, e = -15..16.
 */
public class GlimbBloom {

    public enum Mode { AUTO, HALF, PACKED_FLOAT, PACKED_INT }

    private final Glimb glimb;
    private final Mode mode;
    private final GlimbTarget a, b;
    private final GlimbShader extract, blur, resolve;
    private final int width, height;

    public GlimbBloom(Glimb glimb, int width, int height, Mode mode) {
        this.glimb = glimb;
        this.width = width;
        this.height = height;
        if (mode == Mode.AUTO) {
            mode = glimb.hasIntegerTextures() ? Mode.PACKED_INT : Mode.PACKED_FLOAT;
        }
        if (mode == Mode.PACKED_INT && !glimb.hasIntegerTextures()) {
            throw new UnsupportedOperationException("PACKED_INT needs OpenGL ES 3.0 / GL 3.3; use PACKED_FLOAT on " + glimb.version());
        }
        this.mode = mode;
        boolean es100 = glimb.dialect() == Glimb.Dialect.ES100;
        switch (mode) {
            case HALF:
                extract = glimb.shader(null, EXTRACT_120);
                blur = glimb.shader(null, es100 ? BLUR_CONST_120 : BLUR_TIGHT_120);
                resolve = glimb.shader(null, RESOLVE_120);
                a = glimb.target(width, height, GlimbFormat.RGBA16F);
                b = glimb.target(width, height, GlimbFormat.RGBA16F);
                break;
            case PACKED_FLOAT:
                extract = glimb.shader(null, EXTRACT_KARL_120);
                blur = glimb.shader(null, es100 ? BLUR_KARL_CONST_120 : BLUR_KARL_TIGHT_120);
                resolve = glimb.shader(null, RESOLVE_KARL_120);
                a = glimb.target(width, height, GlimbFormat.RGBA8);
                b = glimb.target(width, height, GlimbFormat.RGBA8);
                a.texture().setLinear(false);          // packed bytes must never be blended
                b.texture().setLinear(false);
                break;
            default:
                extract = glimb.shaderNative(EXTRACT_KARLI);
                blur = glimb.shaderNative(BLUR_KARLI);
                resolve = glimb.shaderNative(RESOLVE_KARLI);
                a = glimb.target(width, height, GlimbFormat.RGBA8UI);
                b = glimb.target(width, height, GlimbFormat.RGBA8UI);
                break;
        }
    }

    public Mode mode() {
        return mode;
    }

    /**
     * Run the chain on an HDR source (any filterable texture: RGBA16F, or RGBA8 for LDR):
     * extract max(hdr - threshold, 0), then {@code iterations} x (horizontal + vertical) box blur
     * of the given radius. Must be called between begin() and end().
     */
    public void apply(GlimbTexture hdr, float threshold, int radius, int iterations) {
        glimb.requireInside();
        extract.set("uChannel0", hdr, 1).set("uThresh", threshold);
        glimb.pass(extract, a);
        for (int i = 0; i < iterations; i++) {
            blurPass(b, a, 1f / width, 0f, radius);
            blurPass(a, b, 0f, 1f / height, radius);
        }
    }

    private void blurPass(GlimbTarget dst, GlimbTarget src, float dx, float dy, int radius) {
        glimb.unbindTexture(dst.texture().id());
        blur.set("uChannel0", src.texture(), 1).set("uDir", dx, dy, 0f).set("uRadI", radius).set("uRad", (float) radius);
        glimb.pass(blur, dst);
    }

    /** The blurred bloom, in this bloom's storage format (decode it with {@link #resolve}). */
    public GlimbTexture result() {
        return a.texture();
    }

    /** Write the bloom as plain colour times {@code scale} into dst (null = the host's framebuffer). */
    public void resolve(GlimbTarget dst, float scale) {
        glimb.requireInside();
        resolve.set("uChannel0", a.texture(), 1).set("uScale", scale);
        if (dst != null) {
            glimb.unbindTexture(dst.texture().id());
        }
        glimb.pass(resolve, dst);
    }

    public void dispose() {
        extract.dispose();
        blur.dispose();
        resolve.dispose();
        a.dispose();
        b.dispose();
    }

    // ------------------------------------------------------------------ shaders

    // GLSL 1.20 sources: GLIMB translates them to GLSL ES 1.00 / ES 3.00 / 3.30.

    static final String EXTRACT_120 =
            "varying vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform float uThresh;\n"
          + "void main() { gl_FragColor = vec4(max(texture2D(uChannel0, vTexCoord).rgb - uThresh, vec3(0.0)), 1.0); }\n";

    /** Loop runs exactly -r..r (needs non-constant loop bounds: not GLSL ES 1.00). */
    static final String BLUR_TIGHT_120 =
            "varying vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform vec3 uDir;\nuniform int uRadI;\n"
          + "void main() {\n  vec3 acc = vec3(0.0);\n"
          + "  for (int i = -uRadI; i <= uRadI; i++) acc += texture2D(uChannel0, vTexCoord + uDir.xy * float(i)).rgb;\n"
          + "  gl_FragColor = vec4(acc / float(2 * uRadI + 1), 1.0);\n}\n";

    /** GLSL ES 1.00 needs constant loop bounds: scan -15..15 and skip outside the radius. */
    static final String BLUR_CONST_120 =
            "varying vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform vec3 uDir;\nuniform float uRad;\n"
          + "void main() {\n  vec3 acc = vec3(0.0);\n"
          + "  for (int i = -15; i <= 15; i++) { float fi = float(i); if (abs(fi) <= uRad) acc += texture2D(uChannel0, vTexCoord + uDir.xy * fi).rgb; }\n"
          + "  gl_FragColor = vec4(acc / (2.0 * uRad + 1.0), 1.0);\n}\n";

    static final String RESOLVE_120 =
            "varying vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform float uScale;\n"
          + "void main() { gl_FragColor = vec4(texture2D(uChannel0, vTexCoord).rgb * uScale, 1.0); }\n";

    /** RxGxBxA in float maths (GLSL 1.20 / ES 1.00 have no bit operators; every step is a whole number below 2^24, so it is exact). */
    static final String KARL_FLOAT =
            "vec4 karlPack(vec3 c) {\n"
          + "  c = max(c, vec3(0.0));\n"
          + "  float m = max(c.r, max(c.g, c.b));\n"
          + "  if (m < 1.0e-9) return vec4(0.0);\n"
          + "  float e = clamp(floor(log2(m)) + 1.0, -15.0, 16.0);\n"
          + "  vec3 q = min(floor(c * (exp2(-e) * 511.0) + 0.5), vec3(511.0));\n"
          + "  float b0 = mod(q.r, 256.0);\n"
          + "  float b1 = floor(q.r / 256.0) + 2.0 * mod(q.g, 128.0);\n"
          + "  float b2 = floor(q.g / 128.0) + 4.0 * mod(q.b, 64.0);\n"
          + "  float b3 = floor(q.b / 64.0) + 8.0 * (e + 15.0);\n"
          + "  return vec4(b0, b1, b2, b3) / 255.0;\n}\n"
          + "vec3 karlUnpack(vec4 t) {\n"
          + "  vec4 b = floor(t * 255.0 + 0.5);\n"
          + "  float qr = b.x + 256.0 * mod(b.y, 2.0);\n"
          + "  float qg = floor(b.y / 2.0) + 128.0 * mod(b.z, 4.0);\n"
          + "  float qb = floor(b.z / 4.0) + 64.0 * mod(b.w, 8.0);\n"
          + "  float e = floor(b.w / 8.0) - 15.0;\n"
          + "  return vec3(qr, qg, qb) * (exp2(e) / 511.0);\n}\n";

    static final String EXTRACT_KARL_120 =
            "varying vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform float uThresh;\n" + KARL_FLOAT
          + "void main() { gl_FragColor = karlPack(max(texture2D(uChannel0, vTexCoord).rgb - uThresh, vec3(0.0))); }\n";

    static final String BLUR_KARL_TIGHT_120 =
            "varying vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform vec3 uDir;\nuniform int uRadI;\n" + KARL_FLOAT
          + "void main() {\n  vec3 acc = vec3(0.0);\n"
          + "  for (int i = -uRadI; i <= uRadI; i++) acc += karlUnpack(texture2D(uChannel0, vTexCoord + uDir.xy * float(i)));\n"
          + "  gl_FragColor = karlPack(acc / float(2 * uRadI + 1));\n}\n";

    static final String BLUR_KARL_CONST_120 =
            "varying vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform vec3 uDir;\nuniform float uRad;\n" + KARL_FLOAT
          + "void main() {\n  vec3 acc = vec3(0.0);\n"
          + "  for (int i = -15; i <= 15; i++) { float fi = float(i); if (abs(fi) <= uRad) acc += karlUnpack(texture2D(uChannel0, vTexCoord + uDir.xy * fi)); }\n"
          + "  gl_FragColor = karlPack(acc / (2.0 * uRad + 1.0));\n}\n";

    static final String RESOLVE_KARL_120 =
            "varying vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform float uScale;\n" + KARL_FLOAT
          + "void main() { gl_FragColor = vec4(karlUnpack(texture2D(uChannel0, vTexCoord)) * uScale, 1.0); }\n";

    // Native GLSL 3.30 / ES 3.00 bodies (GLIMB adds the #version and precision header).

    /** RxGxBxA with integer bit operations; 2^e is built straight from float bits (no exp2/log2). */
    static final String KARL_INT =
            "uvec4 karlPack(vec3 c) {\n"
          + "  c = max(c, vec3(0.0));\n"
          + "  float m = max(c.r, max(c.g, c.b));\n"
          + "  if (m < 1.0e-9) return uvec4(0u);\n"
          + "  int e = clamp(int((floatBitsToUint(m) >> 23) & 255u) - 126, -15, 16);\n"
          + "  uvec3 q = uvec3(min(c * (uintBitsToFloat(uint(127 - e) << 23) * 511.0) + 0.5, vec3(511.0)));\n"
          + "  return uvec4(q.r & 255u, (q.r >> 8) | ((q.g & 127u) << 1), (q.g >> 7) | ((q.b & 63u) << 2), (q.b >> 6) | (uint(e + 15) << 3));\n}\n"
          + "vec3 karlUnpack511(uvec4 b) {\n"
          + "  uvec3 q = uvec3(b.x | ((b.y & 1u) << 8), (b.y >> 1) | ((b.z & 3u) << 7), (b.z >> 2) | ((b.w & 7u) << 6));\n"
          + "  return vec3(q) * uintBitsToFloat(((b.w >> 3) + 112u) << 23);\n}\n";

    static final String EXTRACT_KARLI =
            "in vec2 vTexCoord;\nuniform sampler2D uChannel0;\nuniform float uThresh;\nout uvec4 glimbFragColor;\n" + KARL_INT
          + "void main() { glimbFragColor = karlPack(max(texture(uChannel0, vTexCoord).rgb - uThresh, vec3(0.0))); }\n";

    static final String BLUR_KARLI =
            "in vec2 vTexCoord;\nuniform highp usampler2D uChannel0;\nuniform vec3 uDir;\nuniform int uRadI;\nout uvec4 glimbFragColor;\n" + KARL_INT
          + "void main() {\n  vec3 acc = vec3(0.0);\n"
          + "  for (int i = -uRadI; i <= uRadI; i++) acc += karlUnpack511(texture(uChannel0, vTexCoord + uDir.xy * float(i)));\n"
          + "  glimbFragColor = karlPack(acc * (1.0 / 511.0) / float(2 * uRadI + 1));\n}\n";

    static final String RESOLVE_KARLI =
            "in vec2 vTexCoord;\nuniform highp usampler2D uChannel0;\nuniform float uScale;\nout vec4 glimbFragColor;\n" + KARL_INT
          + "void main() { glimbFragColor = vec4(karlUnpack511(texture(uChannel0, vTexCoord)) * (uScale / 511.0), 1.0); }\n";
}
