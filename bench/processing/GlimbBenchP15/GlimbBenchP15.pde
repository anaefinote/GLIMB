/* =====================================================================================================================
   GlimbBenchP15 - the Processing 1.5.1 + GLGraphics side of the GLIMB vs GLGraphics benchmark
   ---------------------------------------------------------------------------------------------------------------------
   Reads the same suite.txt, previz_scene.txt and shaders as the GLIMB program (put them in this sketch's data folder),
   runs the same work the GLGraphics way (GLGraphicsOffScreen buffers, GLSLShader, beginDraw/endDraw, a GL_QUADS quad),
   and writes bench_results/Processing_<time>/results.txt plus one PNG per demo, in the same format as GLIMB.

   Every run is timed from glFinish() to glFinish(): GPU work included, no window drawing, no vsync involved.
   Each demo runs once to warm up (not timed), then 'runs' timed runs; the median counts.

   When it has finished it asks for a results.txt to compare with (GLIMB's); Cancel skips that.
   The window then shows the summary.  Files: GlimbBenchP15.pde + data/ (suite.txt, previz_scene.txt, *.glsl, *.vert)
   ===================================================================================================================== */

import processing.opengl.*;
import codeanticode.glgraphics.*;
import javax.media.opengl.*;
import java.security.MessageDigest;

GLGraphics renderer;
String PROGRAM = "Processing";
ArrayList rows = new ArrayList();          // String[2] { key, value }
ArrayList summary = new ArrayList();       // lines for the window
String outDir;
boolean done = false;
PFont uiFont;

void setup() {
  size(720, 480, GLConstants.GLGRAPHICS);
  renderer = (GLGraphics) g;
  hint(DISABLE_DEPTH_TEST);
  uiFont = createFont("SansSerif", 13);
  frameRate(30);
}

void draw() {
  if (!done) {
    done = true;
    try { runSuite(); } catch (Exception e) { e.printStackTrace(); say("FAILED: " + e); }
    String other = selectInput("Pick the GLIMB results.txt to compare with (Cancel to skip)");
    if (other != null) {
      try { compareResults(outDir + "results.txt", other); } catch (Exception e) { e.printStackTrace(); say("Compare failed: " + e); }
    }
  }
  background(12, 14, 20);
  textFont(uiFont);
  fill(220);
  for (int i = 0; i < summary.size(); i++) text((String) summary.get(i), 16, 26 + i * 18);
}

void say(String s) { println(s); summary.add(s); }

// ---------------------------------------------------------------------------------------------------------------------
// the suite
// ---------------------------------------------------------------------------------------------------------------------
void runSuite() throws Exception {
  String stamp = nf(year(), 4) + nf(month(), 2) + nf(day(), 2) + "_" + nf(hour(), 2) + nf(minute(), 2) + nf(second(), 2);
  outDir = sketchPath("bench_results" + File.separator + PROGRAM + "_" + stamp + File.separator);
  new File(outDir).mkdirs();

  GL gl = renderer.gl;
  row("program", PROGRAM);
  row("program.detail", "Processing 1.5.1 + GLGraphics");
  row("date", stamp);
  row("gpu.vendor", gl.glGetString(GL.GL_VENDOR));
  row("gpu.renderer", gl.glGetString(GL.GL_RENDERER));
  row("gl.version", gl.glGetString(GL.GL_VERSION));
  row("java", System.getProperty("java.version") + " " + System.getProperty("java.vm.name") + " " + System.getProperty("os.arch"));
  row("os", System.getProperty("os.name") + " " + System.getProperty("os.version"));
  row("suite.dir", dataPath(""));

  say("PROCESSING 1.5.1 + GLGRAPHICS BENCHMARK");
  say("GPU: " + gl.glGetString(GL.GL_RENDERER) + " | " + gl.glGetString(GL.GL_VERSION));

  String[] suite = loadStrings("suite.txt");
  for (int i = 0; i < suite.length; i++) {
    String line = suite[i];
    if (line.trim().length() == 0 || line.trim().startsWith("#")) continue;
    String[] f = split(line, '\t');
    HashMap p = new HashMap();
    for (int k = 1; k < f.length; k++) {
      int eq = f[k].indexOf('=');
      if (eq > 0) p.put(f[k].substring(0, eq).trim(), f[k].substring(eq + 1).trim());
    }
    String name = f[0].trim();
    println();
    println("--- " + name + " " + p);
    try {
      if (name.equals("trace")) demoTrace(p);
      else if (name.equals("bloom4k")) demoBloom(p);
      else if (name.equals("uniforms")) demoUniforms(p);
      else if (name.equals("draws")) demoDraws(p);
      else println("(unknown demo, skipped)");
    } catch (Exception e) {
      e.printStackTrace();
      say("[FAIL] " + name + ": " + e);
      row(name + ".error", ("" + e).replace('\t', ' ').replace('\n', ' '));
    }
  }

  StringBuffer b = new StringBuffer("# GLIMB benchmark results - key TAB value, one per line\n");
  for (int i = 0; i < rows.size(); i++) { String[] r = (String[]) rows.get(i); b.append(r[0]).append('\t').append(r[1]).append('\n'); }
  saveBytes(outDir + "results.txt", b.toString().getBytes("UTF-8"));
  say("Results: " + outDir + "results.txt");
}

