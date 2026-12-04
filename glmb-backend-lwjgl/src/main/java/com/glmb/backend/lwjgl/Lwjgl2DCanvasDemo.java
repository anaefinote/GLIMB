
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

/**
 * Combined GPU 2D canvas experiment.
 *
 * Shapes and text share:
 * - one vertex format
 * - one dynamic vertex buffer
 * - one vertex array
 * - one shader program
 * - one GPU draw call per frame
 *
 * Coordinates use a top-left origin and pixel units.
 */
public final class Lwjgl2DCanvasDemo {

    private static final int WIDTH = 1000;
    private static final int HEIGHT = 700;

    private static final int MAX_VERTICES = 60000;

    private static final int FLOATS_PER_VERTEX = 9;
    private static final int BYTES_PER_VERTEX =
            FLOATS_PER_VERTEX * Float.BYTES;

    private static final int MAX_GLYPHS = 4000;

    private static final int CELL_WIDTH = 64;
    private static final int CELL_HEIGHT = 64;
    private static final int ATLAS_COLUMNS = 16;
    private static final int ATLAS_ROWS = 6;

    private static final int ATLAS_WIDTH =
            CELL_WIDTH * ATLAS_COLUMNS;

    private static final int ATLAS_HEIGHT =
            CELL_HEIGHT * ATLAS_ROWS;

    private static final int FIRST_CHARACTER = 32;
    private static final int LAST_CHARACTER = 126;

    private static final String VERTEX_SHADER = """
            #version 330 core

            layout(location = 0) in vec2 aPosition;
            layout(location = 1) in vec2 aTexCoord;
            layout(location = 2) in vec4 aColor;
            layout(location = 3) in float aTextured;

            uniform vec2 uViewport;

            out vec2 vTexCoord;
            out vec4 vColor;
            out float vTextured;

            void main() {
                vec2 ndc = vec2(
                    (aPosition.x / uViewport.x) * 2.0 - 1.0,
                    1.0 - (aPosition.y / uViewport.y) * 2.0
                );

                gl_Position = vec4(ndc, 0.0, 1.0);

                vTexCoord = aTexCoord;
                vColor = aColor;
                vTextured = aTextured;
            }
            """;

    private static final String FRAGMENT_SHADER = """
            #version 330 core

            in vec2 vTexCoord;
            in vec4 vColor;
            in float vTextured;

            uniform sampler2D uFont;

            out vec4 fragmentColor;

            void main() {
                float glyphCoverage = texture(uFont, vTexCoord).a;
                float coverage = mix(1.0, glyphCoverage, vTextured);

                fragmentColor = vec4(
                    vColor.rgb,
                    vColor.a * coverage
                );
            }
            """;

