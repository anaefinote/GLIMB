
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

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
import com.glmb.core.TextureFormat;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

public final class Lwjgl2DClipSegmentDemo {

    private static final int WIDTH = 1000;
    private static final int HEIGHT = 700;

    private static final int FLOATS_PER_VERTEX = 6;
    private static final int STRIDE = FLOATS_PER_VERTEX * Float.BYTES;
    private static final int MAX_VERTICES = 3000;

    private static final String VERTEX_SHADER = """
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

    private static final String FRAGMENT_SHADER = """
            #version 330 core

            in vec4 vColor;
            out vec4 fragmentColor;

            void main() {
                fragmentColor = vColor;
            }
            """;

    private Lwjgl2DClipSegmentDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        ShaderProgram shader = null;
        GPUBuffer vertexBuffer = null;
        VertexArray vertexArray = null;
        RenderTarget target = null;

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
                    STRIDE
            );

            vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            layout
                    )
            );

            target = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8
                    )
            );

            ByteBuffer data = ByteBuffer.allocateDirect(
                    MAX_VERTICES * STRIDE
            ).order(ByteOrder.nativeOrder());

            ClipStack2D clips = new ClipStack2D(WIDTH, HEIGHT);

            GeometryBatch batch = new GeometryBatch(data);

            // Segment 1: viewport background.
            batch.beginSegment(clips.toScissorState());

            batch.rect(
                    0, 0, WIDTH, HEIGHT,
                    0.025f, 0.035f, 0.060f
            );

            batch.rect(
                    55, 55, 890, 590,
                    0.075f, 0.095f, 0.140f
            );

            batch.rect(
                    80, 80, 840, 55,
                    0.120f, 0.155f, 0.215f
            );

            batch.endSegment();

            // Segment 2: outer clipping region.
            ClipStack2D.Rect outer = clips.push(
                    110, 170, 350, 270
            );

            batch.beginSegment(clips.toScissorState());

            // This geometry intentionally extends beyond the clip.
            batch.rect(
                    65, 190, 480, 75,
                    0.12f, 0.75f, 0.94f
            );

            batch.rect(
                    145, 285, 420, 85,
                    0.95f, 0.43f, 0.17f
            );

            batch.rect(
                    75, 385, 460, 65,
                    0.24f, 0.82f, 0.43f
            );

            batch.endSegment();

            // Segment 3: nested clipping region.
            ClipStack2D.Rect nested = clips.push(
                    260, 230, 250, 130
            );

            batch.beginSegment(clips.toScissorState());

            // This geometry extends beyond both clip boundaries.
            batch.rect(
                    210, 205, 390, 190,
                    0.92f, 0.72f, 0.18f
            );

            batch.endSegment();

            clips.pop();

            // Segment 4: parent clipping restored.
            batch.beginSegment(clips.toScissorState());

            batch.rect(
                    125, 405, 410, 48,
                    0.35f, 0.48f, 0.90f
            );

            batch.endSegment();

            clips.pop();

            // Segment 5: clipping returned to viewport.
            batch.beginSegment(clips.toScissorState());

            batch.rect(
                    90, 510, 820, 3,
                    0.30f, 0.40f, 0.53f
            );

            batch.rect(
                    110, 545, 230, 45,
                    0.17f, 0.67f, 0.42f
            );

            batch.rect(
                    370, 545, 230, 45,
                    0.18f, 0.38f, 0.76f
            );

            batch.rect(
                    630, 545, 250, 45,
                    0.66f, 0.30f, 0.65f
            );

            batch.endSegment();

            batch.finish();

            long window = backend.getWindowHandle();

            System.out.println();
            System.out.println("========== GLMB GPU CLIP SEGMENTS ==========");
            System.out.println("GPU: " + backend.getGpuRenderer());
            System.out.println("Shader: " + shader.isValid());
            System.out.println("Vertex buffer: " + vertexBuffer.isValid());
            System.out.println("Vertex array: " + vertexArray.isValid());
            System.out.println("Render target: " + target.isValid());
            System.out.println("Outer clip: " + outer);
            System.out.println("Nested clip: " + nested);
            System.out.println("Vertex count: " + batch.vertexCount());
            System.out.println("Geometry uploads per frame: 1");
            System.out.println("Ordered scissor segments: " + batch.segments().size());
            System.out.println("Expected draw calls per frame: " + batch.segments().size());
            System.out.println("Close the window to stop.");
            System.out.println("=============================================");

            run(
                    window,
                    (LwjglRenderTarget) target,
                    shader,
                    vertexBuffer,
                    vertexArray,
                    batch
            );

        } finally {
            closeQuietly(target);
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
            LwjglRenderTarget target,
            ShaderProgram shader,
            GPUBuffer vertexBuffer,
            VertexArray vertexArray,
            GeometryBatch batch) {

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

                    pass.setBlendState(BlendState.ALPHA_BLENDING);
                    pass.setCullState(CullState.DISABLED);

                    // One upload contains every segment.
                    vertexBuffer.upload(0, batch.data());

                    // Each ordered segment gets its own scissor.
                    for (Segment segment : batch.segments()) {

                        pass.setScissorState(segment.scissor());

                        pass.draw(
                                vertexArray,
                                PrimitiveTopology.TRIANGLES,
                                segment.firstVertex(),
                                segment.vertexCount()
                        );
                    }
                }

            } finally {
                shader.unbind();
            }

            present(window, target);
            GLFW.glfwSwapBuffers(window);
        }
    }

    private static void present(
            long window,
            LwjglRenderTarget target) {

        int previousRead =
                GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);

        int previousDraw =
                GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);

        boolean scissorEnabled =
                GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);

        int[] oldScissor = new int[4];
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, oldScissor);

        try {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);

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

                int w = width.get(0);
                int h = height.get(0);

                if (w > 0 && h > 0) {
                    GL30.glBlitFramebuffer(
                            0, 0, WIDTH, HEIGHT,
                            0, 0, w, h,
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_LINEAR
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

            GL11.glScissor(
                    oldScissor[0],
                    oldScissor[1],
                    oldScissor[2],
                    oldScissor[3]
            );

            if (scissorEnabled) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            } else {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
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

    private record Segment(
            int firstVertex,
            int vertexCount,
            ScissorState scissor) {
    }

    private static final class GeometryBatch {

        private final ByteBuffer data;
        private final List<Segment> segments = new ArrayList<>();

        private int vertexCount;
        private int segmentStart;

        GeometryBatch(ByteBuffer data) {
            this.data = data;
        }

        void beginSegment(ScissorState scissor) {
            if (segmentStart >= 0 && vertexCount > segmentStart) {
                throw new IllegalStateException(
                        "Previous segment was not closed."
                );
            }

            segmentStart = vertexCount;
            pendingScissor = scissor;
        }

        private ScissorState pendingScissor;

        void endSegment() {
            int count = vertexCount - segmentStart;

            if (count > 0) {
                segments.add(
                        new Segment(
                                segmentStart,
                                count,
                                pendingScissor
                        )
                );
            }

            segmentStart = vertexCount;
            pendingScissor = null;
        }

        void rect(
                float x,
                float y,
                float width,
                float height,
                float r,
                float g,
                float b) {

            float x2 = x + width;
            float y2 = y + height;

            triangle(
                    x, y,
                    x2, y,
                    x2, y2,
                    r, g, b
            );

            triangle(
                    x, y,
                    x2, y2,
                    x, y2,
                    r, g, b
            );
        }

        private void triangle(
                float x1, float y1,
                float x2, float y2,
                float x3, float y3,
                float r, float g, float b) {

            putVertex(x1, y1, r, g, b);
            putVertex(x2, y2, r, g, b);
            putVertex(x3, y3, r, g, b);

            vertexCount += 3;
        }

        private void putVertex(
                float x,
                float y,
                float r,
                float g,
                float b) {

            if (vertexCount >= MAX_VERTICES) {
                throw new IllegalStateException(
                        "2D vertex capacity exceeded."
                );
            }

            data.putFloat(x);
            data.putFloat(y);
            data.putFloat(r);
            data.putFloat(g);
            data.putFloat(b);
            data.putFloat(1.0f);
        }

        void finish() {
            data.flip();
        }

        ByteBuffer data() {
            return data;
        }

        int vertexCount() {
            return vertexCount;
        }

        List<Segment> segments() {
            return List.copyOf(segments);
        }
    }
}
