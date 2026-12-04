
package com.glmb.backend.lwjgl;

import java.awt.AlphaComposite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.font.GlyphVector;
import java.awt.font.FontRenderContext;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.List;
import java.util.ArrayList;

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
import com.glmb.core.ScissorState;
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
 * GLMB unified GPU 2D renderer with nested clipping.
 *
 * Rendering modes:
 * 0 = solid geometry
 * 1 = signed-distance-field typography
 * 2 = sampled image texture
 *
 * All modes share one interleaved vertex format, one dynamic
 * vertex buffer, one vertex array and one shader program.
 *
 * Geometry is uploaded once per frame. Scissor changes divide
 * that geometry into ordered draw segments.
 *
 * Coordinates use a top-left origin and pixel units.
 */
public final class Lwjgl2DClippedUnifiedRendererDemo {

    private static final int WIDTH = 1000;
    private static final int HEIGHT = 700;

    private static final int MAX_VERTICES = 60000;
    private static final int FLOATS_PER_VERTEX = 9;
    private static final int STRIDE = FLOATS_PER_VERTEX * Float.BYTES;

    private static final int CELL = 96;
    private static final int ATLAS_COLUMNS = 10;
    private static final int ATLAS_ROWS = 10;
    private static final int ATLAS_WIDTH = CELL * ATLAS_COLUMNS;
    private static final int ATLAS_HEIGHT = CELL * ATLAS_ROWS;

    private static final int FIRST_CHAR = 32;
    private static final int LAST_CHAR = 126;

    private static final int GLYPH_X = 24;
    private static final int GLYPH_BASELINE = 66;
    private static final int SDF_PADDING = 14;
    private static final float SDF_SPREAD = 12.0f;

    private static final int IMAGE_WIDTH = 256;
    private static final int IMAGE_HEIGHT = 192;

    private static final String VERTEX_SHADER = """
            #version 330 core

            layout(location = 0) in vec2 aPosition;
            layout(location = 1) in vec2 aTexCoord;
            layout(location = 2) in vec4 aColor;
            layout(location = 3) in float aMode;

            uniform vec2 uViewport;

            out vec2 vTexCoord;
            out vec4 vColor;
            out float vMode;

            void main() {
                vec2 ndc = vec2(
                    (aPosition.x / uViewport.x) * 2.0 - 1.0,
                    1.0 - (aPosition.y / uViewport.y) * 2.0
                );

                gl_Position = vec4(ndc, 0.0, 1.0);
                vTexCoord = aTexCoord;
                vColor = aColor;
                vMode = aMode;
            }
            """;

    private static final String FRAGMENT_SHADER = """
            #version 330 core

            in vec2 vTexCoord;
            in vec4 vColor;
            in float vMode;

            uniform sampler2D uFont;
            uniform sampler2D uImage;

            out vec4 fragmentColor;

            void main() {
                if (vMode < 0.5) {
                    fragmentColor = vColor;
                    return;
                }

                if (vMode < 1.5) {
                    float distanceValue = texture(uFont, vTexCoord).a;

                    float pixelWidth = max(
                        fwidth(distanceValue),
                        1.0 / 255.0
                    );

                    float smoothing = pixelWidth * 0.85;

                    float coverage = smoothstep(
                        0.5 - smoothing,
                        0.5 + smoothing,
                        distanceValue
                    );

                    fragmentColor = vec4(
                        vColor.rgb,
                        vColor.a * coverage
                    );
                    return;
                }

                vec4 sampled = texture(uImage, vTexCoord);
                fragmentColor = sampled * vColor;
            }
            """;

    private Lwjgl2DClippedUnifiedRendererDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        ShaderProgram shader = null;
        GPUBuffer vertexBuffer = null;
        VertexArray vertexArray = null;
        RenderTarget renderTarget = null;

