
package com.glmb.backend.lwjgl;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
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

public final class Lwjgl2DInteractiveUiDemo {

    private static final int WIDTH = 1000;
    private static final int HEIGHT = 700;

    private static final int MAX_VERTICES = 30000;
    private static final int FLOATS_PER_VERTEX = 9;
    private static final int STRIDE = FLOATS_PER_VERTEX * Float.BYTES;

    private static final int CELL = 32;
    private static final int ATLAS_COLUMNS = 16;
    private static final int ATLAS_ROWS = 6;
    private static final int ATLAS_WIDTH = CELL * ATLAS_COLUMNS;
    private static final int ATLAS_HEIGHT = CELL * ATLAS_ROWS;

    private static final int FIRST_CHAR = 32;
    private static final int LAST_CHAR = 126;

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

            out vec4 fragmentColor;

            void main() {
                if (vMode < 0.5) {
                    fragmentColor = vColor;
                    return;
                }

                float coverage = texture(uFont, vTexCoord).a;
                fragmentColor = vec4(
                    vColor.rgb,
                    vColor.a * coverage
                );
            }
            """;

    private static final UiInput2D.Rect ARM_BOUNDS =
            new UiInput2D.Rect(690, 165, 112, 42);

    private static final UiInput2D.Rect RESET_BOUNDS =
            new UiInput2D.Rect(820, 165, 112, 42);

    private static final UiInput2D.Rect APERTURE_BOUNDS =
            new UiInput2D.Rect(690, 285, 240, 24);

    private static final UiInput2D.Rect FOCUS_BOUNDS =
            new UiInput2D.Rect(690, 390, 240, 24);

    private Lwjgl2DInteractiveUiDemo() {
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

            ByteBuffer vertices = ByteBuffer.allocateDirect(
                    MAX_VERTICES * STRIDE
            ).order(ByteOrder.nativeOrder());

            ClipStack2D clips = new ClipStack2D(WIDTH, HEIGHT);

            Batch batch = new Batch(
                    atlas,
                    vertices,
                    MAX_VERTICES,
                    clips
            );

            UiInput2D input = new UiInput2D();
            input.registerButton("arm", ARM_BOUNDS);
            input.registerButton("reset", RESET_BOUNDS);
            input.registerSlider("aperture", APERTURE_BOUNDS, 0.60);
            input.registerSlider("focus", FOCUS_BOUNDS, 0.50);

            boolean armed = false;

            long window = backend.getWindowHandle();

            System.out.println();
            System.out.println("========== GLMB INTERACTIVE 2D UI ==========");
            System.out.println("Backend: " + device.getBackendName());
            System.out.println("GPU: " + backend.getGpuRenderer());
            System.out.println("Shader: " + shader.isValid());
            System.out.println("Vertex buffer: " + vertexBuffer.isValid());
            System.out.println("Vertex array: " + vertexArray.isValid());
            System.out.println("Render target: " + renderTarget.isValid());
            System.out.println("Font texture: " + fontTexture.isValid());
            System.out.println("Mouse input: GLFW polling");
            System.out.println("Hit testing: UiInput2D");
            System.out.println("Pointer capture: enabled");
            System.out.println("Controls: ARM / RESET / APERTURE / FOCUS");
            System.out.println("Geometry uploads per frame: 1");
            System.out.println("Close the window to stop.");
            System.out.println("============================================");

            while (!GLFW.glfwWindowShouldClose(window)) {

                GLFW.glfwPollEvents();

                double[] pointer = readPointer(window);

                UiInput2D.InputFrame frame = input.update(
                        pointer[0],
                        pointer[1],
                        GLFW.glfwGetMouseButton(
                                window,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT
                        ) == GLFW.GLFW_PRESS
                );

                if ("arm".equals(frame.clickedId())) {
                    armed = !armed;
                }

                if ("reset".equals(frame.clickedId())) {
                    input.setSliderValue("aperture", 0.60);
                    input.setSliderValue("focus", 0.50);
                }

                double aperture = input.sliderValue("aperture");
                double focus = input.sliderValue("focus");

                batch.begin();
                drawInterface(batch, input, armed, aperture, focus);

                int vertexCount = batch.finish();
                List<Batch.DrawSegment> segments = batch.segments();

                shader.bind();

                try {
                    shader.setVector2("uViewport", WIDTH, HEIGHT);
                    shader.setTexture("uFont", 0, fontTexture);

                    try (RenderPass pass = renderTarget.beginPass()) {
                        pass.clear(0.025f, 0.033f, 0.052f, 1.0f);
                        pass.setBlendState(BlendState.ALPHA_BLENDING);
                        pass.setCullState(CullState.DISABLED);

                        if (vertexCount > 0) {
                            vertexBuffer.upload(0, vertices);

                            for (Batch.DrawSegment segment : segments) {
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

    private static double[] readPointer(long window) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var cursorX = stack.mallocDouble(1);
            var cursorY = stack.mallocDouble(1);
            IntBuffer windowWidth = stack.mallocInt(1);
            IntBuffer windowHeight = stack.mallocInt(1);

            GLFW.glfwGetCursorPos(window, cursorX, cursorY);
            GLFW.glfwGetWindowSize(
                    window,
                    windowWidth,
                    windowHeight
            );

            int w = Math.max(1, windowWidth.get(0));
            int h = Math.max(1, windowHeight.get(0));

            double x = cursorX.get(0) * WIDTH / w;
            double y = cursorY.get(0) * HEIGHT / h;

            return new double[]{x, y};
        }
    }

    private static void drawInterface(
            Batch g,
            UiInput2D input,
            boolean armed,
            double aperture,
            double focus) {

        g.roundedRect(
                20, 18, 960, 65, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.roundedRect(
                38, 34, 7, 32, 3,
                0.15f, 0.72f, 0.91f, 1
        );

        g.text(
                "GLMB INTERACTIVE 2D",
                60, 55, 0.72f,
                0.93f, 0.97f, 1, 1
        );

        g.text(
                "LIVE INPUT / GPU GEOMETRY / CLIPPED UI",
                62, 72, 0.36f,
                0.49f, 0.72f, 0.83f, 1
        );

        g.circle(
                950, 49, 6,
                0.24f, 0.91f, 0.60f, 1
        );

        g.roundedRect(
                20, 102, 620, 550, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "INTERACTIVE PREVIEW",
                44, 137, 0.52f,
                0.79f, 0.89f, 0.96f, 1
        );

        g.roundedRect(
                44, 158, 572, 340, 9,
                0.025f, 0.038f, 0.058f, 1
        );

        g.pushClip(48, 162, 564, 332);

        float glow = (float) (0.18 + aperture * 0.48);
        float focusWidth = (float) (60 + focus * 220);

        g.roundedRect(
                60, 176, 540, 300, 7,
                0.035f, 0.095f, 0.155f, 1
        );

        for (int i = 0; i < 10; i++) {
            float x = 75 + i * 55;
            g.line(
                    x, 180, x, 470, 1,
                    0.10f, 0.24f, 0.31f, 0.65f
            );
        }

        for (int i = 0; i < 6; i++) {
            float y = 190 + i * 52;
            g.line(
                    65, y, 595, y, 1,
                    0.10f, 0.24f, 0.31f, 0.65f
            );
        }

        g.circle(
                330, 322, focusWidth * 0.5f,
                0.05f, 0.45f, 0.57f, 0.30f
        );

        g.circle(
                330, 322, 48 + glow * 18,
                0.10f, 0.70f, 0.82f, 0.85f
        );

        g.circle(
                330, 322, 15,
                0.78f, 0.95f, 0.98f, 1
        );

        g.popClip();

        g.text(
                "APERTURE RESPONSE",
                45, 535, 0.42f,
                0.58f, 0.78f, 0.88f, 1
        );

        g.roundedRect(
                45, 552, 560, 8, 4,
                0.15f, 0.21f, 0.29f, 1
        );

        g.roundedRect(
                45, 552, (float) (560 * aperture), 8, 4,
                0.12f, 0.67f, 0.82f, 1
        );

        g.text(
                "DRAG THE SLIDERS TO CHANGE THE PREVIEW",
                45, 602, 0.39f,
                0.58f, 0.73f, 0.82f, 1
        );

        g.roundedRect(
                660, 102, 320, 550, 12,
                0.075f, 0.090f, 0.130f, 1
        );

        g.text(
                "CAMERA CONTROLS",
                684, 137, 0.52f,
                0.88f, 0.94f, 1, 1
        );

        drawButton(
                g,
                input.control("arm"),
                "ARM",
                armed,
                0.12f, 0.62f, 0.49f
        );

        drawButton(
                g,
                input.control("reset"),
                "RESET",
                false,
                0.20f, 0.38f, 0.55f
        );

        g.text(
                "APERTURE",
                690, 255, 0.48f,
                0.85f, 0.92f, 0.97f, 1
        );

        g.text(
                String.format(java.util.Locale.ROOT, "%3.0f%%", aperture * 100),
                850, 255, 0.46f,
                0.38f, 0.85f, 0.94f, 1
        );

        drawSlider(
                g,
                input.control("aperture"),
                aperture
        );

        g.text(
                "FOCUS DISTANCE",
                690, 360, 0.48f,
                0.85f, 0.92f, 0.97f, 1
        );

        g.text(
                String.format(java.util.Locale.ROOT, "%3.0f%%", focus * 100),
                850, 360, 0.46f,
                0.38f, 0.85f, 0.94f, 1
        );

        drawSlider(
                g,
                input.control("focus"),
                focus
        );

        g.roundedRect(
                684, 445, 272, 110, 8,
                0.045f, 0.065f, 0.095f, 1
        );

        g.text(
                "INPUT STATUS",
                700, 470, 0.43f,
                0.59f, 0.78f, 0.87f, 1
        );

        String status = armed ? "ARMED" : "STANDBY";
        g.text(
                status,
                700, 505, 0.65f,
                armed ? 0.30f : 0.62f,
                armed ? 0.90f : 0.72f,
                armed ? 0.65f : 0.82f,
                1
        );

        g.text(
                "POINTER CAPTURE ENABLED",
                700, 535, 0.34f,
                0.49f, 0.67f, 0.78f, 1
        );

        g.text(
                "HOVER / PRESS / DRAG / RELEASE",
                684, 600, 0.37f,
                0.55f, 0.74f, 0.83f, 1
        );

        g.text(
                "ONE UPLOAD / ORDERED CLIPPED DRAWS",
                44, 632, 0.40f,
                0.56f, 0.76f, 0.86f, 1
        );
    }

    private static void drawButton(
            Batch g,
            UiInput2D.Control control,
            String label,
            boolean active,
            float r,
            float green,
            float b) {

        UiInput2D.Rect bounds = control.bounds();

        float x = (float) bounds.x();
        float y = (float) bounds.y();
        float w = (float) bounds.width();
        float h = (float) bounds.height();

        float shade = control.pressed() ? 0.72f
                : control.hovered() ? 1.22f : 1.0f;

        float red = Math.min(1, r * shade);
        float gr = Math.min(1, green * shade);
        float blue = Math.min(1, b * shade);

        if (active) {
            red = 0.15f;
            gr = 0.72f;
            blue = 0.50f;
        }

        g.roundedRect(
                x, y, w, h, 7,
                red, gr, blue, 1
        );

        g.text(
                label,
                x + 18, y + 27, 0.47f,
                0.96f, 0.99f, 1, 1
        );
    }

    private static void drawSlider(
            Batch g,
            UiInput2D.Control control,
            double value) {

        UiInput2D.Rect bounds = control.bounds();

        float x = (float) bounds.x();
        float y = (float) bounds.y();
        float w = (float) bounds.width();

        g.roundedRect(
                x, y + 8, w, 8, 4,
                0.15f, 0.21f, 0.29f, 1
        );

        g.roundedRect(
                x, y + 8, (float) (w * value), 8, 4,
                0.12f, 0.67f, 0.82f, 1
        );

        float knobX = x + (float) (w * value);

        float radius = control.pressed() ? 12
                : control.hovered() ? 11 : 9;

        g.circle(
                knobX, y + 12, radius,
                0.88f, 0.96f, 0.99f, 1
        );

        g.circle(
                knobX, y + 12, 4,
                0.12f, 0.67f, 0.82f, 1
        );
    }

    private static void present(
            long window,
            LwjglRenderTarget renderTarget) {

        int previousRead =
                GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);

        int previousDraw =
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
                IntBuffer width = stack.mallocInt(1);
                IntBuffer height = stack.mallocInt(1);

                GLFW.glfwGetFramebufferSize(window, width, height);

                if (width.get(0) > 0 && height.get(0) > 0) {
                    GL30.glBlitFramebuffer(
                            0, 0, WIDTH, HEIGHT,
                            0, 0, width.get(0), height.get(0),
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_LINEAR
                    );
                }
            }
        } finally {
            try {
                GL30.glBindFramebuffer(
                        GL30.GL_READ_FRAMEBUFFER,
                        previousRead
                );
            } finally {
                GL30.glBindFramebuffer(
                        GL30.GL_DRAW_FRAMEBUFFER,
                        previousDraw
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
        final float u0, v0, u1, v1;
        final float advance;

        Glyph(
                float u0, float v0,
                float u1, float v1,
                float advance) {
            this.u0 = u0;
            this.v0 = v0;
            this.u1 = u1;
            this.v1 = v1;
            this.advance = advance;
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
                graphics.setRenderingHint(
                        RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON
                );

                graphics.setRenderingHint(
                        RenderingHints.KEY_FRACTIONALMETRICS,
                        RenderingHints.VALUE_FRACTIONALMETRICS_ON
                );

                Font font = new Font(Font.SANS_SERIF, Font.PLAIN, 21);
                graphics.setFont(font);
                graphics.setColor(java.awt.Color.WHITE);

                for (int ch = FIRST_CHAR; ch <= LAST_CHAR; ch++) {
                    int index = ch - FIRST_CHAR;
                    int column = index % ATLAS_COLUMNS;
                    int row = index / ATLAS_COLUMNS;

                    int cellX = column * CELL;
                    int cellY = row * CELL;

                    char character = (char) ch;

                    graphics.drawString(
                            String.valueOf(character),
                            cellX + 2,
                            cellY + 24
                    );

                    float advance = (float) font.getStringBounds(
                            String.valueOf(character),
                            graphics.getFontRenderContext()
                    ).getWidth();

                    glyphs[ch] = new Glyph(
                            (cellX + 0.5f) / ATLAS_WIDTH,
                            (cellY + 0.5f) / ATLAS_HEIGHT,
                            (cellX + CELL - 0.5f) / ATLAS_WIDTH,
                            (cellY + CELL - 0.5f) / ATLAS_HEIGHT,
                            Math.max(3.0f, advance)
                    );
                }

                ByteBuffer pixels = ByteBuffer.allocateDirect(
                        ATLAS_WIDTH * ATLAS_HEIGHT * 4
                ).order(ByteOrder.nativeOrder());

                for (int y = 0; y < ATLAS_HEIGHT; y++) {
                    for (int x = 0; x < ATLAS_WIDTH; x++) {
                        int argb = image.getRGB(x, y);

                        pixels.put((byte) 255);
                        pixels.put((byte) 255);
                        pixels.put((byte) 255);
                        pixels.put((byte) ((argb >>> 24) & 0xFF));
                    }
                }

                pixels.flip();

                FontAtlas atlas = new FontAtlas(pixels);
                System.arraycopy(glyphs, 0, atlas.glyphs, 0, glyphs.length);
                return atlas;

            } finally {
                graphics.dispose();
                image.flush();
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

    private static final class Batch {

        record DrawSegment(
                int firstVertex,
                int vertexCount,
                ScissorState scissor) {
        }

        private final FontAtlas atlas;
        private final ByteBuffer vertices;
        private final int maximumVertices;
        private final ClipStack2D clips;

        private final List<DrawSegment> segments = new ArrayList<>();

        private int vertexCount;
        private int segmentStart;

        Batch(
                FontAtlas atlas,
                ByteBuffer vertices,
                int maximumVertices,
                ClipStack2D clips) {
            this.atlas = atlas;
            this.vertices = vertices;
            this.maximumVertices = maximumVertices;
            this.clips = clips;
        }

        void begin() {
            vertices.clear();
            vertexCount = 0;
            segmentStart = 0;
            segments.clear();
            clips.clear();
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
            clips.push(x, y, width, height);
            segmentStart = vertexCount;
        }

        void popClip() {
            closeSegment();
            clips.pop();
            segmentStart = vertexCount;
        }

        private void closeSegment() {
            int count = vertexCount - segmentStart;

            if (count > 0) {
                segments.add(new DrawSegment(
                        segmentStart,
                        count,
                        clips.toScissorState()
                ));
            }

            segmentStart = vertexCount;
        }

        void roundedRect(
                float x, float y,
                float width, float height,
                float radius,
                float r, float g, float b, float a) {

            float cr = Math.max(
                    0,
                    Math.min(radius, Math.min(width, height) * 0.5f)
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

        void rect(
                float x, float y,
                float width, float height,
                float r, float g, float b, float a) {

            float x2 = x + width;
            float y2 = y + height;

            triangle(x, y, x2, y, x2, y2, r, g, b, a);
            triangle(x, y, x2, y2, x, y2, r, g, b, a);
        }

        void circle(
                float cx, float cy,
                float radius,
                float r, float g, float b, float a) {

            final int count = 40;

            for (int i = 0; i < count; i++) {
                float a0 = (float) (Math.PI * 2 * i / count);
                float a1 = (float) (Math.PI * 2 * (i + 1) / count);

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
                float baseline,
                float scale,
                float r, float g, float b, float a) {

            float cursor = x;

            for (int i = 0; i < value.length(); i++) {
                Glyph glyph = atlas.get(value.charAt(i));

                if (glyph == null) {
                    continue;
                }

                float width = CELL * scale;
                float height = CELL * scale;
                float top = baseline - 24 * scale;

                glyphQuad(
                        cursor, top,
                        cursor + width, top + height,
                        glyph,
                        r, g, b, a
                );

                cursor += CELL * scale;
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

            putVertex(x1, y1, u1, v1, r, g, b, a, 1);
            putVertex(x2, y2, u2, v2, r, g, b, a, 1);
            putVertex(x3, y3, u3, v3, r, g, b, a, 1);
            vertexCount += 3;
        }

        private void putVertex(
                float x, float y,
                float u, float v,
                float r, float g, float b, float a,
                float mode) {

            requireCapacity(1);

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
                        "Interactive UI vertex capacity exceeded."
                );
            }
        }
    }
}

