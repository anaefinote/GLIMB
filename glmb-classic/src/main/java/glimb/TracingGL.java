package glimb;

import java.nio.Buffer;
import java.nio.FloatBuffer;

/**
 * A GL adapter that checks glGetError after every call and reports the first failing call by
 * name, with its arguments (enums in hex). Turn it on with {@link Glimb#traceErrors(boolean)}
 * before creating the Glimb. Slow (a glGetError per call): for finding a driver problem, not
 * for normal use.
 */
public final class TracingGL implements GL {

    private final GL gl;
    private int reported;
    private static final int MAX_REPORTS = 10;

    public TracingGL(GL gl) {
        this.gl = gl;
    }

    /** Reports an error that was already pending before GLIMB ran (the host made it). */
    public void checkHost(String where) {
        int e = gl.getError();
        if (e != 0) {
            report("before GLIMB " + where + " (the error came from the sketch or Processing, not GLIMB)", e);
        }
    }

    private void report(String what, int e) {
        if (reported++ < MAX_REPORTS) {
            System.out.println("GLIMB GL error 0x" + Integer.toHexString(e) + " (" + name(e) + ") " + what);
        }
    }

    private static String name(int e) {
        switch (e) {
            case 0x0500: return "INVALID_ENUM";
            case 0x0501: return "INVALID_VALUE";
            case 0x0502: return "INVALID_OPERATION";
            case 0x0505: return "OUT_OF_MEMORY";
            case 0x0506: return "INVALID_FRAMEBUFFER_OPERATION";
            default: return "?";
        }
    }

    private void check(String call) {
        int e = gl.getError();
        if (e != 0) {
            report("after " + call, e);
        }
    }

    private static String h(int v) {
        return v > 255 || v < 0 ? "0x" + Integer.toHexString(v) : String.valueOf(v);
    }

    public String getString(int name) {
        String r = gl.getString(name);
        check("getString(" + h(name) + ")");
        return r;
    }

    public int getInteger(int pname) {
        int r = gl.getInteger(pname);
        check("getInteger(" + h(pname) + ")");
        return r;
    }

    public void getIntegerv(int pname, int[] out) {
        gl.getIntegerv(pname, out);
        check("getIntegerv(" + h(pname) + ", " + "out" + ")");
    }

    public boolean isEnabled(int cap) {
        boolean r = gl.isEnabled(cap);
        check("isEnabled(" + h(cap) + ")");
        return r;
    }

    public void enable(int cap) {
        gl.enable(cap);
        check("enable(" + h(cap) + ")");
    }

    public void disable(int cap) {
        gl.disable(cap);
        check("disable(" + h(cap) + ")");
    }

    public int getError() {
        return gl.getError();
    }

    public void finish() {
        gl.finish();
        check("finish()");
    }

    public int createShader(int type) {
        int r = gl.createShader(type);
        check("createShader(" + h(type) + ")");
        return r;
    }

    public void shaderSource(int shader, String source) {
        gl.shaderSource(shader, source);
        check("shaderSource(" + h(shader) + ", " + "\"" + (source == null ? "" : source.length() > 40 ? source.substring(0, 40) + "..." : source) + "\"" + ")");
    }

    public void compileShader(int shader) {
        gl.compileShader(shader);
        check("compileShader(" + h(shader) + ")");
    }

    public int getShaderi(int shader, int pname) {
        int r = gl.getShaderi(shader, pname);
        check("getShaderi(" + h(shader) + ", " + h(pname) + ")");
        return r;
    }

    public String getShaderInfoLog(int shader) {
        String r = gl.getShaderInfoLog(shader);
        check("getShaderInfoLog(" + h(shader) + ")");
        return r;
    }

    public void deleteShader(int shader) {
        gl.deleteShader(shader);
        check("deleteShader(" + h(shader) + ")");
    }

    public int createProgram() {
        int r = gl.createProgram();
        check("createProgram()");
        return r;
    }

    public void attachShader(int program, int shader) {
        gl.attachShader(program, shader);
        check("attachShader(" + h(program) + ", " + h(shader) + ")");
    }

    public void bindAttribLocation(int program, int index, String name) {
        gl.bindAttribLocation(program, index, name);
        check("bindAttribLocation(" + h(program) + ", " + h(index) + ", " + "\"" + (name == null ? "" : name.length() > 40 ? name.substring(0, 40) + "..." : name) + "\"" + ")");
    }

    public void linkProgram(int program) {
        gl.linkProgram(program);
        check("linkProgram(" + h(program) + ")");
    }

    public int getProgrami(int program, int pname) {
        int r = gl.getProgrami(program, pname);
        check("getProgrami(" + h(program) + ", " + h(pname) + ")");
        return r;
    }

    public String getProgramInfoLog(int program) {
        String r = gl.getProgramInfoLog(program);
        check("getProgramInfoLog(" + h(program) + ")");
        return r;
    }

    public void useProgram(int program) {
        gl.useProgram(program);
        check("useProgram(" + h(program) + ")");
    }

    public void deleteProgram(int program) {
        gl.deleteProgram(program);
        check("deleteProgram(" + h(program) + ")");
    }

    public int getUniformLocation(int program, String name) {
        int r = gl.getUniformLocation(program, name);
        check("getUniformLocation(" + h(program) + ", " + "\"" + (name == null ? "" : name.length() > 40 ? name.substring(0, 40) + "..." : name) + "\"" + ")");
        return r;
    }

    public void uniform1i(int location, int x) {
        gl.uniform1i(location, x);
        check("uniform1i(" + h(location) + ", " + h(x) + ")");
    }

    public void uniform1f(int location, float x) {
        gl.uniform1f(location, x);
        check("uniform1f(" + h(location) + ", " + String.valueOf(x) + ")");
    }

