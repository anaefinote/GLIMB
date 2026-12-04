package com.glmb.compat.jogl;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.BitSet;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;

import com.glmb.backend.lwjgl.LwjglGraphicsBackend;

/**
 * JOGL's {@code GL} as GLGraphics sketches use it (renderer.gl / offscreen.gl), running on
 * GLIMB's OpenGL 3.3 core context. The calls a sketch makes go straight to the driver, except:
 *
 * <ul>
 *   <li><b>Immediate mode</b> (glBegin / glTexCoord2f / glVertex2f / glEnd) does not exist in a core
 *       context: GLIMB collects the vertices and draws them from one streaming vertex buffer as
 *       triangles (GL_QUADS, GL_TRIANGLES, GL_TRIANGLE_STRIP, GL_TRIANGLE_FAN). Position goes to
 *       attribute 0 and the texture coordinate to attribute 1 - where GLIMB's shader translation
 *       puts gl_Vertex and gl_MultiTexCoord0.</li>
 *   <li><b>Texture units</b> a sketch binds are remembered and released at endGL()/endDraw(), so
 *       GLIMB's own passes never sample a stale texture.</li>
 * </ul>
 * Calls GLIMB does not have yet simply are not here: the converter reports them by tab and line.
 */
public class GL {

    // ---- constants (OpenGL's values)
    public static final int GL_POINTS = 0x0000, GL_LINES = 0x0001, GL_LINE_LOOP = 0x0002, GL_LINE_STRIP = 0x0003,
            GL_TRIANGLES = 0x0004, GL_TRIANGLE_STRIP = 0x0005, GL_TRIANGLE_FAN = 0x0006, GL_QUADS = 0x0007,
            GL_QUAD_STRIP = 0x0008, GL_POLYGON = 0x0009;
    public static final int GL_TEXTURE_2D = 0x0DE1, GL_TEXTURE0 = 0x84C0, GL_TEXTURE1 = 0x84C1, GL_TEXTURE2 = 0x84C2,
            GL_TEXTURE3 = 0x84C3, GL_ACTIVE_TEXTURE = 0x84E0, GL_TEXTURE_BINDING_2D = 0x8069;
    public static final int GL_TEXTURE_MIN_FILTER = 0x2801, GL_TEXTURE_MAG_FILTER = 0x2800, GL_TEXTURE_WRAP_S = 0x2802,
            GL_TEXTURE_WRAP_T = 0x2803, GL_NEAREST = 0x2600, GL_LINEAR = 0x2601, GL_CLAMP_TO_EDGE = 0x812F,
            GL_REPEAT = 0x2901, GL_MIRRORED_REPEAT = 0x8370, GL_CLAMP = 0x812F;
    public static final int GL_RGB = 0x1907, GL_RGBA = 0x1908, GL_BGRA = 0x80E1, GL_ALPHA = 0x1906,
            GL_LUMINANCE = 0x1903, GL_RED = 0x1903, GL_UNSIGNED_BYTE = 0x1401, GL_FLOAT = 0x1406,
            GL_HALF_FLOAT_ARB = 0x140B, GL_UNSIGNED_INT = 0x1405, GL_INT = 0x1404;
    public static final int GL_PACK_ALIGNMENT = 0x0D05, GL_UNPACK_ALIGNMENT = 0x0CF5;
    public static final int GL_COLOR_BUFFER_BIT = 0x4000, GL_DEPTH_BUFFER_BIT = 0x0100, GL_STENCIL_BUFFER_BIT = 0x0400;
    public static final int GL_BLEND = 0x0BE2, GL_DEPTH_TEST = 0x0B71, GL_CULL_FACE = 0x0B44, GL_SCISSOR_TEST = 0x0C11,
            GL_STENCIL_TEST = 0x0B90, GL_DITHER = 0x0BD0, GL_MULTISAMPLE = 0x809D;
    public static final int GL_ZERO = 0, GL_ONE = 1, GL_SRC_ALPHA = 0x0302, GL_ONE_MINUS_SRC_ALPHA = 0x0303,
            GL_DST_ALPHA = 0x0304, GL_ONE_MINUS_DST_ALPHA = 0x0305, GL_SRC_COLOR = 0x0300, GL_DST_COLOR = 0x0306;
    public static final int GL_VIEWPORT = 0x0BA2, GL_NO_ERROR = 0, GL_VENDOR = 0x1F00, GL_RENDERER = 0x1F01,
            GL_VERSION = 0x1F02, GL_SHADING_LANGUAGE_VERSION = 0x8B8C, GL_MAX_TEXTURE_SIZE = 0x0D33;
    public static final int GL_FRAMEBUFFER_EXT = 0x8D40, GL_FRAMEBUFFER = 0x8D40;

