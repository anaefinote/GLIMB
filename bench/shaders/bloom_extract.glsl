/* bloom_extract.glsl - GLSL 1.20
 * Keeps only the over-bright energy of the averaged HDR image:
 *   ex = max(hdr - uThresh, 0)       (uThresh = 0.92, same as the CPU bloom(), unless the look says otherwise)
 * RGB = float data, A = 1.0
 */
#version 120
varying vec2      vTexCoord;
uniform sampler2D uChannel0;     // averaged HDR accumulation
uniform float     uThresh;       // bloom threshold (0.92 in every look except Neon)
void main() {
  vec3 c = texture2D(uChannel0, vTexCoord).rgb;
  gl_FragColor = vec4(max(c - uThresh, vec3(0.0)), 1.0);
}
