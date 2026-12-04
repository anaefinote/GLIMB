/* karl_unpack.glsl - GLSL 1.20 - GLIMB + Karl
 * Turns an RxGxBxA-packed RGBA8 texture back into float RGB (A = 1) so it can be read and compared.
 */
#version 120
varying vec2      vTexCoord;
uniform sampler2D uChannel0;
vec3 karlUnpack(vec4 t) {
  vec4 b = floor(t * 255.0 + 0.5);
  float qr = b.x + 256.0 * mod(b.y, 2.0);
  float qg = floor(b.y / 2.0) + 128.0 * mod(b.z, 4.0);
  float qb = floor(b.z / 4.0) + 64.0 * mod(b.w, 8.0);
  float e  = floor(b.w / 8.0) - 15.0;
  return vec3(qr, qg, qb) * (exp2(e) / 511.0);
}
void main() {
  gl_FragColor = vec4(karlUnpack(texture2D(uChannel0, vTexCoord)), 1.0);
}
