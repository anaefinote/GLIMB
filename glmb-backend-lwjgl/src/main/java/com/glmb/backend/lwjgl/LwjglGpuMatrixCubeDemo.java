
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.DepthState;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GPUBuffer;
import com.glmb.core.Matrix4;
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
 * Demonstrates GPU-side model, view, and projection
 * transformations using GLMB Matrix4 uniforms.
 *
 * Original cube geometry is uploaded once.
 * The GPU transforms every vertex in the vertex shader.
 */
public final class LwjglGpuMatrixCubeDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;

    private static final int VERTEX_COUNT = 36;
    private static final int FLOATS_PER_VERTEX = 6;
    private static final int STRIDE =
            FLOATS_PER_VERTEX * Float.BYTES;

    private static final float NEAR_PLANE = 0.1f;
    private static final float FAR_PLANE = 100.0f;
    private static final float CAMERA_DISTANCE = 4.5f;

    private static final float FIELD_OF_VIEW =
            (float) Math.toRadians(45.0);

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

    private LwjglGpuMatrixCubeDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        GLMBDevice device = null;

        try {

            device = GLMB.initialize(backend);

            System.out.println();
            System.out.println(
                    "============================================"
            );
            System.out.println(
                    " GLMB GPU MATRIX TRANSFORMED CUBE"
            );
            System.out.println(
                    "============================================"
            );

            System.out.println(
                    "Creating GPU rendering resources..."
            );

            String vertexShaderSource = """
                    #version 330 core

                    layout(location = 0) in vec3 position;
                    layout(location = 1) in vec3 color;

                    uniform mat4 uModel;
                    uniform mat4 uView;
                    uniform mat4 uProjection;

                    out vec3 vertexColor;

                    void main() {

                        gl_Position =
                            uProjection *
                            uView *
                            uModel *
                            vec4(position, 1.0);

                        vertexColor = color;
                    }
                    """;

            String fragmentShaderSource = """
                    #version 330 core

                    in vec3 vertexColor;

                    out vec4 fragmentColor;

                    void main() {

                        fragmentColor = vec4(
                            vertexColor,
                            1.0
                        );
                    }
                    """;

            ShaderProgram shader =
                    backend.createShaderProgram(
                            new ShaderProgramDescriptor(
                                    vertexShaderSource,
                                    fragmentShaderSource
                            )
                    );

            GPUBuffer vertexBuffer =
                    backend.createBuffer(
                            new BufferDescriptor(
                                    VERTEX_COUNT
                                            * FLOATS_PER_VERTEX
                                            * Float.BYTES,
                                    BufferUsage.VERTEX
                            )
                    );

            VertexLayout layout =
                    new VertexLayout(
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

            VertexArray vertexArray =
                    backend.createVertexArray(
                            new VertexArrayDescriptor(
                                    vertexBuffer,
                                    null,
                                    layout
                            )
                    );

            RenderTarget renderTarget =
                    backend.createRenderTarget(
                            new RenderTargetDescriptor(
                                    WIDTH,
                                    HEIGHT,
                                    TextureFormat.RGBA8,
                                    true
                            )
                    );

            ByteBuffer vertexData =
                    ByteBuffer.allocateDirect(
                            VERTEX_COUNT
                                    * FLOATS_PER_VERTEX
                                    * Float.BYTES
                    ).order(ByteOrder.nativeOrder());

            /*
             * Upload the original cube geometry once.
             * These vertex positions never change.
             */
            uploadOriginalCube(
                    vertexData,
                    vertexBuffer
            );

            /*
             * The view and projection matrices are constant
             * for this fixed-size demonstration.
             */
            Matrix4 viewMatrix =
                    Matrix4.translation(
                            0.0f,
                            0.0f,
                            -CAMERA_DISTANCE
                    );

            Matrix4 projectionMatrix =
                    Matrix4.perspective(
                            FIELD_OF_VIEW,
                            (float) WIDTH / HEIGHT,
                            NEAR_PLANE,
                            FAR_PLANE
                    );

            long window = backend.getWindowHandle();

            System.out.println(
                    "Shader created: " + shader.isValid()
            );

            System.out.println(
                    "Vertex buffer created: "
                            + vertexBuffer.isValid()
            );

            System.out.println(
                    "Vertex array created: "
                            + vertexArray.isValid()
            );

            System.out.println(
                    "Render target created: "
                            + renderTarget.isValid()
            );

            System.out.println(
                    "Depth buffer enabled: "
                            + renderTarget.getDescriptor()
                                    .hasDepthBuffer()
            );

            System.out.println(
                    "Original geometry uploaded once: true"
            );

            System.out.println(
                    "Model, view and projection matrices ready."
            );

            System.out.println();
            System.out.println(
                    "The GPU-transformed cube is about to appear."
            );
            System.out.println(
                    "Close the window to stop the demo."
            );
            System.out.println(
                    "============================================"
            );

            runAnimation(
                    window,
                    (LwjglRenderTarget) renderTarget,
                    shader,
                    vertexArray,
                    viewMatrix,
                    projectionMatrix
            );

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void uploadOriginalCube(
            ByteBuffer vertexData,
            GPUBuffer vertexBuffer) {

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

                vertexData.putFloat(corners[offset]);
                vertexData.putFloat(corners[offset + 1]);
                vertexData.putFloat(corners[offset + 2]);

                vertexData.putFloat(color[0]);
                vertexData.putFloat(color[1]);
                vertexData.putFloat(color[2]);
            }
        }

        vertexData.flip();

        vertexBuffer.upload(0, vertexData);
    }

    private static void runAnimation(
            long window,
            LwjglRenderTarget renderTarget,
            ShaderProgram shader,
            VertexArray vertexArray,
            Matrix4 viewMatrix,
            Matrix4 projectionMatrix) {

        while (!GLFW.glfwWindowShouldClose(window)) {

            GLFW.glfwPollEvents();

            double elapsedTime = GLFW.glfwGetTime();

            float rotationX =
                    (float) (elapsedTime * 0.65);

            float rotationY =
                    (float) (elapsedTime * 0.90);

            /*
             * Model matrix combines Y and X rotation.
             * The rightmost transformation happens first.
             */
            Matrix4 modelMatrix =
                    Matrix4.rotationY(rotationY)
                            .multiply(
                                    Matrix4.rotationX(rotationX)
                            );

            shader.bind();

            try {

                shader.setMatrix4(
                        "uModel",
                        modelMatrix
                );

                shader.setMatrix4(
                        "uView",
                        viewMatrix
                );

                shader.setMatrix4(
                        "uProjection",
                        projectionMatrix
                );

                try (RenderPass pass =
                             renderTarget.beginPass()) {

                    pass.clear(
                            0.025f,
                            0.035f,
                            0.075f,
                            1.0f
                    );

                    pass.clearDepth(1.0f);

                    pass.setDepthState(
                            DepthState.DEFAULT
                    );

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

            present(
                    window,
                    renderTarget
            );

            GLFW.glfwSwapBuffers(window);
        }
    }

    private static void present(
            long window,
            LwjglRenderTarget renderTarget) {

        int previousReadFramebuffer =
                GL11.glGetInteger(
                        GL30.GL_READ_FRAMEBUFFER_BINDING
                );

        int previousDrawFramebuffer =
                GL11.glGetInteger(
                        GL30.GL_DRAW_FRAMEBUFFER_BINDING
                );

        try {

            GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    renderTarget.getFramebufferId()
            );

            GL11.glReadBuffer(
                    GL30.GL_COLOR_ATTACHMENT0
            );

            GL30.glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    0
            );

            try (MemoryStack stack =
                         MemoryStack.stackPush()) {

                var framebufferWidth =
                        stack.mallocInt(1);

                var framebufferHeight =
                        stack.mallocInt(1);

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