        Texture fontTexture = null;
        Texture imageTexture = null;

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
                            (long) MAX_VERTICES * STRIDE,
                            BufferUsage.VERTEX
                    )
            );

            VertexLayout layout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0, VertexFormat.FLOAT32X2, 0
                            ),
                            new VertexAttribute(
                                    1, VertexFormat.FLOAT32X2,
                                    2 * Float.BYTES
                            ),
                            new VertexAttribute(
                                    2, VertexFormat.FLOAT32X4,
                                    4 * Float.BYTES
                            ),
                            new VertexAttribute(
                                    3, VertexFormat.FLOAT32,
                                    8 * Float.BYTES
                            )
                    ),
                    STRIDE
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

            imageTexture = backend.createTexture(
                    new TextureDescriptor(
                            IMAGE_WIDTH,
                            IMAGE_HEIGHT,
                            TextureFormat.RGBA8,
                            TextureUsage.SAMPLED
                    )
            );

            imageTexture.setSampler(
                    new TextureSamplerDescriptor(
                            TextureFilter.LINEAR,
                            TextureFilter.LINEAR,
                            TextureWrap.CLAMP_TO_EDGE,
                            TextureWrap.CLAMP_TO_EDGE
                    )
            );

            imageTexture.upload(createImageData());

            ByteBuffer vertexData = ByteBuffer.allocateDirect(
                    MAX_VERTICES * STRIDE
            ).order(ByteOrder.nativeOrder());

            UnifiedBatch batch = new UnifiedBatch(
                    atlas,
                    vertexData,
                    MAX_VERTICES,
                    new ClipStack2D(WIDTH, HEIGHT)
            );

            long window = backend.getWindowHandle();

            System.out.println();
            System.out.println("========== GLMB CLIPPED UNIFIED 2D ==========");
            System.out.println("Backend: " + device.getBackendName());
            System.out.println("GPU: " + backend.getGpuRenderer());
            System.out.println("GPU shader: " + shader.isValid());
            System.out.println("Vertex buffer: " + vertexBuffer.isValid());
            System.out.println("Vertex array: " + vertexArray.isValid());
            System.out.println("Render target: " + renderTarget.isValid());
            System.out.println("SDF font texture: " + fontTexture.isValid());
            System.out.println("Image texture: " + imageTexture.isValid());
            System.out.println("Font atlas: " + ATLAS_WIDTH + " x " + ATLAS_HEIGHT);
            System.out.println("Image texture: " + IMAGE_WIDTH + " x " + IMAGE_HEIGHT);
            System.out.println("Vertex stride: " + STRIDE);
            System.out.println("Rendering modes: SOLID / SDF TEXT / IMAGE");
            System.out.println("Nested clip stack: enabled");
            System.out.println("Geometry uploads per frame: 1");
            System.out.println("Ordered draw segments: enabled");
            System.out.println("Close the window to stop.");
            System.out.println("==============================================");

            while (!GLFW.glfwWindowShouldClose(window)) {
                GLFW.glfwPollEvents();

                batch.begin();
                drawInterface(batch);

                int vertexCount = batch.finish();
                List<UnifiedBatch.DrawSegment> drawSegments =
                        batch.segments();

                shader.bind();

                try {
                    shader.setVector2("uViewport", WIDTH, HEIGHT);
                    shader.setTexture("uFont", 0, fontTexture);
                    shader.setTexture("uImage", 1, imageTexture);

                    try (RenderPass pass = renderTarget.beginPass()) {
                        pass.clear(0.025f, 0.033f, 0.052f, 1.0f);
                        pass.setBlendState(BlendState.ALPHA_BLENDING);
                        pass.setCullState(CullState.DISABLED);

                        if (vertexCount > 0) {
                            // All geometry is uploaded in one operation.
                            vertexBuffer.upload(0, vertexData);

                            // Each clip region becomes an ordered draw.
                            for (UnifiedBatch.DrawSegment segment : drawSegments) {
                                pass.setScissorState(segment.scissor());

                                pass.draw(
                                        vertexArray,
                                        PrimitiveTopology.TRIANGLES,
                                        segment.firstVertex(),
                                        segment.vertexCount()
                                );
                            }
                        }
                    }
                } finally {
                    shader.unbind();
                }

                present(window, (LwjglRenderTarget) renderTarget);
                GLFW.glfwSwapBuffers(window);
            }

        } finally {
            closeQuietly(imageTexture);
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

    private static void drawInterface(UnifiedBatch g) {

        // Main header.
        g.roundedRect(
                20, 18, 960, 65, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.roundedRect(
                38, 34, 7, 32, 3,
                0.15f, 0.72f, 0.91f, 1
        );

        g.text(
                "GLMB UNIFIED 2D",
                60, 55, 0.78f,
                0.93f, 0.97f, 1, 1
        );

        g.text(
                "SHAPES / SDF TYPOGRAPHY / GPU TEXTURES",
                62, 72, 0.38f,
                0.49f, 0.72f, 0.83f, 1
        );

        g.circle(
                950, 49, 6,
                0.24f, 0.91f, 0.60f, 1
        );

        // Left image preview.
        g.roundedRect(
                20, 102, 610, 390, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "GPU IMAGE TEXTURE",
                42, 130, 0.48f,
                0.60f, 0.79f, 0.89f, 1
        );

        g.roundedRect(
                40, 148, 570, 285, 8,
                0.025f, 0.038f, 0.058f, 1
        );

        // Image intentionally extends beyond its clip rectangle.
        g.pushClip(48, 156, 554, 269);
        g.image(
                24, 148, 600, 285,
                0.92f, 0.98f, 1.0f, 1
        );
        g.popClip();

        g.text(
                "TEXTURE SAMPLING + COLOR TINT",
                42, 468, 0.40f,
                0.64f, 0.82f, 0.89f, 1
        );

        // Right controls panel.
        g.roundedRect(
                650, 102, 330, 390, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "SOLID GEOMETRY",
                674, 132, 0.51f,
                0.90f, 0.95f, 1, 1
        );

        g.roundedRect(
                674, 151, 282, 44, 8,
                0.12f, 0.20f, 0.29f, 1
        );

        g.roundedRect(
                688, 163, 80, 20, 5,
                0.13f, 0.65f, 0.79f, 1
        );

        g.roundedRect(
                780, 163, 80, 20, 5,
                0.86f, 0.52f, 0.24f, 1
        );

        g.circle(
                910, 173, 13,
                0.27f, 0.82f, 0.62f, 1
        );

        // Nested clipping for the typography area.
        g.pushClip(674, 210, 282, 94);

        g.text(
                "SDF TYPOGRAPHY",
                674, 230, 0.51f,
                0.90f, 0.95f, 1, 1
        );

        g.text(
                "Sharp labels at different sizes",
                674, 263, 0.48f,
                0.83f, 0.91f, 0.97f, 1
        );

        g.text(
                "CAMERA   APERTURE   FOCUS",
                674, 294, 0.35f,
                0.56f, 0.77f, 0.88f, 1
        );

        g.popClip();

        g.text(
                "IMAGE MODE",
                674, 343, 0.45f,
                0.61f, 0.75f, 0.85f, 1
        );

        g.roundedRect(
                674, 358, 282, 7, 3,
                0.18f, 0.23f, 0.30f, 1
        );

        g.roundedRect(
                674, 358, 192, 7, 3,
                0.13f, 0.65f, 0.79f, 1
        );

        g.circle(
                866, 361, 10,
                0.82f, 0.93f, 0.97f, 1
        );

        g.text(
                "THREE MODES / ONE PIPELINE",
                674, 427, 0.43f,
                0.65f, 0.82f, 0.90f, 1
        );

        g.text(
                "FONT + IMAGE TEXTURE UNITS",
                674, 455, 0.37f,
                0.48f, 0.70f, 0.82f, 1
        );

        // Bottom timeline.
        g.roundedRect(
                20, 512, 960, 166, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "SHARED GPU BATCH",
                42, 543, 0.52f,
                0.79f, 0.88f, 0.94f, 1
        );

        // Timeline contents are clipped independently.
        g.pushClip(42, 562, 900, 48);

        for (int i = 0; i < 21; i++) {
            float x = 42 + i * 43;

            float r = 0.10f + (i % 3) * 0.025f;
            float green = 0.18f + (i % 4) * 0.025f;
            float blue = 0.25f + (i % 2) * 0.035f;

            g.roundedRect(
                    x, 562, 36, 48, 5,
                    r, green, blue, 1
            );
        }

        g.roundedRect(
                41, 559, 38, 54, 5,
                0.16f, 0.65f, 0.79f, 1
        );

        g.line(
                410, 554, 410, 620, 2,
                0.96f, 0.76f, 0.38f, 1
        );

        g.popClip();

        g.text(
                "ONE VERTEX BUFFER / ONE SHADER / ONE DRAW",
                42, 647, 0.46f,
                0.56f, 0.76f, 0.86f, 1
        );
    }

    private static ByteBuffer createImageData() {

        ByteBuffer pixels = ByteBuffer.allocateDirect(
                IMAGE_WIDTH * IMAGE_HEIGHT * 4
        ).order(ByteOrder.nativeOrder());

        for (int y = 0; y < IMAGE_HEIGHT; y++) {
            for (int x = 0; x < IMAGE_WIDTH; x++) {

                float nx = x / (float) IMAGE_WIDTH;
                float ny = y / (float) IMAGE_HEIGHT;

                int red = (int) (18 + nx * 22 + ny * 8);
                int green = (int) (70 + nx * 105 + ny * 40);
                int blue = (int) (125 + (1.0f - nx) * 100);

                boolean grid =
                        (x % 32 < 2) || (y % 32 < 2);

                float dx = x - IMAGE_WIDTH * 0.5f;
                float dy = y - IMAGE_HEIGHT * 0.5f;

                boolean center =
                        dx * dx + dy * dy < 30 * 30;

                if (grid) {
                    red = 50;
                    green = 160;
                    blue = 190;
                }

                if (center) {
                    red = 50;
                    green = 220;
                    blue = 235;
                }

                if (x < 3 || y < 3
                        || x >= IMAGE_WIDTH - 3
                        || y >= IMAGE_HEIGHT - 3) {
                    red = 70;
                    green = 230;
                    blue = 245;
                }

                pixels.put((byte) red);
                pixels.put((byte) green);
                pixels.put((byte) blue);
                pixels.put((byte) 255);
            }
        }

        pixels.flip();
        return pixels;
    }

    private static void present(
            long window,
            LwjglRenderTarget renderTarget) {

        int previousReadFramebuffer =
                GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);

        int previousDrawFramebuffer =
                GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);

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
                            0, 0, WIDTH, HEIGHT,
                            0, 0, width, height,
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_LINEAR
                    );
                }
            }

        } finally {
            try {
                GL30.glBindFramebuffer(
                        GL30.GL_READ_FRAMEBUFFER,
                        previousReadFramebuffer
                );
            } finally {
                GL30.glBindFramebuffer(
                        GL30.GL_DRAW_FRAMEBUFFER,
                        previousDrawFramebuffer
                );
            }
        }
    }

    private static void closeQuietly(AutoCloseable resource) {
        if (resource != null) {
            try {
                resource.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static final class Glyph {

        final float u0;
        final float v0;
        final float u1;
        final float v1;

        final float left;
        final float top;
        final float width;
        final float height;
        final float advance;
        final boolean visible;

        Glyph(
                float u0, float v0,
                float u1, float v1,
                float left, float top,
                float width, float height,
                float advance, boolean visible) {

            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;

            this.left = left;
            this.top = top;
            this.width = width;
            this.height = height;
            this.advance = advance;
            this.visible = visible;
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
            Glyph[] glyphs = new Glyph[128];

            try {
                graphics.setComposite(AlphaComposite.Clear);
                graphics.fillRect(0, 0, ATLAS_WIDTH, ATLAS_HEIGHT);
                graphics.setComposite(AlphaComposite.SrcOver);

                graphics.setRenderingHint(
                        RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON
                );

                graphics.setRenderingHint(
                        RenderingHints.KEY_FRACTIONALMETRICS,
                        RenderingHints.VALUE_FRACTIONALMETRICS_ON
                );

                Font font = new Font(
                        Font.SANS_SERIF,
                        Font.PLAIN,
                        42
                );

                graphics.setFont(font);
                graphics.setColor(java.awt.Color.WHITE);

                FontRenderContext context =
                        graphics.getFontRenderContext();

                for (int character = FIRST_CHAR;
                     character <= LAST_CHAR;
                     character++) {

                    int index = character - FIRST_CHAR;
                    int column = index % ATLAS_COLUMNS;
                    int row = index / ATLAS_COLUMNS;

                    int cellX = column * CELL;
                    int cellY = row * CELL;

                    char ch = (char) character;

                    GlyphVector vector = font.createGlyphVector(
                            context,
                            new char[]{ch}
                    );

                    float advance = (float) vector
                            .getGlyphMetrics(0)
                            .getAdvanceX();

                    graphics.drawString(
                            String.valueOf(ch),
                            cellX + GLYPH_X,
                            cellY + GLYPH_BASELINE
                    );

                    int minX = CELL;
                    int minY = CELL;
                    int maxX = -1;
                    int maxY = -1;

                    for (int y = 0; y < CELL; y++) {
                        for (int x = 0; x < CELL; x++) {

                            int alpha = (
                                    image.getRGB(cellX + x, cellY + y)
                                            >>> 24
                            ) & 0xFF;

                            if (alpha >= 128) {
                                minX = Math.min(minX, x);
                                minY = Math.min(minY, y);
                                maxX = Math.max(maxX, x);
                                maxY = Math.max(maxY, y);
                            }
                        }
                    }

                    if (maxX < minX || maxY < minY) {
                        glyphs[character] = new Glyph(
                                0, 0, 0, 0,
                                0, 0, 0, 0,
                                Math.max(1.0f, advance),
                                false
                        );
                        continue;
                    }

                    int x0 = Math.max(0, minX - SDF_PADDING);
                    int y0 = Math.max(0, minY - SDF_PADDING);
                    int x1 = Math.min(CELL - 1, maxX + SDF_PADDING);
                    int y1 = Math.min(CELL - 1, maxY + SDF_PADDING);

                    glyphs[character] = new Glyph(
                            (cellX + x0 + 0.5f) / ATLAS_WIDTH,
                            (cellY + y0 + 0.5f) / ATLAS_HEIGHT,
                            (cellX + x1 + 0.5f) / ATLAS_WIDTH,
                            (cellY + y1 + 0.5f) / ATLAS_HEIGHT,
                            x0 - GLYPH_X,
                            y0 - GLYPH_BASELINE,
                            x1 - x0 + 1,
                            y1 - y0 + 1,
                            Math.max(1.0f, advance),
                            true
                    );
                }

                ByteBuffer pixels = ByteBuffer.allocateDirect(
                        ATLAS_WIDTH * ATLAS_HEIGHT * 4
                ).order(ByteOrder.nativeOrder());

                boolean[][] inside = new boolean[CELL][CELL];
                float[][] toInside = new float[CELL][CELL];
                float[][] toOutside = new float[CELL][CELL];

                for (int row = 0; row < ATLAS_ROWS; row++) {
                    for (int column = 0; column < ATLAS_COLUMNS; column++) {

                        int glyphIndex = row * ATLAS_COLUMNS + column;
                        int character = FIRST_CHAR + glyphIndex;

                        int cellX = column * CELL;
                        int cellY = row * CELL;

                        boolean valid = character <= LAST_CHAR;
                        boolean hasInk = false;

                        for (int y = 0; y < CELL; y++) {
                            for (int x = 0; x < CELL; x++) {

                                boolean value = false;

                                if (valid) {
                                    int alpha = (
                                            image.getRGB(cellX + x, cellY + y)
                                                    >>> 24
                                    ) & 0xFF;

                                    value = alpha >= 128;
                                }

                                inside[y][x] = value;
                                hasInk |= value;
                            }
                        }

                        if (hasInk) {
                            buildDistanceFields(
                                    inside,
                                    toInside,
                                    toOutside
                            );
                        }

                        for (int y = 0; y < CELL; y++) {
                            for (int x = 0; x < CELL; x++) {

                                float value = 0.0f;

                                if (hasInk) {
                                    float signedDistance;

                                    if (inside[y][x]) {
                                        signedDistance =
                                                toOutside[y][x] - 0.5f;
                                    } else {
                                        signedDistance =
                                                -(toInside[y][x] - 0.5f);
                                    }

                                    value = 0.5f
                                            + signedDistance
                                            / (2.0f * SDF_SPREAD);

                                    value = Math.max(
                                            0.0f,
                                            Math.min(1.0f, value)
                                    );
                                }

                                int offset = (
                                        (cellY + y) * ATLAS_WIDTH
                                                + cellX + x
                                ) * 4;

                                pixels.put(offset, (byte) 255);
                                pixels.put(offset + 1, (byte) 255);
                                pixels.put(offset + 2, (byte) 255);
                                pixels.put(
                                        offset + 3,
                                        (byte) Math.round(value * 255.0f)
                                );
                            }
                        }
                    }
                }

                pixels.position(0);
                pixels.limit(pixels.capacity());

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

        private static void buildDistanceFields(
                boolean[][] inside,
                float[][] toInside,
                float[][] toOutside) {

            final float infinity = 100000.0f;
            final float diagonal = 1.41421356f;

            for (int y = 0; y < CELL; y++) {
                for (int x = 0; x < CELL; x++) {
                    toInside[y][x] =
                            inside[y][x] ? 0.0f : infinity;

                    toOutside[y][x] =
                            inside[y][x] ? infinity : 0.0f;
                }
            }

            relaxDistance(toInside, diagonal);
            relaxDistance(toOutside, diagonal);
        }

        private static void relaxDistance(
                float[][] distance,
                float diagonal) {

            for (int y = 0; y < CELL; y++) {
                for (int x = 0; x < CELL; x++) {

                    float value = distance[y][x];

                    if (x > 0) {
                        value = Math.min(value, distance[y][x - 1] + 1);
                    }

                    if (y > 0) {
                        value = Math.min(value, distance[y - 1][x] + 1);
                    }

                    if (x > 0 && y > 0) {
                        value = Math.min(
                                value,
                                distance[y - 1][x - 1] + diagonal
                        );
                    }

                    if (x < CELL - 1 && y > 0) {
                        value = Math.min(
                                value,
                                distance[y - 1][x + 1] + diagonal
                        );
                    }

                    distance[y][x] = value;
                }
            }

            for (int y = CELL - 1; y >= 0; y--) {
                for (int x = CELL - 1; x >= 0; x--) {

                    float value = distance[y][x];

                    if (x < CELL - 1) {
                        value = Math.min(value, distance[y][x + 1] + 1);
                    }

                    if (y < CELL - 1) {
                        value = Math.min(value, distance[y + 1][x] + 1);
                    }

                    if (x < CELL - 1 && y < CELL - 1) {
                        value = Math.min(
                                value,
                                distance[y + 1][x + 1] + diagonal
                        );
                    }

                    if (x > 0 && y < CELL - 1) {
                        value = Math.min(
                                value,
                                distance[y + 1][x - 1] + diagonal
                        );
                    }

                    distance[y][x] = value;
                }
            }
        }

        Glyph get(char character) {
            if (character < FIRST_CHAR || character > LAST_CHAR) {
                character = '?';
            }
            return glyphs[character];
        }

        ByteBuffer pixels() {
            return pixels;
        }
    }

    private static final class UnifiedBatch {

        record DrawSegment(
                int firstVertex,
                int vertexCount,
                ScissorState scissor) {
        }

        private final FontAtlas atlas;
        private final ByteBuffer vertices;
        private final int maximumVertices;
        private final ClipStack2D clipStack;

        private final List<DrawSegment> segments = new ArrayList<>();

        private int vertexCount;
        private int segmentStart;

        UnifiedBatch(
                FontAtlas atlas,
                ByteBuffer vertices,
                int maximumVertices,
                ClipStack2D clipStack) {

            this.atlas = atlas;
            this.vertices = vertices;
            this.maximumVertices = maximumVertices;
            this.clipStack = clipStack;
        }

        void begin() {
            vertices.clear();
            vertexCount = 0;
            segmentStart = 0;
            segments.clear();
            clipStack.clear();
        }

        int finish() {
            closeSegment();
            vertices.flip();
            return vertexCount;
        }

        List<DrawSegment> segments() {
            return List.copyOf(segments);
        }

        void pushClip(int x, int y, int width, int height) {
            closeSegment();
            clipStack.push(x, y, width, height);
            segmentStart = vertexCount;
        }

        void popClip() {
            closeSegment();
            clipStack.pop();
            segmentStart = vertexCount;
        }

        private void closeSegment() {
            int count = vertexCount - segmentStart;

            if (count > 0) {
                segments.add(new DrawSegment(
                        segmentStart,
                        count,
                        clipStack.toScissorState()
                ));
            }

            segmentStart = vertexCount;
        }

        void rect(
                float x, float y,
                float width, float height,
                float r, float g, float b, float a) {

            float x2 = x + width;
            float y2 = y + height;

            triangle(
                    x, y, x2, y, x2, y2,
                    r, g, b, a
            );

            triangle(
                    x, y, x2, y2, x, y2,
                    r, g, b, a
            );
        }

        void roundedRect(
                float x, float y,
                float width, float height,
                float radius,
                float r, float g, float b, float a) {

            float cr = Math.max(
                    0,
                    Math.min(
                            radius,
                            Math.min(width, height) * 0.5f
                    )
            );

            if (cr <= 0.5f) {
                rect(x, y, width, height, r, g, b, a);
                return;
            }

            float[][] centers = {
                    {x + width - cr, y + cr},
                    {x + width - cr, y + height - cr},
                    {x + cr, y + height - cr},
                    {x + cr, y + cr}
            };

            float[] starts = {-90, 0, 90, 180};

            float[] px = new float[36];
            float[] py = new float[36];

            int index = 0;

            for (int corner = 0; corner < 4; corner++) {
                for (int step = 0; step < 9; step++) {

                    float angle = (float) Math.toRadians(
                            starts[corner] + step * 90.0 / 8.0
                    );

                    px[index] = centers[corner][0]
                            + (float) Math.cos(angle) * cr;

                    py[index] = centers[corner][1]
                            + (float) Math.sin(angle) * cr;

                    index++;
                }
            }

            float cx = x + width * 0.5f;
            float cy = y + height * 0.5f;

            for (int i = 0; i < px.length; i++) {
                int next = (i + 1) % px.length;

                triangle(
                        cx, cy,
                        px[i], py[i],
                        px[next], py[next],
                        r, g, b, a
                );
            }
        }

        void circle(
                float cx, float cy,
                float radius,
                float r, float g, float b, float a) {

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
                float x1, float y1,
                float x2, float y2,
                float thickness,
                float r, float g, float b, float a) {

            float dx = x2 - x1;
            float dy = y2 - y1;

            float length = (float) Math.sqrt(dx * dx + dy * dy);

            if (length <= 0.0001f) {
                return;
            }

            float px = -dy / length * thickness * 0.5f;
            float py = dx / length * thickness * 0.5f;

            triangle(
                    x1 + px, y1 + py,
                    x2 + px, y2 + py,
                    x2 - px, y2 - py,
                    r, g, b, a
            );

            triangle(
                    x1 + px, y1 + py,
                    x2 - px, y2 - py,
                    x1 - px, y1 - py,
                    r, g, b, a
            );
        }

        void text(
                String value,
                float x,
                float baselineY,
                float scale,
                float r, float g, float b, float a) {

            if (value == null || scale <= 0) {
                return;
            }

            float cursorX = x;

            for (int i = 0; i < value.length(); i++) {
                Glyph glyph = atlas.get(value.charAt(i));

                if (glyph == null) {
                    continue;
                }

                if (glyph.visible) {
                    float left = cursorX + glyph.left * scale;
                    float top = baselineY + glyph.top * scale;

                    float right = left + glyph.width * scale;
                    float bottom = top + glyph.height * scale;

                    glyphQuad(
                            left, top, right, bottom,
                            glyph,
                            r, g, b, a
                    );
                }

                cursorX += glyph.advance * scale;
            }
        }

        void image(
                float x, float y,
                float width, float height,
                float r, float g, float b, float a) {

            float x2 = x + width;
            float y2 = y + height;

            imageTriangle(
                    x, y, 0, 0,
                    x2, y, 1, 0,
                    x2, y2, 1, 1,
                    r, g, b, a
            );

            imageTriangle(
                    x, y, 0, 0,
                    x2, y2, 1, 1,
                    x, y2, 0, 1,
                    r, g, b, a
            );
        }

        private void glyphQuad(
                float left, float top,
                float right, float bottom,
                Glyph glyph,
                float r, float g, float b, float a) {

            glyphTriangle(
                    left, top, glyph.u0, glyph.v0,
                    right, top, glyph.u1, glyph.v0,
                    right, bottom, glyph.u1, glyph.v1,
                    r, g, b, a
            );

            glyphTriangle(
                    left, top, glyph.u0, glyph.v0,
                    right, bottom, glyph.u1, glyph.v1,
                    left, bottom, glyph.u0, glyph.v1,
                    r, g, b, a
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

        private void imageTriangle(
                float x1, float y1, float u1, float v1,
                float x2, float y2, float u2, float v2,
                float x3, float y3, float u3, float v3,
                float r, float g, float b, float a) {

            requireCapacity(3);

            putVertex(x1, y1, u1, v1, r, g, b, a, 2);
            putVertex(x2, y2, u2, v2, r, g, b, a, 2);
            putVertex(x3, y3, u3, v3, r, g, b, a, 2);

            vertexCount += 3;
        }

        private void putVertex(
                float x, float y,
                float u, float v,
                float r, float g, float b, float a,
                float mode) {

            vertices.putFloat(x);
            vertices.putFloat(y);
            vertices.putFloat(u);
            vertices.putFloat(v);
            vertices.putFloat(r);
            vertices.putFloat(g);
            vertices.putFloat(b);
            vertices.putFloat(a);
            vertices.putFloat(mode);
        }

        private void requireCapacity(int additional) {
            if (vertexCount + additional > maximumVertices) {
                throw new IllegalStateException(
                        "Unified 2D batch capacity exceeded. Maximum: "
                                + maximumVertices
                );
            }
        }
    }
}
