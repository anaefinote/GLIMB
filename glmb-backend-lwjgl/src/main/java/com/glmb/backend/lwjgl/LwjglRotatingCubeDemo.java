
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.DepthState;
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

public final class LwjglRotatingCubeDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;

    private static final int VERTEX_COUNT = 36;
    private static final int FLOATS_PER_VERTEX = 6;
    private static final int STRIDE = FLOATS_PER_VERTEX * Float.BYTES;

    private static final float NEAR_PLANE = 0.1f;
    private static final float FAR_PLANE = 100.0f;
    private static final float CAMERA_DISTANCE = 4.5f;

    private static final float FIELD_OF_VIEW =
            (float) Math.toRadians(45.0);

    /*
     * Each face contains four corners.
     * Two triangles are generated from each face.
     *
     * Every vertex contains:
     * position: x, y, z
     * color:    r, g, b
     */

    private static final float[][] FACES = {

            // Front face
            {
                    -1, -1,  1,
                     1, -1,  1,
                     1,  1,  1,
                    -1,  1,  1
            },

            // Back face
            {
                     1, -1, -1,
                    -1, -1, -1,
                    -1,  1, -1,
                     1,  1, -1
            },

            // Right face
            {
                     1, -1,  1,
                     1, -1, -1,
                     1,  1, -1,
                     1,  1,  1
            },

            // Left face
            {
                    -1, -1, -1,
                    -1, -1,  1,
                    -1,  1,  1,
                    -1,  1, -1
            },

            // Top face
            {
                    -1,  1,  1,
                     1,  1,  1,
                     1,  1, -1,
                    -1,  1, -1
            },

            // Bottom face
            {
                    -1, -1, -1,
                     1, -1, -1,
                     1, -1,  1,
                    -1, -1,  1
            }
    };

    private static final float[][] FACE_COLORS = {

            { 0.05f, 0.85f, 1.00f },  // Cyan
            { 0.85f, 0.15f, 0.90f },  // Magenta
            { 1.00f, 0.40f, 0.08f },  // Orange
            { 0.10f, 0.90f, 0.35f },  // Green
            { 1.00f, 0.85f, 0.10f },  // Yellow
            { 0.20f, 0.35f, 1.00f }   // Blue
    };

    private LwjglRotatingCubeDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        try {

            device = GLMB.initialize(backend);

            System.out.println();
            System.out.println("========== GLMB ROTATING CUBE DEMO ==========");
            System.out.println("Creating 3D rendering resources...");

            String vertexShaderSource = """
                    #version 330 core

                    layout(location = 0) in vec3 position;
                    layout(location = 1) in vec3 color;

                    out vec3 vertexColor;

                    void main() {
                        gl_Position = vec4(position, 1.0);
                        vertexColor = color;
                    }
                    """;

            String fragmentShaderSource = """
                    #version 330 core

                    in vec3 vertexColor;

                    out vec4 fragmentColor;

                    void main() {
                        fragmentColor = vec4(vertexColor, 1.0);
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
                            VERTEX_COUNT
                                    * FLOATS_PER_VERTEX
                                    * Float.BYTES,
                            BufferUsage.VERTEX
                    )
            );

            VertexLayout layout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X3,
                                    0
                            ),
                            new VertexAttribute(
                                    1,
                                    VertexFormat.FLOAT32X3,
                                    3 * Float.BYTES
                            )
                    ),
                    STRIDE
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
                            TextureFormat.RGBA8,
                            true
                    )
            );

            ByteBuffer vertexData = ByteBuffer.allocateDirect(
                    VERTEX_COUNT
                            * FLOATS_PER_VERTEX
                            * Float.BYTES
            ).order(ByteOrder.nativeOrder());

            long window = backend.getWindowHandle();

            System.out.println("Shader created: " + shader.isValid());
            System.out.println("Vertex buffer created: " + vertexBuffer.isValid());
            System.out.println("Vertex array created: " + vertexArray.isValid());
            System.out.println("Render target created: " + renderTarget.isValid());

            System.out.println(
                    "Depth buffer enabled: "
                            + renderTarget.getDescriptor().hasDepthBuffer()
            );

            System.out.println();
            System.out.println("The rotating 3D cube is about to appear.");
            System.out.println("Close the window to stop the demo.");
            System.out.println("=============================================");

            runAnimation(
                    window,
                    (LwjglRenderTarget) renderTarget,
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
            LwjglRenderTarget renderTarget,
            ShaderProgram shader,
            VertexArray vertexArray,
            GPUBuffer vertexBuffer,
            ByteBuffer vertexData) {

        while (!GLFW.glfwWindowShouldClose(window)) {

            GLFW.glfwPollEvents();

            double elapsedTime = GLFW.glfwGetTime();

            float rotationX = (float) (elapsedTime * 0.65);
            float rotationY = (float) (elapsedTime * 0.90);

            updateCubeVertices(
                    vertexData,
                    vertexBuffer,
                    rotationX,
                    rotationY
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

                    pass.clearDepth(1.0f);

                    pass.setDepthState(DepthState.DEFAULT);

                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            VERTEX_COUNT
                    );
                }

            } finally {

                shader.unbind();
            }

            present(window, renderTarget);

            GLFW.glfwSwapBuffers(window);
        }
    }

    private static void updateCubeVertices(
            ByteBuffer vertexData,
            GPUBuffer vertexBuffer,
            float rotationX,
            float rotationY) {

        float cosX = (float) Math.cos(rotationX);
        float sinX = (float) Math.sin(rotationX);

        float cosY = (float) Math.cos(rotationY);
        float sinY = (float) Math.sin(rotationY);

        float aspectRatio = (float) WIDTH / HEIGHT;

        float focalLength = (float) (
                1.0 / Math.tan(FIELD_OF_VIEW / 2.0)
        );

        float depthA = -(FAR_PLANE + NEAR_PLANE)
                / (FAR_PLANE - NEAR_PLANE);

        float depthB = -(2.0f * FAR_PLANE * NEAR_PLANE)
                / (FAR_PLANE - NEAR_PLANE);

        vertexData.clear();

        for (int face = 0; face < FACES.length; face++) {

            float[] corners = FACES[face];
            float[] color = FACE_COLORS[face];

            int[] triangleIndices = {
                    0, 1, 2,
                    0, 2, 3
            };

            for (int cornerIndex : triangleIndices) {

                int offset = cornerIndex * 3;

                float x = corners[offset];
                float y = corners[offset + 1];
                float z = corners[offset + 2];

                // Rotate around the X axis.

                float rotatedY = y * cosX - z * sinX;
                float rotatedZ = y * sinX + z * cosX;

                // Rotate around the Y axis.

                float finalX = x * cosY + rotatedZ * sinY;
                float finalZ = -x * sinY + rotatedZ * cosY;

                // Move the cube away from the camera.

                float viewZ = finalZ - CAMERA_DISTANCE;
                float cameraDepth = -viewZ;

                // Perspective projection.

                float projectedX =
                        (finalX * focalLength / aspectRatio)
                                / cameraDepth;

                float projectedY =
                        (rotatedY * focalLength)
                                / cameraDepth;

                // OpenGL normalized device depth.

                float projectedZ =
                        (depthA * viewZ + depthB)
                                / cameraDepth;

                vertexData.putFloat(projectedX);
                vertexData.putFloat(projectedY);
                vertexData.putFloat(projectedZ);

                vertexData.putFloat(color[0]);
                vertexData.putFloat(color[1]);
                vertexData.putFloat(color[2]);
            }
        }

        vertexData.flip();

        vertexBuffer.upload(0, vertexData);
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
