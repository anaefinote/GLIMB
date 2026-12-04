
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GPUBuffer;
import com.glmb.core.PrimitiveTopology;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ScissorState;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;
import com.glmb.core.Viewport;

public final class LwjglViewportScissorDemo {

    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;

    private static final int[] BLACK = {0, 0, 0, 255};
    private static final int[] GREEN = {0, 255, 0, 255};
    private static final int[] RED = {255, 0, 0, 255};

    private static int passed;
    private static int failed;

    private LwjglViewportScissorDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        RenderTarget renderTarget = null;
        ShaderProgram shader = null;
        GPUBuffer vertexBuffer = null;
        VertexArray vertexArray = null;

        try {

            System.out.println();
            System.out.println("========== GLMB VIEWPORT AND SCISSOR TEST ==========");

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
                        "Viewport/scissor test shader is invalid."
                );
            }

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            72,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertices = ByteBuffer.allocateDirect(72)
                    .order(ByteOrder.nativeOrder());

            putVertex(vertices, -0.8f, -0.8f);
            putVertex(vertices,  0.8f, -0.8f);
            putVertex(vertices,  0.0f,  0.8f);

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

            shader.bind();

            System.out.println();
            System.out.println("========== VIEWPORT TESTS ==========");

            testViewport(
                    renderTarget,
                    vertexArray,
                    new Viewport(0, 0, 32, 32),
                    16, 16,
                    48, 48,
                    "Lower-left viewport"
            );

            testViewport(
                    renderTarget,
                    vertexArray,
                    new Viewport(32, 32, 32, 32),
                    48, 48,
                    16, 16,
                    "Upper-right viewport"
            );

            System.out.println();
            System.out.println("========== SCISSOR TESTS ==========");

            testScissor(
                    renderTarget,
                    vertexArray,
                    new ScissorState(true, 0, 0, 32, 64),
                    24, 32,
                    40, 32,
                    "Left-half scissor"
            );

            testScissor(
                    renderTarget,
                    vertexArray,
                    new ScissorState(true, 32, 0, 32, 64),
                    40, 32,
                    24, 32,
                    "Right-half scissor"
            );

            System.out.println();
            System.out.println("========== CLEAR BEHAVIOR TEST ==========");

            testClearIgnoresScissor(renderTarget);

            shader.unbind();

            int total = passed + failed;

            System.out.println();
            System.out.println("========== VIEWPORT / SCISSOR RESULTS ==========");
            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + total);

            if (failed != 0) {
                throw new IllegalStateException(
                        "One or more viewport/scissor GPU tests failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: GPU viewport and scissor behavior verified."
            );

            System.out.println("================================================");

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

    private static void testViewport(
            RenderTarget target,
            VertexArray vertexArray,
            Viewport viewport,
            int expectedGreenX,
            int expectedGreenY,
            int expectedBlackX,
            int expectedBlackY,
            String description) {

        try (RenderPass pass = target.beginPass()) {

            pass.clear(0.0f, 0.0f, 0.0f, 1.0f);

            pass.setViewport(viewport);

            pass.draw(
                    vertexArray,
                    PrimitiveTopology.TRIANGLES,
                    0,
                    3
            );
        }

        checkPixel(
                target,
                expectedGreenX,
                expectedGreenY,
                GREEN,
                description + " - geometry inside viewport"
        );

        checkPixel(
                target,
                expectedBlackX,
                expectedBlackY,
                BLACK,
                description + " - outside viewport"
        );
    }

    private static void testScissor(
            RenderTarget target,
            VertexArray vertexArray,
            ScissorState scissorState,
            int expectedGreenX,
            int expectedGreenY,
            int expectedBlackX,
            int expectedBlackY,
            String description) {

        try (RenderPass pass = target.beginPass()) {

            pass.clear(0.0f, 0.0f, 0.0f, 1.0f);

            pass.setScissorState(scissorState);

            pass.draw(
                    vertexArray,
                    PrimitiveTopology.TRIANGLES,
                    0,
                    3
            );
        }

        checkPixel(
                target,
                expectedGreenX,
                expectedGreenY,
                GREEN,
                description + " - pixel inside scissor"
        );

        checkPixel(
                target,
                expectedBlackX,
                expectedBlackY,
                BLACK,
                description + " - pixel outside scissor"
        );
    }

    private static void testClearIgnoresScissor(
            RenderTarget target) {

        try (RenderPass pass = target.beginPass()) {

            pass.setScissorState(
                    new ScissorState(true, 0, 0, 32, 64)
            );

            pass.clear(
                    1.0f,
                    0.0f,
                    0.0f,
                    1.0f
            );
        }

        checkPixel(
                target,
                16,
                32,
                RED,
                "Clear with scissor enabled - inside rectangle"
        );

        checkPixel(
                target,
                48,
                32,
                RED,
                "Clear with scissor enabled - outside rectangle"
        );
    }

    private static void checkPixel(
            RenderTarget target,
            int x,
            int y,
            int[] expected,
            String description) {

        int[] actual =
                ((LwjglRenderTarget) target).readPixel(x, y);

        boolean matches =
                actual[0] == expected[0]
                && actual[1] == expected[1]
                && actual[2] == expected[2]
                && actual[3] == expected[3];

        if (matches) {
            passed++;
        } else {
            failed++;
        }

        System.out.println(
                description
                        + " | Expected: "
                        + colorName(expected)
                        + " | Actual: "
                        + actual[0] + ", "
                        + actual[1] + ", "
                        + actual[2] + ", "
                        + actual[3]
                        + " | "
                        + (matches ? "PASS" : "FAIL")
        );
    }

    private static String colorName(int[] color) {

        if (color[0] == 0
                && color[1] == 255
                && color[2] == 0) {
            return "GREEN";
        }

        if (color[0] == 255
                && color[1] == 0
                && color[2] == 0) {
            return "RED";
        }

        if (color[0] == 0
                && color[1] == 0
                && color[2] == 0) {
            return "BLACK";
        }

        return "OTHER";
    }
}
