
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

public final class LwjglDepthWriteDemo {

    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;
    private static final int CENTER_X = WIDTH / 2;
    private static final int CENTER_Y = HEIGHT / 2;

    private static final String VERTEX_SHADER = """
            #version 330 core

            layout(location = 0) in vec3 aPosition;
            layout(location = 1) in vec3 aColor;

            out vec3 vColor;

            void main() {
                gl_Position = vec4(aPosition, 1.0);
                vColor = aColor;
            }
            """;

    private static final String FRAGMENT_SHADER = """
            #version 330 core

            in vec3 vColor;
            out vec4 fragColor;

            void main() {
                fragColor = vec4(vColor, 1.0);
            }
            """;

    private LwjglDepthWriteDemo() {
    }

    public static void main(String[] args) {

        GLMBDevice device = null;

        try {
            System.out.println();
            System.out.println("========== GLMB DEPTH WRITE TEST ==========");

            LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            RenderTarget renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8,
                            true));

            System.out.println("64x64 render target with depth buffer created.");

            ShaderProgram shader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            VERTEX_SHADER,
                            FRAGMENT_SHADER));

            System.out.println("Depth-write test shader compiled.");

            /*
             * Two identical screen-space triangles:
             *
             * Triangle 1:
             *   Near, green, Z = -0.5
             *
             * Triangle 2:
             *   Far, red, Z = +0.5
             *
             * The near triangle is drawn first.
             */
            ByteBuffer vertices = ByteBuffer
                    .allocateDirect(144)
                    .order(ByteOrder.nativeOrder());

            putTriangle(vertices, -0.5f, 0.0f, 1.0f, 0.0f);
            putTriangle(vertices, 0.5f, 1.0f, 0.0f, 0.0f);

            vertices.flip();

            GPUBuffer vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(144, BufferUsage.VERTEX));

            vertexBuffer.upload(0, vertices);

            VertexLayout layout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X3,
                                    0),
                            new VertexAttribute(
                                    1,
                                    VertexFormat.FLOAT32X3,
                                    12)),
                    24);

            VertexArray vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            layout));

            System.out.println("Test geometry created.");

            int passed = 0;
            int failed = 0;

            /*
             * TEST 1
             *
             * The near green triangle passes the depth test but does not
             * write its depth value.
             *
             * The farther red triangle should therefore also pass.
             *
             * Expected center pixel: RED.
             */
            System.out.println();
            System.out.println("----- TEST 1: DEPTH WRITES DISABLED -----");

            try (RenderPass pass = renderTarget.beginPass()) {

                pass.clear(0.0f, 0.0f, 0.0f, 1.0f);
                pass.clearDepth(1.0f);

                shader.bind();

                pass.setDepthState(
                        new DepthState(
                                true,
                                DepthState.Comparison.LESS,
                                false));

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0,
                        3);

                pass.setDepthState(
                        new DepthState(
                                true,
                                DepthState.Comparison.LESS,
                                true));

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        3,
                        3);

                shader.unbind();
            }

            int[] noWritePixel = ((LwjglRenderTarget) renderTarget)
                    .readPixel(CENTER_X, CENTER_Y);

            boolean noWritePassed = isRed(noWritePixel);

            printResult(
                    "Depth writes disabled",
                    "RED",
                    noWritePixel,
                    noWritePassed);

            if (noWritePassed) {
                passed++;
            } else {
                failed++;
            }

            /*
             * TEST 2
             *
             * The near green triangle passes the depth test and writes
             * its depth value.
             *
             * The farther red triangle should now fail the LESS test.
             *
             * Expected center pixel: GREEN.
             */
            System.out.println();
            System.out.println("----- TEST 2: DEPTH WRITES ENABLED -----");

            try (RenderPass pass = renderTarget.beginPass()) {

                pass.clear(0.0f, 0.0f, 0.0f, 1.0f);
                pass.clearDepth(1.0f);

                shader.bind();

                pass.setDepthState(
                        new DepthState(
                                true,
                                DepthState.Comparison.LESS,
                                true));

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0,
                        3);

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        3,
                        3);

                shader.unbind();
            }

            int[] writePixel = ((LwjglRenderTarget) renderTarget)
                    .readPixel(CENTER_X, CENTER_Y);

            boolean writePassed = isGreen(writePixel);

            printResult(
                    "Depth writes enabled",
                    "GREEN",
                    writePixel,
                    writePassed);

            if (writePassed) {
                passed++;
            } else {
                failed++;
            }

            /*
             * Final results.
             */
            System.out.println();
            System.out.println("========== DEPTH WRITE RESULTS ==========");
            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (passed == 2 && failed == 0) {
                System.out.println();
                System.out.println(
                        "SUCCESS: Depth writing can be independently enabled and disabled.");
            } else {
                throw new IllegalStateException(
                        "Depth-write verification failed.");
            }

            System.out.println("==========================================");

            /*
             * Release resources.
             */
            vertexArray.close();
            vertexBuffer.close();
            shader.close();
            renderTarget.close();

        } finally {
            if (device != null && device.isOpen()) {
                device.close();
            }

            System.out.println("GLMB LWJGL Backend shut down.");
        }
    }

    private static void putTriangle(
            ByteBuffer buffer,
            float z,
            float red,
            float green,
            float blue) {

        putVertex(buffer, -0.8f, -0.8f, z, red, green, blue);
        putVertex(buffer, 0.8f, -0.8f, z, red, green, blue);
        putVertex(buffer, 0.0f, 0.8f, z, red, green, blue);
    }

    private static void putVertex(
            ByteBuffer buffer,
            float x,
            float y,
            float z,
            float red,
            float green,
            float blue) {

        buffer.putFloat(x);
        buffer.putFloat(y);
        buffer.putFloat(z);

        buffer.putFloat(red);
        buffer.putFloat(green);
        buffer.putFloat(blue);
    }

    private static boolean isRed(int[] pixel) {
        return pixel[0] > 200
                && pixel[1] < 50
                && pixel[2] < 50
                && pixel[3] > 200;
    }

    private static boolean isGreen(int[] pixel) {
        return pixel[0] < 50
                && pixel[1] > 200
                && pixel[2] < 50
                && pixel[3] > 200;
    }

    private static void printResult(
            String testName,
            String expected,
            int[] actual,
            boolean passed) {

        System.out.println(
                testName
                        + " | Expected: " + expected
                        + " | Actual RGBA: "
                        + actual[0] + ", "
                        + actual[1] + ", "
                        + actual[2] + ", "
                        + actual[3]
                        + " | " + (passed ? "PASS" : "FAIL"));
    }
}
