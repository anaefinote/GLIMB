package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import org.lwjgl.opengles.GLES20;
import org.lwjgl.opengles.GLES30;

/**
 * {@link GLFunctions} on OpenGL ES 3.0, through LWJGL's OpenGL ES bindings.
 *
 * Every method forwards unchanged to the OpenGL ES function of the same
 * name. On desktop this runs on an ES 3.0 context (Mesa, ANGLE or a
 * driver's ES profile), which is the API Android devices expose.
 */
public final class ESGLFunctions implements GLFunctions {

    @Override
    public void glActiveTexture(int p0) {
        GLES20.glActiveTexture(p0);
    }

    @Override
    public void glAttachShader(int p0, int p1) {
        GLES20.glAttachShader(p0, p1);
    }

    @Override
    public void glBindBuffer(int p0, int p1) {
        GLES20.glBindBuffer(p0, p1);
    }

    @Override
    public void glBindFramebuffer(int p0, int p1) {
        GLES20.glBindFramebuffer(p0, p1);
    }

    @Override
    public void glBindRenderbuffer(int p0, int p1) {
        GLES20.glBindRenderbuffer(p0, p1);
    }

    @Override
    public void glBindTexture(int p0, int p1) {
        GLES20.glBindTexture(p0, p1);
    }

    @Override
    public void glBindVertexArray(int p0) {
        GLES30.glBindVertexArray(p0);
    }

    @Override
    public void glBlendEquationSeparate(int p0, int p1) {
        GLES20.glBlendEquationSeparate(p0, p1);
    }

    @Override
    public void glBlendFuncSeparate(int p0, int p1, int p2, int p3) {
        GLES20.glBlendFuncSeparate(p0, p1, p2, p3);
    }

    @Override
    public void glBufferData(int p0, long p1, int p2) {
        GLES20.glBufferData(p0, p1, p2);
    }

    @Override
    public void glBufferSubData(int p0, long p1, ByteBuffer p2) {
        GLES20.glBufferSubData(p0, p1, p2);
    }

    @Override
    public int glCheckFramebufferStatus(int p0) {
        return GLES20.glCheckFramebufferStatus(p0);
    }

    @Override
    public void glClearBufferfv(int p0, int p1, FloatBuffer p2) {
        GLES30.glClearBufferfv(p0, p1, p2);
    }

    @Override
    public void glClearBufferiv(int p0, int p1, IntBuffer p2) {
        GLES30.glClearBufferiv(p0, p1, p2);
    }

    @Override
    public void glColorMask(boolean p0, boolean p1, boolean p2, boolean p3) {
        GLES20.glColorMask(p0, p1, p2, p3);
    }

    @Override
    public void glCompileShader(int p0) {
        GLES20.glCompileShader(p0);
    }

    @Override
    public int glCreateProgram() {
        return GLES20.glCreateProgram();
    }

    @Override
    public int glCreateShader(int p0) {
        return GLES20.glCreateShader(p0);
    }

    @Override
    public void glCullFace(int p0) {
        GLES20.glCullFace(p0);
    }

    @Override
    public void glDeleteBuffers(int p0) {
        GLES20.glDeleteBuffers(p0);
    }

    @Override
    public void glDeleteFramebuffers(int p0) {
        GLES20.glDeleteFramebuffers(p0);
    }

    @Override
    public void glDeleteProgram(int p0) {
        GLES20.glDeleteProgram(p0);
    }

    @Override
    public void glDeleteRenderbuffers(int p0) {
        GLES20.glDeleteRenderbuffers(p0);
    }

    @Override
    public void glDeleteShader(int p0) {
        GLES20.glDeleteShader(p0);
    }

    @Override
    public void glDeleteTextures(int p0) {
        GLES20.glDeleteTextures(p0);
    }

    @Override
    public void glDeleteVertexArrays(int p0) {
        GLES30.glDeleteVertexArrays(p0);
    }

    @Override
    public void glDepthFunc(int p0) {
        GLES20.glDepthFunc(p0);
    }

    @Override
    public void glDepthMask(boolean p0) {
        GLES20.glDepthMask(p0);
    }

    @Override
    public void glDetachShader(int p0, int p1) {
        GLES20.glDetachShader(p0, p1);
    }