    public void uniform2f(int location, float x, float y) {
        gl.uniform2f(location, x, y);
        check("uniform2f(" + h(location) + ", " + String.valueOf(x) + ", " + String.valueOf(y) + ")");
    }

    public void uniform3f(int location, float x, float y, float z) {
        gl.uniform3f(location, x, y, z);
        check("uniform3f(" + h(location) + ", " + String.valueOf(x) + ", " + String.valueOf(y) + ", " + String.valueOf(z) + ")");
    }

    public void uniform4f(int location, float x, float y, float z, float w) {
        gl.uniform4f(location, x, y, z, w);
        check("uniform4f(" + h(location) + ", " + String.valueOf(x) + ", " + String.valueOf(y) + ", " + String.valueOf(z) + ", " + String.valueOf(w) + ")");
    }

    public int genTexture() {
        int r = gl.genTexture();
        check("genTexture()");
        return r;
    }

    public void deleteTexture(int texture) {
        gl.deleteTexture(texture);
        check("deleteTexture(" + h(texture) + ")");
    }

    public void activeTexture(int unit) {
        gl.activeTexture(unit);
        check("activeTexture(" + h(unit) + ")");
    }

    public void bindTexture(int target, int texture) {
        gl.bindTexture(target, texture);
        check("bindTexture(" + h(target) + ", " + h(texture) + ")");
    }

    public void texParameteri(int target, int pname, int value) {
        gl.texParameteri(target, pname, value);
        check("texParameteri(" + h(target) + ", " + h(pname) + ", " + h(value) + ")");
    }

    public void texImage2D(int target, int level, int internalFormat, int width, int height, int format, int type, Buffer pixels) {
        gl.texImage2D(target, level, internalFormat, width, height, format, type, pixels);
        check("texImage2D(" + h(target) + ", " + h(level) + ", " + h(internalFormat) + ", " + h(width) + ", " + h(height) + ", " + h(format) + ", " + h(type) + ", " + "pixels" + ")");
    }

    public int genFramebuffer() {
        int r = gl.genFramebuffer();
        check("genFramebuffer()");
        return r;
    }

    public void deleteFramebuffer(int framebuffer) {
        gl.deleteFramebuffer(framebuffer);
        check("deleteFramebuffer(" + h(framebuffer) + ")");
    }

    public void bindFramebuffer(int target, int framebuffer) {
        gl.bindFramebuffer(target, framebuffer);
        check("bindFramebuffer(" + h(target) + ", " + h(framebuffer) + ")");
    }

    public void framebufferTexture2D(int target, int attachment, int texTarget, int texture, int level) {
        gl.framebufferTexture2D(target, attachment, texTarget, texture, level);
        check("framebufferTexture2D(" + h(target) + ", " + h(attachment) + ", " + h(texTarget) + ", " + h(texture) + ", " + h(level) + ")");
    }

    public int checkFramebufferStatus(int target) {
        int r = gl.checkFramebufferStatus(target);
        check("checkFramebufferStatus(" + h(target) + ")");
        return r;
    }

    public int genBuffer() {
        int r = gl.genBuffer();
        check("genBuffer()");
        return r;
    }

    public void deleteBuffer(int buffer) {
        gl.deleteBuffer(buffer);
        check("deleteBuffer(" + h(buffer) + ")");
    }

    public void bindBuffer(int target, int buffer) {
        gl.bindBuffer(target, buffer);
        check("bindBuffer(" + h(target) + ", " + h(buffer) + ")");
    }

    public void bufferData(int target, FloatBuffer data, int usage) {
        gl.bufferData(target, data, usage);
        check("bufferData(" + h(target) + ", " + "data" + ", " + h(usage) + ")");
    }

    public int genVertexArray() {
        int r = gl.genVertexArray();
        check("genVertexArray()");
        return r;
    }

    public void deleteVertexArray(int array) {
        gl.deleteVertexArray(array);
        check("deleteVertexArray(" + h(array) + ")");
    }

    public void bindVertexArray(int array) {
        gl.bindVertexArray(array);
        check("bindVertexArray(" + h(array) + ")");
    }

    public void vertexAttribPointer(int index, int size, int type, boolean normalized, int stride, int offset) {
        gl.vertexAttribPointer(index, size, type, normalized, stride, offset);
        check("vertexAttribPointer(" + h(index) + ", " + h(size) + ", " + h(type) + ", " + String.valueOf(normalized) + ", " + h(stride) + ", " + h(offset) + ")");
    }

    public void enableVertexAttribArray(int index) {
        gl.enableVertexAttribArray(index);
        check("enableVertexAttribArray(" + h(index) + ")");
    }

    public void viewport(int x, int y, int width, int height) {
        gl.viewport(x, y, width, height);
        check("viewport(" + h(x) + ", " + h(y) + ", " + h(width) + ", " + h(height) + ")");
    }

    public void clearColor(float r, float g, float b, float a) {
        gl.clearColor(r, g, b, a);
        check("clearColor(" + String.valueOf(r) + ", " + String.valueOf(g) + ", " + String.valueOf(b) + ", " + String.valueOf(a) + ")");
    }

    public void clear(int mask) {
        gl.clear(mask);
        check("clear(" + h(mask) + ")");
    }

    public void drawArrays(int mode, int first, int count) {
        gl.drawArrays(mode, first, count);
        check("drawArrays(" + h(mode) + ", " + h(first) + ", " + h(count) + ")");
    }

    public void readPixels(int x, int y, int width, int height, int format, int type, Buffer pixels) {
        gl.readPixels(x, y, width, height, format, type, pixels);
        check("readPixels(" + h(x) + ", " + h(y) + ", " + h(width) + ", " + h(height) + ", " + h(format) + ", " + h(type) + ", " + "pixels" + ")");
    }

}
