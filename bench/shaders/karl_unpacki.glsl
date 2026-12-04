// karl_unpacki.glsl - GLSL 3.30 body (GLIMB native, not translated) - GLIMB + Karl
// RxGxBxA RGBA8UI back to float RGB (A = 1), so the picture can be read and compared.
precision highp int;
in vec2 vTexCoord;
uniform highp usampler2D uChannel0;
out vec4 glimbFragColor;
// q * 2^(e-15); the shared 1/511 is applied once at the end
vec3 karlUnpack511(uvec4 b) {
  uvec3 q = uvec3(b.x | ((b.y & 1u) << 8), (b.y >> 1) | ((b.z & 3u) << 7), (b.z >> 2) | ((b.w & 7u) << 6));
  return vec3(q) * uintBitsToFloat(((b.w >> 3) + 112u) << 23);
}
void main() {
  glimbFragColor = vec4(karlUnpack511(texture(uChannel0, vTexCoord)) * (1.0 / 511.0), 1.0);
}
