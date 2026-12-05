// GLIMB Yorda - Karl's Yorda dress (silk.glsl, unchanged) on the phone's GPU with GLIMB classic.
// Each frame traces samples with silk.glsl, GLIMB averages them on the GPU, and Karl's own grade
// (exposure, ACES, saturation, gamma, vignette) puts the picture on screen. Tap: turn her 10 degrees.
// Needs data/silk.glsl and the glimb library. Java 6 syntax on purpose (APDE).
import glimb.*;

// Karl's settings (YordaTurnLeft)
float[] TARGET = { 0.03, 0.50, 0.0 };
float ORBIT_R = 2.3, CAM_Y = 0.52, TAN_V = 0.245, APERTURE = 0.004;
float[] SUN = { 0.35, 0.45, -0.82 }, SUN_COL = { 3.4, 2.9, 2.3 };
float[] KEY = { -0.5, 0.4, 0.75 }, KEY_COL = { 0.9, 0.8, 0.65 };
float AMBIENT = 0.5, FOG = 0.012, WIND = 1.0, DENSITY = 1.0, GLOW = 1.6, FRAY = 1.0;
float ENC_RANGE = 32.0, EXPOSURE = 0.45, SATURATION = 0.95, VIGNETTE = 0.25;

int IMG_W = 256, IMG_H = 384;               // a quarter of 1024 x 1536
int SPP_PER_TURN = 30;                       // like the farm: 30 samples, then she rests

Glimb glimb;
GlimbShader silk, accum, show;
GlimbTarget sample, accA, accB;
int samples = 0, turnStep = 0, frames = 0, startMs;
float camX, camY, camZ;
String stage = "starting", error = null;

void settings() {
  fullScreen(P2D);
  Glimb.requestES3();
}

void setup() {
  glimb = Glimb.android();
  startMs = millis();
}

void load() {
  try {
    String[] lines = loadStrings("silk.glsl");
    if (lines == null) {
      error = "data/silk.glsl not found";
      return;
    }
    long t = millis();
    silk = glimb.shader(null, glimbFriendly(join(lines, "\n")));
    println("GLIMB Yorda: silk.glsl compiled in " + (millis() - t) / 1000.0 + " s");
    accum = glimb.shader(null,
        "varying vec2 vTexCoord;\n" +
        "uniform sampler2D uChannel0;\n" +       // this sample, encoded sqrt(c / range)
        "uniform sampler2D uChannel1;\n" +       // the running average so far
        "uniform float uRange;\n" +
        "uniform float uN;\n" +
        "void main() {\n" +
        "  vec3 v = texture2D(uChannel0, vTexCoord).rgb;\n" +
        "  vec3 c = uRange * v * v;\n" +
        "  vec3 prev = texture2D(uChannel1, vTexCoord).rgb;\n" +
        // NaN guard: a broken sample (NaN, infinity, out of range) is skipped, not averaged in
        "  bool bad = !(c.r == c.r && c.g == c.g && c.b == c.b) || max(c.r, max(c.g, c.b)) > uRange * 1.01 || min(c.r, min(c.g, c.b)) < 0.0;\n" +
        "  if (bad) c = (uN < 0.5) ? vec3(0.0) : prev;\n" +
        "  gl_FragColor = vec4(uN < 0.5 ? c : prev + (c - prev) / (uN + 1.0), 1.0);\n" +
        "}\n");
    show = glimb.shader(null,
        "varying vec2 vTexCoord;\n" +
        "uniform sampler2D uChannel0;\n" +
        "uniform vec2 uScreen;\n" +
        "uniform vec2 uImage;\n" +
        "uniform float uExposure;\n" +
        "uniform float uSat;\n" +
        "uniform float uVig;\n" +
        "vec3 aces(vec3 x) { x = max(x, 0.0); return clamp(x * (2.51 * x + 0.03) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0); }\n" +
        "void main() {\n" +
        "  float s = min(uScreen.x / uImage.x, uScreen.y / uImage.y);\n" +
        "  vec2 size = uImage * s;\n" +
        "  vec2 uv = (gl_FragCoord.xy - 0.5 * (uScreen - size)) / size;\n" +
        "  if (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0) { gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0); return; }\n" +
        "  vec3 c = aces(texture2D(uChannel0, uv).rgb * uExposure);\n" +
        "  float l = dot(c, vec3(0.2126, 0.7152, 0.0722));\n" +
        "  c = vec3(l) + (c - vec3(l)) * uSat;\n" +
        "  vec2 d = uv - 0.5;\n" +
        "  float vig = 1.0 - uVig * dot(d, d);\n" +
        "  gl_FragColor = vec4(pow(clamp(c, 0.0, 1.0), vec3(1.0 / 2.2)) * vig, 1.0);\n" +
        "}\n");
    GlimbFormat f = glimb.canRenderToHalfFloat() ? GlimbFormat.RGBA16F : GlimbFormat.RGBA8;
    sample = glimb.target(IMG_W, IMG_H, f);
    accA = glimb.target(IMG_W, IMG_H, f);
    accB = glimb.target(IMG_W, IMG_H, f);
    turn(0);
  } catch (Exception e) {
    error = e.toString();
  }
}

