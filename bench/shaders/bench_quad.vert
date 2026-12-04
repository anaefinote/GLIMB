/* bench_quad.vert - GLSL 1.20 - a unit quad (0..1) placed at uRect.xy with size uRect.z, in clip space */
#version 120
uniform vec3 uRect;
varying vec2 vTexCoord;
void main() {
  vTexCoord = gl_MultiTexCoord0.xy;
  gl_Position = vec4(uRect.xy + gl_Vertex.xy * uRect.z, 0.0, 1.0);
}
