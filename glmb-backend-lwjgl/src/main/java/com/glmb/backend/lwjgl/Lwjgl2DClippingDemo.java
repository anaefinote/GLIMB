
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.List;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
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
import com.glmb.core.TextureFormat;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

public final class Lwjgl2DClippingDemo {

    private static final int WIDTH = 1000;
    private static final int HEIGHT = 700;

    private static final int FLOATS_PER_VERTEX = 6;
    private static final int BYTES_PER_VERTEX =
            FLOATS_PER_VERTEX * Float.BYTES;

    private static final int MAX_VERTICES = 600;

    private Lwjgl2DClippingDemo() {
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

            Batch batch = createScene();
            batch.upload(vertexBuffer);

            long window = backend.getWindowHandle();

            System.out.println();
            System.out.println("========== GLMB GPU CLIPPING TEST ==========");
            System.out.println("GPU: " + backend.getGpuRenderer());
            System.out.println("Shader: " + shader.isValid());
            System.out.println("Vertex buffer: " + vertexBuffer.isValid());
            System.out.println("Vertex array: " + vertexArray.isValid());
            System.out.println("Render target: " + target.isValid());
            System.out.println("Geometry vertices: " + batch.vertexCount());
            System.out.println();
            System.out.println("Test A: left-panel outer clipping");
            System.out.println("Test B: right-panel nested clipping");
            System.out.println("Test C: clipping disabled");
            System.out.println("Test D: OpenGL scissor-state restoration");
            System.out.println("Test E: presentation ignores external scissor");
            System.out.println();
            System.out.println("Close the window to stop.");
            System.out.println("============================================");

            run(window, target, shader, vertexArray, batch);

        } finally {
            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static Batch createScene() {

        Batch batch = new Batch();

        batch.addRect(
                0, 0, WIDTH, HEIGHT,
                0.025f, 0.035f, 0.060f, 1
        );

        batch.addRect(
                65, 75, 870, 550,
                0.075f, 0.095f, 0.140f, 1
        );

        batch.addRect(
                90, 105, 820, 54,
                0.120f, 0.150f, 0.210f, 1
        );

        batch.addRect(
                120, 190, 340, 240,
                0.120f, 0.300f, 0.480f, 1
        );

        batch.addRect(
                80, 220, 450, 65,
                0.150f, 0.750f, 0.950f, 1
        );

        batch.addRect(
                160, 300, 360, 85,
                0.950f, 0.450f, 0.180f, 1
        );

        batch.addRect(
                100, 390, 430, 55,
                0.250f, 0.850f, 0.450f, 1
        );

        batch.addRect(
                510, 190, 340, 240,
                0.100f, 0.160f, 0.240f, 1
        );

        batch.addRect(
                475, 220, 420, 80,
                0.950f, 0.250f, 0.350f, 1
        );

        batch.addRect(
                550, 270, 340, 90,
                0.250f, 0.850f, 0.950f, 1
        );

        batch.addRect(
                490, 365, 420, 70,
                0.950f, 0.750f, 0.200f, 1
        );

        batch.addRect(
                100, 490, 800, 2,
                0.300f, 0.380f, 0.500f, 1
        );

        batch.addRect(
                120, 525, 250, 45,
                0.180f, 0.650f, 0.400f, 1
        );

        batch.addRect(
                390, 525, 220, 45,
                0.200f, 0.350f, 0.700f, 1
        );

        batch.addRect(
                630, 525, 250, 45,
                0.650f, 0.300f, 0.650f, 1
        );

        return batch;
    }

    private static void run(
            long window,
            RenderTarget target,
            ShaderProgram shader,
            VertexArray vertexArray,
            Batch batch) {

        boolean restorationReported = false;

        // Establish an unusual external scissor state.
        GL11.glScissor(7, 9, 111, 113);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);

        while (!GLFW.glfwWindowShouldClose(window)) {

            GLFW.glfwPollEvents();

            shader.bind();

            try {
                shader.setVector2("uViewport", WIDTH, HEIGHT);

                try (RenderPass pass = target.beginPass()) {

                    pass.clear(
                            0.025f,
                            0.035f,
                            0.060f,
                            1.0f
                    );

                    // Background, main panel and header.
                    pass.setScissorState(ScissorState.DISABLED);
                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            18
                    );

                    // Left panel background.
                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            18,
                            6
                    );

                    // Test A: left-panel outer clipping.
                    Rect leftOuter = new Rect(
                            120, 190, 340, 240
                    );

                    pass.setScissorState(toScissor(leftOuter));
                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            24,
                            18
                    );

                    // Right panel background.
                    pass.setScissorState(ScissorState.DISABLED);
                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            42,
                            6
                    );

                    // Test B: right-panel outer clipping.
                    Rect rightOuter = new Rect(
                            510, 190, 340, 240
                    );

