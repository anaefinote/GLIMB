varying vec2 vTexCoord;
uniform sampler2D uChannel0;
void main() { gl_FragColor = texture2D(uChannel0, vTexCoord); }
