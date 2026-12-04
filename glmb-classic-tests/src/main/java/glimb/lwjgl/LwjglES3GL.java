package glimb.lwjgl;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import org.lwjgl.opengles.GLES20;
import org.lwjgl.opengles.GLES30;

import glimb.GL;

/**
 * GLIMB classic's GL calls through LWJGL's OpenGL ES bindings: the desktop stand-in for
 * glimb.android.AndroidGL, so the same core is tested on a real OpenGL ES 3.0 context.
 */
public final class LwjglES3GL implements GL {

    private final int[] one = new int[1];

    @Override public String getString(int name) { return GLES20.glGetString(name); }
    @Override public int getInteger(int pname) { return GLES20.glGetInteger(pname); }
    @Override public void getIntegerv(int pname, int[] out) { GLES20.glGetIntegerv(pname, out); }
    @Override public boolean isEnabled(int cap) { return GLES20.glIsEnabled(cap); }
    @Override public void enable(int cap) { GLES20.glEnable(cap); }
    @Override public void disable(int cap) { GLES20.glDisable(cap); }
    @Override public int getError() { return GLES20.glGetError(); }
    @Override public void finish() { GLES20.glFinish(); }

    @Override public int createShader(int type) { return GLES20.glCreateShader(type); }
    @Override public void shaderSource(int shader, String source) { GLES20.glShaderSource(shader, source); }
    @Override public void compileShader(int shader) { GLES20.glCompileShader(shader); }
    @Override public int getShaderi(int shader, int pname) { return GLES20.glGetShaderi(shader, pname); }
    @Override public String getShaderInfoLog(int shader) { return GLES20.glGetShaderInfoLog(shader); }
    @Override public void deleteShader(int shader) { GLES20.glDeleteShader(shader); }
    @Override public int createProgram() { return GLES20.glCreateProgram(); }
    @Override public void attachShader(int program, int shader) { GLES20.glAttachShader(program, shader); }
    @Override public void bindAttribLocation(int program, int index, String name) { GLES20.glBindAttribLocation(program, index, name); }
    @Override public void linkProgram(int program) { GLES20.glLinkProgram(program); }
    @Override public int getProgrami(int program, int pname) { return GLES20.glGetProgrami(program, pname); }
    @Override public String getProgramInfoLog(int program) { return GLES20.glGetProgramInfoLog(program); }
    @Override public void useProgram(int program) { GLES20.glUseProgram(program); }
    @Override public void deleteProgram(int program) { GLES20.glDeleteProgram(program); }
    @Override public int getUniformLocation(int program, String name) { return GLES20.glGetUniformLocation(program, name); }
    @Override public void uniform1i(int location, int x) { GLES20.glUniform1i(location, x); }
    @Override public void uniform1f(int location, float x) { GLES20.glUniform1f(location, x); }
    @Override public void uniform2f(int location, float x, float y) { GLES20.glUniform2f(location, x, y); }
    @Override public void uniform3f(int location, float x, float y, float z) { GLES20.glUniform3f(location, x, y, z); }
    @Override public void uniform4f(int location, float x, float y, float z, float w) { GLES20.glUniform4f(location, x, y, z, w); }

    @Override public int genTexture() { return GLES20.glGenTextures(); }
    @Override public void deleteTexture(int texture) { GLES20.glDeleteTextures(texture); }
    @Override public void activeTexture(int unit) { GLES20.glActiveTexture(unit); }
    @Override public void bindTexture(int target, int texture) { GLES20.glBindTexture(target, texture); }
    @Override public void texParameteri(int target, int pname, int value) { GLES20.glTexParameteri(target, pname, value); }

    @Override
    public void texImage2D(int target, int level, int internalFormat, int width, int height, int format, int type, Buffer pixels) {
        if (pixels == null) {
            GLES20.glTexImage2D(target, level, internalFormat, width, height, 0, format, type, (ByteBuffer) null);
        } else if (pixels instanceof FloatBuffer) {
            GLES20.glTexImage2D(target, level, internalFormat, width, height, 0, format, type, (FloatBuffer) pixels);
        } else {
            GLES20.glTexImage2D(target, level, internalFormat, width, height, 0, format, type, (ByteBuffer) pixels);
        }
    }

    @Override public int genFramebuffer() { return GLES20.glGenFramebuffers(); }
    @Override public void deleteFramebuffer(int framebuffer) { GLES20.glDeleteFramebuffers(framebuffer); }
    @Override public void bindFramebuffer(int target, int framebuffer) { GLES20.glBindFramebuffer(target, framebuffer); }
    @Override public void framebufferTexture2D(int target, int attachment, int texTarget, int texture, int level) { GLES20.glFramebufferTexture2D(target, attachment, texTarget, texture, level); }
    @Override public int checkFramebufferStatus(int target) { return GLES20.glCheckFramebufferStatus(target); }

    @Override public int genBuffer() { return GLES20.glGenBuffers(); }
    @Override public void deleteBuffer(int buffer) { GLES20.glDeleteBuffers(buffer); }
    @Override public void bindBuffer(int target, int buffer) { GLES20.glBindBuffer(target, buffer); }
    @Override public void bufferData(int target, FloatBuffer data, int usage) { GLES20.glBufferData(target, data, usage); }
    @Override public int genVertexArray() { return GLES30.glGenVertexArrays(); }
    @Override public void deleteVertexArray(int array) { GLES30.glDeleteVertexArrays(array); }
    @Override public void bindVertexArray(int array) { GLES30.glBindVertexArray(array); }
    @Override public void vertexAttribPointer(int index, int size, int type, boolean normalized, int stride, int offset) { GLES20.glVertexAttribPointer(index, size, type, normalized, stride, offset); }
    @Override public void enableVertexAttribArray(int index) { GLES20.glEnableVertexAttribArray(index); }
    @Override public void viewport(int x, int y, int width, int height) { GLES20.glViewport(x, y, width, height); }
    @Override public void clearColor(float r, float g, float b, float a) { GLES20.glClearColor(r, g, b, a); }
    @Override public void clear(int mask) { GLES20.glClear(mask); }
    @Override public void drawArrays(int mode, int first, int count) { GLES20.glDrawArrays(mode, first, count); }

    @Override
    public void readPixels(int x, int y, int width, int height, int format, int type, Buffer pixels) {
        if (pixels instanceof FloatBuffer) {
            GLES20.glReadPixels(x, y, width, height, format, type, (FloatBuffer) pixels);
        } else {
            GLES20.glReadPixels(x, y, width, height, format, type, (ByteBuffer) pixels);
        }
    }
}
