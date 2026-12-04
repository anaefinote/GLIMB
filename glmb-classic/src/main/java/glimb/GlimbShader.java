package glimb;

import java.util.HashMap;

/**
 * A shader program. Uniform locations are looked up once per name and cached; setting a uniform
 * is then one GL call (GLIMB's uniform path). Attribute 0 is aPosition, 1 is aTexCoord.
 */
public class GlimbShader {

    private final Glimb glimb;
    private int program;
    private final HashMap<String, Integer> locations = new HashMap<String, Integer>();

    GlimbShader(Glimb glimb, String vertexSource, String fragmentSource) {
        this.glimb = glimb;
        GL gl = glimb.gl();
        int vs = compile(gl, GLC.VERTEX_SHADER, vertexSource);
        int fs = compile(gl, GLC.FRAGMENT_SHADER, fragmentSource);
        program = gl.createProgram();
        gl.attachShader(program, vs);
        gl.attachShader(program, fs);
        gl.bindAttribLocation(program, 0, "aPosition");
        gl.bindAttribLocation(program, 1, "aTexCoord");
        gl.linkProgram(program);
        boolean ok = gl.getProgrami(program, GLC.LINK_STATUS) != 0;
        String log = ok ? null : gl.getProgramInfoLog(program);
        gl.deleteShader(vs);
        gl.deleteShader(fs);
        glimb.countCalls(9);
        if (!ok) {
            gl.deleteProgram(program);
            program = 0;
            throw new IllegalStateException("GLIMB shader link failed:\n" + log);
        }
    }

    private static int compile(GL gl, int type, String source) {
        int s = gl.createShader(type);
        gl.shaderSource(s, source);
        gl.compileShader(s);
        if (gl.getShaderi(s, GLC.COMPILE_STATUS) == 0) {
            String log = gl.getShaderInfoLog(s);
            gl.deleteShader(s);
            throw new IllegalStateException("GLIMB " + (type == GLC.VERTEX_SHADER ? "vertex" : "fragment")
                    + " shader failed to compile:\n" + log + "\n--- source ---\n" + numbered(source));
        }
        return s;
    }

    private static String numbered(String src) {
        StringBuilder b = new StringBuilder();
        String[] lines = src.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            b.append(i + 1).append(": ").append(lines[i]).append('\n');
        }
        return b.toString();
    }

    public int program() {
        return program;
    }

    /** True if the shader has an active uniform of that name. */
    public boolean has(String name) {
        return location(name) >= 0;
    }

    private int location(String name) {
        Integer loc = locations.get(name);
        if (loc == null) {
            loc = glimb.gl().getUniformLocation(program, name);
            glimb.countCalls(1);
            locations.put(name, loc);
        }
        return loc;
    }

    private int use(String name) {
        glimb.useProgram(program);
        return location(name);
    }

    // Uniforms the shader does not have (or the compiler removed) are ignored, like GLGraphics.

    public GlimbShader set(String name, int x) {
        boolean began = glimb.enter();
        try {
            int l = use(name);
            if (l >= 0) {
                glimb.gl().uniform1i(l, x);
                glimb.countCalls(1);
            }
        } finally {
            glimb.leave(began);
        }
        return this;
    }

    public GlimbShader set(String name, float x) {
        boolean began = glimb.enter();
        try {
            int l = use(name);
            if (l >= 0) {
                glimb.gl().uniform1f(l, x);
                glimb.countCalls(1);
            }
        } finally {
            glimb.leave(began);
        }
        return this;
    }

    public GlimbShader set(String name, float x, float y) {
        boolean began = glimb.enter();
        try {
            int l = use(name);
            if (l >= 0) {
                glimb.gl().uniform2f(l, x, y);
                glimb.countCalls(1);
            }
        } finally {
            glimb.leave(began);
        }
        return this;
    }

    public GlimbShader set(String name, float x, float y, float z) {
        boolean began = glimb.enter();
        try {
            int l = use(name);
            if (l >= 0) {
                glimb.gl().uniform3f(l, x, y, z);
                glimb.countCalls(1);
            }
        } finally {
            glimb.leave(began);
        }
        return this;
    }

    public GlimbShader set(String name, float x, float y, float z, float w) {
        boolean began = glimb.enter();
        try {
            int l = use(name);
            if (l >= 0) {
                glimb.gl().uniform4f(l, x, y, z, w);
                glimb.countCalls(1);
            }
        } finally {
            glimb.leave(began);
        }
        return this;
    }

    /** Bind a texture to a unit and point the sampler uniform at it. */
    public GlimbShader set(String name, GlimbTexture texture, int unit) {
        glimb.requireInside();                       // a texture binding only matters for the pass that follows
        glimb.bindTextureUnit(unit, texture.id());
        return set(name, unit);
    }

    public void dispose() {
        if (program != 0) {
            glimb.gl().deleteProgram(program);
            program = 0;
            locations.clear();
        }
    }
}
