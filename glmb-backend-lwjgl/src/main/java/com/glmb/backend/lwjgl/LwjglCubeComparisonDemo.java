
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

/**
 * Controlled comparison of CPU-side and GPU-side cube
 * transformations.
 *
 * LEFT:
 *   CPU transforms and projects every vertex before upload.
 *
 * RIGHT:
 *   Original geometry is uploaded once. The GPU applies
 *   model, view, and projection matrices in the vertex shader.
 *
 * Both implementations use:
 *   - Identical geometry and vertex colours
 *   - Identical animation angles and timing
 *   - Identical projection parameters
 *   - Identical render-target dimensions and formats
 *   - Identical depth-buffer configuration
 *
 * Press SPACE to compare the actual RGBA pixels in both
 * offscreen render targets.
 *
 * This class does not modify existing GLMB demos or APIs.
 */
public final class LwjglCubeComparisonDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;

    private static final int WINDOW_WIDTH = WIDTH * 2;
    private static final int WINDOW_HEIGHT = HEIGHT;

    private static final int VERTEX_COUNT = 36;
    private static final int FLOATS_PER_VERTEX = 6;

    private static final int STRIDE =
            FLOATS_PER_VERTEX * Float.BYTES;

    private static final int BYTES_PER_PIXEL = 4;

    private static final int PIXEL_COUNT =
            WIDTH * HEIGHT;

    private static final int IMAGE_BYTE_COUNT =
            PIXEL_COUNT * BYTES_PER_PIXEL;

    private static final float NEAR_PLANE = 0.1f;
    private static final float FAR_PLANE = 100.0f;
    private static final float CAMERA_DISTANCE = 4.5f;

    private static final float FIELD_OF_VIEW =
            (float) Math.toRadians(45.0);

    private static final float BACKGROUND_RED = 0.025f;
    private static final float BACKGROUND_GREEN = 0.035f;
    private static final float BACKGROUND_BLUE = 0.075f;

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

    private LwjglCubeComparisonDemo() {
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
                    WINDOW_WIDTH,
                    WINDOW_HEIGHT
            );

            GLFW.glfwSetWindowTitle(
                    window,
                    "GLMB Comparison | LEFT: CPU | RIGHT: GPU"
            );

            GLFW.glfwPollEvents();

            System.out.println();
            System.out.println(
                    "================================================"
            );
            System.out.println(
                    "       GLMB CPU vs GPU CUBE COMPARISON"
            );
            System.out.println(
                    "================================================"
            );

            System.out.println(
                    "LEFT  : CPU vertex transformation"
            );

            System.out.println(
                    "RIGHT : GPU matrix transformation"
            );

            System.out.println(
                    "Geometry: identical"
            );

            System.out.println(
                    "Render targets: 800 x 600 each"
            );

            System.out.println(
                    "Colour format: RGBA8"
            );

            System.out.println(
                    "Depth buffer: enabled on both"
            );

            System.out.println(
                    "Animation: shared clock and angles"
            );

            System.out.println();
            System.out.println(
                    "Press SPACE to compare framebuffer pixels."
            );

            System.out.println(
                    "Close the window to stop the demo."
            );

            System.out.println(
                    "================================================"
            );

            runComparison(backend, window);

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void runComparison(
            LwjglGraphicsBackend backend,
            long window) {

        String cpuVertexShaderSource = """
                #version 330 core

                layout(location = 0) in vec3 position;
                layout(location = 1) in vec3 color;

                out vec3 vertexColor;

                void main() {

                    gl_Position = vec4(position, 1.0);

                    vertexColor = color;
                }
                """;

        String gpuVertexShaderSource = """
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

        ShaderProgram cpuShader =
                backend.createShaderProgram(
                        new ShaderProgramDescriptor(
                                cpuVertexShaderSource,
                                fragmentShaderSource
                        )
                );

        ShaderProgram gpuShader =
                backend.createShaderProgram(
                        new ShaderProgramDescriptor(
                                gpuVertexShaderSource,
                                fragmentShaderSource
                        )
                );

        int bufferSize =
                VERTEX_COUNT
                        * FLOATS_PER_VERTEX
                        * Float.BYTES;

        GPUBuffer cpuVertexBuffer =
                backend.createBuffer(
                        new BufferDescriptor(
                                bufferSize,
                                BufferUsage.VERTEX
                        )
                );

        GPUBuffer gpuVertexBuffer =
                backend.createBuffer(
                        new BufferDescriptor(
                                bufferSize,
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

        VertexArray cpuVertexArray =
                backend.createVertexArray(
                        new VertexArrayDescriptor(
                                cpuVertexBuffer,
                                null,
                                layout
                        )
                );

        VertexArray gpuVertexArray =
                backend.createVertexArray(
                        new VertexArrayDescriptor(
                                gpuVertexBuffer,
                                null,
                                layout
                        )
                );

        RenderTarget cpuRenderTarget =
                backend.createRenderTarget(
                        new RenderTargetDescriptor(
                                WIDTH,
                                HEIGHT,
                                TextureFormat.RGBA8,
                                true
                        )
                );

        RenderTarget gpuRenderTarget =
                backend.createRenderTarget(
                        new RenderTargetDescriptor(
                                WIDTH,
                                HEIGHT,
                                TextureFormat.RGBA8,
                                true
                        )
                );

        LwjglRenderTarget cpuTarget =
                (LwjglRenderTarget) cpuRenderTarget;

        LwjglRenderTarget gpuTarget =
                (LwjglRenderTarget) gpuRenderTarget;

        /*
         * Keep the original geometry in ordinary CPU memory.
         * Both implementations start with these exact values.
         */
        float[] originalVertices =
                createOriginalCubeVertices();

        /*
         * GPU implementation receives its original geometry
         * exactly once.
         */
        ByteBuffer gpuVertexData =
                allocateVertexBuffer();

        putOriginalVertices(
                gpuVertexData,
                originalVertices
        );

        gpuVertexBuffer.upload(
                0,
                gpuVertexData
        );

        /*
         * CPU implementation reuses this direct buffer.
         * Its projected vertices are uploaded every frame.
         */
        ByteBuffer cpuVertexData =
                allocateVertexBuffer();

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

        System.out.println();
        System.out.println(
                "CPU shader created: " + cpuShader.isValid()
        );

        System.out.println(
                "GPU shader created: " + gpuShader.isValid()
        );

        System.out.println(
                "CPU vertex array created: "
                        + cpuVertexArray.isValid()
        );

        System.out.println(
                "GPU vertex array created: "
                        + gpuVertexArray.isValid()
        );

        System.out.println(
                "CPU render target created: "
                        + cpuTarget.isValid()
        );

        System.out.println(
                "GPU render target created: "
                        + gpuTarget.isValid()
        );

        System.out.println(
                "Original GPU geometry uploaded once: true"
        );

        System.out.println();

        runAnimation(
                window,
                cpuTarget,
                gpuTarget,
                cpuShader,
                gpuShader,
                cpuVertexBuffer,
                cpuVertexArray,
                gpuVertexArray,
                originalVertices,
                cpuVertexData,
                viewMatrix,
                projectionMatrix
        );
    }

    private static ByteBuffer allocateVertexBuffer() {

        return ByteBuffer.allocateDirect(
                VERTEX_COUNT
                        * FLOATS_PER_VERTEX
                        * Float.BYTES
        ).order(ByteOrder.nativeOrder());
    }

    private static float[] createOriginalCubeVertices() {

        float[] vertices =
                new float[
                        VERTEX_COUNT * FLOATS_PER_VERTEX
                ];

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

    private static void putOriginalVertices(
            ByteBuffer destination,
            float[] vertices) {

        destination.clear();

        for (float value : vertices) {
            destination.putFloat(value);
        }

        destination.flip();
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

            /*
             * First rotate around X.
             */
            float rotatedY =
                    y * cosX - z * sinX;

            float rotatedZ =
                    y * sinX + z * cosX;

            /*
             * Then rotate around Y.
             */
            float finalX =
                    x * cosY + rotatedZ * sinY;

            float finalZ =
                    -x * sinY + rotatedZ * cosY;

            /*
             * Apply the camera translation.
             */
            float viewZ =
                    finalZ - CAMERA_DISTANCE;

            float cameraDepth = -viewZ;

            /*
             * CPU-side perspective projection.
             *
             * The resulting coordinates are NDC coordinates.
             * Therefore the CPU shader uses clip-space W = 1.
             */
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

            /*
             * Preserve the original face colour.
             */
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
            LwjglRenderTarget cpuTarget,
            LwjglRenderTarget gpuTarget,
            ShaderProgram cpuShader,
            ShaderProgram gpuShader,
            GPUBuffer cpuVertexBuffer,
            VertexArray cpuVertexArray,
            VertexArray gpuVertexArray,
            float[] originalVertices,
            ByteBuffer cpuVertexData,
            Matrix4 viewMatrix,
            Matrix4 projectionMatrix) {

        double startTime = GLFW.glfwGetTime();

        boolean spaceWasDown = false;

        while (!GLFW.glfwWindowShouldClose(window)) {

            GLFW.glfwPollEvents();

            /*
             * Both implementations use this exact pair of angles.
             */
            double elapsedTime =
                    GLFW.glfwGetTime() - startTime;

            float rotationX =
                    (float) (elapsedTime * 0.65);

            float rotationY =
                    (float) (elapsedTime * 0.90);

            /*
             * LEFT: CPU transformation and projection.
             */
            transformCpuVertices(
                    originalVertices,
                    cpuVertexData,
                    rotationX,
                    rotationY
            );

            cpuVertexBuffer.upload(
                    0,
                    cpuVertexData
            );

            cpuShader.bind();

            try {

                try (RenderPass pass =
                             cpuTarget.beginPass()) {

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
                            cpuVertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            VERTEX_COUNT
                    );
                }

            } finally {

                cpuShader.unbind();
            }

            /*
             * RIGHT: GPU model, view, and projection.
             *
             * The original GPU vertex buffer is never updated
             * during animation.
             */
            Matrix4 modelMatrix =
                    Matrix4.rotationY(rotationY)
                            .multiply(
                                    Matrix4.rotationX(rotationX)
                            );

            gpuShader.bind();

            try {

                gpuShader.setMatrix4(
                        "uModel",
                        modelMatrix
                );

                gpuShader.setMatrix4(
                        "uView",
                        viewMatrix
                );

                gpuShader.setMatrix4(
                        "uProjection",
                        projectionMatrix
                );

                try (RenderPass pass =
                             gpuTarget.beginPass()) {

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
                            gpuVertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            VERTEX_COUNT
                    );
                }

            } finally {

                gpuShader.unbind();
            }

            /*
             * SPACE triggers one controlled pixel comparison.
             */
            boolean spaceDown =
                    GLFW.glfwGetKey(
                            window,
                            GLFW.GLFW_KEY_SPACE
                    ) == GLFW.GLFW_PRESS;

            if (spaceDown && !spaceWasDown) {

                compareFramebufferPixels(
                        cpuTarget,
                        gpuTarget,
                        rotationX,
                        rotationY
                );
            }

            spaceWasDown = spaceDown;

            /*
             * Present both completed render targets.
             */
            presentSideBySide(
                    window,
                    cpuTarget,
                    gpuTarget
            );

            GLFW.glfwSwapBuffers(window);
        }
    }

    private static void presentSideBySide(
            long window,
            LwjglRenderTarget cpuTarget,
            LwjglRenderTarget gpuTarget) {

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
                    GL30.GL_DRAW_FRAMEBUFFER,
                    0
            );

            GL11.glDrawBuffer(GL11.GL_BACK);

            GL11.glClearColor(
                    0.012f,
                    0.016f,
                    0.030f,
                    1.0f
            );

            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);

            try (org.lwjgl.system.MemoryStack stack =
                         org.lwjgl.system.MemoryStack.stackPush()) {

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

                if (width <= 0 || height <= 0) {
                    return;
                }

                /*
                 * Use the same destination dimensions for both
                 * images, preserving their 4:3 aspect ratio.
                 */
                int leftPanelWidth = width / 2;
                int rightPanelWidth = width - leftPanelWidth;

                int commonPanelWidth =
                        Math.min(
                                leftPanelWidth,
                                rightPanelWidth
                        );

                float scale = Math.min(
                        commonPanelWidth / (float) WIDTH,
                        height / (float) HEIGHT
                );

                int destinationWidth =
                        Math.round(WIDTH * scale);

                int destinationHeight =
                        Math.round(HEIGHT * scale);

                int destinationY =
                        (height - destinationHeight) / 2;

                int leftDestinationX =
                        (leftPanelWidth - destinationWidth) / 2;

                int rightDestinationX =
                        leftPanelWidth
                                + (rightPanelWidth
                                - destinationWidth) / 2;

                blitTarget(
                        cpuTarget,
                        leftDestinationX,
                        destinationY,
                        destinationWidth,
                        destinationHeight
                );

                blitTarget(
                        gpuTarget,
                        rightDestinationX,
                        destinationY,
                        destinationWidth,
                        destinationHeight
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

    private static void blitTarget(
            LwjglRenderTarget target,
            int destinationX,
            int destinationY,
            int destinationWidth,
            int destinationHeight) {

        GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                target.getFramebufferId()
        );

        GL11.glReadBuffer(
                GL30.GL_COLOR_ATTACHMENT0
        );

        GL30.glBlitFramebuffer(
                0,
                0,
                WIDTH,
                HEIGHT,
                destinationX,
                destinationY,
                destinationX + destinationWidth,
                destinationY + destinationHeight,
                GL11.GL_COLOR_BUFFER_BIT,
                GL11.GL_NEAREST
        );
    }

    private static void compareFramebufferPixels(
            LwjglRenderTarget cpuTarget,
            LwjglRenderTarget gpuTarget,
            float rotationX,
            float rotationY) {

        ByteBuffer cpuPixels =
                readFramebufferPixels(cpuTarget);

        ByteBuffer gpuPixels =
                readFramebufferPixels(gpuTarget);

        int differingPixels = 0;
        int maximumChannelDifference = 0;

        long totalAbsoluteDifference = 0;

        for (int pixel = 0;
             pixel < PIXEL_COUNT;
             pixel++) {

            boolean pixelDiffers = false;

            int offset =
                    pixel * BYTES_PER_PIXEL;

            for (int channel = 0;
                 channel < BYTES_PER_PIXEL;
                 channel++) {

                int cpuValue =
                        cpuPixels.get(offset + channel) & 0xFF;

                int gpuValue =
                        gpuPixels.get(offset + channel) & 0xFF;

                int difference =
                        Math.abs(cpuValue - gpuValue);

                if (difference != 0) {
                    pixelDiffers = true;
                }

                maximumChannelDifference =
                        Math.max(
                                maximumChannelDifference,
                                difference
                        );

                totalAbsoluteDifference += difference;
            }

            if (pixelDiffers) {
                differingPixels++;
            }
        }

        double meanAbsoluteDifference =
                totalAbsoluteDifference
                        / (double) IMAGE_BYTE_COUNT;

        System.out.println();
        System.out.println(
                "========== FRAMEBUFFER COMPARISON =========="
        );

        System.out.printf(
                "Rotation X: %.6f radians%n",
                rotationX
        );

        System.out.printf(
                "Rotation Y: %.6f radians%n",
                rotationY
        );

        System.out.printf(
                "Pixels differing: %d / %d (%.4f%%)%n",
                differingPixels,
                PIXEL_COUNT,
                differingPixels * 100.0 / PIXEL_COUNT
        );

        System.out.println(
                "Maximum channel difference: "
                        + maximumChannelDifference
        );

        System.out.printf(
                "Mean absolute channel difference: %.6f%n",
                meanAbsoluteDifference
        );

        System.out.println(
                "============================================="
        );
        System.out.println();
    }

    private static ByteBuffer readFramebufferPixels(
            LwjglRenderTarget target) {

        int previousReadFramebuffer =
                GL11.glGetInteger(
                        GL30.GL_READ_FRAMEBUFFER_BINDING
                );

        int previousPackAlignment =
                GL11.glGetInteger(
                        GL11.GL_PACK_ALIGNMENT
                );

        ByteBuffer pixels =
                ByteBuffer.allocateDirect(
                        IMAGE_BYTE_COUNT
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

            return pixels;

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
    }
}
