package glimb.android;

import android.opengl.GLES20;
import android.opengl.GLES30;

import java.nio.Buffer;
import java.nio.FloatBuffer;

import glimb.GL;
import glimb.GLC;

/**
 * GLIMB's GL calls on Android: android.opengl.GLES20 / GLES30, on the context that is current on
 * the calling thread (in a Processing for Android sketch: the GL thread, during draw()).
 * Vertex array objects are used only on ES 3.0+ (genVertexArray returns 0 on ES 2.0).
 */
public class AndroidGL implements GL {

    private final int[] one = new int[1];
    private final boolean es3;

    public AndroidGL() {
        String v = GLES20.glGetString(GLC.VERSION);
        es3 = v != null && v.startsWith("OpenGL ES") && firstDigit(v) >= 3;
    }

    private static int firstDigit(String v) {
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c >= '0' && c <= '9') {
                return c - '0';
            }
        }
        return 0;
    }

    public String getString(int name) {
        return GLES20.glGetString(name);
    }

    public int getInteger(int pname) {
        GLES20.glGetIntegerv(pname, one, 0);
        return one[0];
    }

    public void getIntegerv(int pname, int[] out) {
        GLES20.glGetIntegerv(pname, out, 0);
    }

    public boolean isEnabled(int cap) {
        return GLES20.glIsEnabled(cap);
    }

    public void enable(int cap) {
        GLES20.glEnable(cap);
    }

    public void disable(int cap) {
        GLES20.glDisable(cap);
    }

    public int getError() {
        return GLES20.glGetError();
    }

    public void finish() {
        GLES20.glFinish();
    }

    public int createShader(int type) {
        return GLES20.glCreateShader(type);
    }

    public void shaderSource(int shader, String source) {
        GLES20.glShaderSource(shader, source);
    }

    public void compileShader(int shader) {
        GLES20.glCompileShader(shader);
    }

    public int getShaderi(int shader, int pname) {
        GLES20.glGetShaderiv(shader, pname, one, 0);
        return one[0];
    }

    public String getShaderInfoLog(int shader) {
        return GLES20.glGetShaderInfoLog(shader);
    }

    public void deleteShader(int shader) {
        GLES20.glDeleteShader(shader);
    }

    public int createProgram() {
        return GLES20.glCreateProgram();
    }

    public void attachShader(int program, int shader) {
        GLES20.glAttachShader(program, shader);
    }

    public void bindAttribLocation(int program, int index, String name) {
        GLES20.glBindAttribLocation(program, index, name);
    }

    public void linkProgram(int program) {
        GLES20.glLinkProgram(program);
    }

    public int getProgrami(int program, int pname) {
        GLES20.glGetProgramiv(program, pname, one, 0);
        return one[0];
    }

    public String getProgramInfoLog(int program) {
        return GLES20.glGetProgramInfoLog(program);
    }

    public void useProgram(int program) {
        GLES20.glUseProgram(program);
    }

    public void deleteProgram(int program) {
        GLES20.glDeleteProgram(program);
    }

    public int getUniformLocation(int program, String name) {
        return GLES20.glGetUniformLocation(program, name);
    }

    public void uniform1i(int location, int x) {
        GLES20.glUniform1i(location, x);
    }

    public void uniform1f(int location, float x) {
        GLES20.glUniform1f(location, x);
    }

    public void uniform2f(int location, float x, float y) {
        GLES20.glUniform2f(location, x, y);
    }

    public void uniform3f(int location, float x, float y, float z) {
        GLES20.glUniform3f(location, x, y, z);
    }

    public void uniform4f(int location, float x, float y, float z, float w) {
        GLES20.glUniform4f(location, x, y, z, w);
    }

    public int genTexture() {
        GLES20.glGenTextures(1, one, 0);
        return one[0];
    }

    public void deleteTexture(int texture) {
        one[0] = texture;
        GLES20.glDeleteTextures(1, one, 0);
    }

    public void activeTexture(int unit) {
        GLES20.glActiveTexture(unit);
    }

    public void bindTexture(int target, int texture) {
        GLES20.glBindTexture(target, texture);
    }

    public void texParameteri(int target, int pname, int value) {
        GLES20.glTexParameteri(target, pname, value);
    }

    public void texImage2D(int target, int level, int internalFormat, int width, int height,
                           int format, int type, Buffer pixels) {
        GLES20.glTexImage2D(target, level, internalFormat, width, height, 0, format, type, pixels);
    }

    public int genFramebuffer() {
        GLES20.glGenFramebuffers(1, one, 0);
        return one[0];
    }

    public void deleteFramebuffer(int framebuffer) {
        one[0] = framebuffer;
        GLES20.glDeleteFramebuffers(1, one, 0);
    }

    public void bindFramebuffer(int target, int framebuffer) {
        GLES20.glBindFramebuffer(target, framebuffer);
    }

    public void framebufferTexture2D(int target, int attachment, int texTarget, int texture, int level) {
        GLES20.glFramebufferTexture2D(target, attachment, texTarget, texture, level);
    }

    public int checkFramebufferStatus(int target) {
        return GLES20.glCheckFramebufferStatus(target);
    }

    public int genBuffer() {
        GLES20.glGenBuffers(1, one, 0);
        return one[0];
    }

    public void deleteBuffer(int buffer) {
        one[0] = buffer;
        GLES20.glDeleteBuffers(1, one, 0);
    }

    public void bindBuffer(int target, int buffer) {
        GLES20.glBindBuffer(target, buffer);
    }

    public void bufferData(int target, FloatBuffer data, int usage) {
        GLES20.glBufferData(target, data.remaining() * 4, data, usage);
    }

    public int genVertexArray() {
        if (!es3) {
            return 0;
        }
        GLES30.glGenVertexArrays(1, one, 0);
        return one[0];
    }

    public void deleteVertexArray(int array) {
        if (es3) {
            one[0] = array;
            GLES30.glDeleteVertexArrays(1, one, 0);
        }
    }

    public void bindVertexArray(int array) {
        if (es3) {
            GLES30.glBindVertexArray(array);
        }
    }

    public void vertexAttribPointer(int index, int size, int type, boolean normalized, int stride, int offset) {
        GLES20.glVertexAttribPointer(index, size, type, normalized, stride, offset);
    }

    public void enableVertexAttribArray(int index) {
        GLES20.glEnableVertexAttribArray(index);
    }

    public void viewport(int x, int y, int width, int height) {
        GLES20.glViewport(x, y, width, height);
    }

    public void clearColor(float r, float g, float b, float a) {
        GLES20.glClearColor(r, g, b, a);
    }

    public void clear(int mask) {
        GLES20.glClear(mask);
    }

    public void drawArrays(int mode, int first, int count) {
        GLES20.glDrawArrays(mode, first, count);
    }

    public void readPixels(int x, int y, int width, int height, int format, int type, Buffer pixels) {
        GLES20.glReadPixels(x, y, width, height, format, type, pixels);
    }
}