    @Override
    public void glDisable(int p0) {
        GLES20.glDisable(p0);
    }

    @Override
    public void glDrawArrays(int p0, int p1, int p2) {
        GLES20.glDrawArrays(p0, p1, p2);
    }

    @Override
    public void glDrawElements(int p0, int p1, int p2, long p3) {
        GLES20.glDrawElements(p0, p1, p2, p3);
    }

    @Override
    public void glEnable(int p0) {
        GLES20.glEnable(p0);
    }

    @Override
    public void glEnableVertexAttribArray(int p0) {
        GLES20.glEnableVertexAttribArray(p0);
    }

    @Override
    public void glFramebufferRenderbuffer(int p0, int p1, int p2, int p3) {
        GLES20.glFramebufferRenderbuffer(p0, p1, p2, p3);
    }

    @Override
    public void glFramebufferTexture2D(int p0, int p1, int p2, int p3, int p4) {
        GLES20.glFramebufferTexture2D(p0, p1, p2, p3, p4);
    }

    @Override
    public void glFrontFace(int p0) {
        GLES20.glFrontFace(p0);
    }

    @Override
    public int glGenBuffers() {
        return GLES20.glGenBuffers();
    }

    @Override
    public int glGenFramebuffers() {
        return GLES20.glGenFramebuffers();
    }

    @Override
    public int glGenRenderbuffers() {
        return GLES20.glGenRenderbuffers();
    }

    @Override
    public int glGenTextures() {
        return GLES20.glGenTextures();
    }

    @Override
    public int glGenVertexArrays() {
        return GLES30.glGenVertexArrays();
    }

    @Override
    public void glGenerateMipmap(int p0) {
        GLES20.glGenerateMipmap(p0);
    }

    @Override
    public void glGetBooleanv(int p0, ByteBuffer p1) {
        GLES20.glGetBooleanv(p0, p1);
    }

    @Override
    public int glGetError() {
        return GLES20.glGetError();
    }

    @Override
    public int glGetInteger(int p0) {
        return GLES20.glGetInteger(p0);
    }

    @Override
    public void glGetIntegerv(int p0, IntBuffer p1) {
        GLES20.glGetIntegerv(p0, p1);
    }

    @Override
    public String glGetProgramInfoLog(int p0) {
        return GLES20.glGetProgramInfoLog(p0);
    }

    @Override
    public int glGetProgrami(int p0, int p1) {
        return GLES20.glGetProgrami(p0, p1);
    }

    @Override
    public String glGetShaderInfoLog(int p0) {
        return GLES20.glGetShaderInfoLog(p0);
    }

    @Override
    public int glGetShaderi(int p0, int p1) {
        return GLES20.glGetShaderi(p0, p1);
    }

    @Override
    public String glGetString(int p0) {
        return GLES20.glGetString(p0);
    }

    @Override
    public int glGetTexParameteri(int p0, int p1) {
        return GLES20.glGetTexParameteri(p0, p1);
    }

    @Override
    public int glGetUniformLocation(int p0, CharSequence p1) {
        return GLES20.glGetUniformLocation(p0, p1);
    }

    @Override
    public boolean glIsEnabled(int p0) {
        return GLES20.glIsEnabled(p0);
    }

    @Override
    public void glLinkProgram(int p0) {
        GLES20.glLinkProgram(p0);
    }

    @Override
    public void glPixelStorei(int p0, int p1) {
        GLES20.glPixelStorei(p0, p1);
    }

    @Override
    public void glReadBuffer(int p0) {
        GLES30.glReadBuffer(p0);
    }

    @Override
    public void glReadPixels(int p0, int p1, int p2, int p3, int p4, int p5, ByteBuffer p6) {
        GLES20.glReadPixels(p0, p1, p2, p3, p4, p5, p6);
    }

    @Override
    public void glRenderbufferStorage(int p0, int p1, int p2, int p3) {
        GLES20.glRenderbufferStorage(p0, p1, p2, p3);
    }

    @Override
    public void glScissor(int p0, int p1, int p2, int p3) {
        GLES20.glScissor(p0, p1, p2, p3);
    }

