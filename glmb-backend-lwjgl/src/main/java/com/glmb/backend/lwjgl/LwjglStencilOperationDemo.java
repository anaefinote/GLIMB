
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.DepthState;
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

public final class LwjglStencilOperationDemo {

    private static final int REPLACEMENT_VALUE = 9;

    private static final Operation[] OPERATIONS = {
            Operation.KEEP,
            Operation.ZERO,
            Operation.REPLACE,
            Operation.INCREMENT_CLAMP,
            Operation.DECREMENT_CLAMP,
            Operation.INVERT,
            Operation.INCREMENT_WRAP,
            Operation.DECREMENT_WRAP
    };

    private static final int[] INITIAL_VALUES = {
            5,
            5,
            5,
            5,
            5,
            15,
            255,
            0
    };

    private static final int[] EXPECTED_VALUES = {
            5,
            0,
            9,
            6,
            4,
            240,
            0,
            255
    };

    private LwjglStencilOperationDemo() {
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
                    "========== GLMB STENCIL OPERATION TEST =========="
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
                        "Stencil operation shader is invalid."
                );
            }

            System.out.println("Stencil operation shader compiled.");

            /*
             * Six vertices, forming two identical triangles.
             *
             * Vertices 0-2:
             * Green triangle. Performs the stencil operation.
             *
             * Vertices 3-5:
             * Red triangle. Verifies the resulting stencil value.
             *
             * The green triangle matches the clear color, so the
             * first draw does not change the visible background.
             *
             * The red triangle appears only if the stencil
             * comparison finds the expected resulting value.
             */

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            144,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertices = ByteBuffer.allocateDirect(144)
                    .order(ByteOrder.nativeOrder());

            putTriangle(
                    vertices,
                    0.0f,
                    1.0f,
                    0.0f
            );

            putTriangle(
                    vertices,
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
                    "Testing all eight stencil operations."
            );

            for (int i = 0; i < OPERATIONS.length; i++) {

                Operation operation = OPERATIONS[i];

                int initialValue = INITIAL_VALUES[i];
                int expectedValue = EXPECTED_VALUES[i];

                System.out.println();
                System.out.println(
                        "----- " + operation + " -----"
                );

                try (RenderPass pass =
                             renderTarget.beginPass()) {

                    pass.clear(
                            0.0f,
                            1.0f,
                            0.0f,
                            1.0f
                    );

                    pass.clearDepth(1.0f);
                    pass.clearStencil(initialValue);

                    /*
                     * Disable depth testing so that stencil
                     * operations are isolated from depth behavior.
                     *
                     * The stencil operation is applied when
                     * the stencil test passes and the depth
                     * test passes.
                     */

                    pass.setDepthState(
                            DepthState.DISABLED
                    );

                    /*
                     * First draw:
                     *
                     * The stencil comparison ALWAYS passes.
                     * The selected operation is executed.
                     *
                     * For REPLACE, OpenGL uses the reference
                     * value as the replacement value.
                     */

                    pass.setStencilState(
                            new StencilState(
                                    true,
                                    Comparison.ALWAYS,
                                    REPLACEMENT_VALUE,
                                    -1,
                                    -1,
                                    Operation.KEEP,
                                    Operation.KEEP,
                                    operation
                            )
                    );

                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            3
                    );

                    /*
                     * Second draw:
                     *
                     * Check whether the stencil buffer now
                     * contains the expected value.
                     *
                     * If it does, the red triangle appears.
                     * Otherwise, the green background remains.
                     */

                    pass.setStencilState(
                            new StencilState(
                                    true,
                                    Comparison.EQUAL,
                                    expectedValue,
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
                            3,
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

                boolean testPassed = actualPass;

                if (testPassed) {
                    passed++;
                } else {
                    failed++;
                }

                System.out.println(
                        "Initial: " + initialValue
                                + " | Expected stencil: "
                                + expectedValue
                                + " | Replacement reference: "
                                + REPLACEMENT_VALUE
                                + " | Actual RGBA: "
                                + pixel[0] + ", "
                                + pixel[1] + ", "
                                + pixel[2] + ", "
                                + pixel[3]
                                + " | "
                                + (testPassed ? "PASS" : "FAIL")
                );
            }

            shader.unbind();

            System.out.println();
            System.out.println(
                    "========== STENCIL OPERATION RESULTS =========="
            );

            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (passed != OPERATIONS.length || failed != 0) {

                throw new IllegalStateException(
                        "Stencil operation verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: All eight stencil operations "
                            + "passed their GPU verification tests."
            );

            System.out.println(
                    "================================================"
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
            float red,
            float green,
            float blue) {

        putVertex(
                buffer,
                -0.8f,
                -0.8f,
                0.0f,
                red,
                green,
                blue
        );

        putVertex(
                buffer,
                0.8f,
                -0.8f,
                0.0f,
                red,
                green,
                blue
        );

        putVertex(
                buffer,
                0.0f,
                0.8f,
                0.0f,
                red,
                green,
                blue
        );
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
}
