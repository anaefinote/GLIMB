
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.CullState;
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

public final class LwjglCullDemo {

    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;

    private static final int[] BLACK = {
            0, 0, 0, 255
    };

    private static final int[] GREEN = {
            0, 255, 0, 255
    };

    private LwjglCullDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        RenderTarget renderTarget = null;
        ShaderProgram shader = null;
        GPUBuffer vertexBuffer = null;
        VertexArray vertexArray = null;

        int passed = 0;
        int failed = 0;

        try {

            System.out.println();
            System.out.println("========== GLMB FACE CULLING TEST ==========");

            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8,
                            false
                    )
            );

            System.out.println("64x64 RGBA8 render target created.");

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
                        "Culling test shader is invalid."
                );
            }

            System.out.println("Culling test shader compiled.");

            /*
             * Triangle 1: counter-clockwise winding.
             *
             * (-0.8, -0.8)
             * ( 0.8, -0.8)
             * ( 0.0,  0.8)
             *
             * Triangle 2: clockwise winding.
             *
             * Same positions, reversed vertex order.
             *
             * Both triangles are green and occupy the
             * same screen area.
             */

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            144,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertices = ByteBuffer.allocateDirect(144)
                    .order(ByteOrder.nativeOrder());

            // Counter-clockwise triangle.

            putVertex(vertices, -0.8f, -0.8f);
            putVertex(vertices, 0.8f, -0.8f);
            putVertex(vertices, 0.0f, 0.8f);

            // Clockwise triangle.

            putVertex(vertices, -0.8f, -0.8f);
            putVertex(vertices, 0.0f, 0.8f);
            putVertex(vertices, 0.8f, -0.8f);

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

            System.out.println("Both winding configurations uploaded.");

            shader.bind();

            System.out.println();
            System.out.println("========== GPU CULLING CASES ==========");

            // Test 1: Culling disabled.
            passed += runTest(
                    renderTarget,
                    vertexArray,
                    CullState.DISABLED,
                    0,
                    "Culling disabled: CCW triangle visible",
                    GREEN
            );

            // Test 2: Back-face culling, CCW front faces.
            passed += runTest(
                    renderTarget,
                    vertexArray,
                    new CullState(
                            true,
                            CullState.Face.BACK,
                            CullState.Winding.COUNTER_CLOCKWISE
                    ),
                    0,
                    "Back culling: CCW triangle visible",
                    GREEN
            );

            // Test 3: Back-face culling rejects CW triangle.
            passed += runTest(
                    renderTarget,
                    vertexArray,
                    new CullState(
                            true,
                            CullState.Face.BACK,
                            CullState.Winding.COUNTER_CLOCKWISE
                    ),
                    3,
                    "Back culling: CW triangle rejected",
                    BLACK
            );

            // Test 4: Front-face culling rejects CCW triangle.
            passed += runTest(
                    renderTarget,
                    vertexArray,
                    new CullState(
                            true,
                            CullState.Face.FRONT,
                            CullState.Winding.COUNTER_CLOCKWISE
                    ),
                    0,
                    "Front culling: CCW triangle rejected",
                    BLACK
            );

            // Test 5: Front-face culling preserves CW triangle.
            passed += runTest(
                    renderTarget,
                    vertexArray,
                    new CullState(
                            true,
                            CullState.Face.FRONT,
                            CullState.Winding.COUNTER_CLOCKWISE
                    ),
                    3,
                    "Front culling: CW triangle visible",
                    GREEN
            );

            // Test 6: Both faces culled.
            passed += runTest(
                    renderTarget,
                    vertexArray,
                    new CullState(
                            true,
                            CullState.Face.FRONT_AND_BACK,
                            CullState.Winding.COUNTER_CLOCKWISE
                    ),
                    0,
                    "Front-and-back culling: triangle rejected",
                    BLACK
            );

            shader.unbind();

            failed = 6 - passed;

            System.out.println();
            System.out.println("========== CULLING RESULTS ==========");
            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  6");

            if (failed != 0) {
                throw new IllegalStateException(
                        "One or more GPU face-culling tests failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: GPU face culling verified."
            );

            System.out.println("=====================================");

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
            float y) {

        buffer.putFloat(x);
        buffer.putFloat(y);
        buffer.putFloat(0.0f);

        buffer.putFloat(0.0f);
        buffer.putFloat(1.0f);
        buffer.putFloat(0.0f);
    }

    private static int runTest(
            RenderTarget renderTarget,
            VertexArray vertexArray,
            CullState cullState,
            int firstVertex,
            String description,
            int[] expectedPixel) {

        try (RenderPass pass = renderTarget.beginPass()) {

            pass.clear(
                    0.0f,
                    0.0f,
                    0.0f,
                    1.0f
            );

            pass.setCullState(cullState);

            pass.draw(
                    vertexArray,
                    PrimitiveTopology.TRIANGLES,
                    firstVertex,
                    3
            );
        }

        int[] actualPixel =
                ((LwjglRenderTarget) renderTarget).readPixel(
                        WIDTH / 2,
                        HEIGHT / 2
                );

        boolean matches =
                actualPixel[0] == expectedPixel[0]
                && actualPixel[1] == expectedPixel[1]
                && actualPixel[2] == expectedPixel[2]
                && actualPixel[3] == expectedPixel[3];

        System.out.println(
                description
                        + " | Expected: "
                        + colorName(expectedPixel)
                        + " | Actual: "
                        + actualPixel[0] + ", "
                        + actualPixel[1] + ", "
                        + actualPixel[2] + ", "
                        + actualPixel[3]
                        + " | "
                        + (matches ? "PASS" : "FAIL")
        );

        return matches ? 1 : 0;
    }

    private static String colorName(int[] color) {

        if (color[0] == 0
                && color[1] == 255
                && color[2] == 0) {
            return "GREEN";
        }

        if (color[0] == 0
                && color[1] == 0
                && color[2] == 0) {
            return "BLACK";
        }

        return "OTHER";
    }
}
