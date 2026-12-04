/* bloom_blur_tight.glsl - GLSL 1.20 - bloom_blur.glsl with a loop that runs exactly -r..r
 * (the original scans -31..31 and skips with an if). Same taps, same picture; a fairness control
 * so the loop change and the RxGxBxA packing can be credited separately.
 */
#version 120
varying vec2      vTexCoord;
uniform sampler2D uChannel0;
uniform vec3      uDir;
uniform int       uRadI;
void main() {
  vec3 acc = vec3(0.0);
  for (int i = -uRadI; i <= uRadI; i++) acc += texture2D(uChannel0, vTexCoord + uDir.xy * float(i)).rgb;
  gl_FragColor = vec4(acc / float(2 * uRadI + 1), 1.0);
}
