#!/usr/bin/env python3
"""
port_previz.py - CamcorderPreviz.pde (Processing 1.5.1 + GLGraphics) -> CamcorderPreviz.java on GLMB.

Everything in the sketch stays as written except the GLGraphics plumbing, which is swapped for
GLMB's PrevizRenderCore (the same trace -> accumulate -> bloom -> display passes):

  * GLGraphics declarations      -> PrevizRenderCore core + small GLSLShader stand-ins
  * drawQuad/bindTex/makeBuf/allocBuffers -> allocBuffers() that (re)creates the core at the render size
  * runSample/blurPass/runBloom/runDisplay -> the same uniform calls, made inside GLMB passes
    (uploadScene() and every display uniform line are kept verbatim)
  * setup(): size() without the GLGraphics renderer, shaders as stand-ins, no AWT wheel listener
  * the stage image comes from the core's output texture
  * the GlimbCapture hooks (P key) are removed

then glmb-processing/tools/pde2java.py does what Processing's preprocessor does.

usage:  port_previz.py <CamcorderPreviz.pde> <out CamcorderPreviz.java>
"""
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
PDE2JAVA = os.path.join(HERE, '..', '..', 'glmb-processing', 'tools', 'pde2java.py')


def cut(s, start_marker, end_marker):
    a = s.index(start_marker)
    b = s.index(end_marker, a)
    return s[:a], s[a:b], s[b:]


def replace_once(s, old, new):
    if s.count(old) != 1:
        raise SystemExit('expected exactly one occurrence of: ' + old[:80])
    return s.replace(old, new)


def port(src):
    src = src.replace('\r\n', '\n')

    # --- GlimbCapture hooks (they used GLGraphics internals)
    src = re.sub(r' capNoteProgram\(gl, \d\);', '', src)
    src = re.sub(r'\n  capTick\(\);[^\n]*', '', src)
    src = re.sub(r"\n  else if \(k == 'p'\) capKey\(\);[^\n]*", '', src)

    # --- declarations
    src = replace_once(src, """GLGraphics renderer;
GLSLShader traceShader, extractShader, blurShader, displayShader;
GLGraphicsOffScreen accumCurr, accumPrev, bloomA, bloomB, finalBuf;""",
"""// GLMB: the four passes run in PrevizRenderCore; the GLSLShader names stay, as stand-ins that forward uniforms
com.glmb.backend.lwjgl.PrevizRenderCore core;
GLSLShader traceShader, extractShader, blurShader, displayShader;
class GLSLShader {
  com.glmb.core.ShaderProgram p;
  HashMap<String, Boolean> has = new HashMap<String, Boolean>();
  void use(com.glmb.core.ShaderProgram q){ if (q != p){ p = q; has.clear(); } }
  boolean ok(String n){ Boolean b = has.get(n); if (b == null){ b = p.hasUniform(n); has.put(n, b); } return b; }   // GLGraphics ignored uniforms the driver removed
  void setFloatUniform(String n, float v){ if (ok(n)) p.setFloat(n, v); }
  void setIntUniform(String n, int v){ if (ok(n)) p.setInt(n, v); }
  void setVecUniform(String n, float x, float y, float z){ if (ok(n)) p.setVector3(n, x, y, z); }
}
String dataText(String name){ try { return new String(loadBytes(name), "UTF-8"); } catch (Exception e){ throw new RuntimeException("Cannot read data/" + name, e); } }""")

    # --- buffers: drawQuad / bindTex / makeBuf / allocBuffers
    before, old, after = cut(src, 'void drawQuad(GL gl) {', 'void restartTrace()')
    src = before + """// (re)create the render core at the stage size x quality scale (draw() does it when reallocPending is set).
void allocBuffers(){
  reallocPending = false;
  float sc = QUAL[qIdx].scale * min(DPR, 1.5);
  int w = max(64, round(STAGE_W * sc)), h = max(40, round(STAGE_H * sc));
  if (core != null && w == rw && h == rh) return;
  rw = w; rh = h;
  if (core != null) core.close();
  core = new com.glmb.backend.lwjgl.PrevizRenderCore(backend, rw, rh, dataText("raytrace.glsl"), dataText("bloom_extract.glsl"), dataText("bloom_blur.glsl"), dataText("display.glsl"));
  bloomRad = constrain(7 * rw / 668, 0, 31);
  restartTrace();
}
""" + after

    # --- passes: keep every uniform line, drop the GLGraphics calls around them
    before, old, after = cut(src, 'void runSample(){', '\n// ----')
    disp = old[old.index('void runDisplay(){'):]
    a = disp.index('displayShader.start();') + len('displayShader.start();')
    b = disp.index('drawQuad(gl);')
    display_uniforms = disp[a:b].strip('\n')
    src = before + """void runSample(){
  core.traceSample(p -> {
    traceShader.use(p);
    traceShader.setVecUniform("uResolution", (float) rw, (float) rh, 1.0);
    traceShader.setFloatUniform("uN", (float) sampleCount);
    traceShader.setFloatUniform("uMoving", movingNow ? 1.0 : 0.0);
    traceShader.setFloatUniform("uFrame", (float) (frameCounter++ % (AA * AA * 112)));
    traceShader.setFloatUniform("uAA", (float) AA);
    uploadScene(traceShader);
  });
  sampleCount++;
}
void runBloom(){
  core.bloomPasses(curP[77], bloomRad);     // extract (uThresh = the look's threshold), then 3 x (horizontal + vertical) blur of radius bloomRad
}
void runDisplay(){
  core.displayPass(p -> {
    displayShader.use(p);
""" + display_uniforms + """
  });
}
""" + after

    # --- setup
    src = replace_once(src, '  hint(ENABLE_OPENGL_4X_SMOOTH);            // before size(); remove this line if your driver complains\n', '')
    src = replace_once(src, '  size(1312, 960, GLConstants.GLGRAPHICS);\n  renderer = (GLGraphics) g;\n', '  size(1312, 960);\n')
    src = replace_once(src, '  hint(DISABLE_DEPTH_TEST);\n', '')
    src = re.sub(r'new GLSLShader\(this, "pass\.vert", "[a-z_]+\.glsl"\)', 'new GLSLShader()', src)
    src = replace_once(src, """  addMouseWheelListener(new java.awt.event.MouseWheelListener() {
    public void mouseWheelMoved(java.awt.event.MouseWheelEvent evt) { mouseWheel(evt.getWheelRotation()); }
  });
""", '')

    # --- draw() and the page
    src = replace_once(src, '  if (accumCurr != null){', '  if (core != null){')
    src = replace_once(src, 'if (finalBuf != null) image(finalBuf.getTexture(), X0 + 1, wy + 1, 890, STAGE_H - 2);',
                       'if (core != null) image(core.output().getColorTexture(), X0 + 1, wy + 1, 890, STAGE_H - 2);')

    src += """

// GLMB: start the sketch
public static void main(String[] args){ PSketch.run(new CamcorderPreviz(), "Camcorder Previz"); }
"""
    return src


if __name__ == '__main__':
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    tmp = sys.argv[2] + '.pde.tmp'
    open(tmp, 'w', encoding='utf-8', newline='\n').write(port(open(sys.argv[1], encoding='utf-8').read()))
    subprocess.check_call([sys.executable, PDE2JAVA, 'com.glmb.previz', 'CamcorderPreviz', sys.argv[2], tmp])
    os.remove(tmp)
