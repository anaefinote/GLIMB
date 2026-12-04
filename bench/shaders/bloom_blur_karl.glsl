/* bloom_blur_karl.glsl - GLSL 1.20 - GLIMB + Karl
 * bloom_blur.glsl reading and writing RxGxBxA-packed RGBA8. Same loop, same taps, same clamp;
 * the texture must be sampled NEAREST (blending packed bytes would mix bits, not colours).
 * Every tap sits on a texel centre, so NEAREST reads exactly what LINEAR read before.
 */
#version 120
varying vec2      vTexCoord;
uniform sampler2D uChannel0;
uniform vec3      uDir;
uniform float     uRad;
const int MAXR = 31;
// ---- RxGxBxA: one RGB HDR colour in the 32 bits of one RGBA8 texel ----
// 9-bit mantissa per channel + one shared 5-bit exponent (9+9+9+5 = 32 bits):
//   value = q / 511 * 2^e,  q = 0..511,  e = -15..16 (stored as e + 15 = 0..31)
// byte R = qR bits 0-7
// byte G = qR bit 8    | qG bits 0-6 << 1
// byte B = qG bits 7-8 | qB bits 0-5 << 2
// byte A = qB bits 6-8 | (e + 15)    << 3
// All maths is on whole numbers below 2^24, so float arithmetic is exact (GLSL 1.20 has no bit operators).
vec4 karlPack(vec3 c) {
  c = max(c, vec3(0.0));
  float m = max(c.r, max(c.g, c.b));
  if (m < 1.0e-9) return vec4(0.0);
  float e = clamp(floor(log2(m)) + 1.0, -15.0, 16.0);
  vec3 q = min(floor(c * (exp2(-e) * 511.0) + 0.5), vec3(511.0));
  float b0 = mod(q.r, 256.0);
  float b1 = floor(q.r / 256.0) + 2.0 * mod(q.g, 128.0);
  float b2 = floor(q.g / 128.0) + 4.0 * mod(q.b, 64.0);
  float b3 = floor(q.b / 64.0) + 8.0 * (e + 15.0);
  return vec4(b0, b1, b2, b3) / 255.0;
}
vec3 karlUnpack(vec4 t) {
  vec4 b = floor(t * 255.0 + 0.5);
  float qr = b.x + 256.0 * mod(b.y, 2.0);
  float qg = floor(b.y / 2.0) + 128.0 * mod(b.z, 4.0);
  float qb = floor(b.z / 4.0) + 64.0 * mod(b.w, 8.0);
  float e  = floor(b.w / 8.0) - 15.0;
  return vec3(qr, qg, qb) * (exp2(e) / 511.0);
}
void main() {
  vec3 acc = vec3(0.0);
  for (int i = -MAXR; i <= MAXR; i++) {
    float fi = float(i);
    if (abs(fi) <= uRad) acc += karlUnpack(texture2D(uChannel0, vTexCoord + uDir.xy * fi));
  }
  gl_FragColor = karlPack(acc / (2.0 * uRad + 1.0));
}
