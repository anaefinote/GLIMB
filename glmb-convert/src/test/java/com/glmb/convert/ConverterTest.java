package com.glmb.convert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The converter without a GPU: translation rules, the analyser, and a full convert to GREEN / AMBER / RED. */
class ConverterTest {

    /** A small Processing 1.5.1 + GLGraphics sketch in the style of Camcorder Previz. */
    static final String SKETCH = String.join("\n",
            "import processing.opengl.*;",
            "import codeanticode.glgraphics.*;",
            "import javax.media.opengl.*;",
            "static final int W = 64, H = 48;",
            "GLGraphics renderer;",
            "GLSLShader shader;",
            "GLGraphicsOffScreen buf, other;",
            "color tint = #FF8800;",
            "float gain = .5, bias = 1e-3;",
            "void setup() {",
            "  size(320, 240, GLConstants.GLGRAPHICS);",
            "  renderer = (GLGraphics) g;",
            "  hint(DISABLE_DEPTH_TEST);",
            "  shader = new GLSLShader(this, \"pass.vert\", \"glow.glsl\");",
            "  GLTextureParameters tp = new GLTextureParameters();",
            "  tp.format = GLConstants.FLOAT;",
            "  buf = new GLGraphicsOffScreen(this, W, H, tp);",
            "  other = new GLGraphicsOffScreen(this, W, H, false);",
            "}",
            "void quad(GL gl) {",
            "  gl.glBegin(GL.GL_QUADS);",
            "  gl.glTexCoord2f(0, 0); gl.glVertex2f(-1, -1);",
            "  gl.glTexCoord2f(1, 0); gl.glVertex2f( 1, -1);",
            "  gl.glTexCoord2f(1, 1); gl.glVertex2f( 1,  1);",
            "  gl.glTexCoord2f(0, 1); gl.glVertex2f(-1,  1);",
            "  gl.glEnd();",
            "}",
            "void draw() {",
            "  buf.beginDraw();",
            "  GL gl = buf.gl;",
            "  shader.start();",
            "  shader.setFloatUniform(\"uGain\", gain * 2.0);",
            "  shader.setVecUniform(\"uTint\", red(tint) / 255.0, green(tint) / 255.0, blue(tint) / 255.0);",
            "  quad(gl);",
            "  shader.stop();",
            "  buf.endDraw();",
            "  int n = int(\"3\") + int(2.7);",
            "  image(buf.getTexture(), 0, 0, width, height);",
            "  String s = \"1.5 stays a string\"; // and 2.5 in a comment",
            "}",
            "");

    @Test
    void translatesLikeProcessing() {
        Translator.Result t = new Translator().translate(SketchSource.of("Glow", SKETCH));
        String j = t.java();
        assertTrue(j.contains("public class Glow extends PSketch"), "class wrapper");
        assertTrue(j.contains("import com.glmb.compat.glgraphics.*;") && j.contains("import com.glmb.compat.jogl.*;"), "library imports mapped");
        assertFalse(j.contains("import processing.opengl"), "processing imports dropped");
        assertTrue(j.contains("int tint = 0xFFFF8800;"), "color type and #hex");
        assertTrue(j.contains("float gain = .5f, bias = 1e-3f;"), "float literals");
        assertTrue(j.contains("parseInt(\"3\") + parseInt(2.7f)"), "int() conversion");
        assertTrue(j.contains("\"1.5 stays a string\"") && j.contains("// and 2.5 in a comment"), "strings and comments untouched");
        assertTrue(j.contains("public void setup()") && j.contains("public void quad(GL gl)"), "top-level methods public");
        // every sketch line keeps its own line
        String[] lines = j.split("\n", -1);
        assertEquals("  buf.beginDraw();", lines[t.headerLines() + 29 - 1]);
    }

    @Test
    void analyserCoversTheSketchFully() {
        SketchSource s = SketchSource.of("Glow", SKETCH);
        Translator.Result t = new Translator().translate(s);
        Analyzer.Report r = new Analyzer(new ApiCatalog()).analyze(s, new ArrayList<>(t.imports()));
        assertTrue(r.missing().isEmpty(), "everything this sketch uses is in GLIMB: " + r.missing());
        assertEquals(100.0, r.coverage(), 1e-9);
        assertTrue(r.symbols().containsKey("JOGL GL.glBegin(1)"));
        assertTrue(r.symbols().containsKey("GLGRAPHICS GLSLShader.setVecUniform(4)"));
        assertFalse(r.symbols().containsKey("PROCESSING W"), "the sketch's own constants are not library symbols");
    }

    @Test
    void analyserReportsWhatGlimbLacksByTabAndLine() {
        SketchSource s = SketchSource.of("Gaps", "void setup() {\n  size(100, 100);\n}\nvoid draw() {\n  noSuchProcessingCall(1, 2);\n}\n",
                "void later() {\n  GLModel m = new GLModel(this, 4, 0, 0);\n}\n");
        Translator.Result t = new Translator().translate(s);
        Analyzer.Report r = new Analyzer(new ApiCatalog()).analyze(s, new ArrayList<>(t.imports()));
        List<String> where = new ArrayList<>();
        for (Analyzer.Finding f : r.missing()) {
            where.add(f.where() + " " + f.symbol());
        }
        assertTrue(where.contains("Gaps:5 noSuchProcessingCall(2)"), where.toString());
        assertTrue(where.contains("Gaps_tab1:2 new GLModel(4 args)"), where.toString());
    }

    @Test
    void convertsToGreenAndCompiles(@TempDir Path dir) throws Exception {
        Path sketch = Files.createDirectories(dir.resolve("Glow"));
        Files.writeString(sketch.resolve("Glow.pde"), SKETCH);
        List<String> stages = new ArrayList<>();
        Converter.Outcome o = new Converter().convert(sketch, dir.resolve("out"), (st, pct, msg) -> stages.add(st + " " + pct));
        assertEquals(Converter.Status.GREEN, o.status, Reports.text(o));
        assertTrue(Files.exists(dir.resolve("out/classes/Glow.class")));
        assertEquals("READY 100", stages.get(stages.size() - 1));
    }

    @Test
    void compileErrorsPointAtTheTab(@TempDir Path dir) throws Exception {
        Path sketch = Files.createDirectories(dir.resolve("Broken"));
        Files.writeString(sketch.resolve("Broken.pde"), "void setup() {\n  size(100, 100);\n}\n");
        Files.writeString(sketch.resolve("Extra.pde"), "void helper() {\n  int x = \"text\";\n}\n");
        Converter.Outcome o = new Converter().convert(sketch, dir.resolve("out"), null);
        assertEquals(Converter.Status.RED, o.status);
        assertEquals("Extra:2", o.errors.get(0).where(), Reports.text(o));
    }
}
