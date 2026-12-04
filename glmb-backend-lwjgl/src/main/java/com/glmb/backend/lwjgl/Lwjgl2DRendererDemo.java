
package com.glmb.backend.lwjgl;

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
import com.glmb.core.TextureFormat;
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
 * First GPU-batched 2D rendering experiment for GLMB.
 *
 * Coordinates use a top-left origin and are measured in pixels.
 * All UI geometry is uploaded together and drawn in one GPU call.
 */
public final class Lwjgl2DRendererDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;

    private static final int FLOATS_PER_VERTEX = 6;
    private static final int BYTES_PER_VERTEX =
            FLOATS_PER_VERTEX * Float.BYTES;

    private static final int MAX_VERTICES = 50000;

    private Lwjgl2DRendererDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        try {
            device = GLMB.initialize(backend);

            String vertexSource = """
                    #version 330 core

                    layout(location = 0) in vec2 aPosition;
                    layout(location = 1) in vec4 aColor;

                    uniform vec2 uViewport;

                    out vec4 vColor;

                    void main() {
                        vec2 ndc = vec2(
                            (aPosition.x / uViewport.x) * 2.0 - 1.0,
                            1.0 - (aPosition.y / uViewport.y) * 2.0
                        );

                        gl_Position = vec4(ndc, 0.0, 1.0);
                        vColor = aColor;
                    }
                    """;

            String fragmentSource = """
                    #version 330 core

                    in vec4 vColor;
                    out vec4 fragmentColor;

                    void main() {
                        fragmentColor = vColor;
                    }
                    """;

            ShaderProgram shader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            vertexSource,
                            fragmentSource
                    )
            );

            GPUBuffer vertexBuffer = backend.createBuffer(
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
                                    VertexFormat.FLOAT32X4,
                                    2 * Float.BYTES
                            )
                    ),
                    BYTES_PER_VERTEX
            );

            VertexArray vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            layout
                    )
            );

            RenderTarget target = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8
                    )
            );

            long window = backend.getWindowHandle();

            Batch2D batch = new Batch2D(
                    vertexBuffer,
                    MAX_VERTICES
            );

            System.out.println();
            System.out.println("========== GLMB GPU 2D TEST ==========");
            System.out.println("Backend: " + device.getBackendName());
            System.out.println("Shader: " + shader.isValid());
            System.out.println("Vertex buffer: " + vertexBuffer.isValid());
            System.out.println("Vertex array: " + vertexArray.isValid());
            System.out.println("Render target: " + target.isValid());
            System.out.println("Coordinate system: top-left pixel origin");
            System.out.println("Batch capacity: " + MAX_VERTICES + " vertices");
            System.out.println("Close the window to stop.");
            System.out.println("======================================");

            shader.bind();

            try {
                shader.setVector2(
                        "uViewport",
                        WIDTH,
                        HEIGHT
                );

                while (!GLFW.glfwWindowShouldClose(window)) {

                    GLFW.glfwPollEvents();

                    batch.begin();

                    drawInterface(batch);

                    batch.upload();

                    try (RenderPass pass = target.beginPass()) {

                        pass.clear(
                                0.035f,
                                0.043f,
                                0.065f,
                                1.0f
                        );

                        pass.setBlendState(
                                BlendState.ALPHA_BLENDING
                        );

                        pass.setCullState(
                                CullState.DISABLED
                        );

                        pass.draw(
                                vertexArray,
                                PrimitiveTopology.TRIANGLES,
                                0,
                                batch.getVertexCount()
                        );
                    }

                    present(
                            window,
                            (LwjglRenderTarget) target
                    );

                    GLFW.glfwSwapBuffers(window);
                }

            } finally {
                shader.unbind();
            }

        } finally {
            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void drawInterface(Batch2D g) {

        // Top application bar.
        g.roundedRect(
                18, 16, 764, 48, 10,
                0.075f, 0.090f, 0.130f, 1
        );

        g.roundedRect(
                32, 27, 8, 25, 3,
                0.20f, 0.78f, 0.95f, 1
        );

        // Main preview stage.
        g.roundedRect(
                18, 78, 510, 360, 12,
                0.085f, 0.105f, 0.145f, 1
        );

        g.roundedRect(
                27, 87, 492, 342, 8,
                0.025f, 0.035f, 0.055f, 1
        );

        // A simulated preview image with layered geometry.
        g.circle(
                270, 240, 88,
                0.11f, 0.34f, 0.47f, 1
        );

        g.circle(
                270, 240, 65,
                0.10f, 0.48f, 0.61f, 1
        );

        g.circle(
                270, 240, 37,
                0.22f, 0.72f, 0.78f, 1
        );

        g.line(
                65, 385, 480, 385, 1,
                0.23f, 0.38f, 0.48f, 1
        );

        // Preview transport strip.
        g.roundedRect(
                18, 450, 510, 55, 10,
                0.075f, 0.090f, 0.130f, 1
        );

        g.circle(
                48, 477, 13,
                0.12f, 0.70f, 0.83f, 1
        );

        g.roundedRect(
                78, 469, 330, 16, 5,
                0.15f, 0.18f, 0.24f, 1
        );

        g.roundedRect(
                78, 469, 205, 16, 5,
                0.12f, 0.62f, 0.76f, 1
        );

        // Right-hand control cards.
        drawCard(g, 545, 78, 237, 105);
        drawCard(g, 545, 195, 237, 105);
        drawCard(g, 545, 312, 237, 126);

        // Slider tracks and handles.
        drawSlider(g, 563, 119, 195, 0.68f);
        drawSlider(g, 563, 236, 195, 0.42f);
        drawSlider(g, 563, 353, 195, 0.81f);

        // Small control buttons.
        g.roundedRect(
                563, 392, 88, 28, 7,
                0.12f, 0.48f, 0.61f, 1
        );

        g.roundedRect(
                660, 392, 98, 28, 7,
                0.15f, 0.17f, 0.22f, 1
        );

        // Bottom timeline.
        g.roundedRect(
                18, 517, 764, 65, 10,
                0.075f, 0.090f, 0.130f, 1
        );

        for (int i = 0; i < 18; i++) {

            float x = 32 + i * 40;

            g.roundedRect(
                    x, 531, 34, 34, 4,
                    0.12f + (i % 3) * 0.025f,
                    0.19f + (i % 4) * 0.025f,
                    0.25f + (i % 2) * 0.035f,
                    1
            );
        }

        g.roundedRect(
                31, 528, 36, 40, 5,
                0.20f, 0.72f, 0.86f, 1
        );

        // A small circular status indicator.
        g.circle(
                758, 40, 5,
                0.25f, 0.90f, 0.58f, 1
        );
    }

    private static void drawCard(
            Batch2D g,
            float x,
            float y,
            float width,
            float height) {

        g.roundedRect(
                x, y, width, height, 10,
                0.075f, 0.090f, 0.130f, 1
        );

        g.roundedRect(
                x + 15, y + 17, 5, 15, 2,
                0.16f, 0.66f, 0.80f, 1
        );

        g.roundedRect(
                x + 29, y + 19, width - 48, 5, 2,
                0.24f, 0.29f, 0.37f, 1
        );
    }

    private static void drawSlider(
            Batch2D g,
            float x,
            float y,
            float width,
            float value) {

        g.roundedRect(
                x, y, width, 5, 2,
                0.17f, 0.20f, 0.26f, 1
        );

        g.roundedRect(
                x, y, width * value, 5, 2,
                0.12f, 0.61f, 0.75f, 1
        );

        g.circle(
                x + width * value,
                y + 2.5f,
                7,
                0.72f, 0.88f, 0.93f, 1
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

            GL11.glReadBuffer(
                    GL30.GL_COLOR_ATTACHMENT0
            );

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

    /**
     * CPU-side geometry builder with one GPU upload and one draw call.
     */
    private static final class Batch2D {

        private final GPUBuffer buffer;
        private final ByteBuffer vertices;
        private final int maximumVertices;

        private int vertexCount;

        Batch2D(
                GPUBuffer buffer,
                int maximumVertices) {

            this.buffer = buffer;
            this.maximumVertices = maximumVertices;

            vertices = ByteBuffer.allocateDirect(
                    maximumVertices * BYTES_PER_VERTEX
            ).order(ByteOrder.nativeOrder());
        }

        void begin() {
            vertices.clear();
            vertexCount = 0;
        }

        int getVertexCount() {
            return vertexCount;
        }

        void upload() {
            vertices.flip();

            if (vertexCount > 0) {
                buffer.upload(0, vertices);
            }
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

            triangle(x, y, x2, y, x2, y2, r, g, b, a);
            triangle(x, y, x2, y2, x, y2, r, g, b, a);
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

            // Close the perimeter.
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

            final int segments = 32;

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
                    ax, ay, bx, by, cx, cy,
                    r, g, b, a
            );

            triangle(
                    ax, ay, cx, cy, dx2, dy2,
                    r, g, b, a
            );
        }

        private void triangle(
                float x1, float y1,
                float x2, float y2,
                float x3, float y3,
                float r, float g, float b, float a) {

            requireCapacity(3);

            putVertex(x1, y1, r, g, b, a);
            putVertex(x2, y2, r, g, b, a);
            putVertex(x3, y3, r, g, b, a);

            vertexCount += 3;
        }

        private void putVertex(
                float x,
                float y,
                float r,
                float g,
                float b,
                float a) {

            vertices.putFloat(x);
            vertices.putFloat(y);
            vertices.putFloat(r);
            vertices.putFloat(g);
            vertices.putFloat(b);
            vertices.putFloat(a);
        }

        private void requireCapacity(int additionalVertices) {

            if (vertexCount + additionalVertices > maximumVertices) {
                throw new IllegalStateException(
                        "2D batch capacity exceeded. "
                                + "Increase MAX_VERTICES."
                );
            }
        }
    }
}
