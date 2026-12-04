// bloom_blur_karli.glsl - GLSL 3.30 body (GLIMB native, not translated) - GLIMB + Karl
// The box blur on RxGxBxA-packed RGBA8UI: integer unpack (shifts and masks, no exp2), and a loop that
// runs exactly -r..r. Sampled NEAREST with CLAMP_TO_EDGE, so the sampler does the edge clamp; every
// tap sits on a texel centre.
precision highp int;
in vec2 vTexCoord;
uniform highp usampler2D uChannel0;
uniform vec3 uDir;
uniform int  uRadI;              // radius in pixels
out uvec4 glimbFragColor;
// ---- RxGxBxA with real integer bit operations (same layout as the *_karl.glsl float version) ----
// byte R = qR bits 0-7 | byte G = qR bit 8, qG bits 0-6 | byte B = qG bits 7-8, qB bits 0-5 | byte A = qB bits 6-8, (e + 15)
// value = q / 511 * 2^e. 2^e is built straight from float bits, so no exp2/log2 anywhere.
uvec4 karlPack(vec3 c) {
  c = max(c, vec3(0.0));
  float m = max(c.r, max(c.g, c.b));
  if (m < 1.0e-9) return uvec4(0u);
  int e = clamp(int((floatBitsToUint(m) >> 23) & 255u) - 126, -15, 16);   // floor(log2 m) + 1, from the exponent field
  uvec3 q = uvec3(min(c * (uintBitsToFloat(uint(127 - e) << 23) * 511.0) + 0.5, vec3(511.0)));
  return uvec4(q.r & 255u, (q.r >> 8) | ((q.g & 127u) << 1), (q.g >> 7) | ((q.b & 63u) << 2), (q.b >> 6) | (uint(e + 15) << 3));
}
// q * 2^(e-15); the shared 1/511 is applied once at the end
vec3 karlUnpack511(uvec4 b) {
  uvec3 q = uvec3(b.x | ((b.y & 1u) << 8), (b.y >> 1) | ((b.z & 3u) << 7), (b.z >> 2) | ((b.w & 7u) << 6));
  return vec3(q) * uintBitsToFloat(((b.w >> 3) + 112u) << 23);
}
void main() {
  vec3 acc = vec3(0.0);
  for (int i = -uRadI; i <= uRadI; i++) acc += karlUnpack511(texture(uChannel0, vTexCoord + uDir.xy * float(i)));
  glimbFragColor = karlPack(acc * (1.0 / 511.0) / float(2 * uRadI + 1));
}