void row(String k, String v) { rows.add(new String[] { k, v }); }
int pi(HashMap p, String k) { return Integer.parseInt((String) p.get(k)); }
float pf(HashMap p, String k) { return Float.parseFloat((String) p.get(k)); }
float fracf(float v) { return v - (float) Math.floor(v); }      // the fractional part, as GLIMB computes it

// ---------------------------------------------------------------------------------------------------------------------
// timing: one warm-up run, then 'runs' timed runs bracketed by glFinish()
// ---------------------------------------------------------------------------------------------------------------------
interface Work { void run(); }

double timeRuns(String name, int runs, Work work) {
  GL gl = renderer.gl;
  gl.glFinish();
  work.run();
  gl.glFinish();
  double[] ms = new double[runs];
  for (int r = 0; r < runs; r++) {
    gl.glFinish();
    long t0 = System.nanoTime();
    work.run();
    renderer.gl.glFinish();
    ms[r] = (System.nanoTime() - t0) / 1000000.0d;
    println("  run " + (r + 1) + ": " + nfd(ms[r], 2) + " ms");
  }
  double[] sorted = new double[runs];
  System.arraycopy(ms, 0, sorted, 0, runs);
  java.util.Arrays.sort(sorted);
  double median = runs % 2 == 1 ? sorted[runs / 2] : (sorted[runs / 2 - 1] + sorted[runs / 2]) / 2.0d;
  String list = "";
  for (int r = 0; r < runs; r++) list += (r == 0 ? "" : ",") + nfd(ms[r], 3);
  row(name + ".runs_ms", list);
  row(name + ".median_ms", nfd(median, 3));
  row(name + ".best_ms", nfd(sorted[0], 3));
  return median;
}

void rate(String name, double perRun, double medianMs, String unit) {
  double r = perRun / (medianMs / 1000.0d);
  row(name + ".rate", nfd(r, 2));
  row(name + ".rate_unit", unit);
  say(name + ": " + nfd(medianMs, 2) + " ms -> " + nfd(r, 2) + " " + unit);
}

String nfd(double v, int decimals) { return String.format(java.util.Locale.ROOT, "%." + decimals + "f", new Object[] { new Double(v) }); }

