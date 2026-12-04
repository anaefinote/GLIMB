// GLIMB Mobile - Camcorder Previz viewer (APDE, Processing for Android)
//
// Like a browser for GLIMB scenes: it opens a scene package, checks it, and renders it live on the
// phone's GPU with GLIMB classic. Warm start: the first frame already shows the package's
// accumulated picture, and the phone keeps refining it. Tap: restart (warm <-> cold).
//
// Put a package in this sketch's data folder as scene.zip: any Camcorder Previz P-key capture
// (glimb_capture_....zip). Needs glimb.jar installed as a library in APDE.
// Java 6 syntax on purpose: APDE compiles sketches as Java 6.
import glimb.*;

Glimb glimb;
GlimbViewer viewer;
String about = "", error = null;
int lastMillis;

void settings() {
  fullScreen(P2D);
  Glimb.requestES3();                         // OpenGL ES 3.0: half-float accumulation, GLSL ES 3.00
}

void setup() {
  try {
    glimb = Glimb.android();                  // borrows the sketch's own GL context
    GlimbPackage pkg = GlimbPackage.read(createInput("scene.zip"));
    java.util.List<String> problems = pkg.verify();
    if (!problems.isEmpty()) {
      error = "The package failed its SHA-256 check:\n" + problems;
      return;
    }
    viewer = new GlimbViewer(glimb, pkg, true);
    about = pkg.describe() + "\n" + glimb.renderer() + " | " + glimb.version();
  } catch (Exception e) {
    error = e.toString();
  }
  lastMillis = millis();
}

void draw() {
  background(0);
  if (error != null) {
    fill(255, 120, 120);
    textSize(26);
    text(error, 30, 60, width - 60, height - 120);
    return;
  }
  int now = millis();
  glimb.begin();
  viewer.frame(width, height, now - lastMillis);
  glimb.end();
  lastMillis = now;

  fill(255);
  textSize(24);
  text(about, 24, 40);
  String state = viewer.converged() ? "converged - resting" : (nf(viewer.samplesPerSecond(), 0, 1) + " samples/s, " + viewer.samplesPerFrame() + " per frame");
  text(viewer.samples() + " samples (" + (viewer.isWarm() ? "warm start" : "cold start") + ") | " + state + " | " + nf(frameRate, 0, 1) + " fps", 24, height - 30);
}

void mousePressed() {
  try {
    viewer.restart(!viewer.isWarm());         // tap: warm <-> cold
  } catch (Exception e) {
    error = e.toString();
  }
}
