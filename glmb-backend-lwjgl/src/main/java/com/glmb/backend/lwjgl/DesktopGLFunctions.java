package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * {@link GLFunctions} on desktop OpenGL 3.3 core, through LWJGL.
 * Every method forwards unchanged to the LWJGL function of the same name.
 */
public final class DesktopGLFunctions implements GLFunctions {

    @Override
    public void glActiveTexture(int p0) {
        GL13.glActiveTexture(p0);
    }

    @Override
    public void glAttachShader(int p0, int p1) {
        GL20.glAttachShader(p0, p1);
    }

    @Override
    public void glBindBuffer(int p0, int p1) {
        GL15.glBindBuffer(p0, p1);
    }

    @Override
    public void glBindFramebuffer(int p0, int p1) {
        GL30.glBindFramebuffer(p0, p1);
    }

    @Override
    public void glBindRenderbuffer(int p0, int p1) {
        GL30.glBindRenderbuffer(p0, p1);
    }

    @Override
    public void glBindTexture(int p0, int p1) {
        GL11.glBindTexture(p0, p1);
    }

    @Override
    public void glBindVertexArray(int p0) {
        GL30.glBindVertexArray(p0);
    }

    @Override
    public void glBlendEquationSeparate(int p0, int p1) {
        GL20.glBlendEquationSeparate(p0, p1);
    }

    @Override
    public void glBlendFuncSeparate(int p0, int p1, int p2, int p3) {
        GL14.glBlendFuncSeparate(p0, p1, p2, p3);
    }

    @Override
    public void glBufferData(int p0, long p1, int p2) {
        GL15.glBufferData(p0, p1, p2);
    }

    @Override
    public void glBufferSubData(int p0, long p1, ByteBuffer p2) {
        GL15.glBufferSubData(p0, p1, p2);
    }

    @Override
    public int glCheckFramebufferStatus(int p0) {
        return GL30.glCheckFramebufferStatus(p0);
    }

    @Override
    public void glClearBufferfv(int p0, int p1, FloatBuffer p2) {
        GL30.glClearBufferfv(p0, p1, p2);
    }

    @Override
    public void glClearBufferiv(int p0, int p1, IntBuffer p2) {
        GL30.glClearBufferiv(p0, p1, p2);
    }

    @Override
    public void glColorMask(boolean p0, boolean p1, boolean p2, boolean p3) {
        GL11.glColorMask(p0, p1, p2, p3);
    }

    @Override
    public void glCompileShader(int p0) {
        GL20.glCompileShader(p0);
    }

    @Override
    public int glCreateProgram() {
        return GL20.glCreateProgram();
    }

    @Override
    public int glCreateShader(int p0) {
        return GL20.glCreateShader(p0);
    }

    @Override
    public void glCullFace(int p0) {
        GL11.glCullFace(p0);
    }

    @Override
    public void glDeleteBuffers(int p0) {
        GL15.glDeleteBuffers(p0);
    }

    @Override
    public void glDeleteFramebuffers(int p0) {
        GL30.glDeleteFramebuffers(p0);
    }

    @Override
    public void glDeleteProgram(int p0) {
        GL20.glDeleteProgram(p0);
    }

    @Override
    public void glDeleteRenderbuffers(int p0) {
        GL30.glDeleteRenderbuffers(p0);
    }

    @Override
    public void glDeleteShader(int p0) {
        GL20.glDeleteShader(p0);
    }

    @Override
    public void glDeleteTextures(int p0) {
        GL11.glDeleteTextures(p0);
    }

    @Override
    public void glDeleteVertexArrays(int p0) {
        GL30.glDeleteVertexArrays(p0);
    }

    @Override
    public void glDepthFunc(int p0) {
        GL11.glDepthFunc(p0);
    }

    @Override
    public void glDepthMask(boolean p0) {
        GL11.glDepthMask(p0);
    }

    @Override
    public void glDetachShader(int p0, int p1) {
        GL20.glDetachShader(p0, p1);
    }

    @Override
    public void glDisable(int p0) {
        GL11.glDisable(p0);
    }

    @Override
    public void glDrawArrays(int p0, int p1, int p2) {
        GL11.glDrawArrays(p0, p1, p2);
    }

    @Override
    public void glDrawElements(int p0, int p1, int p2, long p3) {
        GL11.glDrawElements(p0, p1, p2, p3);
    }

    @Override
    public void glEnable(int p0) {
        GL11.glEnable(p0);
    }

    @Override
    public void glEnableVertexAttribArray(int p0) {
        GL20.glEnableVertexAttribArray(p0);
    }

    @Override
    public void glFramebufferRenderbuffer(int p0, int p1, int p2, int p3) {
        GL30.glFramebufferRenderbuffer(p0, p1, p2, p3);
    }

    @Override
    public void glFramebufferTexture2D(int p0, int p1, int p2, int p3, int p4) {
        GL30.glFramebufferTexture2D(p0, p1, p2, p3, p4);
    }

    @Override
    public void glFrontFace(int p0) {
        GL11.glFrontFace(p0);
    }

    @Override
    public int glGenBuffers() {
        return GL15.glGenBuffers();
    }

    @Override
    public int glGenFramebuffers() {
        return GL30.glGenFramebuffers();
    }

    @Override
    public int glGenRenderbuffers() {
        return GL30.glGenRenderbuffers();
    }

    @Override
    public int glGenTextures() {
        return GL11.glGenTextures();
    }

    @Override
    public int glGenVertexArrays() {
        return GL30.glGenVertexArrays();
    }

    @Override
    public void glGenerateMipmap(int p0) {
        GL30.glGenerateMipmap(p0);
    }

    @Override
    public void glGetBooleanv(int p0, ByteBuffer p1) {
        GL11.glGetBooleanv(p0, p1);
    }

