package com.glmb.compat.glgraphics;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;

import com.glmb.backend.lwjgl.LwjglGraphicsBackend;
import com.glmb.backend.lwjgl.PrevizShaderTranslator;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.processing.PSketch;

/**
 * GLGraphics' GLSLShader on GLIMB: the sketch's GLSL 1.20 files from data/, translated by GLIMB,
 * with GLIMB's uniform path (location cached, one GL call per set). Uniforms the driver removed are
 * ignored, as GLGraphics did.
 */
public class GLSLShader {

    private final ShaderProgram program;
    private final HashMap<String, Boolean> has = new HashMap<>();

    public GLSLShader(PSketch parent, String vertexFile, String fragmentFile) {
        LwjglGraphicsBackend backend = parent.glimbBackend();
        String vs = text(parent, vertexFile), fs = text(parent, fragmentFile);
        program = backend.createShaderProgram(ShaderProgramDescriptor.forLanguage(backend.getShaderLanguage(),
                PrevizShaderTranslator.vertexBody(vs), PrevizShaderTranslator.fragmentBody(fs)));
    }

    /** GLGraphics' one-file form: the vertex shader is GLIMB's pass-through. */
    public GLSLShader(PSketch parent, String fragmentFile) {
        LwjglGraphicsBackend backend = parent.glimbBackend();
        program = backend.createShaderProgram(ShaderProgramDescriptor.forLanguage(backend.getShaderLanguage(),
                PrevizShaderTranslator.PASS_VERTEX_BODY, PrevizShaderTranslator.fragmentBody(text(parent, fragmentFile))));
    }

    private static String text(PSketch parent, String name) {
        byte[] b = parent.loadBytes(name);
        if (b == null) {
            throw new IllegalArgumentException("GLSLShader: cannot read data/" + name);
        }
        return new String(b, StandardCharsets.UTF_8);
    }

    public void start() {
        program.bind();
    }

    public void stop() {
        program.unbind();
    }

    private boolean ok(String name) {
        Boolean b = has.get(name);
        if (b == null) {
            b = program.hasUniform(name);
            has.put(name, b);
        }
        return b;
    }

    public void setFloatUniform(String name, float x) {
        if (ok(name)) {
            program.setFloat(name, x);
        }
    }

    public void setIntUniform(String name, int x) {
        if (ok(name)) {
            program.setInt(name, x);
        }
    }

    /** GLGraphics: a sampler uniform reads texture unit {@code unit}. */
    public void setTexUniform(String name, int unit) {
        setIntUniform(name, unit);
    }

    public void setVecUniform(String name, float x, float y) {
        if (ok(name)) {
            program.setVector2(name, x, y);
        }
    }

    public void setVecUniform(String name, float x, float y, float z) {
        if (ok(name)) {
            program.setVector3(name, x, y, z);
        }
    }

    public void setVecUniform(String name, float x, float y, float z, float w) {
        if (ok(name)) {
            program.setVector4(name, x, y, z, w);
        }
    }

    public void delete() {
        program.close();
    }

    /** GLIMB's program behind this shader. */
    public ShaderProgram glimbProgram() {
        return program;
    }
}