                    pass.setScissorState(toScissor(rightOuter));
                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            48,
                            12
                    );

                    // Nested rectangle intersection.
                    Rect rightInner = new Rect(
                            550, 255, 240, 150
                    );

                    Rect nestedIntersection = intersect(
                            rightOuter,
                            rightInner
                    );

                    pass.setScissorState(
                            toScissor(nestedIntersection)
                    );

                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            60,
                            6
                    );

                    // Test C: footer is not clipped.
                    pass.setScissorState(ScissorState.DISABLED);

                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            66,
                            24
                    );
                }

            } finally {
                shader.unbind();
            }

            if (!restorationReported) {
                boolean restored = verifyScissorRestoration();

                System.out.println(
                        "Scissor state restored: " + restored
                );

                if (!restored) {
                    System.out.println(
                            "WARNING: Scissor restoration did not match."
                    );
                }

                restorationReported = true;
            }

            present(window, (LwjglRenderTarget) target);

            GLFW.glfwSwapBuffers(window);
        }
    }

    private static boolean verifyScissorRestoration() {

        boolean enabled =
                GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);

        try (MemoryStack stack = MemoryStack.stackPush()) {

            IntBuffer box = stack.mallocInt(4);

            GL11.glGetIntegerv(
                    GL11.GL_SCISSOR_BOX,
                    box
            );

            return enabled
                    && box.get(0) == 7
                    && box.get(1) == 9
                    && box.get(2) == 111
                    && box.get(3) == 113;
        }
    }

    private static ScissorState toScissor(Rect rect) {

        return new ScissorState(
                true,
                rect.x,
                HEIGHT - rect.y - rect.height,
                rect.width,
                rect.height
        );
    }

    private static Rect intersect(Rect a, Rect b) {

        int left = Math.max(a.x, b.x);
        int top = Math.max(a.y, b.y);

        int right = Math.min(
                a.x + a.width,
                b.x + b.width
        );

        int bottom = Math.min(
                a.y + a.height,
                b.y + b.height
        );

        return new Rect(
                left,
                top,
                Math.max(0, right - left),
                Math.max(0, bottom - top)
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

        boolean previousScissorEnabled =
                GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);

        try (MemoryStack stack = MemoryStack.stackPush()) {

            IntBuffer previousScissorBox = stack.mallocInt(4);

            GL11.glGetIntegerv(
                    GL11.GL_SCISSOR_BOX,
                    previousScissorBox
            );

            try {
                /*
                 * The render pass correctly restored the caller's scissor
                 * state. Presentation must not inherit that clipping region.
                 */
                GL11.glDisable(GL11.GL_SCISSOR_TEST);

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

            } finally {
                try {
                    GL30.glBindFramebuffer(
                            GL30.GL_READ_FRAMEBUFFER,
                            previousRead
                    );
                } finally {
                    try {
                        GL30.glBindFramebuffer(
                                GL30.GL_DRAW_FRAMEBUFFER,
                                previousDraw
                        );
                    } finally {
                        GL11.glScissor(
                                previousScissorBox.get(0),
                                previousScissorBox.get(1),
                                previousScissorBox.get(2),
                                previousScissorBox.get(3)
                        );

                        if (previousScissorEnabled) {
                            GL11.glEnable(GL11.GL_SCISSOR_TEST);
                        } else {
                            GL11.glDisable(GL11.GL_SCISSOR_TEST);
                        }
                    }
                }
            }
        }
    }

    private static final class Rect {

        final int x;
        final int y;
        final int width;
        final int height;

        Rect(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }

    private static final class Batch {

        private final ByteBuffer data =
                ByteBuffer.allocateDirect(
                        MAX_VERTICES * BYTES_PER_VERTEX
                ).order(ByteOrder.nativeOrder());

        private int vertices;

        void addRect(
                float x,
                float y,
                float width,
                float height,
                float red,
                float green,
                float blue,
                float alpha) {

            float x2 = x + width;
            float y2 = y + height;

            putVertex(x, y, red, green, blue, alpha);
            putVertex(x2, y, red, green, blue, alpha);
            putVertex(x2, y2, red, green, blue, alpha);

            putVertex(x, y, red, green, blue, alpha);
            putVertex(x2, y2, red, green, blue, alpha);
            putVertex(x, y2, red, green, blue, alpha);
        }

        private void putVertex(
                float x,
                float y,
                float red,
                float green,
                float blue,
                float alpha) {

            if (vertices >= MAX_VERTICES) {
                throw new IllegalStateException(
                        "2D clipping batch capacity exceeded."
                );
            }

            data.putFloat(x);
            data.putFloat(y);
            data.putFloat(red);
            data.putFloat(green);
            data.putFloat(blue);
            data.putFloat(alpha);

            vertices++;
        }

        void upload(GPUBuffer buffer) {
            data.flip();
            buffer.upload(0, data);
        }

        int vertexCount() {
            return vertices;
        }
    }
}
