package com.glmb.compat.glgraphics;

import com.glmb.backend.lwjgl.LwjglGraphicsBackend;
import com.glmb.core.Texture;
import com.glmb.processing.PImage;

/** A texture on the GPU (GLGraphics' GLTexture is a PImage, so image(tex, ...) draws it). */
public class GLTexture extends PImage {

    private final LwjglGraphicsBackend backend;
    private final Texture texture;

    GLTexture(LwjglGraphicsBackend backend, Texture texture) {
        this.backend = backend;
        this.texture = texture;
        this.width = texture.getDescriptor().getWidth();
        this.height = texture.getDescriptor().getHeight();
        this.format = com.glmb.processing.PSketch.ARGB;
    }

    /** The OpenGL texture name (for gl.glBindTexture). */
    public int getTextureID() {
        return backend.glTextureName(texture);
    }

    public int getTextureTarget() {
        return com.glmb.compat.jogl.GL.GL_TEXTURE_2D;
    }

    /** Already on the GPU: drawn as it is, never uploaded from pixels. */
    @Override
    public Texture gpuTexture(LwjglGraphicsBackend b) {
        return texture;
    }

    public Texture glimbTexture() {
        return texture;
    }
}
