package com.glmb.backend.lwjgl;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the Camcorder Previz GLSL 1.20 fragment shaders (written for
 * Processing 1.5.1 + GLGraphics) into GLMB shader bodies.
 *
 * The shaders themselves are not changed: only the GLSL 1.20 spellings
 * that GLSL 3.30 core removed are renamed.
 *
 *   #version 120        removed (GLMB adds the header for the active API)
 *   varying             in
 *   gl_FragColor        an explicit out variable
 *   texture2D(          texture(
 *
 * GLMB's vertex shader replaces pass.vert, which used the fixed-function
 * gl_Vertex / gl_MultiTexCoord0 inputs; it produces the same vTexCoord.
 */
public final class PrevizShaderTranslator {

    static final String FRAG_OUT = "glimbFragColor";

    /** pass.vert, as GLSL 3.30 / ES 3.00 body: position and texcoord from a GLMB vertex array. */
    public static final String PASS_VERTEX_BODY =
            "layout(location = 0) in vec2 aPosition;\n"
                    + "layout(location = 1) in vec2 aTexCoord;\n"
                    + "out vec2 vTexCoord;\n"
                    + "void main() {\n"
                    + "    vTexCoord = aTexCoord;\n"
                    + "    gl_Position = vec4(aPosition, 0.0, 1.0);\n"
                    + "}\n";

    private static final Pattern VERSION_LINE =
            Pattern.compile("^\\s*#version\\s+\\d+[^\\n]*$", Pattern.MULTILINE);

    private static final Pattern UNIFORM_DECL =
            Pattern.compile("(?m)^\\s*uniform\\s+(\\w+)\\s+([^;]+);");

    private PrevizShaderTranslator() {
    }

    /** A GLSL 1.20 fragment shader as a GLMB fragment body (no #version line). */
    public static String fragmentBody(String glsl120) {
        String s = VERSION_LINE.matcher(glsl120).replaceFirst("");
        s = s.replaceAll("\\bvarying\\b", "in");
        s = s.replaceAll("\\bgl_FragColor\\b", FRAG_OUT);
        s = s.replaceAll("\\btexture2D\\s*\\(", "texture(");
        return "out vec4 " + FRAG_OUT + ";\n" + s;
    }

    /**
     * A GLSL 1.20 vertex shader that uses the fixed-function inputs (gl_Vertex, gl_MultiTexCoord0)
     * as a GLMB vertex body: those become vertex attributes 0 (position, xy) and 1 (texcoord, xy),
     * attribute becomes in, varying becomes out.
     */
    public static String vertexBody(String glsl120) {
        String s = VERSION_LINE.matcher(glsl120).replaceFirst("");
        s = s.replaceAll("\\battribute\\b", "in");
        s = s.replaceAll("\\bvarying\\b", "out");
        s = s.replaceAll("\\bgl_Vertex\\b", "vec4(aPosition, 0.0, 1.0)");
        s = s.replaceAll("\\bgl_MultiTexCoord0\\b", "vec4(aTexCoord, 0.0, 1.0)");
        return "layout(location = 0) in vec2 aPosition;\nlayout(location = 1) in vec2 aTexCoord;\n" + s;
    }

    /**
     * Uniform name to GLSL type, from the shader's declarations.
     * Array uniforms are listed by their base name ("uFgP" for uFgP[48]).
     */
    static Map<String, String> uniformTypes(String glsl) {
        Map<String, String> types = new LinkedHashMap<>();
        Matcher m = UNIFORM_DECL.matcher(stripComments(glsl));
        while (m.find()) {
            String type = m.group(1);
            for (String part : m.group(2).split(",")) {
                String name = part.trim();
                int bracket = name.indexOf('[');
                if (bracket >= 0) {
                    name = name.substring(0, bracket).trim();
                }
                if (!name.isEmpty()) {
                    types.put(name, type);
                }
            }
        }
        return types;
    }

    /** Base name of a uniform element: "uFgP[3]" to "uFgP". */
    static String baseName(String uniformName) {
        int bracket = uniformName.indexOf('[');
        return bracket < 0 ? uniformName : uniformName.substring(0, bracket);
    }

    private static String stripComments(String s) {
        return s.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\\n]*", " ");
    }
}
