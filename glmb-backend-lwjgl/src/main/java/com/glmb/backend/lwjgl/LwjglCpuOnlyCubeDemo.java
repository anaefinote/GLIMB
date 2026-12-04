
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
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

public final class LwjglCpuOnlyCubeDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;

    private static final int VERTEX_COUNT = 36;
    private static final int FLOATS_PER_VERTEX = 6;

    private static final int STRIDE =
            FLOATS_PER_VERTEX * Float.BYTES;

    private static final int BYTES_PER_PIXEL = 4;

    private static final int IMAGE_BYTE_COUNT =
            WIDTH * HEIGHT * BYTES_PER_PIXEL;

    private static final float NEAR_PLANE = 0.1f;
    private static final float FAR_PLANE = 100.0f;
    private static final float CAMERA_DISTANCE = 4.5f;

    private static final float FIELD_OF_VIEW =
            (float) Math.toRadians(45.0);

    private static final float BACKGROUND_RED = 0.025f;
    private static final float BACKGROUND_GREEN = 0.035f;
    private static final float BACKGROUND_BLUE = 0.075f;

    private static final float[][] FACES = {

            // Front
            {
                    -1, -1,  1,
                     1, -1,  1,
                     1,  1,  1,
                    -1,  1,  1
            },

            // Back
            {
                     1, -1, -1,
                    -1, -1, -1,
                    -1,  1, -1,
                     1,  1, -1
            },

            // Right
            {
                     1, -1,  1,
                     1, -1, -1,
                     1,  1, -1,
                     1,  1,  1
            },

            // Left
            {
                    -1, -1, -1,
                    -1, -1,  1,
                    -1,  1,  1,
                    -1,  1, -1
            },

            // Top
            {
                    -1,  1,  1,
                     1,  1,  1,
                     1,  1, -1,
                    -1,  1, -1
            },

            // Bottom
            {
                    -1, -1, -1,
                     1, -1, -1,
                     1, -1,  1,
                    -1, -1,  1
            }
    };

    private static final float[][] FACE_COLORS = {

            { 0.05f, 0.85f, 1.00f },
            { 0.85f, 0.15f, 0.90f },
            { 1.00f, 0.40f, 0.08f },
            { 0.10f, 0.90f, 0.35f },
            { 1.00f, 0.85f, 0.10f },
            { 0.20f, 0.35f, 1.00f }
    };

    private LwjglCpuOnlyCubeDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        GLMBDevice device = null;

        try {

            device = GLMB.initialize(backend);

            long window = backend.getWindowHandle();

            GLFW.glfwSetWindowSize(
                    window,
                    WIDTH,
                    HEIGHT
            );

            GLFW.glfwSetWindowTitle(
                    window,
                    "GLMB | CPU-ONLY Cube Experiment"
            );

            GLFW.glfwPollEvents();

            runDemo(backend, window);

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void runDemo(
            LwjglGraphicsBackend backend,
            long window) {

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

        LwjglRenderTarget target =
                (LwjglRenderTarget) renderTarget;

        float[] originalVertices =
                createOriginalCubeVertices();

        ByteBuffer vertexData =
                ByteBuffer.allocateDirect(
                        VERTEX_COUNT
                                * FLOATS_PER_VERTEX
                                * Float.BYTES
                ).order(ByteOrder.nativeOrder());

        System.out.println();
        System.out.println("============================================");
        System.out.println("       GLMB CPU-ONLY CUBE EXPERIMENT");
        System.out.println("============================================");
        System.out.println("Shader created: " + shader.isValid());
        System.out.println("Vertex buffer created: "
                + vertexBuffer.isValid());
        System.out.println("Vertex array created: "
                + vertexArray.isValid());
        System.out.println("Render target created: "
                + target.isValid());
        System.out.println("Depth buffer: enabled");
        System.out.println();
        System.out.println("Transformation: CPU");
        System.out.println("Projection: CPU");
        System.out.println("Vertex upload: every frame");
        System.out.println();
        System.out.println("Press SPACE to capture the current frame.");
        System.out.println("Close the window to stop the demo.");
        System.out.println("============================================");

        runAnimation(
                window,
                target,
                shader,
                vertexBuffer,
                vertexArray,
                originalVertices,
                vertexData
        );
    }

    private static float[] createOriginalCubeVertices() {

        float[] vertices =
                new float[VERTEX_COUNT * FLOATS_PER_VERTEX];

        int output = 0;

        int[] triangleIndices = {
                0, 1, 2,
                0, 2, 3
        };

        for (int face = 0; face < FACES.length; face++) {

            float[] corners = FACES[face];
            float[] color = FACE_COLORS[face];

            for (int cornerIndex : triangleIndices) {

                int offset = cornerIndex * 3;

                vertices[output++] = corners[offset];
                vertices[output++] = corners[offset + 1];
                vertices[output++] = corners[offset + 2];

                vertices[output++] = color[0];
                vertices[output++] = color[1];
                vertices[output++] = color[2];
            }
        }

        return vertices;
    }

    private static void transformCpuVertices(
            float[] originalVertices,
            ByteBuffer destination,
            float rotationX,
            float rotationY) {

        float cosX = (float) Math.cos(rotationX);
        float sinX = (float) Math.sin(rotationX);

        float cosY = (float) Math.cos(rotationY);
        float sinY = (float) Math.sin(rotationY);

        float aspectRatio =
                (float) WIDTH / HEIGHT;

        float focalLength =
                (float) (
                        1.0 / Math.tan(
                                FIELD_OF_VIEW / 2.0
                        )
                );

        float depthA =
                -(FAR_PLANE + NEAR_PLANE)
                        / (FAR_PLANE - NEAR_PLANE);

        float depthB =
                -(2.0f * FAR_PLANE * NEAR_PLANE)
                        / (FAR_PLANE - NEAR_PLANE);

        destination.clear();

        for (int vertex = 0;
             vertex < VERTEX_COUNT;
             vertex++) {

            int offset =
                    vertex * FLOATS_PER_VERTEX;

            float x = originalVertices[offset];
            float y = originalVertices[offset + 1];
            float z = originalVertices[offset + 2];

            float rotatedY =
                    y * cosX - z * sinX;

            float rotatedZ =
                    y * sinX + z * cosX;

            float finalX =
                    x * cosY + rotatedZ * sinY;

            float finalZ =
                    -x * sinY + rotatedZ * cosY;

            float viewZ =
                    finalZ - CAMERA_DISTANCE;

            float cameraDepth = -viewZ;

            float projectedX =
                    (finalX * focalLength / aspectRatio)
                            / cameraDepth;

            float projectedY =
                    (rotatedY * focalLength)
                            / cameraDepth;

            float projectedZ =
                    (depthA * viewZ + depthB)
                            / cameraDepth;

            destination.putFloat(projectedX);
            destination.putFloat(projectedY);
            destination.putFloat(projectedZ);

            destination.putFloat(
                    originalVertices[offset + 3]
            );

            destination.putFloat(
                    originalVertices[offset + 4]
            );

            destination.putFloat(
                    originalVertices[offset + 5]
            );
        }

        destination.flip();
    }

    private static void runAnimation(
            long window,
            LwjglRenderTarget target,
            ShaderProgram shader,
            GPUBuffer vertexBuffer,
            VertexArray vertexArray,
            float[] originalVertices,
            ByteBuffer vertexData) {

        double startTime = GLFW.glfwGetTime();

        boolean spaceWasDown = false;

        while (!GLFW.glfwWindowShouldClose(window)) {

            GLFW.glfwPollEvents();

            double elapsedTime =
                    GLFW.glfwGetTime() - startTime;

            float rotationX =
                    (float) (elapsedTime * 0.65);

            float rotationY =
                    (float) (elapsedTime * 0.90);

            /*
             * All vertex transformations and projection
             * happen on the CPU.
             */
            transformCpuVertices(
                    originalVertices,
                    vertexData,
                    rotationX,
                    rotationY
            );

            vertexBuffer.upload(
                    0,
                    vertexData
            );

            shader.bind();

            try {

                try (RenderPass pass = target.beginPass()) {

                    pass.clear(
                            BACKGROUND_RED,
                            BACKGROUND_GREEN,
                            BACKGROUND_BLUE,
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

            boolean spaceDown =
                    GLFW.glfwGetKey(
                            window,
                            GLFW.GLFW_KEY_SPACE
                    ) == GLFW.GLFW_PRESS;

            if (spaceDown && !spaceWasDown) {

                captureFramebuffer(
                        target,
                        rotationX,
                        rotationY
                );
            }

            spaceWasDown = spaceDown;

            present(
                    window,
                    target
            );

            GLFW.glfwSwapBuffers(window);
        }
    }

    private static void present(
            long window,
            LwjglRenderTarget target) {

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
                    target.getFramebufferId()
            );

            GL11.glReadBuffer(
                    GL30.GL_COLOR_ATTACHMENT0
            );

            GL30.glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    0
            );

            GL11.glDrawBuffer(GL11.GL_BACK);

            try (org.lwjgl.system.MemoryStack stack =
                         org.lwjgl.system.MemoryStack.stackPush()) {

                var widthBuffer = stack.mallocInt(1);
                var heightBuffer = stack.mallocInt(1);

                GLFW.glfwGetFramebufferSize(
                        window,
                        widthBuffer,
                        heightBuffer
                );

                int width = widthBuffer.get(0);
                int height = heightBuffer.get(0);

                if (width <= 0 || height <= 0) {
                    return;
                }

                GL11.glClearColor(
                        0.012f,
                        0.016f,
                        0.030f,
                        1.0f
                );

                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);

                int destinationWidth =
                        Math.min(width, (int) (height * 4.0 / 3.0));

                int destinationHeight =
                        Math.min(height, (int) (width * 3.0 / 4.0));

                int x = (width - destinationWidth) / 2;
                int y = (height - destinationHeight) / 2;

                GL30.glBlitFramebuffer(
                        0, 0, WIDTH, HEIGHT,
                        x, y,
                        x + destinationWidth,
                        y + destinationHeight,
                        GL11.GL_COLOR_BUFFER_BIT,
                        GL11.GL_NEAREST
                );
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

    private static void captureFramebuffer(
            LwjglRenderTarget target,
            float rotationX,
            float rotationY) {

        ByteBuffer pixels =
                ByteBuffer.allocateDirect(IMAGE_BYTE_COUNT);

        int previousReadFramebuffer =
                GL11.glGetInteger(
                        GL30.GL_READ_FRAMEBUFFER_BINDING
                );

        int previousPackAlignment =
                GL11.glGetInteger(
                        GL11.GL_PACK_ALIGNMENT
                );

        try {

            GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    target.getFramebufferId()
            );

            GL11.glReadBuffer(
                    GL30.GL_COLOR_ATTACHMENT0
            );

            GL11.glPixelStorei(
                    GL11.GL_PACK_ALIGNMENT,
                    1
            );

            GL11.glReadPixels(
                    0,
                    0,
                    WIDTH,
                    HEIGHT,
                    GL11.GL_RGBA,
                    GL11.GL_UNSIGNED_BYTE,
                    pixels
            );

        } finally {

            GL11.glPixelStorei(
                    GL11.GL_PACK_ALIGNMENT,
                    previousPackAlignment
            );

            GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    previousReadFramebuffer
            );
        }

        String fingerprint = sha256(pixels);

        System.out.println();
        System.out.println("========== CPU FRAME CAPTURE ==========");
        System.out.printf("Rotation X: %.9f radians%n", rotationX);
        System.out.printf("Rotation Y: %.9f radians%n", rotationY);
        System.out.println("Resolution: 800 x 600");
        System.out.println("Format: RGBA8");
        System.out.println("Pipeline: CPU-only");
        System.out.println("SHA-256: " + fingerprint);
        System.out.println("=======================================");
        System.out.println();
        System.out.println("Save these two rotation values.");
        System.out.println("We will use them in the GPU-only experiment.");
        System.out.println();
    }

    private static String sha256(ByteBuffer pixels) {

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            ByteBuffer copy = pixels.duplicate();
            copy.position(0);
            copy.limit(IMAGE_BYTE_COUNT);

            digest.update(copy);

            return HexFormat.of().formatHex(
                    digest.digest()
            );

        } catch (NoSuchAlgorithmException exception) {

            throw new IllegalStateException(
                    "SHA-256 is unavailable.",
                    exception
            );
        }
    }
}
