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
String about = "", error = null, stage = "starting";
int lastMillis, frames, stageStart;
GlimbPackage pkg;

void settings() {
  fullScreen(P2D);
  Glimb.requestES3();                         // OpenGL ES 3.0: half-float accumulation, GLSL ES 3.00
}

void setup() {
  glimb = Glimb.android();                    // borrows the sketch's own GL context
  stageStart = millis();
}

// Setup happens over the first frames, so the screen can say what is going on: compiling a big
// ray tracer can take minutes on a phone GPU.
void loadStep() {
  try {
    if (pkg == null) {
      stage = "reading and checking scene.zip";
      pkg = GlimbPackage.read(createInput("scene.zip"));
      java.util.List<String> problems = pkg.verify();
      if (!problems.isEmpty()) {
        error = "The package failed its SHA-256 check:\n" + problems;
      }
      stage = "compiling the ray tracer for this GPU (can take minutes on a phone)";
      println("GLIMB viewer: package OK, compiling shaders...");
      return;
    }
    long t = millis();
    viewer = new GlimbViewer(glimb, pkg, true);
    println("GLIMB viewer: shaders compiled in " + (millis() - t) / 1000 + " s");
    about = pkg.describe() + "\n" + glimb.renderer() + " | " + glimb.version();
  } catch (Exception e) {
    error = e.toString();
  }
  lastMillis = millis();
}

void draw() {
  background(0);
  if (viewer == null && error == null) {
    fill(255);
    textSize(28);
    text("GLIMB viewer: " + stage + "\n" + (millis() - stageStart) / 1000 + " s", 30, 60, width - 60, height - 120);
    if (frames++ >= 2) {                      // let the message reach the screen first
      loadStep();
    }
    return;
  }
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
