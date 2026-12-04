/* pass.vert - GLSL 1.20 passthrough */
#version 120
varying vec2 vTexCoord;
void main() {
  vTexCoord   = gl_MultiTexCoord0.xy;
  gl_Position = gl_Vertex;
}