    private Lwjgl2DCanvasDemo() {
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

            shader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            VERTEX_SHADER,
                            FRAGMENT_SHADER
                    )
            );

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            (long) MAX_VERTICES * BYTES_PER_VERTEX,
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
                            ),
                            new VertexAttribute(
                                    3,
                                    VertexFormat.FLOAT32,
                                    8 * Float.BYTES
                            )
                    ),
                    BYTES_PER_VERTEX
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
                    MAX_VERTICES * BYTES_PER_VERTEX
            ).order(ByteOrder.nativeOrder());

            Batch2D canvas = new Batch2D(
                    atlas,
                    vertexData,
                    MAX_VERTICES
            );

            long window = backend.getWindowHandle();

            System.out.println();
            System.out.println("========== GLMB COMBINED 2D CANVAS ==========");
            System.out.println("Backend: " + device.getBackendName());
            System.out.println("GPU: Intel / OpenGL 3.3 compatible");
            System.out.println("Shader: " + shader.isValid());
            System.out.println("Vertex buffer: " + vertexBuffer.isValid());
            System.out.println("Vertex array: " + vertexArray.isValid());
            System.out.println("Render target: " + renderTarget.isValid());
            System.out.println("Font atlas: " + fontTexture.isValid());
            System.out.println(
                    "Atlas dimensions: "
                            + ATLAS_WIDTH + " x " + ATLAS_HEIGHT
            );
            System.out.println("Maximum vertices: " + MAX_VERTICES);
            System.out.println("Vertex stride: " + BYTES_PER_VERTEX);
            System.out.println("Shapes and text share one GPU batch.");
            System.out.println("Close the window to stop.");
            System.out.println("==============================================");

            while (!GLFW.glfwWindowShouldClose(window)) {

                GLFW.glfwPollEvents();

                canvas.begin();

                drawInterface(canvas);

                int vertexCount = canvas.finish();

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
                                0.033f,
                                0.052f,
                                1.0f
                        );

                        pass.setBlendState(
                                BlendState.ALPHA_BLENDING
                        );

                        pass.setCullState(
                                CullState.DISABLED
                        );

                        if (vertexCount > 0) {

                            vertexBuffer.upload(
                                    0,
                                    vertexData
                            );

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

    private static void drawInterface(Batch2D g) {

        // Application header.
        g.roundedRect(
                20, 18, 960, 62, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.roundedRect(
                38, 33, 7, 32, 3,
                0.18f, 0.76f, 0.94f, 1
        );

        g.text(
                "GLMB 2D CANVAS",
                60, 27, 1.0f,
                0.91f, 0.96f, 1.0f, 1
        );

        g.text(
                "SHAPES + TEXT / ONE GPU BATCH",
                62, 53, 0.43f,
                0.48f, 0.68f, 0.79f, 1
        );

        g.circle(
                951, 49, 6,
                0.24f, 0.91f, 0.60f, 1
        );

        // Main preview panel.
        g.roundedRect(
                20, 98, 610, 390, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.roundedRect(
                31, 109, 588, 368, 8,
                0.025f, 0.038f, 0.058f, 1
        );

        g.text(
                "GPU GEOMETRY",
                50, 126, 0.52f,
                0.55f, 0.73f, 0.85f, 1
        );

        // Layered circles.
        g.circle(
                325, 285, 116,
                0.08f, 0.25f, 0.36f, 1
        );

        g.circle(
                325, 285, 89,
                0.09f, 0.40f, 0.54f, 1
        );

        g.circle(
                325, 285, 60,
                0.12f, 0.62f, 0.72f, 1
        );

        g.circle(
                325, 285, 27,
                0.56f, 0.89f, 0.92f, 1
        );

        // Lines.
        g.line(
                75, 430, 575, 430, 2,
                0.24f, 0.45f, 0.57f, 1
        );

        g.line(
                75, 443, 390, 443, 1,
                0.15f, 0.29f, 0.39f, 1
        );

        // Text on top of geometry.
        g.text(
                "PIXEL-BASED COORDINATES",
                50, 451, 0.45f,
                0.68f, 0.83f, 0.89f, 1
        );

        // Right-hand panel.
        g.roundedRect(
                650, 98, 330, 390, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "CANVAS CONTROLS",
                672, 119, 0.62f,
                0.90f, 0.95f, 1.0f, 1
        );

        g.text(
                "ROUNDED PANELS",
                674, 166, 0.45f,
                0.61f, 0.73f, 0.83f, 1
        );

        g.roundedRect(
                674, 180, 282, 36, 8,
                0.12f, 0.19f, 0.27f, 1
        );

        g.text(
                "ROUNDED RECTANGLE",
                689, 188, 0.44f,
                0.88f, 0.94f, 1.0f, 1
        );

        g.text(
                "SLIDER",
                674, 235, 0.45f,
                0.61f, 0.73f, 0.83f, 1
        );

        g.roundedRect(
                674, 250, 282, 6, 3,
                0.18f, 0.23f, 0.30f, 1
        );

        g.roundedRect(
                674, 250, 192, 6, 3,
                0.13f, 0.65f, 0.79f, 1
        );

        g.circle(
                866, 253, 9,
                0.78f, 0.91f, 0.95f, 1
        );

        g.text(
                "STATUS INDICATORS",
                674, 285, 0.45f,
                0.61f, 0.73f, 0.83f, 1
        );

        g.circle(
                684, 313, 5,
                0.25f, 0.90f, 0.58f, 1
        );

        g.text(
                "READY",
                700, 305, 0.43f,
                0.70f, 0.90f, 0.79f, 1
        );

        g.circle(
                790, 313, 5,
                0.96f, 0.70f, 0.32f, 1
        );

        g.text(
                "ACTIVE",
                806, 305, 0.43f,
                0.94f, 0.81f, 0.57f, 1
        );

        g.text(
                "BUTTONS",
                674, 344, 0.45f,
                0.61f, 0.73f, 0.83f, 1
        );

        g.roundedRect(
                674, 359, 130, 38, 8,
                0.12f, 0.53f, 0.67f, 1
        );

        g.text(
                "PRIMARY",
                695, 368, 0.45f,
                1, 1, 1, 1
        );

        g.roundedRect(
                814, 359, 142, 38, 8,
                0.15f, 0.18f, 0.24f, 1
        );

        g.text(
                "SECONDARY",
                826, 368, 0.42f,
                0.82f, 0.88f, 0.94f, 1
        );

        g.text(
                "CUSTOM FONT ATLAS TEXT",
                674, 427, 0.48f,
                0.94f, 0.77f, 0.43f, 1
        );

        g.text(
                "SMALL LABELS  24 FPS  1080P",
                674, 454, 0.38f,
                0.55f, 0.73f, 0.84f, 1
        );

        // Bottom timeline.
        g.roundedRect(
                20, 508, 960, 170, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "TIMELINE / BATCHED UI ELEMENTS",
                40, 527, 0.52f,
                0.76f, 0.86f, 0.92f, 1
        );

        for (int i = 0; i < 22; i++) {

            float x = 40 + i * 41;

            float red = 0.10f + (i % 3) * 0.025f;
            float green = 0.18f + (i % 4) * 0.025f;
            float blue = 0.25f + (i % 2) * 0.035f;

            g.roundedRect(
                    x, 558, 35, 48, 5,
                    red, green, blue, 1
            );
        }

        g.roundedRect(
                39, 555, 37, 54, 5,
                0.16f, 0.65f, 0.79f, 1
        );

        g.line(
                400, 550, 400, 615, 2,
                0.96f, 0.76f, 0.38f, 1
        );

        g.text(
                "ONE VERTEX BUFFER  /  ONE SHADER  /  ONE DRAW",
                40, 633, 0.48f,
                0.56f, 0.76f, 0.86f, 1
        );
    }

    private static void present(
            long window,
            LwjglRenderTarget target) {

        int previousRead = GL11.glGetInteger(
                GL30.GL_READ_FRAMEBUFFER_BINDING
        );

        int previousDraw = GL11.glGetInteger(
                GL30.GL_DRAW_FRAMEBUFFER_BINDING
        );

        try {

            GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    target.getFramebufferId()
            );

            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);

            GL30.glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    0
            );

            try (MemoryStack stack = MemoryStack.stackPush()) {

                IntBuffer width = stack.mallocInt(1);
                IntBuffer height = stack.mallocInt(1);

                GLFW.glfwGetFramebufferSize(
                        window,
                        width,
                        height
                );

                if (width.get(0) > 0 && height.get(0) > 0) {

                    GL30.glBlitFramebuffer(
                            0, 0, WIDTH, HEIGHT,
                            0, 0, width.get(0), height.get(0),
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_NEAREST
                    );
                }
            }

        } finally {

            GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    previousRead
            );

            GL30.glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    previousDraw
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
                    "Resource cleanup warning: "
                            + exception.getMessage()
            );
        }
    }

    private static final class Glyph {

        final float u0;
        final float v0;
        final float u1;
        final float v1;

        final float advance;
        final float height;

        Glyph(
                float u0,
                float v0,
                float u1,
                float v1,
                float advance,
                float height) {

            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;

            this.advance = advance;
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

                    int column = index % ATLAS_COLUMNS;
                    int row = index / ATLAS_COLUMNS;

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

                    float u0 = (float) (cellX + left)
                            / ATLAS_WIDTH;

                    float v0 = (float) (cellY + top)
                            / ATLAS_HEIGHT;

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

    private static final class Batch2D {

        private final FontAtlas atlas;
        private final ByteBuffer vertices;
        private final int maximumVertices;

        private int vertexCount;
        private int glyphCount;

        Batch2D(
                FontAtlas atlas,
                ByteBuffer vertices,
                int maximumVertices) {

            this.atlas = atlas;
            this.vertices = vertices;
            this.maximumVertices = maximumVertices;
        }

        void begin() {

            vertices.clear();

            vertexCount = 0;
            glyphCount = 0;
        }

        int finish() {

            vertices.flip();

            return vertexCount;
        }

        void rect(
                float x,
                float y,
                float width,
                float height,
                float r,
                float g,
                float b,
                float a) {

            float x2 = x + width;
            float y2 = y + height;

            triangle(
                    x, y,
                    x2, y,
                    x2, y2,
                    r, g, b, a
            );

            triangle(
                    x, y,
                    x2, y2,
                    x, y2,
                    r, g, b, a
            );
        }

        void roundedRect(
                float x,
                float y,
                float width,
                float height,
                float radius,
                float r,
                float g,
                float b,
                float a) {

            float maxRadius = Math.min(
                    width * 0.5f,
                    height * 0.5f
            );

            float cr = Math.max(
                    0,
                    Math.min(radius, maxRadius)
            );

            if (cr <= 0.5f) {
                rect(x, y, width, height, r, g, b, a);
                return;
            }

            float cx = x + width * 0.5f;
            float cy = y + height * 0.5f;

            float[][] centers = {
                    {x + width - cr, y + cr},
                    {x + width - cr, y + height - cr},
                    {x + cr, y + height - cr},
                    {x + cr, y + cr}
            };

            float[] starts = {-90, 0, 90, 180};

            float previousX = 0;
            float previousY = 0;
            boolean first = true;

            for (int corner = 0; corner < 4; corner++) {

                for (int step = 0; step <= 8; step++) {

                    float angle = (float) Math.toRadians(
                            starts[corner] + step * 90.0 / 8.0
                    );

                    float px = centers[corner][0]
                            + (float) Math.cos(angle) * cr;

                    float py = centers[corner][1]
                            + (float) Math.sin(angle) * cr;

                    if (!first) {

                        triangle(
                                cx, cy,
                                previousX, previousY,
                                px, py,
                                r, g, b, a
                        );
                    }

                    previousX = px;
                    previousY = py;
                    first = false;
                }
            }

            float angle = (float) Math.toRadians(-90);

            float firstX = centers[0][0]
                    + (float) Math.cos(angle) * cr;

            float firstY = centers[0][1]
                    + (float) Math.sin(angle) * cr;

            triangle(
                    cx, cy,
                    previousX, previousY,
                    firstX, firstY,
                    r, g, b, a
            );
        }

        void circle(
                float cx,
                float cy,
                float radius,
                float r,
                float g,
                float b,
                float a) {

            final int segments = 48;

            for (int i = 0; i < segments; i++) {

                float a0 = (float) (
                        Math.PI * 2.0 * i / segments
                );

                float a1 = (float) (
                        Math.PI * 2.0 * (i + 1) / segments
                );

                triangle(
                        cx, cy,
                        cx + (float) Math.cos(a0) * radius,
                        cy + (float) Math.sin(a0) * radius,
                        cx + (float) Math.cos(a1) * radius,
                        cy + (float) Math.sin(a1) * radius,
                        r, g, b, a
                );
            }
        }

        void line(
                float x1,
                float y1,
                float x2,
                float y2,
                float thickness,
                float r,
                float g,
                float b,
                float a) {

            float dx = x2 - x1;
            float dy = y2 - y1;

            float length = (float) Math.sqrt(
                    dx * dx + dy * dy
            );

            if (length <= 0.0001f) {
                return;
            }

            float px = -dy / length * thickness * 0.5f;
            float py = dx / length * thickness * 0.5f;

            float ax = x1 + px;
            float ay = y1 + py;

            float bx = x2 + px;
            float by = y2 + py;

            float cx = x2 - px;
            float cy = y2 - py;

            float dx2 = x1 - px;
            float dy2 = y1 - py;

            triangle(
                    ax, ay,
                    bx, by,
                    cx, cy,
                    r, g, b, a
            );

            triangle(
                    ax, ay,
                    cx, cy,
                    dx2, dy2,
                    r, g, b, a
            );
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

            if (value == null || scale <= 0) {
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
                                "Glyph capacity exceeded."
                        );
                    }

                    float width = glyph.advance * scale;
                    float height = glyph.height * scale;

                    glyphQuad(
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

                cursorX += glyph.advance * scale;
            }
        }

        private void glyphQuad(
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

            glyphTriangle(
                    x0, y0, glyph.u0, glyph.v0,
                    x1, y0, glyph.u1, glyph.v0,
                    x1, y1, glyph.u1, glyph.v1,
                    red, green, blue, alpha
            );

            glyphTriangle(
                    x0, y0, glyph.u0, glyph.v0,
                    x1, y1, glyph.u1, glyph.v1,
                    x0, y1, glyph.u0, glyph.v1,
                    red, green, blue, alpha
            );
        }

        private void triangle(
                float x1, float y1,
                float x2, float y2,
                float x3, float y3,
                float r, float g, float b, float a) {

            requireCapacity(3);

            putVertex(x1, y1, 0, 0, r, g, b, a, 0);
            putVertex(x2, y2, 0, 0, r, g, b, a, 0);
            putVertex(x3, y3, 0, 0, r, g, b, a, 0);

            vertexCount += 3;
        }

        private void glyphTriangle(
                float x1, float y1, float u1, float v1,
                float x2, float y2, float u2, float v2,
                float x3, float y3, float u3, float v3,
                float r, float g, float b, float a) {

            requireCapacity(3);

            putVertex(x1, y1, u1, v1, r, g, b, a, 1);
            putVertex(x2, y2, u2, v2, r, g, b, a, 1);
            putVertex(x3, y3, u3, v3, r, g, b, a, 1);

            vertexCount += 3;
        }

        private void putVertex(
                float x,
                float y,
                float u,
                float v,
                float r,
                float g,
                float b,
                float a,
                float textured) {

            vertices.putFloat(x);
            vertices.putFloat(y);

            vertices.putFloat(u);
            vertices.putFloat(v);

            vertices.putFloat(r);
            vertices.putFloat(g);
            vertices.putFloat(b);
            vertices.putFloat(a);

            vertices.putFloat(textured);
        }

        private void requireCapacity(int additional) {

            if (vertexCount + additional > maximumVertices) {
                throw new IllegalStateException(
                        "2D vertex batch capacity exceeded. "
                                + "Maximum: " + maximumVertices
                );
            }
        }
    }
}
