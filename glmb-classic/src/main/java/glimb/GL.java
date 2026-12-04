package glimb;

import java.nio.Buffer;
import java.nio.FloatBuffer;

/**
 * The only GL calls GLIMB classic makes. Each host implements it once:
 * Android (android.opengl.GLES30, see glimb.android.AndroidGL), LWJGL for the tests, JOGL for
 * Processing 1.5.1. Java 7: no default methods, so every adapter implements every call.
 *
 * Names follow OpenGL with the "gl" prefix dropped; gen/delete work on one object at a time.
 */
public interface GL {

    String getString(int name);

    int getInteger(int pname);

    void getIntegerv(int pname, int[] out);

    boolean isEnabled(int cap);

    void enable(int cap);

    void disable(int cap);

    int getError();

    void finish();

    // shaders and programs

    int createShader(int type);

    void shaderSource(int shader, String source);

    void compileShader(int shader);

    int getShaderi(int shader, int pname);

    String getShaderInfoLog(int shader);

    void deleteShader(int shader);

    int createProgram();

    void attachShader(int program, int shader);

    void bindAttribLocation(int program, int index, String name);

    void linkProgram(int program);

    int getProgrami(int program, int pname);

    String getProgramInfoLog(int program);

    void useProgram(int program);

    void deleteProgram(int program);

    int getUniformLocation(int program, String name);

    void uniform1i(int location, int x);

    void uniform1f(int location, float x);

    void uniform2f(int location, float x, float y);

    void uniform3f(int location, float x, float y, float z);

    void uniform4f(int location, float x, float y, float z, float w);

    // textures

    int genTexture();

    void deleteTexture(int texture);

    void activeTexture(int unit);

    void bindTexture(int target, int texture);

    void texParameteri(int target, int pname, int value);

    /** pixels may be null to allocate only. */
    void texImage2D(int target, int level, int internalFormat, int width, int height,
                    int format, int type, Buffer pixels);

    // framebuffers

    int genFramebuffer();

    void deleteFramebuffer(int framebuffer);

    void bindFramebuffer(int target, int framebuffer);

    void framebufferTexture2D(int target, int attachment, int texTarget, int texture, int level);

    int checkFramebufferStatus(int target);

    // geometry

    int genBuffer();

    void deleteBuffer(int buffer);

    void bindBuffer(int target, int buffer);

    void bufferData(int target, FloatBuffer data, int usage);

    /** 0 when the context has no vertex array objects (OpenGL ES 2.0). */
    int genVertexArray();

    void deleteVertexArray(int array);

    void bindVertexArray(int array);

    void vertexAttribPointer(int index, int size, int type, boolean normalized, int stride, int offset);

    void enableVertexAttribArray(int index);

    void viewport(int x, int y, int width, int height);

    void clearColor(float r, float g, float b, float a);

    void clear(int mask);

    void drawArrays(int mode, int first, int count);

    void readPixels(int x, int y, int width, int height, int format, int type, Buffer pixels);
}
