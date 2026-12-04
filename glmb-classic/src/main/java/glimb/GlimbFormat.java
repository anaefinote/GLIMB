package glimb;

/** Texture formats GLIMB classic creates. */
public enum GlimbFormat {

    /** 8-bit RGBA, filterable. 4 bytes a texel. Works everywhere (also holds float-maths RxGxBxA). */
    RGBA8(GLC.RGBA8, GLC.RGBA, GLC.UNSIGNED_BYTE, 4, true),

    /** Half-float RGBA, filterable. 8 bytes a texel. Rendering into it needs desktop GL or a float colour-buffer extension on ES. */
    RGBA16F(GLC.RGBA16F, GLC.RGBA, GLC.FLOAT, 16, true),

    /** Full float RGBA, 16 bytes a texel: exact accumulation (merging). Rendering into it needs desktop GL or EXT_color_buffer_float on ES. */
    RGBA32F(0x8814, GLC.RGBA, GLC.FLOAT, 16, true),

    /** One half float (red), 2 bytes a texel: e.g. Previz's frost radius beside packed colour. Rendering needs a float colour-buffer extension on ES. */
    R16F(0x822D, 0x1903, GLC.FLOAT, 4, true),

    /** Four 8-bit unsigned integers, read through a usampler2D: integer RxGxBxA. 4 bytes a texel. NEAREST only. ES 3.0 / GL 3.3. */
    RGBA8UI(GLC.RGBA8UI, GLC.RGBA_INTEGER, GLC.UNSIGNED_BYTE, 4, false);

    final int internalFormat;
    final int format;
    /** The type uploads use (RGBA16F is uploaded from 32-bit floats; the GPU converts). */
    final int uploadType;
    /** Bytes per texel of an upload. */
    final int uploadBytes;
    final boolean filterable;

    GlimbFormat(int internalFormat, int format, int uploadType, int uploadBytes, boolean filterable) {
        this.internalFormat = internalFormat;
        this.format = format;
        this.uploadType = uploadType;
        this.uploadBytes = uploadBytes;
        this.filterable = filterable;
    }

    public boolean isFilterable() {
        return filterable;
    }
}
