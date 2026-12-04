
package com.glmb.backend.lwjgl;

import java.awt.AlphaComposite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.GlyphVector;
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
 * GLMB signed-distance-field typography experiment.
 *
 * Features:
 * - Row-major SDF atlas.
 * - Exact Euclidean distance transform.
 * - Per-glyph ink bounds.
 * - Baseline-relative glyph bearings.
 * - Fractional proportional advances.
 * - Padded SDF geometry.
 * - GPU fwidth antialiasing.
 * - Shared shape/text vertex batch.
 */
public final class Lwjgl2DSdfFontDemo {

    private static final int WIDTH = 1000;
    private static final int HEIGHT = 700;

    private static final int MAX_VERTICES = 60000;
    private static final int FLOATS_PER_VERTEX = 9;
    private static final int STRIDE = FLOATS_PER_VERTEX * Float.BYTES;

    private static final int CELL_WIDTH = 96;
    private static final int CELL_HEIGHT = 96;

    private static final int ATLAS_COLUMNS = 10;
    private static final int ATLAS_ROWS = 10;

    private static final int ATLAS_WIDTH = CELL_WIDTH * ATLAS_COLUMNS;
    private static final int ATLAS_HEIGHT = CELL_HEIGHT * ATLAS_ROWS;

    private static final int FIRST_CHAR = 32;
    private static final int LAST_CHAR = 126;
    private static final int GLYPH_COUNT = LAST_CHAR - FIRST_CHAR + 1;

    private static final int GLYPH_X = 24;
    private static final int GLYPH_BASELINE = 66;

    private static final int SDF_PADDING = 15;

    private static final float SDF_SPREAD = 12.0f;
    private static final float DISTANCE_INFINITY = 1.0e20f;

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
                float coverage = 1.0;

                if (vTextured > 0.5) {
                    float distanceValue = texture(uFont, vTexCoord).a;

                    float pixelWidth = max(
                        fwidth(distanceValue),
                        1.0 / 255.0
                    );

                    float smoothing = pixelWidth * 0.85;

                    coverage = smoothstep(
                        0.5 - smoothing,
                        0.5 + smoothing,
                        distanceValue
                    );
                }

