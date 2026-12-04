
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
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
import com.glmb.core.GPUBuffer;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

public final class LwjglMovingSquareDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;

    private static final float HALF_SIZE = 0.16f;
    private static final double MOVEMENT_SPEED = 1.2;
    private static final double MOVEMENT_RANGE = 0.55;

    private LwjglMovingSquareDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        try {

            device = GLMB.initialize(backend);

            System.out.println();
            System.out.println("========== GLMB MOVING SQUARE DEMO ==========");
            System.out.println("Creating rendering resources...");

            String vertexShaderSource = """
                    #version 330 core

                    layout(location = 0) in vec3 position;

                    void main() {
                        gl_Position = vec4(position, 1.0);
                    }
                    """;

            String fragmentShaderSource = """
                    #version 330 core

                    out vec4 fragmentColor;

                    void main() {
                        fragmentColor = vec4(0.05, 0.85, 1.0, 1.0);
                    }
                    """;

            ShaderProgram shader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            vertexShaderSource,
                            fragmentShaderSource
                    )
            );

            GPUBuffer vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            6 * 3 * Float.BYTES,
                            BufferUsage.VERTEX
                    )
            );

            VertexLayout layout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X3,
                                    0
                            )
                    ),
                    3 * Float.BYTES
            );

            VertexArray vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            layout
                    )
            );

            RenderTarget renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8
                    )
            );

            ByteBuffer vertexData = ByteBuffer.allocateDirect(
                    6 * 3 * Float.BYTES
            ).order(ByteOrder.nativeOrder());

            long window = backend.getWindowHandle();

            System.out.println("Shader created: " + shader.isValid());
            System.out.println("Vertex buffer created: " + vertexBuffer.isValid());
            System.out.println("Vertex array created: " + vertexArray.isValid());
            System.out.println("Render target created: " + renderTarget.isValid());

            System.out.println();
            System.out.println("The cyan square is about to appear.");
            System.out.println("Close the window to stop the demo.");
            System.out.println("============================================");

            runAnimation(
                    window,
                    renderTarget,
                    shader,
                    vertexArray,
                    vertexBuffer,
                    vertexData
            );

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void runAnimation(
            long window,
            RenderTarget renderTarget,
            ShaderProgram shader,
            VertexArray vertexArray,
            GPUBuffer vertexBuffer,
            ByteBuffer vertexData) {

        while (!GLFW.glfwWindowShouldClose(window)) {

            GLFW.glfwPollEvents();

            double elapsedTime = GLFW.glfwGetTime();

            float centerX = (float) (
                    Math.sin(elapsedTime * MOVEMENT_SPEED)
                            * MOVEMENT_RANGE
            );

            updateSquareVertices(
                    vertexData,
                    vertexBuffer,
                    centerX
            );

            shader.bind();

            try {

                try (RenderPass pass = renderTarget.beginPass()) {

                    pass.clear(
                            0.025f,
                            0.035f,
                            0.075f,
                            1.0f
                    );

                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            6
                    );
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

    private static void updateSquareVertices(
            ByteBuffer vertexData,
            GPUBuffer vertexBuffer,
            float centerX) {

        float left = centerX - HALF_SIZE;
        float right = centerX + HALF_SIZE;

        float bottom = -HALF_SIZE;
        float top = HALF_SIZE;

        vertexData.clear();

        // First triangle: bottom-left, bottom-right, top-right.

        putVertex(vertexData, left, bottom);
        putVertex(vertexData, right, bottom);
        putVertex(vertexData, right, top);

        // Second triangle: bottom-left, top-right, top-left.

        putVertex(vertexData, left, bottom);
        putVertex(vertexData, right, top);
        putVertex(vertexData, left, top);

        vertexData.flip();

        vertexBuffer.upload(0, vertexData);
    }

    private static void putVertex(
            ByteBuffer buffer,
            float x,
            float y) {

        buffer.putFloat(x);
        buffer.putFloat(y);
        buffer.putFloat(0.0f);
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
}
