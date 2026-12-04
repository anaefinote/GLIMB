package com.glmb.compat.glgraphics;

import com.glmb.compat.jogl.GL;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.processing.PSketch;

/**
 * GLGraphics' offscreen buffer on GLIMB: a GLIMB render target. {@code beginDraw()} makes it the
 * target of the sketch's GL calls ({@code buf.gl}), {@code endDraw()} puts the previous one back,
 * {@code getTexture()} is its colour texture. GLConstants.FLOAT buffers are RGBA16F, others RGBA8.
 */
public class GLGraphicsOffScreen {

    public final GL gl;
    public final int width, height;

    private final GLGraphics renderer;
    private final RenderTarget target;
    private GLTexture texture;

    public GLGraphicsOffScreen(PSketch parent, int w, int h) {
        this(parent, w, h, new GLTextureParameters());
    }

    public GLGraphicsOffScreen(PSketch parent, int w, int h, boolean multisample) {
        this(parent, w, h, new GLTextureParameters());
    }

    public GLGraphicsOffScreen(PSketch parent, int w, int h, boolean multisample, int samples) {
        this(parent, w, h, new GLTextureParameters());
    }

    public GLGraphicsOffScreen(PSketch parent, int w, int h, GLTextureParameters params) {
        renderer = GLGraphics.of(parent);
        gl = renderer.gl;
        width = w;
        height = h;
        TextureFormat f = params != null && params.format == GLConstants.FLOAT ? TextureFormat.RGBA16F
                : params != null && params.format == GLConstants.DOUBLE ? TextureFormat.RGBA32F : TextureFormat.RGBA8;
        target = renderer.backend().createRenderTarget(new RenderTargetDescriptor(w, h, f));
    }

    public void beginDraw() {
        renderer.push(renderer.backend().glFramebufferName(target), width, height);
    }

    public void endDraw() {
        renderer.pop();
    }

    public GLTexture getTexture() {
        if (texture == null) {
            texture = new GLTexture(renderer.backend(), target.getColorTexture());
        }
        return texture;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    /** GLIMB's render target behind this buffer. */
    public RenderTarget glimbTarget() {
        return target;
    }

    public void delete() {
        target.close();
    }
}