// ---------------------------------------------------------------------------------------------------------------------
// GLGraphics plumbing, as CamcorderPreviz does it
// ---------------------------------------------------------------------------------------------------------------------
void drawQuad(GL gl) {
  gl.glBegin(GL.GL_QUADS);
    gl.glTexCoord2f(0, 0); gl.glVertex2f(-1, -1);
    gl.glTexCoord2f(1, 0); gl.glVertex2f( 1, -1);
    gl.glTexCoord2f(1, 1); gl.glVertex2f( 1,  1);
    gl.glTexCoord2f(0, 1); gl.glVertex2f(-1,  1);
  gl.glEnd();
}
void bindTex(GL gl, int unit, GLGraphicsOffScreen buf) {
  gl.glActiveTexture(GL.GL_TEXTURE0 + unit);
  gl.glBindTexture(GL.GL_TEXTURE_2D, buf.getTexture().getTextureID());
  gl.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE);
  gl.glTexParameteri(GL.GL_TEXTURE_2D, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE);
}
// CamcorderPreviz's makeBuf(): the float buffer GLGraphics gives the sketch (RGBA16F on the Iris Xe)
GLGraphicsOffScreen makeFloatBuf(int w, int h) {
  GLTextureParameters tp = new GLTextureParameters();
  int fmt = GLConstants.FLOAT;
  try { fmt = GLConstants.class.getField("FLOAT32").getInt(null); } catch (Exception e) { }
  String[] names = { "format", "colorFormat", "internalFormat" };
  boolean ok = false;
  for (int i = 0; i < names.length && !ok; i++) { try { tp.getClass().getField(names[i]).setInt(tp, fmt); ok = true; } catch (Exception e) { } }
  if (!ok) println("WARNING: could not set a float format on GLTextureParameters - buffers are probably 8-bit");
  return new GLGraphicsOffScreen(this, w, h, tp);
}
// every pass overwrites: no blending, no depth test
void plainState(GL gl) { gl.glDisable(GL.GL_BLEND); gl.glDisable(GL.GL_DEPTH_TEST); gl.glDisable(GL.GL_CULL_FACE); }

// ---------------------------------------------------------------------------------------------------------------------
// demo 1: the Camcorder Previz trace
// ---------------------------------------------------------------------------------------------------------------------
GLGraphicsOffScreen accumCurr, accumPrev;
ArrayList traceScene, displayScene;      // String[] { pass, type, name, v1, v2, v3 }

ArrayList loadScene(String pass) {
  ArrayList out = new ArrayList();
  String[] lines = loadStrings("previz_scene.txt");
  for (int i = 0; i < lines.length; i++) {
    if (lines[i].length() == 0 || lines[i].startsWith("#")) continue;
    String[] f = split(lines[i], '\t');
    if (f[0].equals(pass)) out.add(f);
  }
  return out;
}
void applyScene(GLSLShader sh, ArrayList scene) {
  for (int i = 0; i < scene.size(); i++) {
    String[] f = (String[]) scene.get(i);
    if (f[1].equals("float")) sh.setFloatUniform(f[2], Float.parseFloat(f[3]));
    else if (f[1].equals("vec3")) sh.setVecUniform(f[2], Float.parseFloat(f[3]), Float.parseFloat(f[4]), Float.parseFloat(f[5]));
    else if (f[1].equals("int")) sh.setIntUniform(f[2], Integer.parseInt(f[3]));
  }
}

