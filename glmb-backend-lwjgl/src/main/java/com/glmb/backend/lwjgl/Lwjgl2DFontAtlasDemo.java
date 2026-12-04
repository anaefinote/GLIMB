
package com.glmb.backend.lwjgl;

import java.awt.AlphaComposite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.List;

import com.glmb.core.BlendState;
import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.CullState;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GPUBuffer;
import com.glmb.core.PrimitiveTopology;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFilter;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureSamplerDescriptor;
import com.glmb.core.TextureUsage;
import com.glmb.core.TextureWrap;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

public final class Lwjgl2DFontAtlasDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;

    private static final int CELL_WIDTH = 64;
    private static final int CELL_HEIGHT = 64;
    private static final int COLUMNS = 16;
    private static final int ROWS = 6;

    private static final int ATLAS_WIDTH = CELL_WIDTH * COLUMNS;
    private static final int ATLAS_HEIGHT = CELL_HEIGHT * ROWS;

    private static final int FIRST_CHARACTER = 32;
    private static final int LAST_CHARACTER = 126;

    private static final int MAX_GLYPHS = 512;
    private static final int FLOATS_PER_VERTEX = 8;
    private static final int VERTICES_PER_GLYPH = 6;

    private static final String VERTEX_SHADER = """
            #version 330 core

            layout(location = 0) in vec2 aPosition;
            layout(location = 1) in vec2 aTexCoord;
            layout(location = 2) in vec4 aColor;

            uniform vec2 uViewport;

            out vec2 vTexCoord;
            out vec4 vColor;

            void main() {
                vec2 ndc = vec2(
                    (aPosition.x / uViewport.x) * 2.0 - 1.0,
                    1.0 - (aPosition.y / uViewport.y) * 2.0
                );

                gl_Position = vec4(ndc, 0.0, 1.0);

                vTexCoord = aTexCoord;
                vColor = aColor;
            }
            """;

    private static final String FRAGMENT_SHADER = """
            #version 330 core

            in vec2 vTexCoord;
            in vec4 vColor;

            uniform sampler2D uFont;

            out vec4 fragmentColor;

            void main() {
                float coverage = texture(uFont, vTexCoord).a;

                fragmentColor = vec4(
                    vColor.rgb,
                    vColor.a * coverage
                );
            }
            """;

    private Lwjgl2DFontAtlasDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        ShaderProgram shader = null;
        GPUBuffer vertexBuffer = null;
        VertexArray vertexArray = null;
        RenderTarget renderTarget = null;
        Texture fontTexture = null;

        try {

            device = GLMB.initialize(backend);

            System.out.println();
            System.out.println("========== GLMB GPU FONT ATLAS ==========");
            System.out.println("Backend: " + device.getBackendName());

            shader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            VERTEX_SHADER,
                            FRAGMENT_SHADER
                    )
            );

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            MAX_GLYPHS
                                    * VERTICES_PER_GLYPH
                                    * FLOATS_PER_VERTEX
                                    * Float.BYTES,
                            BufferUsage.VERTEX
                    )
            );

            VertexLayout layout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X2,
                                    0
                            ),
                            new VertexAttribute(
                                    1,
                                    VertexFormat.FLOAT32X2,
                                    2 * Float.BYTES
                            ),
                            new VertexAttribute(
                                    2,
                                    VertexFormat.FLOAT32X4,
                                    4 * Float.BYTES
                            )
                    ),
                    FLOATS_PER_VERTEX * Float.BYTES
            );

            vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            layout
                    )
            );

            renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8
                    )
            );

            FontAtlas atlas = FontAtlas.create();

            fontTexture = backend.createTexture(
                    new TextureDescriptor(
                            ATLAS_WIDTH,
                            ATLAS_HEIGHT,
                            TextureFormat.RGBA8,
                            TextureUsage.SAMPLED
                    )
            );

            fontTexture.setSampler(
                    new TextureSamplerDescriptor(
                            TextureFilter.LINEAR,
                            TextureFilter.LINEAR,
                            TextureWrap.CLAMP_TO_EDGE,
                            TextureWrap.CLAMP_TO_EDGE
                    )
            );

            fontTexture.upload(atlas.pixels());

            ByteBuffer vertexData = ByteBuffer.allocateDirect(
                    MAX_GLYPHS
                            * VERTICES_PER_GLYPH
                            * FLOATS_PER_VERTEX
                            * Float.BYTES
            ).order(ByteOrder.nativeOrder());

            long window = backend.getWindowHandle();

            System.out.println("Shader: " + shader.isValid());
            System.out.println("Vertex buffer: " + vertexBuffer.isValid());
            System.out.println("Vertex array: " + vertexArray.isValid());
            System.out.println("Render target: " + renderTarget.isValid());
            System.out.println("Font texture: " + fontTexture.isValid());
            System.out.println(
                    "Atlas: " + ATLAS_WIDTH + " x " + ATLAS_HEIGHT
            );
            System.out.println(
                    "Characters: "
                            + (LAST_CHARACTER - FIRST_CHARACTER + 1)
            );
            System.out.println("Maximum glyphs per batch: " + MAX_GLYPHS);
            System.out.println();
            System.out.println("GPU text rendering is running.");
            System.out.println("Close the window to stop.");
            System.out.println("========================================");

            run(
                    window,
                    renderTarget,
                    shader,
                    vertexArray,
                    vertexBuffer,
                    fontTexture,
                    atlas,
                    vertexData
            );

        } finally {

            closeQuietly(fontTexture);
            closeQuietly(renderTarget);
            closeQuietly(vertexArray);
            closeQuietly(vertexBuffer);
            closeQuietly(shader);

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void run(
            long window,
            RenderTarget renderTarget,
            ShaderProgram shader,
            VertexArray vertexArray,
            GPUBuffer vertexBuffer,
            Texture fontTexture,
            FontAtlas atlas,
            ByteBuffer vertexData) {

        TextBatch batch = new TextBatch(atlas, vertexData);

        while (!GLFW.glfwWindowShouldClose(window)) {

            GLFW.glfwPollEvents();

            batch.begin();

            batch.text(
                    "GLMB GPU FONT ATLAS",
                    34, 38, 1.0f,
                    0.25f, 0.88f, 1.0f, 1.0f
            );

            batch.text(
                    "PIXEL-POSITIONED TEXT RENDERING",
                    36, 91, 0.55f,
                    0.62f, 0.72f, 0.84f, 1.0f
            );

            batch.text(
                    "ONE ATLAS. ONE BATCH. GPU TRIANGLES.",
                    36, 139, 0.58f,
                    0.95f, 0.78f, 0.36f, 1.0f
            );

            batch.text(
                    "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
                    36, 220, 0.78f,
                    0.93f, 0.95f, 1.0f, 1.0f
            );

            batch.text(
                    "abcdefghijklmnopqrstuvwxyz",
                    36, 270, 0.78f,
                    0.93f, 0.95f, 1.0f, 1.0f
            );

            batch.text(
                    "0123456789  ! ? # $ % & * + - =",
                    36, 320, 0.78f,
                    0.93f, 0.95f, 1.0f, 1.0f
            );

            batch.text(
                    "SMALL TEXT - CAMCORDER STYLE LABELS",
                    36, 390, 0.42f,
                    0.56f, 0.73f, 0.84f, 1.0f
            );

            batch.text(
                    "CAMERA    24 FPS    1920 x 1080",
                    36, 423, 0.48f,
                    0.48f, 0.91f, 0.76f, 1.0f
            );

            batch.text(
                    "FOCUS  0.50       APERTURE  0.60",
                    36, 458, 0.48f,
                    0.48f, 0.91f, 0.76f, 1.0f
            );

            batch.text(
                    "TEXT SCALE: 0.42 / 0.55 / 0.78 / 1.00",
                    36, 510, 0.42f,
                    0.94f, 0.66f, 0.53f, 1.0f
            );

            int vertexCount = batch.finish();

            shader.bind();

            try {

                shader.setVector2(
                        "uViewport",
                        WIDTH,
                        HEIGHT
                );

                shader.setTexture(
                        "uFont",
                        0,
                        fontTexture
                );

                try (RenderPass pass = renderTarget.beginPass()) {

                    pass.clear(
                            0.025f,
                            0.035f,
                            0.065f,
                            1.0f
                    );

                    pass.setBlendState(BlendState.ALPHA_BLENDING);
                    pass.setCullState(CullState.DISABLED);

                    if (vertexCount > 0) {
                        vertexBuffer.upload(0, vertexData);

                        pass.draw(
                                vertexArray,
                                PrimitiveTopology.TRIANGLES,
                                0,
                                vertexCount
                        );
                    }
                }

            } finally {

                shader.unbind();
            }

            present(
                    window,
                    (LwjglRenderTarget) renderTarget
            );

            GLFW.glfwSwapBuffers(window);
        }
    }

    private static void present(
            long window,
            LwjglRenderTarget renderTarget) {

        int previousReadFramebuffer = GL11.glGetInteger(
                GL30.GL_READ_FRAMEBUFFER_BINDING
        );

        int previousDrawFramebuffer = GL11.glGetInteger(
                GL30.GL_DRAW_FRAMEBUFFER_BINDING
        );

        try {

            GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    renderTarget.getFramebufferId()
            );

            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);

            GL30.glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    0
            );

            try (MemoryStack stack = MemoryStack.stackPush()) {

                IntBuffer framebufferWidth = stack.mallocInt(1);
                IntBuffer framebufferHeight = stack.mallocInt(1);

                GLFW.glfwGetFramebufferSize(
                        window,
                        framebufferWidth,
                        framebufferHeight
                );

                int width = framebufferWidth.get(0);
                int height = framebufferHeight.get(0);

                if (width > 0 && height > 0) {

                    GL30.glBlitFramebuffer(
                            0,
                            0,
                            WIDTH,
                            HEIGHT,
                            0,
                            0,
                            width,
                            height,
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_NEAREST
                    );
                }
            }

        } finally {

            GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    previousReadFramebuffer
            );

            GL30.glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    previousDrawFramebuffer
            );
        }
    }

    private static void closeQuietly(AutoCloseable resource) {

        if (resource == null) {
            return;
        }

        try {
            resource.close();
        } catch (Exception exception) {
            System.err.println(
                    "Resource cleanup warning: " + exception.getMessage()
            );
        }
    }

    private static final class Glyph {

        private final float u0;
        private final float v0;
        private final float u1;
        private final float v1;

        private final float width;
        private final float height;

        private Glyph(
                float u0,
                float v0,
                float u1,
                float v1,
                float width,
                float height) {

            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;
            this.width = width;
            this.height = height;
        }
    }

    private static final class FontAtlas {

        private final Glyph[] glyphs = new Glyph[128];
        private final ByteBuffer pixels;

        private FontAtlas(ByteBuffer pixels) {
            this.pixels = pixels;
        }

        static FontAtlas create() {

            BufferedImage image = new BufferedImage(
                    ATLAS_WIDTH,
                    ATLAS_HEIGHT,
                    BufferedImage.TYPE_INT_ARGB
            );

            Graphics2D graphics = image.createGraphics();

            try {

                graphics.setComposite(AlphaComposite.Clear);
                graphics.fillRect(
                        0,
                        0,
                        ATLAS_WIDTH,
                        ATLAS_HEIGHT
                );

                graphics.setComposite(AlphaComposite.SrcOver);

                graphics.setRenderingHint(
                        RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON
                );

                graphics.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON
                );

                graphics.setRenderingHint(
                        RenderingHints.KEY_FRACTIONALMETRICS,
                        RenderingHints.VALUE_FRACTIONALMETRICS_ON
                );

                Font font = new Font(
                        Font.MONOSPACED,
                        Font.PLAIN,
                        28
                );

                graphics.setFont(font);
                graphics.setColor(java.awt.Color.WHITE);

                FontMetrics metrics = graphics.getFontMetrics();

                int fontHeight = metrics.getHeight();
                int top = (CELL_HEIGHT - fontHeight) / 2;

                Glyph[] glyphs = new Glyph[128];

                for (
                        int character = FIRST_CHARACTER;
                        character <= LAST_CHARACTER;
                        character++
                ) {

                    int index = character - FIRST_CHARACTER;

                    int column = index % COLUMNS;
                    int row = index / COLUMNS;

                    int cellX = column * CELL_WIDTH;
                    int cellY = row * CELL_HEIGHT;

                    char ch = (char) character;

                    int advance = Math.max(
                            1,
                            metrics.charWidth(ch)
                    );

                    int left = (CELL_WIDTH - advance) / 2;

                    graphics.drawString(
                            String.valueOf(ch),
                            cellX + left,
                            cellY + top + metrics.getAscent()
                    );

                    float u0 = (float) (cellX + left) / ATLAS_WIDTH;
                    float v0 = (float) (cellY + top) / ATLAS_HEIGHT;

                    float u1 = (float) (cellX + left + advance)
                            / ATLAS_WIDTH;

                    float v1 = (float) (cellY + top + fontHeight)
                            / ATLAS_HEIGHT;

                    glyphs[character] = new Glyph(
                            u0,
                            v0,
                            u1,
                            v1,
                            advance,
                            fontHeight
                    );
                }

                ByteBuffer pixels = ByteBuffer.allocateDirect(
                        ATLAS_WIDTH * ATLAS_HEIGHT * 4
                ).order(ByteOrder.nativeOrder());

                for (int y = 0; y < ATLAS_HEIGHT; y++) {

                    for (int x = 0; x < ATLAS_WIDTH; x++) {

                        int argb = image.getRGB(x, y);
                        int alpha = (argb >>> 24) & 0xFF;

                        pixels.put((byte) 255);
                        pixels.put((byte) 255);
                        pixels.put((byte) 255);
                        pixels.put((byte) alpha);
                    }
                }

                pixels.flip();

                FontAtlas atlas = new FontAtlas(pixels);

                System.arraycopy(
                        glyphs,
                        0,
                        atlas.glyphs,
                        0,
                        glyphs.length
                );

                return atlas;

            } finally {

                graphics.dispose();
                image.flush();
            }
        }

        Glyph get(char character) {

            if (character < FIRST_CHARACTER
                    || character > LAST_CHARACTER) {

                character = '?';
            }

            return glyphs[character];
        }

        ByteBuffer pixels() {
            return pixels;
        }
    }

    private static final class TextBatch {

        private final FontAtlas atlas;
        private final ByteBuffer vertices;

        private int glyphCount;

        private TextBatch(
                FontAtlas atlas,
                ByteBuffer vertices) {

            this.atlas = atlas;
            this.vertices = vertices;
        }

        void begin() {

            vertices.clear();
            glyphCount = 0;
        }

        void text(
                String value,
                float x,
                float y,
                float scale,
                float red,
                float green,
                float blue,
                float alpha) {

            if (value == null || scale <= 0.0f) {
                return;
            }

            float cursorX = x;

            for (int i = 0; i < value.length(); i++) {

                char character = value.charAt(i);

                Glyph glyph = atlas.get(character);

                if (glyph == null) {
                    continue;
                }

                if (character != ' ') {

                    if (glyphCount >= MAX_GLYPHS) {
                        throw new IllegalStateException(
                                "Font batch capacity exceeded."
                        );
                    }

                    float width = glyph.width * scale;
                    float height = glyph.height * scale;

                    quad(
                            cursorX,
                            y,
                            width,
                            height,
                            glyph,
                            red,
                            green,
                            blue,
                            alpha
                    );

                    glyphCount++;
                }

                cursorX += glyph.width * scale;
            }
        }

        private void quad(
                float x,
                float y,
                float width,
                float height,
                Glyph glyph,
                float red,
                float green,
                float blue,
                float alpha) {

            float x0 = x;
            float y0 = y;
            float x1 = x + width;
            float y1 = y + height;

            putVertex(
                    x0, y0, glyph.u0, glyph.v0,
                    red, green, blue, alpha
            );

            putVertex(
                    x1, y0, glyph.u1, glyph.v0,
                    red, green, blue, alpha
            );

            putVertex(
                    x1, y1, glyph.u1, glyph.v1,
                    red, green, blue, alpha
            );

            putVertex(
                    x0, y0, glyph.u0, glyph.v0,
                    red, green, blue, alpha
            );

            putVertex(
                    x1, y1, glyph.u1, glyph.v1,
                    red, green, blue, alpha
            );

            putVertex(
                    x0, y1, glyph.u0, glyph.v1,
                    red, green, blue, alpha
            );
        }

        private void putVertex(
                float x,
                float y,
                float u,
                float v,
                float red,
                float green,
                float blue,
                float alpha) {

            vertices.putFloat(x);
            vertices.putFloat(y);

            vertices.putFloat(u);
            vertices.putFloat(v);

            vertices.putFloat(red);
            vertices.putFloat(green);
            vertices.putFloat(blue);
            vertices.putFloat(alpha);
        }

        int finish() {

            vertices.flip();

            return glyphCount * VERTICES_PER_GLYPH;
        }
    }
}
