/* bloom_extract_karl.glsl - GLSL 1.20 - GLIMB + Karl
 * bloom_extract.glsl with the result packed RxGxBxA into an RGBA8 target (4 bytes a texel, not 8).
 * Reads the RGBA16F source as usual:  ex = max(hdr - uThresh, 0)
 */
#version 120
varying vec2      vTexCoord;
uniform sampler2D uChannel0;     // averaged HDR accumulation (RGBA16F)
uniform float     uThresh;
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
void main() {
  vec3 c = texture2D(uChannel0, vTexCoord).rgb;
  gl_FragColor = karlPack(max(c - uThresh, vec3(0.0)));
}
