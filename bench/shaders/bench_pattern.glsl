/* bench_pattern.glsl - GLSL 1.20 - an HDR test card for the bloom benchmark: a grid of bright spots (up to 4.0) on a dim field */
#version 120
varying vec2 vTexCoord;
void main() {
  vec2 p = vTexCoord * vec2(32.0, 18.0);
  vec2 cell = floor(p);
  vec2 c = fract(p) - 0.5;
  float h = fract(cell.x * 0.6180339 + cell.y * 0.4142136);
  float spot = (1.0 - smoothstep(0.0, 0.25, length(c))) * (0.5 + 3.5 * h);
  vec3 col = vec3(0.6 + 0.4 * h, 0.5, 1.0 - 0.6 * h) * spot + vec3(0.05);
  gl_FragColor = vec4(col, 1.0);
}