    @Override
    public int glGetError() {
        return GL11.glGetError();
    }

    @Override
    public int glGetInteger(int p0) {
        return GL11.glGetInteger(p0);
    }

    @Override
    public void glGetIntegerv(int p0, IntBuffer p1) {
        GL11.glGetIntegerv(p0, p1);
    }

    @Override
    public String glGetProgramInfoLog(int p0) {
        return GL20.glGetProgramInfoLog(p0);
    }

    @Override
    public int glGetProgrami(int p0, int p1) {
        return GL20.glGetProgrami(p0, p1);
    }

    @Override
    public String glGetShaderInfoLog(int p0) {
        return GL20.glGetShaderInfoLog(p0);
    }

    @Override
    public int glGetShaderi(int p0, int p1) {
        return GL20.glGetShaderi(p0, p1);
    }

    @Override
    public String glGetString(int p0) {
        return GL11.glGetString(p0);
    }

    @Override
    public int glGetTexParameteri(int p0, int p1) {
        return GL11.glGetTexParameteri(p0, p1);
    }

    @Override
    public int glGetUniformLocation(int p0, CharSequence p1) {
        return GL20.glGetUniformLocation(p0, p1);
    }

    @Override
    public boolean glIsEnabled(int p0) {
        return GL11.glIsEnabled(p0);
    }

    @Override
    public void glLinkProgram(int p0) {
        GL20.glLinkProgram(p0);
    }

    @Override
    public void glPixelStorei(int p0, int p1) {
        GL11.glPixelStorei(p0, p1);
    }

    @Override
    public void glReadBuffer(int p0) {
        GL11.glReadBuffer(p0);
    }

    @Override
    public void glReadPixels(int p0, int p1, int p2, int p3, int p4, int p5, ByteBuffer p6) {
        GL11.glReadPixels(p0, p1, p2, p3, p4, p5, p6);
    }

    @Override
    public void glRenderbufferStorage(int p0, int p1, int p2, int p3) {
        GL30.glRenderbufferStorage(p0, p1, p2, p3);
    }

    @Override
    public void glScissor(int p0, int p1, int p2, int p3) {
        GL11.glScissor(p0, p1, p2, p3);
    }

    @Override
    public void glShaderSource(int p0, CharSequence p1) {
        GL20.glShaderSource(p0, p1);
    }

    @Override
    public void glStencilFuncSeparate(int p0, int p1, int p2, int p3) {
        GL20.glStencilFuncSeparate(p0, p1, p2, p3);
    }

    @Override
    public void glStencilMaskSeparate(int p0, int p1) {
        GL20.glStencilMaskSeparate(p0, p1);
    }

    @Override
    public void glStencilOpSeparate(int p0, int p1, int p2, int p3) {
        GL20.glStencilOpSeparate(p0, p1, p2, p3);
    }

    @Override
    public void glTexImage2D(int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, long p8) {
        GL11.glTexImage2D(p0, p1, p2, p3, p4, p5, p6, p7, p8);
    }

    @Override
    public void glTexParameteri(int p0, int p1, int p2) {
        GL11.glTexParameteri(p0, p1, p2);
    }

    @Override
    public void glTexSubImage2D(int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, ByteBuffer p8) {
        GL11.glTexSubImage2D(p0, p1, p2, p3, p4, p5, p6, p7, p8);
    }

    @Override
    public void glUniform1f(int p0, float p1) {
        GL20.glUniform1f(p0, p1);
    }

    @Override
    public void glUniform1i(int p0, int p1) {
        GL20.glUniform1i(p0, p1);
    }

    @Override
    public void glUniform2f(int p0, float p1, float p2) {
        GL20.glUniform2f(p0, p1, p2);
    }

    @Override
    public void glUniform3f(int p0, float p1, float p2, float p3) {
        GL20.glUniform3f(p0, p1, p2, p3);
    }

    @Override
    public void glUniform4f(int p0, float p1, float p2, float p3, float p4) {
        GL20.glUniform4f(p0, p1, p2, p3, p4);
    }

    @Override
    public void glUniformMatrix4fv(int p0, boolean p1, float[] p2) {
        GL20.glUniformMatrix4fv(p0, p1, p2);
    }

    @Override
    public void glUseProgram(int p0) {
        GL20.glUseProgram(p0);
    }

    @Override
    public void glVertexAttribIPointer(int p0, int p1, int p2, int p3, long p4) {
        GL30.glVertexAttribIPointer(p0, p1, p2, p3, p4);
    }

    @Override
    public void glVertexAttribPointer(int p0, int p1, int p2, boolean p3, int p4, long p5) {
        GL20.glVertexAttribPointer(p0, p1, p2, p3, p4, p5);
    }

    @Override
    public void glViewport(int p0, int p1, int p2, int p3) {
        GL11.glViewport(p0, p1, p2, p3);
    }

    @Override
    public void glBlitFramebuffer(int p0, int p1, int p2, int p3, int p4, int p5, int p6, int p7, int p8, int p9) {
        GL30.glBlitFramebuffer(p0, p1, p2, p3, p4, p5, p6, p7, p8, p9);
    }

    @Override
    public boolean glGetBoolean(int p0) {
        return GL11.glGetBoolean(p0);
    }

    @Override
    public int glGetTexLevelParameteri(int p0, int p1, int p2) {
        return GL11.glGetTexLevelParameteri(p0, p1, p2);
    }

    @Override
    public void glReadPixels(int p0, int p1, int p2, int p3, int p4, int p5, java.nio.FloatBuffer p6) {
        GL11.glReadPixels(p0, p1, p2, p3, p4, p5, p6);
    }

    @Override
    public void glFinish() {
        GL11.glFinish();
    }
}
