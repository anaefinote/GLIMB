package glimb;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Something GLIMB draws into: a framebuffer with one colour texture. */
public class GlimbTarget {

    private final Glimb glimb;
    private final GlimbTexture texture;
    private int framebuffer;

    GlimbTarget(Glimb glimb, int width, int height, GlimbFormat format) {
        if (format == GlimbFormat.RGBA32F && !glimb.canRenderToFloat32()) {
            throw new UnsupportedOperationException("This GPU cannot render into RGBA32F (" + glimb.version() + ")");
        }
        if ((format == GlimbFormat.RGBA16F || format == GlimbFormat.R16F) && !glimb.canRenderToHalfFloat()) {
            throw new UnsupportedOperationException("This GPU cannot render into RGBA16F (" + glimb.version()
                    + "); use RGBA8 with RxGxBxA packing instead");
        }
        this.glimb = glimb;
        texture = new GlimbTexture(glimb, width, height, format);
        GL gl = glimb.gl();
        boolean began = glimb.enter();
        try {
        framebuffer = gl.genFramebuffer();
        glimb.bindFramebuffer(framebuffer);
        gl.framebufferTexture2D(GLC.FRAMEBUFFER, GLC.COLOR_ATTACHMENT0, GLC.TEXTURE_2D, texture.id(), 0);
        int status = gl.checkFramebufferStatus(GLC.FRAMEBUFFER);
        glimb.countCalls(3);
        if (status != GLC.FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("GLIMB: " + format + " " + width + "x" + height
                    + " render target is incomplete (status 0x" + Integer.toHexString(status) + ") on " + glimb.version());
        }
        } finally {
            glimb.leave(began);
        }
    }

    public GlimbTexture texture() {
        return texture;
    }

    public int framebuffer() {
        return framebuffer;
    }

    public int width() {
        return texture.width();
    }

    public int height() {
        return texture.height();
    }

    /** Read an RGBA8 target back: 4 bytes a texel, rows bottom to top. Slow (waits for the GPU): for tests and saving. */
    public ByteBuffer readRGBA8() {
        if (texture.format() != GlimbFormat.RGBA8) {
            throw new UnsupportedOperationException("readRGBA8 reads RGBA8 targets; this one is " + texture.format());
        }
        ByteBuffer out = ByteBuffer.allocateDirect(width() * height() * 4).order(ByteOrder.nativeOrder());
        boolean began = glimb.enter();
        try {
            glimb.bindFramebuffer(framebuffer);
            glimb.gl().readPixels(0, 0, width(), height(), GLC.RGBA, GLC.UNSIGNED_BYTE, out);
            glimb.countCalls(1);
        } finally {
            glimb.leave(began);
        }
        return out;
    }

    /** Read a float target (RGBA16F, RGBA32F, R16F) back as 4 floats a texel, rows bottom to top. Slow (waits for the GPU): for tests and baking. */
    public java.nio.FloatBuffer readFloat() {
        if (texture.format() != GlimbFormat.RGBA16F && texture.format() != GlimbFormat.RGBA32F && texture.format() != GlimbFormat.R16F) {
            throw new UnsupportedOperationException("readFloat reads float targets; this one is " + texture.format());
        }
        java.nio.FloatBuffer out = ByteBuffer.allocateDirect(width() * height() * 16).order(ByteOrder.nativeOrder()).asFloatBuffer();
        boolean began = glimb.enter();
        try {
            glimb.bindFramebuffer(framebuffer);
            glimb.gl().readPixels(0, 0, width(), height(), GLC.RGBA, GLC.FLOAT, out);
            glimb.countCalls(1);
        } finally {
            glimb.leave(began);
        }
        return out;
    }

    public void dispose() {
        if (framebuffer != 0) {
            boolean began = glimb.enter();
            try {
                glimb.gl().deleteFramebuffer(framebuffer);
                framebuffer = 0;
                texture.dispose();
            } finally {
                glimb.leave(began);
            }
        }
    }
}
