/* bench_quad.glsl - GLSL 1.20 - a flat colour with a slight left-to-right ramp */
#version 120
uniform vec3 uColor;
varying vec2 vTexCoord;
void main() {
  gl_FragColor = vec4(uColor * (0.75 + 0.25 * vTexCoord.x), 1.0);
}
