package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * The OpenGL functions the GLMB backend calls.
 *
 * Every OpenGL call made by the backend's core classes goes through this
 * interface, so the same render-pass, texture, buffer, shader and
 * rollback logic can run on desktop OpenGL 3.3 core
 * ({@link DesktopGLFunctions}) or on OpenGL ES 3.0. Each method has the
 * same name and parameters as the OpenGL function it stands for; all of
 * them exist in both OpenGL 3.3 core and OpenGL ES 3.0.
 *
 * Generated from the LWJGL signatures the backend actually calls.
 * When the backend starts using a new OpenGL function, add it here and
 * to each implementation.
 */
public interface GLFunctions {

    void glActiveTexture(int p0);
    void glAttachShader(int p0, int p1);
    void glBindBuffer(int p0, int p1);
    void glBindFramebuffer(int p0, int p1);
    void glBindRenderbuffer(int p0, int p1);
    void glBindTexture(int p0, int p1);
    void glBindVertexArray(int p0);
    void glBlendEquationSeparate(int p0, int p1);
    void glBlendFuncSeparate(int p0, int p1, int p2, int p3);
    void glBufferData(int p0, long p1, int p2);
    void glBufferSubData(int p0, long p1, ByteBuffer p2);
    int glCheckFramebufferStatus(int p0);
    void glClearBufferfv(int p0, int p1, FloatBuffer p2);
    void glClearBufferiv(int p0, int p1, IntBuffer p2);
    void glColorMask(boolean p0, boolean p1, boolean p2, boolean p3);
    void glCompileShader(int p0);
    int glCreateProgram();
    int glCreateShader(int p0);
    void glCullFace(int p0);
    void glDeleteBuffers(int p0);
    void glDeleteFramebuffers(int p0);
    void glDeleteProgram(int p0);
    void glDeleteRenderbuffers(int p0);
    void glDeleteShader(int p0);
    void glDeleteTextures(int p0);
    void glDeleteVertexArrays(int p0);
    void glDepthFunc(int p0);
    void glDepthMask(boolean p0);
    void glDetachShader(int p0, int p1);
    void glDisable(int p0);
    void glDrawArrays(int p0, int p1, int p2);
    void glDrawElements(int p0, int p1, int p2, long p3);
    void glEnable(int p0);
    void glEnableVertexAttribArray(int p0);
    void glFramebufferRenderbuffer(int p0, int p1, int p2, int p3);
    void glFramebufferTexture2D(int p0, int p1, int p2, int p3, int p4);
    void glFrontFace(int p0);
    int glGenBuffers();
    int glGenFramebuffers();
    int glGenRenderbuffers();
    int glGenTextures();
    int glGenVertexArrays();
    void glGenerateMipmap(int p0);
    void glGetBooleanv(int p0, ByteBuffer p1);
    int glGetError();
    int glGetInteger(int p0);
    void glGetIntegerv(int p0, IntBuffer p1);
    String glGetProgramInfoLog(int p0);
    int glGetProgrami(int p0, int p1);
    String glGetShaderInfoLog(int p0);
    int glGetShaderi(int p0, int p1);
    String glGetString(int p0);
    int glGetTexParameteri(int p0, int p1);
    int glGetUniformLocation(int p0, CharSequence p1);
    boolean glIsEnabled(int p0);
    void glLinkProgram(int p0);
    void glPixelStorei(int p0, int p1);
    void glReadBuffer(int p0);
    void glReadPixels(int p0, int p1, int p2, int p3, int p4, int p5, ByteBuffer p6);
    void glRenderbufferStorage(int p0, int p1, int p2, int p3);
    void glScissor(int p0, int p1, int p2, int p3);
    void glShaderSource(int p0, CharSequence p1);
    void glStencilFuncSeparate(int p0, int p1, int p2, int p3);
    void glStencilMaskSeparate(int p0, int p1);
    void glStencilOpSeparate(int p0, int p1, int p2, int p3);
    void glTexImage2D(int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, long p8);
    void glTexParameteri(int p0, int p1, int p2);
    void glTexSubImage2D(int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, ByteBuffer p8);
    void glUniform1f(int p0, float p1);
    void glUniform1i(int p0, int p1);
    void glUniform2f(int p0, float p1, float p2);
    void glUniform3f(int p0, float p1, float p2, float p3);
    void glUniform4f(int p0, float p1, float p2, float p3, float p4);
    void glUniformMatrix4fv(int p0, boolean p1, float[] p2);
    void glUseProgram(int p0);
    void glVertexAttribIPointer(int p0, int p1, int p2, int p3, long p4);
    void glVertexAttribPointer(int p0, int p1, int p2, boolean p3, int p4, long p5);
    void glViewport(int p0, int p1, int p2, int p3);

    // Used by the self-check demos to verify results (not by the backend).

    void glBlitFramebuffer(int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, int p8, int p9);

    boolean glGetBoolean(int p0);

    /**
     * Desktop GL 3.3 core; on OpenGL ES this needs ES 3.1 or later.
     * Check {@link #supportsTexLevelParameterQuery()} first.
     */
    int glGetTexLevelParameteri(int p0, int p1, int p2);

    /**
     * Whether {@link #glGetTexLevelParameteri} exists on the current context.
     * Always true on desktop GL 3.3; on OpenGL ES it needs ES 3.1.
     */
    default boolean supportsTexLevelParameterQuery() {
        return true;
    }

    /**
     * Float read-back (depth values on desktop GL). OpenGL ES 3.0 does not
     * allow reading depth or stencil pixels; it reports GL_INVALID_OPERATION.
     */
    void glReadPixels(int p0, int p1, int p2, int p3, int p4, int p5, java.nio.FloatBuffer p6);

    /** Blocks until all previously issued GL commands have completed (used for timing). */
    void glFinish();
}