    private final LwjglGraphicsBackend backend;

    // immediate mode
    private int mode = -1;
    private float u, v;
    private float[] verts = new float[4 * 64];
    private int count;
    private float[] tri = new float[4 * 96];
    private int vao, vbo;
    private FloatBuffer upload;

    // texture units the sketch bound (released at the end of its GL block)
    private final BitSet touchedUnits = new BitSet();
    private int activeUnit;

    public GL(LwjglGraphicsBackend backend) {
        this.backend = backend;
    }

    // ---------------------------------------------------------------- immediate mode

    public void glBegin(int mode) {
        if (this.mode != -1) {
            throw new IllegalStateException("glBegin inside glBegin");
        }
        this.mode = mode;
        count = 0;
    }

    public void glTexCoord2f(float s, float t) {
        u = s;
        v = t;
    }

    public void glVertex2f(float x, float y) {
        if ((count + 1) * 4 > verts.length) {
            verts = java.util.Arrays.copyOf(verts, verts.length * 2);
        }
        int o = count * 4;
        verts[o] = x;
        verts[o + 1] = y;
        verts[o + 2] = u;
        verts[o + 3] = v;
        count++;
    }

    /** z is dropped: GLIMB's translated pass-through shaders take 2D positions. */
    public void glVertex3f(float x, float y, float z) {
        glVertex2f(x, y);
    }

