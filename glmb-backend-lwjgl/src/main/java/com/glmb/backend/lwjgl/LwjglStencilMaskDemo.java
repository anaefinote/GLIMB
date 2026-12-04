
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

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

public final class LwjglStencilMaskDemo {

    private static final int INITIAL_VALUE = 0b1010;

    private static final int[][] MASK_TESTS = {
            // Name, write mask, operation reference, read mask,
            // comparison reference, expected pass (1 or 0).
            {
                    0,  // Read mask: masked comparison passes.
                    0,
                    0,
                    0b0011,
                    0b0010,
                    1
            },
            {
                    1,  // Read mask: masked comparison rejects.
                    0,
                    0,
                    0b0011,
                    0b0000,
                    0
            },
            {
                    2,  // Write mask preserves unselected bits.
                    0b0101,
                    0b1111,
                    -1,
                    0b1111,
                    1
            },
            {
                    3,  // Combined read and write masks.
                    0b0101,
                    0b1111,
                    0b1101,
                    0b1101,
                    1
            }
    };

    private static final String[] MASK_TEST_NAMES = {
            "READ MASK - MATCH",
            "READ MASK - REJECT",
            "WRITE MASK - PRESERVE BITS",
            "COMBINED READ AND WRITE MASKS"
    };

    private LwjglStencilMaskDemo() {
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
                    "========== GLMB STENCIL MASK TEST =========="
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
                        "Stencil mask shader is invalid."
                );
            }

            System.out.println("Stencil mask shader compiled.");

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            144,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertices = ByteBuffer.allocateDirect(144)
                    .order(ByteOrder.nativeOrder());

            putTriangle(vertices, 0.0f, 1.0f, 0.0f);
            putTriangle(vertices, 1.0f, 0.0f, 0.0f);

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
                    "Testing stencil read and write masks."
            );

            for (int i = 0; i < MASK_TESTS.length; i++) {

                int[] test = MASK_TESTS[i];

                int testType = test[0];
                int writeMask = test[1];
                int operationReference = test[2];
                int readMask = test[3];
                int comparisonReference = test[4];
                boolean expectedPass = test[5] == 1;

                System.out.println();
                System.out.println(
                        "----- " + MASK_TEST_NAMES[i] + " -----"
                );

                Operation operation =
                        testType >= 2
                                ? Operation.REPLACE
                                : Operation.KEEP;

                try (RenderPass pass =
                             renderTarget.beginPass()) {

                    pass.clear(
                            0.0f,
                            1.0f,
                            0.0f,
                            1.0f
                    );

                    pass.clearDepth(1.0f);
                    pass.clearStencil(INITIAL_VALUE);

                    pass.setDepthState(
                            DepthState.DISABLED
                    );

                    /*
                     * First draw:
                     *
                     * Execute the selected stencil operation.
                     *
                     * Read-mask tests use KEEP, leaving the
                     * initial stencil value unchanged.
                     *
                     * Write-mask tests use REPLACE, allowing
                     * us to verify the masked result.
                     */

                    pass.setStencilState(
                            new StencilState(
                                    true,
                                    Comparison.ALWAYS,
                                    operationReference,
                                    -1,
                                    writeMask,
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
                     * Verify the resulting stencil value.
                     *
                     * OpenGL compares:
                     *
                     * reference & readMask
                     *
                     * against:
                     *
                     * storedStencil & readMask
                     *
                     * The red triangle appears only if the
                     * comparison passes.
                     */

                    pass.setStencilState(
                            new StencilState(
                                    true,
                                    Comparison.EQUAL,
                                    comparisonReference,
                                    readMask,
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

                boolean testPassed =
                        actualPass == expectedPass;

                if (testPassed) {
                    passed++;
                } else {
                    failed++;
                }

                System.out.println(
                        "Initial stencil: "
                                + INITIAL_VALUE
                                + " (" + binary(INITIAL_VALUE) + ")"
                );

                System.out.println(
                        "Write mask: "
                                + writeMask
                                + " | Read mask: "
                                + readMask
                );

                System.out.println(
                        "Operation reference: "
                                + operationReference
                );

                System.out.println(
                        "Comparison reference: "
                                + comparisonReference
                );

                System.out.println(
                        "Expected comparison: "
                                + (expectedPass ? "PASS" : "REJECT")
                );

                System.out.println(
                        "Actual RGBA: "
                                + pixel[0] + ", "
                                + pixel[1] + ", "
                                + pixel[2] + ", "
                                + pixel[3]
                );

                System.out.println(
                        testPassed ? "PASS" : "FAIL"
                );
            }

            System.out.println();
            System.out.println(
                    "----- FRONT/BACK STATE RESTORATION -----"
            );

            boolean restorationPassed =
                    testStencilStateRestoration(renderTarget);

            if (restorationPassed) {
                passed++;
            } else {
                failed++;
            }

            shader.unbind();

            System.out.println();
            System.out.println(
                    "========== STENCIL MASK RESULTS =========="
            );

            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (passed != 5 || failed != 0) {

                throw new IllegalStateException(
                        "Stencil mask verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: Stencil read masks, write masks, "
                            + "combined masks, and front/back "
                            + "state restoration passed GPU verification."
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

    private static boolean testStencilStateRestoration(
            RenderTarget renderTarget) {

        /*
         * Establish deliberately different front and back
         * stencil configurations using raw OpenGL.
         *
         * GLMB must preserve both independently when the
         * render pass closes.
         */

        LwjglGraphicsBackend.contextGL().glStencilFuncSeparate(
                GL11.GL_FRONT,
                GL11.GL_GREATER,
                3,
                0x3C
        );

        LwjglGraphicsBackend.contextGL().glStencilMaskSeparate(
                GL11.GL_FRONT,
                0x55
        );

        LwjglGraphicsBackend.contextGL().glStencilOpSeparate(
                GL11.GL_FRONT,
                GL11.GL_INVERT,
                GL11.GL_KEEP,
                GL11.GL_REPLACE
        );

        LwjglGraphicsBackend.contextGL().glStencilFuncSeparate(
                GL11.GL_BACK,
                GL11.GL_LEQUAL,
                6,
                0xA5
        );

        LwjglGraphicsBackend.contextGL().glStencilMaskSeparate(
                GL11.GL_BACK,
                0xAA
        );

        LwjglGraphicsBackend.contextGL().glStencilOpSeparate(
                GL11.GL_BACK,
                GL11.GL_ZERO,
                GL11.GL_INCR,
                GL11.GL_DECR
        );

        LwjglGraphicsBackend.contextGL().glEnable(GL11.GL_STENCIL_TEST);

        /*
         * Begin and close a GLMB pass after changing its
         * stencil state. Closing must restore the external
         * front and back configurations.
         */

        try (RenderPass pass = renderTarget.beginPass()) {

            pass.setStencilState(
                    new StencilState(
                            true,
                            Comparison.ALWAYS,
                            9,
                            0x0F,
                            0x0F,
                            Operation.ZERO,
                            Operation.INCREMENT_CLAMP,
                            Operation.DECREMENT_CLAMP
                    )
            );
        }

        boolean frontCorrect =
                LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_STENCIL_FUNC)
                        == GL11.GL_GREATER
                && LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_STENCIL_REF) == 3
                && LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_STENCIL_VALUE_MASK)
                        == 0x3C
                && LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_STENCIL_WRITEMASK)
                        == 0x55
                && LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_STENCIL_FAIL)
                        == GL11.GL_INVERT
                && LwjglGraphicsBackend.contextGL().glGetInteger(
                        GL11.GL_STENCIL_PASS_DEPTH_FAIL
                ) == GL11.GL_KEEP
                && LwjglGraphicsBackend.contextGL().glGetInteger(
                        GL11.GL_STENCIL_PASS_DEPTH_PASS
                ) == GL11.GL_REPLACE;

        boolean backCorrect =
                LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_STENCIL_BACK_FUNC)
                        == GL11.GL_LEQUAL
                && LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_STENCIL_BACK_REF) == 6
                && LwjglGraphicsBackend.contextGL().glGetInteger(
                        GL20.GL_STENCIL_BACK_VALUE_MASK
                ) == 0xA5
                && LwjglGraphicsBackend.contextGL().glGetInteger(
                        GL20.GL_STENCIL_BACK_WRITEMASK
                ) == 0xAA
                && LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_STENCIL_BACK_FAIL)
                        == GL11.GL_ZERO
                && LwjglGraphicsBackend.contextGL().glGetInteger(
                        GL20.GL_STENCIL_BACK_PASS_DEPTH_FAIL
                ) == GL11.GL_INCR
                && LwjglGraphicsBackend.contextGL().glGetInteger(
                        GL20.GL_STENCIL_BACK_PASS_DEPTH_PASS
                ) == GL11.GL_DECR;

        boolean enabled =
                LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_STENCIL_TEST);

        boolean success =
                frontCorrect && backCorrect && enabled;

        System.out.println(
                "Front-face configuration restored: "
                        + (frontCorrect ? "YES" : "NO")
        );

        System.out.println(
                "Back-face configuration restored: "
                        + (backCorrect ? "YES" : "NO")
        );

        System.out.println(
                "Stencil-test enable state restored: "
                        + (enabled ? "YES" : "NO")
        );

        System.out.println(
                success ? "PASS" : "FAIL"
        );

        return success;
    }

    private static String binary(int value) {
        return String.format("%8s",
                Integer.toBinaryString(value & 0xFF))
                .replace(' ', '0');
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