void demoTrace(HashMap p) throws Exception {
  final int w = pi(p, "width"), h = pi(p, "height"), samples = pi(p, "samples"), first = pi(p, "firstFrame");
  final GLSLShader trace = new GLSLShader(this, "pass.vert", "raytrace.glsl");
  traceScene = loadScene("raytrace");
  displayScene = loadScene("display");
  accumCurr = makeFloatBuf(w, h);
  accumPrev = makeFloatBuf(w, h);
  double median = timeRuns("trace", pi(p, "runs"), new Work() { public void run() {
    for (int s = 0; s < samples; s++) {
      accumCurr.beginDraw();
      GL gl = accumCurr.gl;
      plainState(gl);
      bindTex(gl, 1, accumPrev);
      trace.start();
      trace.setIntUniform("uPrev", 1);
      trace.setVecUniform("uResolution", w, h, 1.0);
      trace.setFloatUniform("uN", s);
      trace.setFloatUniform("uMoving", s == 0 ? 1.0 : 0.0);
      trace.setFloatUniform("uFrame", (first + s) % (3 * 3 * 112));
      applyScene(trace, traceScene);                 // the whole scene every sample, as the sketch's uploadScene() does
      drawQuad(gl);
      trace.stop();
      gl.glActiveTexture(GL.GL_TEXTURE0);
      accumCurr.endDraw();
      GLGraphicsOffScreen t = accumCurr; accumCurr = accumPrev; accumPrev = t;
    }
  }});
  rate("trace", samples, median, "samples/s");
  row("trace.mpix_samples_per_s", nfd((double) samples * w * h / (median / 1000.0d) / 1000000.0d, 2));

  // bloom + display (not timed): the picture that is compared
  GLSLShader extract = new GLSLShader(this, "pass.vert", "bloom_extract.glsl");
  GLSLShader blur = new GLSLShader(this, "pass.vert", "bloom_blur.glsl");
  GLSLShader display = new GLSLShader(this, "pass.vert", "display.glsl");
  GLGraphicsOffScreen bloomA = makeFloatBuf(w, h), bloomB = makeFloatBuf(w, h);
  GLGraphicsOffScreen finalBuf = new GLGraphicsOffScreen(this, w, h, false);
  bloomChain(extract, blur, accumPrev, bloomA, bloomB, w, h, pf(p, "bloomThreshold"), pi(p, "bloomRadius"));
  finalBuf.beginDraw();
  GL gl = finalBuf.gl;
  plainState(gl);
  bindTex(gl, 0, accumPrev);
  bindTex(gl, 1, bloomA);
  display.start();
  display.setIntUniform("uChannel0", 0);
  display.setIntUniform("uChannel1", 1);
  applyScene(display, displayScene);
  display.setVecUniform("uTexel", 1.0 / w, 1.0 / h, 0.0);
  drawQuad(gl);
  display.stop();
  gl.glActiveTexture(GL.GL_TEXTURE0);
  finalBuf.endDraw();
  saveImage("trace", readTexture(finalBuf, false), w, h);
}

void bloomChain(GLSLShader extract, GLSLShader blur, GLGraphicsOffScreen src, GLGraphicsOffScreen a, GLGraphicsOffScreen b, int w, int h, float thresh, int radius) {
  a.beginDraw();
  GL gl = a.gl;
  plainState(gl);
  bindTex(gl, 1, src);
  extract.start();
  extract.setIntUniform("uChannel0", 1);
  extract.setFloatUniform("uThresh", thresh);
  drawQuad(gl);
  extract.stop();
  gl.glActiveTexture(GL.GL_TEXTURE0);
  a.endDraw();
  for (int j = 0; j < 3; j++) {
    blurPass(blur, b, a, 1.0 / w, 0.0, radius);
    blurPass(blur, a, b, 0.0, 1.0 / h, radius);
  }
}
void blurPass(GLSLShader blur, GLGraphicsOffScreen dst, GLGraphicsOffScreen src, float dx, float dy, int radius) {
  dst.beginDraw();
  GL gl = dst.gl;
  plainState(gl);
  bindTex(gl, 1, src);
  blur.start();
  blur.setIntUniform("uChannel0", 1);
  blur.setVecUniform("uDir", dx, dy, 0.0);
  blur.setFloatUniform("uRad", radius);
  drawQuad(gl);
  blur.stop();
  gl.glActiveTexture(GL.GL_TEXTURE0);
  dst.endDraw();
}