    @Override
    public void glShaderSource(int p0, CharSequence p1) {
        GLES20.glShaderSource(p0, p1);
    }

    @Override
    public void glStencilFuncSeparate(int p0, int p1, int p2, int p3) {
        GLES20.glStencilFuncSeparate(p0, p1, p2, p3);
    }

    @Override
    public void glStencilMaskSeparate(int p0, int p1) {
        GLES20.glStencilMaskSeparate(p0, p1);
    }

    @Override
    public void glStencilOpSeparate(int p0, int p1, int p2, int p3) {
        GLES20.glStencilOpSeparate(p0, p1, p2, p3);
    }

    @Override
    public void glTexImage2D(int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, long p8) {
        GLES20.glTexImage2D(p0, p1, p2, p3, p4, p5, p6, p7, p8);
    }

    @Override
    public void glTexParameteri(int p0, int p1, int p2) {
        GLES20.glTexParameteri(p0, p1, p2);
    }

    @Override
    public void glTexSubImage2D(int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, ByteBuffer p8) {
        GLES20.glTexSubImage2D(p0, p1, p2, p3, p4, p5, p6, p7, p8);
    }

    @Override
    public void glUniform1f(int p0, float p1) {
        GLES20.glUniform1f(p0, p1);
    }

    @Override
    public void glUniform1i(int p0, int p1) {
        GLES20.glUniform1i(p0, p1);
    }

    @Override
    public void glUniform2f(int p0, float p1, float p2) {
        GLES20.glUniform2f(p0, p1, p2);
    }

    @Override
    public void glUniform3f(int p0, float p1, float p2, float p3) {
        GLES20.glUniform3f(p0, p1, p2, p3);
    }

    @Override
    public void glUniform4f(int p0, float p1, float p2, float p3, float p4) {
        GLES20.glUniform4f(p0, p1, p2, p3, p4);
    }

    @Override
    public void glUniformMatrix4fv(int p0, boolean p1, float[] p2) {
        GLES20.glUniformMatrix4fv(p0, p1, p2);
    }

    @Override
    public void glUseProgram(int p0) {
        GLES20.glUseProgram(p0);
    }

    @Override
    public void glVertexAttribIPointer(int p0, int p1, int p2, int p3, long p4) {
        GLES30.glVertexAttribIPointer(p0, p1, p2, p3, p4);
    }

    @Override
    public void glVertexAttribPointer(int p0, int p1, int p2, boolean p3, int p4, long p5) {
        GLES20.glVertexAttribPointer(p0, p1, p2, p3, p4, p5);
    }

    @Override
    public void glViewport(int p0, int p1, int p2, int p3) {
        GLES20.glViewport(p0, p1, p2, p3);
    }

    @Override
    public void glBlitFramebuffer(int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, int p8, int p9) {
        GLES30.glBlitFramebuffer(p0, p1, p2, p3, p4, p5, p6, p7, p8, p9);
    }

    @Override
    public boolean glGetBoolean(int p0) {
        return GLES20.glGetBoolean(p0);
    }

    @Override
    public int glGetTexLevelParameteri(int p0, int p1, int p2) {
        // Calling an ES 3.1 entry point on an ES 3.0 context can jump to a
        // junk driver address and kill the JVM, so refuse it here instead.
        if (!supportsTexLevelParameterQuery()) {
            throw new com.glmb.core.GraphicsException(
                    com.glmb.core.GraphicsError.UNSUPPORTED_FEATURE,
                    "glGetTexLevelParameteri needs OpenGL ES 3.1; this context is ES 3.0."
            );
        }
        return org.lwjgl.opengles.GLES31.glGetTexLevelParameteri(p0, p1, p2);
    }

    @Override
    public boolean supportsTexLevelParameterQuery() {
        return org.lwjgl.opengles.GLES.getCapabilities().GLES31;
    }

    @Override
    public void glReadPixels(int p0, int p1, int p2, int p3, int p4, int p5, java.nio.FloatBuffer p6) {
        GLES20.glReadPixels(p0, p1, p2, p3, p4, p5, p6);
    }

    @Override
    public void glFinish() {
        org.lwjgl.opengles.GLES20.glFinish();
    }
}
