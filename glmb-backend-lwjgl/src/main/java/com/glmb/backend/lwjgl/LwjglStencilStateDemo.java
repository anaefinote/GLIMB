package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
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
import com.glmb.core.StencilState;
import com.glmb.core.StencilState.Comparison;
import com.glmb.core.StencilState.Operation;
import com.glmb.core.TextureFormat;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

public final class LwjglStencilStateDemo {

    private static final int STORED_STENCIL = 5;

    private static final int[] TEST_REFERENCES = {
            3,
            5,
            7
    };

    private static final String[] TEST_NAMES = {
            "BELOW",
            "EQUAL",
            "ABOVE"
    };

    private LwjglStencilStateDemo() {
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
                    "========== GLMB STENCIL STATE TEST =========="
            );

            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            64,
                            64,
                            TextureFormat.RGBA8,
                            true,
                            true
                    )
            );

            System.out.println(
                    "64x64 render target with depth and stencil "
                            + "attachments created."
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
                        "Stencil state shader is invalid."
                );
            }

            System.out.println("Stencil state shader compiled.");

            /*
             * One full-screen-enough triangle.
             *
             * The triangle is red. The render target is cleared
             * to green before each test.
             *
             * If stencil testing passes, the center pixel becomes
             * red. If stencil testing fails, it remains green.
             */

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            72,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertices = ByteBuffer.allocateDirect(72)
                    .order(ByteOrder.nativeOrder());

            putVertex(
                    vertices,
                    -0.8f,
                    -0.8f,
                    0.0f,
                    1.0f,
                    0.0f,
                    0.0f
            );

            putVertex(
                    vertices,
                    0.8f,
                    -0.8f,
                    0.0f,
                    1.0f,
                    0.0f,
                    0.0f
            );

            putVertex(
                    vertices,
                    0.0f,
                    0.8f,
                    0.0f,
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
                    "Stored stencil value: " + STORED_STENCIL
            );

            System.out.println(
                    "Testing all eight stencil comparisons."
            );

            for (Comparison comparison : Comparison.values()) {

                System.out.println();
                System.out.println(
                        "----- " + comparison + " -----"
                );

                for (int i = 0; i < TEST_REFERENCES.length; i++) {

                    int reference = TEST_REFERENCES[i];

                    boolean expectedPass =
                            shouldPass(
                                    comparison,
                                    reference,
                                    STORED_STENCIL
                            );

                    /*
                     * Each test starts with a known stencil value.
                     *
                     * clearStencil() initializes the entire stencil
                     * attachment, independently of the geometry.
                     *
                     * The stencil comparison then determines whether
                     * the red triangle is allowed to modify the
                     * green color target.
                     */

                    try (RenderPass pass =
                                 renderTarget.beginPass()) {

                        pass.clear(
                                0.0f,
                                1.0f,
                                0.0f,
                                1.0f
                        );

                        pass.clearDepth(1.0f);

                        pass.clearStencil(STORED_STENCIL);

                        pass.setStencilState(
                                new StencilState(
                                        true,
                                        comparison,
                                        reference,
                                        -1,
                                        -1,
                                        Operation.KEEP,
                                        Operation.KEEP,
                                        Operation.KEEP
                                )
                        );

                        pass.draw(
                                vertexArray,
                                PrimitiveTopology.TRIANGLES,
                                0,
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
                                    + " | Reference = "
                                    + reference
                                    + " | Stored = "
                                    + STORED_STENCIL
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
                    "========== STENCIL STATE RESULTS =========="
            );

            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (passed != 24 || failed != 0) {

                throw new IllegalStateException(
                        "Stencil comparison verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: All eight stencil comparison modes "
                            + "passed all three GPU tests."
            );

            System.out.println(
                    "==========================================="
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
            int reference,
            int stored) {

        /*
         * OpenGL stencil comparison semantics:
         *
         * Compare the reference value against the stored
         * stencil value.
         */

        int result = Integer.compare(reference, stored);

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