// ---------------------------------------------------------------------------------------------------------------------
// demo 2: bloom at 4K
// ---------------------------------------------------------------------------------------------------------------------
void demoBloom(HashMap p) throws Exception {
  final int w = pi(p, "width"), h = pi(p, "height"), iters = pi(p, "iterations"), radius = pi(p, "radius");
  final float thresh = pf(p, "threshold");
  GLSLShader pattern = new GLSLShader(this, "pass.vert", "bench_pattern.glsl");
  final GLSLShader extract = new GLSLShader(this, "pass.vert", "bloom_extract.glsl");
  final GLSLShader blur = new GLSLShader(this, "pass.vert", "bloom_blur.glsl");
  final GLGraphicsOffScreen src = makeFloatBuf(w, h), a = makeFloatBuf(w, h), b = makeFloatBuf(w, h);
  src.beginDraw();
  GL gl = src.gl;
  plainState(gl);
  pattern.start();
  drawQuad(gl);
  pattern.stop();
  src.endDraw();
  double median = timeRuns("bloom4k", pi(p, "runs"), new Work() { public void run() {
    for (int k = 0; k < iters; k++) bloomChain(extract, blur, src, a, b, w, h, thresh, radius);
  }});
  rate("bloom4k", iters, median, "bloom chains/s");
  row("bloom4k.gpix_per_s", nfd(7.0d * iters * w * h / (median / 1000.0d) / 1000000000.0d, 3));
  saveImage("bloom4k", readTexture(a, true), w, h);
}

// ---------------------------------------------------------------------------------------------------------------------
// demo 3: uniform-heavy passes
// ---------------------------------------------------------------------------------------------------------------------
void demoUniforms(HashMap p) throws Exception {
  final int w = pi(p, "width"), h = pi(p, "height"), passes = pi(p, "passes");
  final GLSLShader sh = new GLSLShader(this, "pass.vert", "bench_uniforms.glsl");
  final GLGraphicsOffScreen t = new GLGraphicsOffScreen(this, w, h, false);
  final String[] names = new String[256];
  for (int k = 0; k < 256; k++) names[k] = "u" + nf(k, 3);
  double median = timeRuns("uniforms", pi(p, "runs"), new Work() { public void run() {
    for (int q = 0; q < passes; q++) {
      t.beginDraw();
      GL gl = t.gl;
      plainState(gl);
      sh.start();
      for (int k = 0; k < 256; k++) sh.setFloatUniform(names[k], ((q * 256 + k) % 1000) / 1000.0);
      drawQuad(gl);
      sh.stop();
      t.endDraw();
    }
  }});
  rate("uniforms", (double) passes * 256, median, "uniforms/s");
  row("uniforms.passes_per_s", nfd(passes / (median / 1000.0d), 1));
  saveImage("uniforms", readTexture(t, false), w, h);
}

// ---------------------------------------------------------------------------------------------------------------------
// demo 4: many small draws
// ---------------------------------------------------------------------------------------------------------------------
void demoDraws(HashMap p) throws Exception {
  final int w = pi(p, "width"), h = pi(p, "height"), count = pi(p, "count");
  final GLSLShader sh = new GLSLShader(this, "bench_quad.vert", "bench_quad.glsl");
  final GLGraphicsOffScreen t = new GLGraphicsOffScreen(this, w, h, false);
  double median = timeRuns("draws", pi(p, "runs"), new Work() { public void run() {
    t.beginDraw();
    GL gl = t.gl;
    plainState(gl);
    gl.glClearColor(0, 0, 0, 1);
    gl.glClear(GL.GL_COLOR_BUFFER_BIT);
    sh.start();
    for (int k = 0; k < count; k++) {
      sh.setVecUniform("uRect", -1.0 + 2.0 * fracf(k * 0.7548776662), -1.0 + 2.0 * fracf(k * 0.5698402910), 0.05);
      sh.setVecUniform("uColor", fracf(k * 0.137), fracf(k * 0.271), fracf(k * 0.419));
      gl.glBegin(GL.GL_QUADS);                       // the unit quad 0..1, one draw per quad
        gl.glTexCoord2f(0, 0); gl.glVertex2f(0, 0);
        gl.glTexCoord2f(1, 0); gl.glVertex2f(1, 0);
        gl.glTexCoord2f(1, 1); gl.glVertex2f(1, 1);
        gl.glTexCoord2f(0, 1); gl.glVertex2f(0, 1);
      gl.glEnd();
    }
    sh.stop();
    t.endDraw();
  }});
  rate("draws", count, median, "draws/s");
  saveImage("draws", readTexture(t, false), w, h);
}