                fragmentColor = vec4(
                    vColor.rgb,
                    vColor.a * coverage
                );
            }
            """;

    private Lwjgl2DSdfFontDemo() {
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

            SdfAtlas atlas = SdfAtlas.create();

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
                    MAX_VERTICES * STRIDE
            ).order(ByteOrder.nativeOrder());

            SdfBatch batch = new SdfBatch(
                    atlas,
                    vertexData,
                    MAX_VERTICES
            );

            long window = backend.getWindowHandle();

            System.out.println();
            System.out.println("========== GLMB GLYPH METRICS SDF ==========");
            System.out.println("Backend: " + device.getBackendName());
            System.out.println("GPU font shader: " + shader.isValid());
            System.out.println("Vertex buffer: " + vertexBuffer.isValid());
            System.out.println("Vertex array: " + vertexArray.isValid());
            System.out.println("Render target: " + renderTarget.isValid());
            System.out.println("SDF texture: " + fontTexture.isValid());
            System.out.println("Atlas: " + ATLAS_WIDTH + " x " + ATLAS_HEIGHT);
            System.out.println("Glyph cells: " + CELL_WIDTH + " x " + CELL_HEIGHT);
            System.out.println("Glyphs: " + GLYPH_COUNT);
            System.out.println("SDF spread: " + SDF_SPREAD);
            System.out.println("Glyph bounds: measured from rasterized ink");
            System.out.println("Glyph bearings: baseline-relative");
            System.out.println("Glyph advances: fractional metrics");
            System.out.println("SDF geometry padding: " + SDF_PADDING);
            System.out.println("Distance transform: exact Euclidean");
            System.out.println("Atlas packing: row-major");
            System.out.println("Vertex stride: " + STRIDE);
            System.out.println("Shared shape/text GPU batch: enabled");
            System.out.println("Close the window to stop.");
            System.out.println("=============================================");

            while (!GLFW.glfwWindowShouldClose(window)) {
                GLFW.glfwPollEvents();

                batch.begin();
                drawInterface(batch);
                int vertexCount = batch.finish();

                shader.bind();

                try {
                    shader.setVector2("uViewport", WIDTH, HEIGHT);
                    shader.setTexture("uFont", 0, fontTexture);

                    try (RenderPass pass = renderTarget.beginPass()) {
                        pass.clear(0.025f, 0.033f, 0.052f, 1.0f);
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

                present(window, (LwjglRenderTarget) renderTarget);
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

    private static void drawInterface(SdfBatch g) {
        g.roundedRect(
                20, 18, 960, 65, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "GLMB SDF TYPOGRAPHY",
                42, 55, 0.82f,
                0.92f, 0.96f, 1.0f, 1
        );

        g.text(
                "GLYPH METRICS / PROPORTIONAL SPACING / GPU SMOOTHING",
                44, 72, 0.38f,
                0.48f, 0.70f, 0.82f, 1
        );

        g.roundedRect(
                20, 100, 960, 250, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "MEASURED GLYPH BOUNDS",
                44, 132, 0.48f,
                0.55f, 0.75f, 0.86f, 1
        );

        g.text(
                "The quick brown fox jumps over the lazy dog.",
                44, 205, 0.90f,
                0.95f, 0.97f, 1.0f, 1
        );

        g.text(
                "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
                44, 255, 0.62f,
                0.64f, 0.83f, 0.92f, 1
        );

        g.text(
                "abcdefghijklmnopqrstuvwxyz 0123456789",
                44, 300, 0.58f,
                0.82f, 0.88f, 0.94f, 1
        );

        g.roundedRect(
                20, 370, 465, 280, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "SMALL UI LABELS",
                42, 405, 0.52f,
                0.58f, 0.77f, 0.87f, 1
        );

        g.text("CAMERA", 42, 448, 0.38f,
                0.87f, 0.91f, 0.96f, 1);

        g.text("APERTURE", 42, 480, 0.38f,
                0.87f, 0.91f, 0.96f, 1);

        g.text("FOCUS DISTANCE", 42, 512, 0.38f,
                0.87f, 0.91f, 0.96f, 1);

        g.text("BOKEH INTENSITY", 42, 544, 0.38f,
                0.87f, 0.91f, 0.96f, 1);

        g.text(
                "24 FPS     1080P     READY",
                42, 602, 0.40f,
                0.39f, 0.81f, 0.68f, 1
        );

        g.roundedRect(
                515, 370, 465, 280, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "SCALE COMPARISON",
                540, 405, 0.52f,
                0.58f, 0.77f, 0.87f, 1
        );

        g.text("GLMB", 540, 475, 1.25f,
                0.95f, 0.97f, 1.0f, 1);

        g.text("GLMB", 690, 465, 0.85f,
                0.28f, 0.75f, 0.88f, 1);

        g.text("GLMB", 810, 455, 0.55f,
                0.80f, 0.88f, 0.95f, 1);

        g.line(
                540, 505, 950, 505, 1,
                0.20f, 0.29f, 0.38f, 1
        );

        g.text(
                "INK BOUNDS / BEARINGS / ADVANCES",
                540, 550, 0.40f,
                0.70f, 0.82f, 0.89f, 1
        );

        g.text(
                "ONE ATLAS / ONE SHADER / ONE DRAW",
                540, 585, 0.40f,
                0.48f, 0.72f, 0.83f, 1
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
                        window, width, height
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
                    "Resource cleanup warning: " + exception.getMessage()
            );
        }
    }

    private static final class Glyph {
        final float u0;
        final float v0;
        final float u1;
        final float v1;

        final float leftBearing;
        final float topBearing;
        final float width;
        final float height;

        final float advance;
        final boolean visible;

        Glyph(
                float u0,
                float v0,
                float u1,
                float v1,
                float leftBearing,
                float topBearing,
                float width,
                float height,
                float advance,
                boolean visible) {

            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;

            this.leftBearing = leftBearing;
            this.topBearing = topBearing;
            this.width = width;
            this.height = height;

            this.advance = advance;
            this.visible = visible;
        }
    }

    private static final class SdfAtlas {
        private final Glyph[] glyphs = new Glyph[128];
        private final ByteBuffer pixels;

        private SdfAtlas(ByteBuffer pixels) {
            this.pixels = pixels;
        }

        static SdfAtlas create() {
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
                        RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON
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

                var fontContext = graphics.getFontRenderContext();

                for (int character = FIRST_CHAR;
                     character <= LAST_CHAR;
                     character++) {

                    int index = character - FIRST_CHAR;
                    int column = index % ATLAS_COLUMNS;
                    int row = index / ATLAS_COLUMNS;

                    int cellX = column * CELL_WIDTH;
                    int cellY = row * CELL_HEIGHT;

                    char ch = (char) character;

                    GlyphVector vector = font.createGlyphVector(
                            fontContext,
                            new char[]{ch}
                    );

                    float advance = vector
                            .getGlyphMetrics(0)
                            .getAdvanceX();

                    graphics.drawString(
                            String.valueOf(ch),
                            cellX + GLYPH_X,
                            cellY + GLYPH_BASELINE
                    );

                    int minX = CELL_WIDTH;
                    int minY = CELL_HEIGHT;
                    int maxX = -1;
                    int maxY = -1;

                    /*
                     * Measure the actual rasterized ink, not the
                     * nominal cell dimensions.
                     */
                    for (int y = 0; y < CELL_HEIGHT; y++) {
                        for (int x = 0; x < CELL_WIDTH; x++) {
                            int alpha = (
                                    image.getRGB(
                                            cellX + x,
                                            cellY + y
                                    ) >>> 24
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
                        /*
                         * Spaces and other blank glyphs still have
                         * their own advance but no drawable quad.
                         */
                        glyphs[character] = new Glyph(
                                0, 0, 0, 0,
                                0, 0, 0, 0,
                                Math.max(1.0f, advance),
                                false
                        );
                        continue;
                    }

                    /*
                     * Preserve enough empty SDF area around the ink.
                     * This is important because the GPU shader needs
                     * samples on both sides of the 0.5 contour.
                     */
                    int paddedMinX = Math.max(
                            0, minX - SDF_PADDING
                    );

                    int paddedMinY = Math.max(
                            0, minY - SDF_PADDING
                    );

                    int paddedMaxX = Math.min(
                            CELL_WIDTH - 1,
                            maxX + SDF_PADDING
                    );

                    int paddedMaxY = Math.min(
                            CELL_HEIGHT - 1,
                            maxY + SDF_PADDING
                    );

                    float u0 = (
                            cellX + paddedMinX + 0.5f
                    ) / ATLAS_WIDTH;

                    float v0 = (
                            cellY + paddedMinY + 0.5f
                    ) / ATLAS_HEIGHT;

                    float u1 = (
                            cellX + paddedMaxX + 0.5f
                    ) / ATLAS_WIDTH;

                    float v1 = (
                            cellY + paddedMaxY + 0.5f
                    ) / ATLAS_HEIGHT;

                    glyphs[character] = new Glyph(
                            u0, v0, u1, v1,

                            paddedMinX - GLYPH_X,
                            paddedMinY - GLYPH_BASELINE,

                            paddedMaxX - paddedMinX + 1,
                            paddedMaxY - paddedMinY + 1,

                            Math.max(1.0f, advance),
                            true
                    );
                }

                ByteBuffer pixels = ByteBuffer.allocateDirect(
                        ATLAS_WIDTH * ATLAS_HEIGHT * 4
                ).order(ByteOrder.nativeOrder());

                boolean[][] inside =
                        new boolean[CELL_HEIGHT][CELL_WIDTH];

                float[][] toInside =
                        new float[CELL_HEIGHT][CELL_WIDTH];

                float[][] toOutside =
                        new float[CELL_HEIGHT][CELL_WIDTH];

                /*
                 * Process every atlas cell, including unused cells.
                 * Every pixel receives a value, so the texture upload
                 * always has the full atlas byte count.
                 */
                for (int cellRow = 0;
                     cellRow < ATLAS_ROWS;
                     cellRow++) {

                    for (int cellColumn = 0;
                         cellColumn < ATLAS_COLUMNS;
                         cellColumn++) {

                        int glyphIndex =
                                cellRow * ATLAS_COLUMNS + cellColumn;

                        int character = FIRST_CHAR + glyphIndex;

                        int cellX = cellColumn * CELL_WIDTH;
                        int cellY = cellRow * CELL_HEIGHT;

                        boolean validGlyph = character <= LAST_CHAR;
                        boolean hasInsidePixel = false;

                        for (int y = 0; y < CELL_HEIGHT; y++) {
                            for (int x = 0; x < CELL_WIDTH; x++) {
                                boolean value = false;

                                if (validGlyph) {
                                    int alpha = (
                                            image.getRGB(
                                                    cellX + x,
                                                    cellY + y
                                            ) >>> 24
                                    ) & 0xFF;

                                    value = alpha >= 128;
                                }

                                inside[y][x] = value;
                                hasInsidePixel |= value;
                            }
                        }

                        if (hasInsidePixel) {
                            buildDistanceFields(
                                    inside,
                                    toInside,
                                    toOutside
                            );
                        }

                        for (int y = 0; y < CELL_HEIGHT; y++) {
                            for (int x = 0; x < CELL_WIDTH; x++) {
                                float value = 0.0f;

                                if (hasInsidePixel) {
                                    float signedDistance;

                                    if (inside[y][x]) {
                                        signedDistance =
                                                (float) Math.sqrt(
                                                        toOutside[y][x]
                                                ) - 0.5f;
                                    } else {
                                        signedDistance = -(
                                                (float) Math.sqrt(
                                                        toInside[y][x]
                                                ) - 0.5f
                                        );
                                    }

                                    value = 0.5f
                                            + signedDistance
                                            / (2.0f * SDF_SPREAD);

                                    value = Math.max(
                                            0.0f,
                                            Math.min(1.0f, value)
                                    );
                                }

                                int encoded = Math.round(
                                        value * 255.0f
                                );

                                int atlasX = cellX + x;
                                int atlasY = cellY + y;

                                int offset = (
                                        atlasY * ATLAS_WIDTH + atlasX
                                ) * 4;

                                pixels.put(offset, (byte) 255);
                                pixels.put(offset + 1, (byte) 255);
                                pixels.put(offset + 2, (byte) 255);
                                pixels.put(offset + 3, (byte) encoded);
                            }
                        }
                    }
                }

                pixels.position(0);
                pixels.limit(pixels.capacity());

                SdfAtlas atlas = new SdfAtlas(pixels);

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

            int height = inside.length;
            int width = inside[0].length;

            float[][] insideHorizontal =
                    new float[height][width];

            float[][] outsideHorizontal =
                    new float[height][width];

            float[] input = new float[Math.max(width, height)];
            float[] output = new float[Math.max(width, height)];

            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    input[x] = inside[y][x]
                            ? 0.0f
                            : DISTANCE_INFINITY;
                }

                distanceTransform1D(input, output, width);

                System.arraycopy(
                        output, 0, insideHorizontal[y], 0, width
                );

                for (int x = 0; x < width; x++) {
                    input[x] = inside[y][x]
                            ? DISTANCE_INFINITY
                            : 0.0f;
                }

                distanceTransform1D(input, output, width);

                System.arraycopy(
                        output, 0, outsideHorizontal[y], 0, width
                );
            }

            for (int x = 0; x < width; x++) {
                for (int y = 0; y < height; y++) {
                    input[y] = insideHorizontal[y][x];
                }

                distanceTransform1D(input, output, height);

                for (int y = 0; y < height; y++) {
                    toInside[y][x] = output[y];
                }

                for (int y = 0; y < height; y++) {
                    input[y] = outsideHorizontal[y][x];
                }

                distanceTransform1D(input, output, height);

                for (int y = 0; y < height; y++) {
                    toOutside[y][x] = output[y];
                }
            }
        }

        private static void distanceTransform1D(
                float[] f,
                float[] d,
                int n) {

            int[] v = new int[n];
            float[] z = new float[n + 1];

            int firstFeature = -1;

            for (int i = 0; i < n; i++) {
                if (f[i] < DISTANCE_INFINITY * 0.5f) {
                    firstFeature = i;
                    break;
                }
            }

            if (firstFeature < 0) {
                for (int i = 0; i < n; i++) {
                    d[i] = DISTANCE_INFINITY;
                }
                return;
            }

            int k = 0;

            v[0] = firstFeature;
            z[0] = Float.NEGATIVE_INFINITY;
            z[1] = Float.POSITIVE_INFINITY;

            for (int q = firstFeature + 1; q < n; q++) {
                if (f[q] >= DISTANCE_INFINITY * 0.5f) {
                    continue;
                }

                float intersection;

                while (true) {
                    int vk = v[k];

                    intersection = (
                            (f[q] + q * (float) q)
                            - (f[vk] + vk * (float) vk)
                    ) / (2.0f * (q - vk));

                    if (intersection > z[k] || k == 0) {
                        break;
                    }

                    k--;
                }

                if (intersection <= z[k] && k == 0) {
                    v[0] = q;
                    z[0] = Float.NEGATIVE_INFINITY;
                    z[1] = Float.POSITIVE_INFINITY;
                    continue;
                }

                k++;
                v[k] = q;
                z[k] = intersection;
                z[k + 1] = Float.POSITIVE_INFINITY;
            }

            k = 0;

            for (int q = 0; q < n; q++) {
                while (z[k + 1] < q) {
                    k++;
                }

                float delta = q - v[k];
                d[q] = delta * delta + f[v[k]];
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

    private static final class SdfBatch {
        private final SdfAtlas atlas;
        private final ByteBuffer vertices;
        private final int maximumVertices;

        private int vertexCount;

        SdfBatch(
                SdfAtlas atlas,
                ByteBuffer vertices,
                int maximumVertices) {

            this.atlas = atlas;
            this.vertices = vertices;
            this.maximumVertices = maximumVertices;
        }

        void begin() {
            vertices.clear();
            vertexCount = 0;
        }

        int finish() {
            vertices.flip();
            return vertexCount;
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
                            Math.min(width * 0.5f, height * 0.5f)
                    )
            );

            if (cr <= 0.5f) {
                rect(x, y, width, height, r, g, b, a);
                return;
            }

            float centerX = x + width * 0.5f;
            float centerY = y + height * 0.5f;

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
                                centerX, centerY,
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

            float firstAngle = (float) Math.toRadians(-90);

            float firstX = centers[0][0]
                    + (float) Math.cos(firstAngle) * cr;

            float firstY = centers[0][1]
                    + (float) Math.sin(firstAngle) * cr;

            triangle(
                    centerX, centerY,
                    previousX, previousY,
                    firstX, firstY,
                    r, g, b, a
            );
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
                char character = value.charAt(i);
                Glyph glyph = atlas.get(character);

                if (glyph == null) {
                    continue;
                }

                /*
                 * Only visible glyphs generate triangles.
                 * Spaces and blank glyphs still advance the cursor.
                 */
                if (glyph.visible) {
                    float left = cursorX
                            + glyph.leftBearing * scale;

                    float top = baselineY
                            + glyph.topBearing * scale;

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

        private void putVertex(
                float x, float y,
                float u, float v,
                float r, float g, float b, float a,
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
                        "SDF batch vertex capacity exceeded. Maximum: "
                                + maximumVertices
                );
            }
        }
    }
}
