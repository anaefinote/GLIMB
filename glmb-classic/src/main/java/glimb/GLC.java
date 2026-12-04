package glimb;

/** The OpenGL / OpenGL ES enum values GLIMB classic uses (identical on every platform). */
public final class GLC {

    private GLC() {
    }

    public static final int NO_ERROR = 0;
    public static final int VENDOR = 0x1F00;
    public static final int RENDERER = 0x1F01;
    public static final int VERSION = 0x1F02;
    public static final int EXTENSIONS = 0x1F03;
    public static final int SHADING_LANGUAGE_VERSION = 0x8B8C;

    public static final int BLEND = 0x0BE2;
    public static final int DEPTH_TEST = 0x0B71;
    public static final int STENCIL_TEST = 0x0B90;
    public static final int SCISSOR_TEST = 0x0C11;
    public static final int CULL_FACE = 0x0B44;

    public static final int VIEWPORT = 0x0BA2;
    public static final int CURRENT_PROGRAM = 0x8B8D;
    public static final int ACTIVE_TEXTURE = 0x84E0;
    public static final int TEXTURE_BINDING_2D = 0x8069;
    public static final int FRAMEBUFFER_BINDING = 0x8CA6;
    public static final int ARRAY_BUFFER_BINDING = 0x8894;
    public static final int VERTEX_ARRAY_BINDING = 0x85B5;
    public static final int MAX_COMBINED_TEXTURE_IMAGE_UNITS = 0x8B4D;

    public static final int VERTEX_SHADER = 0x8B31;
    public static final int FRAGMENT_SHADER = 0x8B30;
    public static final int COMPILE_STATUS = 0x8B81;
    public static final int LINK_STATUS = 0x8B82;

    public static final int TEXTURE_2D = 0x0DE1;
    public static final int TEXTURE0 = 0x84C0;
    public static final int TEXTURE_MIN_FILTER = 0x2801;
    public static final int TEXTURE_MAG_FILTER = 0x2800;
    public static final int TEXTURE_WRAP_S = 0x2802;
    public static final int TEXTURE_WRAP_T = 0x2803;
    public static final int NEAREST = 0x2600;
    public static final int LINEAR = 0x2601;
    public static final int CLAMP_TO_EDGE = 0x812F;

    public static final int RGBA = 0x1908;
    public static final int RGBA_INTEGER = 0x8D99;
    public static final int RGBA8 = 0x8058;
    public static final int RGBA16F = 0x881A;
    public static final int RGBA8UI = 0x8D7C;
    public static final int UNSIGNED_BYTE = 0x1401;
    public static final int FLOAT = 0x1406;
    public static final int HALF_FLOAT = 0x140B;

    public static final int FRAMEBUFFER = 0x8D40;
    public static final int COLOR_ATTACHMENT0 = 0x8CE0;
    public static final int FRAMEBUFFER_COMPLETE = 0x8CD5;

    public static final int ARRAY_BUFFER = 0x8892;
    public static final int STATIC_DRAW = 0x88E4;
    public static final int TRIANGLES = 0x0004;
    public static final int COLOR_BUFFER_BIT = 0x4000;
}