// ---------------------------------------------------------------------------------------------------------------------
// pictures: read a buffer's texture (glGetTexImage, as GlimbCapture does) and save a PNG, GL top row first
// ---------------------------------------------------------------------------------------------------------------------
byte[] readTexture(GLGraphicsOffScreen buf, boolean isFloat) {
  renderer.beginGL();
  GL gl = renderer.gl;
  int w, h;
  gl.glActiveTexture(GL.GL_TEXTURE0);
  gl.glBindTexture(GL.GL_TEXTURE_2D, buf.getTexture().getTextureID());
  int[] v = new int[1];
  gl.glGetTexLevelParameteriv(GL.GL_TEXTURE_2D, 0, GL.GL_TEXTURE_WIDTH, v, 0); w = v[0];
  gl.glGetTexLevelParameteriv(GL.GL_TEXTURE_2D, 0, GL.GL_TEXTURE_HEIGHT, v, 0); h = v[0];
  gl.glPixelStorei(GL.GL_PACK_ALIGNMENT, 1);
  byte[] out = new byte[w * h * 4];
  if (isFloat) {
    java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocateDirect(w * h * 16).order(java.nio.ByteOrder.nativeOrder());
    gl.glGetTexImage(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA, GL.GL_FLOAT, bb);
    java.nio.FloatBuffer fb = bb.asFloatBuffer();
    for (int i = 0; i < out.length; i++) {
      float x = fb.get(i);
      x = x < 0 ? 0 : (x > 1 ? 1 : x);
      out[i] = (byte) Math.round(x * 255.0f);          // clamp, x255, round: the rule both programs use
    }
  } else {
    java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocateDirect(w * h * 4).order(java.nio.ByteOrder.nativeOrder());
    gl.glGetTexImage(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, bb);
    bb.get(out);
  }
  gl.glBindTexture(GL.GL_TEXTURE_2D, 0);
  renderer.endGL();
  return out;
}

void saveImage(String name, byte[] rgba, int w, int h) throws Exception {
  java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
  for (int y = 0; y < h; y++) {
    int r0 = h - 1 - y;
    for (int x = 0; x < w; x++) {
      int o = (r0 * w + x) * 4;
      im.setRGB(x, y, ((rgba[o] & 255) << 16) | ((rgba[o + 1] & 255) << 8) | (rgba[o + 2] & 255));
    }
  }
  javax.imageio.ImageIO.write(im, "png", new File(outDir + name + ".png"));
  row(name + ".image", name + ".png");
  row(name + ".image_size", w + "x" + h);
}

// ---------------------------------------------------------------------------------------------------------------------
// compare: two results.txt files, pictures first, then speed (the same report GLIMB's compare mode prints)
// ---------------------------------------------------------------------------------------------------------------------
HashMap readResults(String path) {
  HashMap m = new HashMap();
  String[] lines = loadStrings(path);
  for (int i = 0; i < lines.length; i++) {
    if (lines[i].length() == 0 || lines[i].startsWith("#")) continue;
    int tab = lines[i].indexOf('\t');
    if (tab > 0) m.put(lines[i].substring(0, tab), lines[i].substring(tab + 1));
  }
  return m;
}
String get(HashMap m, String k, String dflt) { Object o = m.get(k); return o == null ? dflt : (String) o; }

