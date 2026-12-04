package glimb;

import java.nio.Buffer;

/** A 2D texture made by GLIMB. Clamped at the edges; LINEAR where the format allows, else NEAREST. */
public class GlimbTexture {

    private final Glimb glimb;
    private final int width, height;
    private final GlimbFormat format;
    private int id;
    private boolean linear;

    GlimbTexture(Glimb glimb, int width, int height, GlimbFormat format) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("texture size must be positive: " + width + "x" + height);
        }
        if (format == GlimbFormat.RGBA8UI && !glimb.hasIntegerTextures()) {
            throw new UnsupportedOperationException("RGBA8UI needs OpenGL ES 3.0 or desktop GL 3.3");
        }
        this.glimb = glimb;
        this.width = width;
        this.height = height;
        this.format = format;
        GL gl = glimb.gl();
        boolean began = glimb.enter();
        try {
        id = gl.genTexture();
        glimb.bindForEdit(id);
        linear = format.filterable;
        int filter = linear ? GLC.LINEAR : GLC.NEAREST;
        gl.texParameteri(GLC.TEXTURE_2D, GLC.TEXTURE_MIN_FILTER, filter);
        gl.texParameteri(GLC.TEXTURE_2D, GLC.TEXTURE_MAG_FILTER, filter);
        gl.texParameteri(GLC.TEXTURE_2D, GLC.TEXTURE_WRAP_S, GLC.CLAMP_TO_EDGE);
        gl.texParameteri(GLC.TEXTURE_2D, GLC.TEXTURE_WRAP_T, GLC.CLAMP_TO_EDGE);
        int internal = glimb.dialect() == Glimb.Dialect.ES100 ? GLC.RGBA : format.internalFormat;
        gl.texImage2D(GLC.TEXTURE_2D, 0, internal, width, height, format.format, format.uploadType, null);
        glimb.countCalls(6);
        int err = gl.getError();
        if (err != GLC.NO_ERROR) {
            throw new IllegalStateException("GLIMB: creating a " + format + " " + width + "x" + height + " texture failed, GL error 0x" + Integer.toHexString(err));
        }
        } finally {
            glimb.leave(began);
        }
    }

    /**
     * Fill the texture. RGBA8 / RGBA8UI: 4 bytes a texel (ByteBuffer); RGBA16F: 4 floats a texel
     * (FloatBuffer, the GPU converts to half floats). Rows bottom to top, as GL expects.
     */
    public void upload(Buffer pixels) {
        long expected = (long) width * height * format.uploadBytes;
        long given = (long) pixels.remaining() * (format == GlimbFormat.RGBA16F || format == GlimbFormat.RGBA32F || format == GlimbFormat.R16F ? 4 : 1);
        if (given != expected) {
            throw new IllegalArgumentException("upload needs " + expected + " bytes for " + format + " " + width + "x" + height + ", got " + given);
        }
        boolean began = glimb.enter();
        try {
            glimb.bindForEdit(id);
            int internal = glimb.dialect() == Glimb.Dialect.ES100 ? GLC.RGBA : format.internalFormat;
            glimb.gl().texImage2D(GLC.TEXTURE_2D, 0, internal, width, height, format.format, format.uploadType, pixels);
            glimb.countCalls(1);
        } finally {
            glimb.leave(began);
        }
    }

    /** NEAREST or LINEAR sampling (LINEAR is refused for formats that cannot filter). */
    public void setLinear(boolean on) {
        if (on && !format.filterable) {
            throw new IllegalArgumentException(format + " cannot be filtered; it must stay NEAREST");
        }
        if (on == linear) {
            return;
        }
        linear = on;
        boolean began = glimb.enter();
        try {
            glimb.bindForEdit(id);
            int filter = on ? GLC.LINEAR : GLC.NEAREST;
            glimb.gl().texParameteri(GLC.TEXTURE_2D, GLC.TEXTURE_MIN_FILTER, filter);
            glimb.gl().texParameteri(GLC.TEXTURE_2D, GLC.TEXTURE_MAG_FILTER, filter);
            glimb.countCalls(2);
        } finally {
            glimb.leave(began);
        }
    }

    public int id() {
        return id;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public GlimbFormat format() {
        return format;
    }

    public void dispose() {
        if (id != 0) {
            boolean began = glimb.enter();
            try {
                glimb.unbindTexture(id);
                glimb.gl().deleteTexture(id);
                id = 0;
            } finally {
                glimb.leave(began);
            }
        }
    }
}
