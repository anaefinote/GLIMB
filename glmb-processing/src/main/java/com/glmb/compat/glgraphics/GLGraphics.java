package com.glmb.compat.glgraphics;

import java.util.ArrayDeque;
import java.util.Deque;

import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;

import com.glmb.backend.lwjgl.LwjglGraphicsBackend;
import com.glmb.compat.jogl.GL;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.processing.PGraphics;
import com.glmb.processing.PSketch;

/**
 * GLGraphics' renderer on GLIMB: {@code renderer = (GLGraphics) g;} then
 * {@code renderer.beginGL(); GL gl = renderer.gl; ... renderer.endGL();}.
 *
 * Between beginGL and endGL, raw GL draws into GLIMB's <b>screen layer</b>: a sketch-sized RGBA8
 * framebuffer (what glReadPixels reads). GLIMB composes the sketch's 2D drawing and images on its
 * own page; to show GL output on screen, draw it into a GLGraphicsOffScreen and image() its texture,
 * as Camcorder Previz does.
 */
public class GLGraphics extends PGraphics {

    /** JOGL's GL, as GLGraphics sketches use it. */
    public final GL gl;

    private final LwjglGraphicsBackend backend;
    private RenderTarget screen;
    private final Deque<int[]> targets = new ArrayDeque<>();      // {framebuffer, width, height}
    private int depth;

    public GLGraphics(PSketch parent) {
        super(parent);
        backend = parent.glimbBackend();
        gl = new GL(backend);
    }

    LwjglGraphicsBackend backend() {
        return backend;
    }

    public void beginGL() {
        int w = Math.max(1, parent.width), h = Math.max(1, parent.height);
        if (screen == null || screen.getDescriptor().getWidth() != w || screen.getDescriptor().getHeight() != h) {
            if (screen != null) {
                screen.close();
            }
            screen = backend.createRenderTarget(new RenderTargetDescriptor(w, h, TextureFormat.RGBA8));
        }
        push(backend.glFramebufferName(screen), w, h);
    }

    public void endGL() {
        pop();
    }

    /** Make a framebuffer current for the sketch's GL calls (GLIMB keeps the stack; no glGet). */
    void push(int framebuffer, int w, int h) {
        targets.push(new int[] { framebuffer, w, h });
        depth++;
        GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, framebuffer);
        GL11C.glViewport(0, 0, w, h);
    }

    void pop() {
        if (targets.isEmpty()) {
            throw new IllegalStateException("endGL()/endDraw() without beginGL()/beginDraw()");
        }
        targets.pop();
        depth--;
        gl.endBlock();
        int[] prev = targets.peek();
        if (prev != null) {
            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, prev[0]);
            GL11C.glViewport(0, 0, prev[1], prev[2]);
        } else {
            GL30C.glBindFramebuffer(GL30C.GL_FRAMEBUFFER, 0);
        }
    }

    /** The screen layer's contents as a texture (what beginGL drew). */
    public GLTexture getScreenTexture() {
        return screen == null ? null : new GLTexture(backend, screen.getColorTexture());
    }

    /** The GLGraphics renderer of a sketch (the sketch must use size(w, h, GLConstants.GLGRAPHICS)). */
    static GLGraphics of(PSketch parent) {
        if (parent.g instanceof GLGraphics gg) {
            return gg;
        }
        throw new IllegalStateException("GLGraphics objects need size(w, h, GLConstants.GLGRAPHICS) first");
    }
}