void compareResults(String a, String b) throws Exception {
  HashMap ra = readResults(a), rb = readResults(b);
  String na = get(ra, "program", "A"), nb = get(rb, "program", "B");
  StringBuffer o = new StringBuffer();
  cline(o, "");
  cline(o, "========== " + na + "  vs  " + nb + " ==========");
  cline(o, na + ": " + get(ra, "gpu.renderer", "?") + " | " + get(ra, "gl.version", "?") + " | Java " + get(ra, "java", "?"));
  cline(o, nb + ": " + get(rb, "gpu.renderer", "?") + " | " + get(rb, "gl.version", "?") + " | Java " + get(rb, "java", "?"));
  String[] demos = { "trace", "bloom4k", "uniforms", "draws" };
  int mismatched = 0;
  for (int i = 0; i < demos.length; i++) {
    String d = demos[i];
    String unit = get(ra, d + ".rate_unit", get(rb, d + ".rate_unit", ""));
    double va = num(get(ra, d + ".rate", null)), vb = num(get(rb, d + ".rate", null));
    String pics = comparePictures(a, ra, b, rb, d);
    if (!pics.startsWith("match")) mismatched++;
    String ratio = (Double.isNaN(va) || Double.isNaN(vb) || vb == 0) ? "-" : nfd(va / vb, 2) + "x";
    cline(o, d + " (" + unit + "): " + na + " " + nfd(va, 1) + " | " + nb + " " + nfd(vb, 1) + " | " + na + "/" + nb + " " + ratio + " | " + pics);
  }
  cline(o, "Higher is faster. " + na + "/" + nb + " above 1.00x means " + na + " is faster.");
  cline(o, mismatched > 0 ? mismatched + " demo(s) drew different pictures: their speed is not a fair comparison."
                          : "All demos drew the same pictures, so every speed comparison is fair.");
  saveBytes(outDir + "compare_" + na + "_vs_" + nb + ".txt", o.toString().getBytes("UTF-8"));
}
void cline(StringBuffer o, String s) { say(s); o.append(s).append(System.getProperty("line.separator")); }
double num(String s) { try { return s == null ? Double.NaN : Double.parseDouble(s); } catch (Exception e) { return Double.NaN; } }

String comparePictures(String a, HashMap ra, String b, HashMap rb, String d) {
  String ia = get(ra, d + ".image", null), ib = get(rb, d + ".image", null);
  if (ia == null || ib == null) return "no picture to compare";
  try {
    java.awt.image.BufferedImage pa = javax.imageio.ImageIO.read(new File(new File(a).getParentFile(), ia));
    java.awt.image.BufferedImage pb = javax.imageio.ImageIO.read(new File(new File(b).getParentFile(), ib));
    if (pa.getWidth() != pb.getWidth() || pa.getHeight() != pb.getHeight()) return "DIFFERENT SIZE";
    double sq = 0; int within = 0, worst = 0, n = pa.getWidth() * pa.getHeight();
    for (int y = 0; y < pa.getHeight(); y++) for (int x = 0; x < pa.getWidth(); x++) {
      int ca = pa.getRGB(x, y), cb = pb.getRGB(x, y), m = 0;
      for (int s = 0; s <= 16; s += 8) { int df = Math.abs(((ca >> s) & 255) - ((cb >> s) & 255)); sq += df * df; m = Math.max(m, df); }
      if (m <= 2) within++;
      worst = Math.max(worst, m);
    }
    double mse = sq / (n * 3.0d);
    double psnr = mse == 0 ? 99.0d : 10.0d * Math.log(255.0d * 255.0d / mse) / Math.log(10.0d);
    double share = 100.0d * within / n;
    boolean match = psnr >= 35.0d && share >= 98.0d;
    return (match ? "match" : "DIFFERENT") + " (" + nfd(psnr, 1) + " dB, " + nfd(share, 2) + "% within 2, max " + worst + ")";
  } catch (Exception e) {
    return "could not compare: " + e;
  }
}
