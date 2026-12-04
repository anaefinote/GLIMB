
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.DepthState;
import com.glmb.core.DepthState.Comparison;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GraphicsException;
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

public final class LwjglDepthStateDemo {

    private static final float REFERENCE_DEPTH = 0.0f;

    private static final float[] TEST_DEPTHS = {
            -0.5f,
            0.0f,
            0.5f
    };

    private static final String[] TEST_NAMES = {
            "NEARER",
            "EQUAL",
            "FARTHER"
    };

    private LwjglDepthStateDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        GLMBDevice device = null;

        RenderTarget renderTarget = null;
        ShaderProgram shader = null;
        GPUBuffer vertexBuffer = null;
        VertexArray vertexArray = null;

        int passed = 0;
        int failed = 0;

        try {

            System.out.println();
            System.out.println(
                    "========== GLMB DEPTH STATE TEST =========="
            );

            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            64,
                            64,
                            TextureFormat.RGBA8,
                            true
                    )
            );

            System.out.println(
                    "64x64 render target with depth buffer created."
            );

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

            shader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            vertexShaderSource,
                            fragmentShaderSource
                    )
            );

            if (!shader.isValid()) {
                throw new IllegalStateException(
                        "Depth state shader is invalid."
                );
            }

            System.out.println("Depth state shader compiled.");

            /*
             * Four triangles:
             *
             * Vertices 0-2:
             * Reference triangle, green, Z = 0.0.
             *
             * Vertices 3-5:
             * Near candidate, red, Z = -0.5.
             *
             * Vertices 6-8:
             * Equal candidate, red, Z = 0.0.
             *
             * Vertices 9-11:
             * Far candidate, red, Z = +0.5.
             */

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            288,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertices = ByteBuffer.allocateDirect(288)
                    .order(ByteOrder.nativeOrder());

            putTriangle(
                    vertices,
                    REFERENCE_DEPTH,
                    0.0f,
                    1.0f,
                    0.0f
            );

            putTriangle(
                    vertices,
                    -0.5f,
                    1.0f,
                    0.0f,
                    0.0f
            );

            putTriangle(
                    vertices,
                    0.0f,
                    1.0f,
                    0.0f,
                    0.0f
            );

            putTriangle(
                    vertices,
                    0.5f,
                    1.0f,
                    0.0f,
                    0.0f
            );

            vertices.flip();

            vertexBuffer.upload(0, vertices);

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
                                    12
                            )
                    ),
                    24
            );

            vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            layout
                    )
            );

            System.out.println("Test geometry created.");

            shader.bind();

            System.out.println();
            System.out.println(
                    "Testing all eight depth comparisons."
            );

            System.out.println(
                    "Reference depth: 0.0 (window depth 0.5)"
            );

            for (Comparison comparison : Comparison.values()) {

                System.out.println();
                System.out.println(
                        "----- " + comparison + " -----"
                );

                for (int i = 0; i < TEST_DEPTHS.length; i++) {

                    float candidateDepth = TEST_DEPTHS[i];

                    boolean expectedPass =
                            shouldPass(
                                    comparison,
                                    candidateDepth
                            );

                    /*
                     * Every test gets a fresh render pass.
                     *
                     * First draw the reference triangle using
                     * ALWAYS, establishing a known depth value.
                     *
                     * Then apply the comparison being tested
                     * and draw the candidate triangle.
                     */

                    try (RenderPass pass =
                                 renderTarget.beginPass()) {

                        pass.clear(
                                0.0f,
                                0.0f,
                                0.0f,
                                1.0f
                        );

                        pass.clearDepth(1.0f);

                        pass.setDepthState(
                                new DepthState(
                                        true,
                                        Comparison.ALWAYS,
                                        true
                                )
                        );

                        pass.draw(
                                vertexArray,
                                PrimitiveTopology.TRIANGLES,
                                0,
                                3
                        );

                        pass.setDepthState(
                                new DepthState(
                                        true,
                                        comparison,
                                        true
                                )
                        );

                        pass.draw(
                                vertexArray,
                                PrimitiveTopology.TRIANGLES,
                                (i + 1) * 3,
                                3
                        );
                    }

                    int[] pixel =
                            ((LwjglRenderTarget) renderTarget)
                                    .readPixel(32, 32);

                    boolean actualPass =
                            pixel[0] == 255
                                    && pixel[1] == 0
                                    && pixel[2] == 0
                                    && pixel[3] == 255;

                    boolean testPassed =
                            actualPass == expectedPass;

                    if (testPassed) {
                        passed++;
                    } else {
                        failed++;
                    }

                    System.out.println(
                            TEST_NAMES[i]
                                    + " | Z = "
                                    + candidateDepth
                                    + " | Expected: "
                                    + (expectedPass ? "RED" : "GREEN")
                                    + " | Actual RGBA: "
                                    + pixel[0] + ", "
                                    + pixel[1] + ", "
                                    + pixel[2] + ", "
                                    + pixel[3]
                                    + " | "
                                    + (testPassed ? "PASS" : "FAIL")
                    );
                }
            }

            shader.unbind();

            System.out.println();
            System.out.println(
                    "========== DEPTH STATE RESULTS =========="
            );

            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (passed != 24 || failed != 0) {

                throw new IllegalStateException(
                        "Depth comparison verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: All eight depth comparison modes "
                            + "passed all three GPU tests."
            );

            System.out.println(
                    "========================================="
            );

        } catch (GraphicsException exception) {

            System.err.println(
                    "GLMB error: "
                            + exception.getError()
                            + " - "
                            + exception.getMessage()
            );

            throw exception;

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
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

    private static boolean shouldPass(
            Comparison comparison,
            float candidateDepth) {

        int result = Float.compare(
                candidateDepth,
                REFERENCE_DEPTH
        );

        return switch (comparison) {
            case NEVER -> false;
            case LESS -> result < 0;
            case EQUAL -> result == 0;
            case LESS_EQUAL -> result <= 0;
            case GREATER -> result > 0;
            case NOT_EQUAL -> result != 0;
            case GREATER_EQUAL -> result >= 0;
            case ALWAYS -> true;
        };
    }
}
