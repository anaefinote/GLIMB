/* bloom_blur.glsl - GLSL 1.20
 * One axis of the CPU bloom's box blur.  Edge pixels are clamped
 * (texture is CLAMP_TO_EDGE), exactly like constrain() in the original.
 *   uDir = (1/w, 0, 0) for horizontal, (0, 1/h, 0) for vertical
 *   uRad = radius in pixels (7 * width / 668 in the original)
 */
#version 120
varying vec2      vTexCoord;
uniform sampler2D uChannel0;
uniform vec3      uDir;
uniform float     uRad;
const int MAXR = 31;
void main() {
  vec3 acc = vec3(0.0);
  for (int i = -MAXR; i <= MAXR; i++) {
    float fi = float(i);
    if (abs(fi) <= uRad) acc += texture2D(uChannel0, vTexCoord + uDir.xy * fi).rgb;
  }
  gl_FragColor = vec4(acc / (2.0 * uRad + 1.0), 1.0);
}
