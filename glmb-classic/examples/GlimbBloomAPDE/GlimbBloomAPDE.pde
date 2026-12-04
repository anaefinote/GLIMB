// GLIMB classic in APDE (Processing for Android): RxGxBxA bloom on the phone's GPU.
// Install glimb.jar as a library in APDE, then run this in Preview mode.
// Java 6 syntax on purpose: APDE compiles sketches as Java 6.
import glimb.*;

Glimb glimb;
GlimbBloom bloom;
GlimbShader scene;
GlimbTarget sceneTarget, bloomTarget;
GlimbShader comp;
String info = "";

void settings() {
  fullScreen(P2D);
  Glimb.requestES3();                 // ask Processing for an OpenGL ES 3.0 context (integer RxGxBxA)
}

void setup() {
  glimb = Glimb.android();            // borrows the sketch's own GL context
  int w = width / 2, h = height / 2;  // bloom at half resolution
  // an HDR scene: half-float if this GPU can render it, else 8-bit
  GlimbFormat fmt = glimb.canRenderToHalfFloat() ? GlimbFormat.RGBA16F : GlimbFormat.RGBA8;
  sceneTarget = glimb.target(w, h, fmt);
  scene = glimb.shader(null,
      "varying vec2 vTexCoord;\n" +
      "uniform float uTime;\n" +
      "void main() {\n" +
      "  vec2 p = vTexCoord * vec2(16.0, 9.0);\n" +
      "  vec2 c = fract(p) - 0.5;\n" +
      "  float h = fract(floor(p.x) * 0.618 + floor(p.y) * 0.414 + uTime * 0.05);\n" +
      "  float spot = (1.0 - smoothstep(0.0, 0.25, length(c))) * (0.5 + 3.5 * h);\n" +
      "  gl_FragColor = vec4(vec3(0.6 + 0.4 * h, 0.5, 1.0 - 0.6 * h) * spot + 0.03, 1.0);\n" +
      "}\n");
  bloom = new GlimbBloom(glimb, w, h, GlimbBloom.Mode.AUTO);
  bloomTarget = glimb.target(w, h, fmt);
  // the picture: scene + bloom, tone-mapped onto the screen
  comp = glimb.shader(null,
      "varying vec2 vTexCoord;\n" +
      "uniform sampler2D uChannel0;\n" +
      "uniform sampler2D uChannel1;\n" +
      "void main() {\n" +
      "  vec3 c = texture2D(uChannel0, vTexCoord).rgb + texture2D(uChannel1, vTexCoord).rgb;\n" +
      "  c = c / (1.0 + c);\n" +
      "  gl_FragColor = vec4(pow(c, vec3(1.0 / 2.2)), 1.0);\n" +
      "}\n");
  info = glimb.renderer() + " | " + glimb.version() + " | bloom " + bloom.mode() + " | scene " + fmt;
}

void draw() {
  background(0);
  glimb.begin();
  scene.set("uTime", millis() / 1000.0);
  glimb.pass(scene, sceneTarget);
  bloom.apply(sceneTarget.texture(), 0.92, 6, 3);
  bloom.resolve(bloomTarget, 1.0);
  comp.set("uChannel0", sceneTarget.texture(), 0).set("uChannel1", bloomTarget.texture(), 1);
  glimb.pass(comp, null);             // null = the sketch's screen
  glimb.end();                        // the sketch's own drawing continues unchanged
  fill(255);
  textSize(28);
  text(info, 20, 40);
  text(nf(frameRate, 0, 1) + " fps", 20, 80);
}