// GLIMB friendly: variables declared without a value start at 0, as desktop drivers do quietly.
// Phone GPUs (PowerVR, Mali) leave them holding whatever was there - different in every screen tile.
String glimbFriendly(String src) {
  String[] lines = split(src, '\n');
  java.util.regex.Pattern decl = java.util.regex.Pattern.compile(
      "^(\\s*)(float|int|vec2|vec3|vec4)\\s+([A-Za-z_][A-Za-z0-9_]*(?:\\s*,\\s*[A-Za-z_][A-Za-z0-9_]*)*)\\s*;(.*)$");
  int fixed = 0;
  for (int i = 0; i < lines.length; i++) {
    java.util.regex.Matcher m = decl.matcher(lines[i]);
    if (!m.matches()) continue;
    String type = m.group(2);
    String zero = type.equals("float") ? "0.0" : type.equals("int") ? "0" : type + "(0.0)";
    String[] names = m.group(3).split("\\s*,\\s*");
    String out = m.group(1) + type + " ";
    for (int k = 0; k < names.length; k++) out += (k > 0 ? ", " : "") + names[k] + " = " + zero;
    lines[i] = out + ";" + m.group(4);
    fixed += names.length;
  }
  println("GLIMB friendly: " + fixed + " variables now start at 0");
  return join(lines, "\n");
}

void turn(int step) {
  turnStep = step;
  float yaw = -TWO_PI * step / 36.0;          // 10 degrees a step, turning left like the farm
  camX = TARGET[0] + sin(yaw) * ORBIT_R;
  camZ = TARGET[2] + cos(yaw) * ORBIT_R;
  camY = CAM_Y;
  samples = 0;
}

void traceOne() {
  silk.set("uRes", (float) IMG_W, (float) IMG_H).set("uTile", 0.0, 0.0);
  silk.set("uSeed", (float) (turnStep * 360 * 30 + samples + 1));
  silk.set("uCamPos", camX, camY, camZ).set("uCamTarget", TARGET[0], TARGET[1], TARGET[2]);
  silk.set("uTanV", TAN_V).set("uFocus", dist(camX, camY, camZ, TARGET[0], TARGET[1], TARGET[2])).set("uAperture", APERTURE);
  silk.set("uSun", SUN[0], SUN[1], SUN[2]).set("uSunCol", SUN_COL[0], SUN_COL[1], SUN_COL[2]);
  silk.set("uKey", KEY[0], KEY[1], KEY[2]).set("uKeyCol", KEY_COL[0], KEY_COL[1], KEY_COL[2]);
  silk.set("uAmb", AMBIENT).set("uFogDens", FOG).set("uWind", WIND).set("uDensity", DENSITY);
  silk.set("uGlow", GLOW).set("uFray", FRAY).set("uQuality", 1).set("uEncRange", ENC_RANGE);
  glimb.pass(silk, sample);
  accum.set("uChannel0", sample.texture(), 0).set("uChannel1", accA.texture(), 1);
  accum.set("uRange", ENC_RANGE).set("uN", (float) samples);
  glimb.pass(accum, accB);
  GlimbTarget t = accA; accA = accB; accB = t;
  samples++;
}

void draw() {
  background(0);
  if (silk == null && error == null) {
    fill(255);
    textSize(28);
    text("GLIMB Yorda: compiling silk.glsl for this GPU (can take a while)\n" + (millis() - startMs) / 1000 + " s", 30, 60, width - 60, height - 120);
    if (frames++ >= 2) load();
    return;
  }
  if (error != null) {
    fill(255, 120, 120);
    textSize(26);
    text(error, 30, 60, width - 60, height - 120);
    return;
  }
  glimb.begin();
  if (samples < SPP_PER_TURN) traceOne();
  show.set("uChannel0", accA.texture(), 0).set("uScreen", (float) width, (float) height).set("uImage", (float) IMG_W, (float) IMG_H);
  show.set("uExposure", EXPOSURE).set("uSat", SATURATION).set("uVig", VIGNETTE);
  glimb.pass(show, null);
  glimb.end();
  fill(255);
  textSize(24);
  text("Yorda  " + (turnStep * 10) + " deg  |  " + samples + " / " + SPP_PER_TURN + " samples  |  " + nf(frameRate, 0, 1) + " fps  |  tap: turn", 20, height - 30);
}

void mousePressed() {
  if (silk != null) turn((turnStep + 1) % 36);
}
