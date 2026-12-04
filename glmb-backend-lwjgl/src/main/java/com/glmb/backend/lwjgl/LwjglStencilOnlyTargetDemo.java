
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

public final class LwjglStencilOnlyTargetDemo {

    private LwjglStencilOnlyTargetDemo() {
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
                    "========== GLMB STENCIL-ONLY TARGET TEST =========="
            );

            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            RenderTargetDescriptor descriptor =
                    new RenderTargetDescriptor(
                            64,
                            64,
                            TextureFormat.RGBA8,
                            false,
                            true
                    );

            System.out.println();
            System.out.println("Requested attachment configuration:");
            System.out.println("Color attachment: RGBA8");
            System.out.println(
                    "Depth attachment: "
                            + (descriptor.hasDepthBuffer()
                                    ? "ENABLED"
                                    : "DISABLED")
            );
            System.out.println(
                    "Stencil attachment: "
                            + (descriptor.hasStencilBuffer()
                                    ? "ENABLED"
                                    : "DISABLED")
            );

            renderTarget =
                    backend.createRenderTarget(descriptor);

            System.out.println();
            System.out.println(
                    "64x64 stencil-only render target created."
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
                        "Stencil-only test shader is invalid."
                );
            }

            System.out.println(
                    "Stencil-only test shader compiled."
            );

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            72,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertices =
                    ByteBuffer.allocateDirect(72)
                            .order(ByteOrder.nativeOrder());

            putVertex(vertices, -0.8f, -0.8f, 0.0f);
            putVertex(vertices, 0.8f, -0.8f, 0.0f);
            putVertex(vertices, 0.0f, 0.8f, 0.0f);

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

            System.out.println();
            System.out.println(
                    "----- INDEPENDENT ATTACHMENT CONFIGURATION -----"
            );

            boolean descriptorCorrect =
                    !descriptor.hasDepthBuffer()
                            && descriptor.hasStencilBuffer();

            System.out.println(
                    "Depth disabled: "
                            + (!descriptor.hasDepthBuffer()
                                    ? "YES"
                                    : "NO")
            );

            System.out.println(
                    "Stencil enabled: "
                            + (descriptor.hasStencilBuffer()
                                    ? "YES"
                                    : "NO")
            );

            if (descriptorCorrect) {
                passed++;
            } else {
                failed++;
            }

            System.out.println(
                    descriptorCorrect ? "PASS" : "FAIL"
            );

            shader.bind();

            System.out.println();
            System.out.println(
                    "Testing stencil operations without a depth attachment."
            );

            boolean passTest = runStencilTest(
                    renderTarget,
                    vertexArray,
                    7,
                    7,
                    true,
                    "STENCIL COMPARISON - PASS"
            );

            if (passTest) {
                passed++;
            } else {
                failed++;
            }

            boolean rejectTest = runStencilTest(
                    renderTarget,
                    vertexArray,
                    7,
                    6,
                    false,
                    "STENCIL COMPARISON - REJECT"
            );

            if (rejectTest) {
                passed++;
            } else {
                failed++;
            }

            shader.unbind();

            System.out.println();
            System.out.println(
                    "========== STENCIL-ONLY RESULTS =========="
            );

            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (passed != 3 || failed != 0) {
                throw new IllegalStateException(
                        "Stencil-only render-target verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: GLMB created and used a stencil-only "
                            + "render target without a depth attachment."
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

    private static boolean runStencilTest(
            RenderTarget renderTarget,
            VertexArray vertexArray,
            int storedStencilValue,
            int comparisonReference,
            boolean expectedPass,
            String testName) {

        System.out.println();
        System.out.println(
                "----- " + testName + " -----"
        );

        try (RenderPass pass = renderTarget.beginPass()) {

            pass.clear(
                    0.0f,
                    1.0f,
                    0.0f,
                    1.0f
            );

            /*
             * Deliberately do not call clearDepth().
             * This target has no depth attachment.
             */

            pass.clearStencil(storedStencilValue);

            pass.setDepthState(
                    DepthState.DISABLED
            );

            pass.setStencilState(
                    new StencilState(
                            true,
                            Comparison.EQUAL,
                            comparisonReference,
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

        System.out.println(
                "Stored stencil value: "
                        + storedStencilValue
        );

        System.out.println(
                "Comparison reference: "
                        + comparisonReference
        );

        System.out.println(
                "Expected: "
                        + (expectedPass
                                ? "RED / PASS"
                                : "GREEN / REJECT")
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

        return testPassed;
    }

    private static void putVertex(
            ByteBuffer buffer,
            float x,
            float y,
            float z) {

        buffer.putFloat(x);
        buffer.putFloat(y);
        buffer.putFloat(z);

        buffer.putFloat(1.0f);
        buffer.putFloat(0.0f);
        buffer.putFloat(0.0f);
    }
}