    public void glEnd() {
        int m = mode;
        mode = -1;
        int n = toTriangles(m);
        if (n == 0) {
            return;
        }
        if (vao == 0) {
            vao = GL30C.glGenVertexArrays();
            vbo = GL15C.glGenBuffers();
            GL30C.glBindVertexArray(vao);
            GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, vbo);
            GL20C.glVertexAttribPointer(0, 2, GL11C.GL_FLOAT, false, 16, 0);
            GL20C.glVertexAttribPointer(1, 2, GL11C.GL_FLOAT, false, 16, 8);
            GL20C.glEnableVertexAttribArray(0);
            GL20C.glEnableVertexAttribArray(1);
        } else {
            GL30C.glBindVertexArray(vao);
            GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, vbo);
        }
        if (upload == null || upload.capacity() < n * 4) {
            upload = BufferUtils.createFloatBuffer(Math.max(n * 4, 1024));
        }
        upload.clear();
        upload.put(tri, 0, n * 4).flip();
        GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, upload, GL15C.GL_STREAM_DRAW);
        GL11C.glDrawArrays(GL11C.GL_TRIANGLES, 0, n);
        GL30C.glBindVertexArray(0);
    }

    /** Converts the collected vertices of a primitive into a triangle list in tri; returns the vertex count. */
    private int toTriangles(int m) {
        int n = 0;
        switch (m) {
            case GL_TRIANGLES:
                for (int i = 0; i + 2 < count; i += 3) {
                    n = put(n, i, i + 1, i + 2);
                }
                break;
            case GL_QUADS:
                for (int i = 0; i + 3 < count; i += 4) {
                    n = put(n, i, i + 1, i + 2);
                    n = put(n, i, i + 2, i + 3);
                }
                break;
            case GL_TRIANGLE_STRIP:
            case GL_QUAD_STRIP:
                for (int i = 0; i + 2 < count; i++) {
                    n = (i % 2 == 0) ? put(n, i, i + 1, i + 2) : put(n, i + 1, i, i + 2);
                }
                break;
            case GL_TRIANGLE_FAN:
            case GL_POLYGON:
                for (int i = 1; i + 1 < count; i++) {
                    n = put(n, 0, i, i + 1);
                }
                break;
            default:
                throw new UnsupportedOperationException("glBegin(" + m + "): GLIMB draws triangles, quads, strips and fans");
        }
        return n;
    }

    private int put(int n, int a, int b, int c) {
        if ((n + 3) * 4 > tri.length) {
            tri = java.util.Arrays.copyOf(tri, tri.length * 2);
        }
        System.arraycopy(verts, a * 4, tri, n * 4, 4);
        System.arraycopy(verts, b * 4, tri, (n + 1) * 4, 4);
        System.arraycopy(verts, c * 4, tri, (n + 2) * 4, 4);
        return n + 3;
    }

    // ---------------------------------------------------------------- textures

    public void glActiveTexture(int unit) {
        activeUnit = unit - GL_TEXTURE0;
        GL13C.glActiveTexture(unit);
    }

    public void glBindTexture(int target, int texture) {
        GL11C.glBindTexture(target, texture);
        if (texture != 0) {
            touchedUnits.set(activeUnit);
            backend.noteExternalTextureUnit(activeUnit);
        }
    }

    public void glTexParameteri(int target, int pname, int param) {
        GL11C.glTexParameteri(target, pname, param);
    }

    public void glTexParameterf(int target, int pname, float param) {
        GL11C.glTexParameterf(target, pname, param);
    }

    // ---------------------------------------------------------------- state

    public void glEnable(int cap) {
        GL11C.glEnable(cap);
    }

    public void glDisable(int cap) {
        GL11C.glDisable(cap);
    }

    public boolean glIsEnabled(int cap) {
        return GL11C.glIsEnabled(cap);
    }

    public void glBlendFunc(int src, int dst) {
        GL11C.glBlendFunc(src, dst);
    }

    public void glViewport(int x, int y, int w, int h) {
        GL11C.glViewport(x, y, w, h);
    }

    public void glClearColor(float r, float g, float b, float a) {
        GL11C.glClearColor(r, g, b, a);
    }

    public void glClear(int mask) {
        GL11C.glClear(mask);
    }

    public void glFinish() {
        GL11C.glFinish();
    }

    public void glFlush() {
        GL11C.glFlush();
    }

    public int glGetError() {
        return GL11C.glGetError();
    }

    public String glGetString(int name) {
        return GL11C.glGetString(name);
    }

    public void glGetIntegerv(int pname, int[] params, int offset) {
        int[] one = new int[16];
        GL11C.glGetIntegerv(pname, one);
        System.arraycopy(one, 0, params, offset, Math.min(params.length - offset, pname == GL_VIEWPORT ? 4 : 1));
    }

    public void glGetIntegerv(int pname, IntBuffer params) {
        GL11C.glGetIntegerv(pname, params);
    }

    public void glPixelStorei(int pname, int param) {
        GL11C.glPixelStorei(pname, param);
    }

    /** Reads from the framebuffer being drawn (the screen layer inside beginGL, an offscreen inside beginDraw). */
    public void glReadPixels(int x, int y, int w, int h, int format, int type, Buffer pixels) {
        if (pixels instanceof ByteBuffer b) {
            GL11C.glReadPixels(x, y, w, h, format, type, b);
        } else if (pixels instanceof FloatBuffer f) {
            GL11C.glReadPixels(x, y, w, h, format, type, f);
        } else if (pixels instanceof IntBuffer i) {
            GL11C.glReadPixels(x, y, w, h, format, type, i);
        } else {
            throw new UnsupportedOperationException("glReadPixels into " + pixels.getClass().getSimpleName());
        }
    }

    // ---------------------------------------------------------------- GLIMB bookkeeping (not JOGL)

    /** Called at endGL()/endDraw(): release the texture units the sketch bound, back to unit 0, tell GLIMB raw GL ran. */
    public void endBlock() {
        if (mode != -1) {
            mode = -1;                                       // a glBegin without glEnd: drop it
        }
        for (int unit = touchedUnits.nextSetBit(0); unit >= 0; unit = touchedUnits.nextSetBit(unit + 1)) {
            GL13C.glActiveTexture(GL_TEXTURE0 + unit);
            GL11C.glBindTexture(GL_TEXTURE_2D, 0);
        }
        touchedUnits.clear();
        GL13C.glActiveTexture(GL_TEXTURE0);
        activeUnit = 0;
        backend.externalStateChanged();
    }

    /** Free GLIMB's immediate-mode buffers. */
    public void dispose() {
        if (vao != 0) {
            GL30C.glDeleteVertexArrays(vao);
            GL15C.glDeleteBuffers(vbo);
            vao = vbo = 0;
        }
    }
}
