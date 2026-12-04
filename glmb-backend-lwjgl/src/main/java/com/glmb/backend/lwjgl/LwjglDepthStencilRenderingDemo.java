
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.DepthState;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.PrimitiveTopology;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.StencilState;
import com.glmb.core.TextureFormat;
import com.glmb.core.GPUBuffer;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

public final class LwjglDepthStencilRenderingDemo {

    private static int passed;
    private static int failed;

    private LwjglDepthStencilRenderingDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        RenderTarget target = null;
        ShaderProgram shader = null;
        GPUBuffer vertexBuffer = null;
        VertexArray vertexArray = null;

        boolean shaderBound = false;

        try {

            System.out.println();
            System.out.println("========== DEPTH / STENCIL DRAWING TEST ==========");

            device = GLMB.initialize(backend);

            System.out.println("Backend initialized.");

            target = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            64,
                            64,
                            TextureFormat.RGBA8,
                            true,
                            true
                    )
            );

            System.out.println("Combined depth/stencil target created.");

            String vertexSource = """
                    #version 330 core

                    layout(location = 0) in vec3 position;
                    layout(location = 1) in vec3 vertexColor;

                    out vec3 interpolatedColor;

                    void main() {
                        gl_Position = vec4(position, 1.0);
                        interpolatedColor = vertexColor;
                    }
                    """;

            String fragmentSource = """
                    #version 330 core

                    in vec3 interpolatedColor;

                    out vec4 fragmentColor;

                    void main() {
                        fragmentColor = vec4(interpolatedColor, 1.0);
                    }
                    """;

            shader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            vertexSource,
                            fragmentSource
                    )
            );

            System.out.println("Rendering shader created.");

            /*
             * Three identical overlapping triangles.
             *
             * Triangle 0: RED
             * Triangle 1: GREEN
             * Triangle 2: BLUE
             *
             * Each triangle has a different depth.
             */

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            216,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertices = ByteBuffer.allocateDirect(216)
                    .order(ByteOrder.nativeOrder());

            putTriangle(vertices, 0.5f, 1.0f, 0.0f, 0.0f);
            putTriangle(vertices, -0.5f, 0.0f, 1.0f, 0.0f);
            putTriangle(vertices, 0.8f, 0.0f, 0.0f, 1.0f);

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

            System.out.println("Overlapping triangle geometry uploaded.");

            shader.bind();
            shaderBound = true;

            /*
             * TEST 1: DEPTH ORDERING
             *
             * Draw red at depth 0.5.
             * Draw green at depth -0.5.
             * Draw blue at depth 0.8.
             *
             * With LESS comparison, green is nearest and should win.
             * Blue is drawn last but should fail the depth test.
             */

            System.out.println();
            System.out.println("--- DEPTH TEST ---");

            try (RenderPass pass = target.beginPass()) {

                pass.clear(0.0f, 0.0f, 0.0f, 1.0f);
                pass.clearDepth(1.0f);
                pass.clearStencil(0);

                pass.setStencilState(StencilState.DISABLED);

                pass.setDepthState(
                        new DepthState(
                                true,
                                DepthState.Comparison.LESS,
                                true
                        )
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0,
                        3
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        3,
                        3
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        6,
                        3
                );
            }

            int[] depthPixel = readCenter(target);

            printPixel("Depth test center pixel", depthPixel);

            check(
                    "Nearest triangle wins depth testing",
                    isPixel(depthPixel, 0, 255, 0, 255)
            );

            /*
             * TEST 2: STENCIL WRITE + EQUAL ACCEPTANCE
             *
             * Clear stencil to zero.
             * Draw red with ALWAYS and REPLACE, reference 1.
             * This writes stencil value 1.
             * Draw green with EQUAL reference 1.
             * Green should be accepted.
             */

            System.out.println();
            System.out.println("--- STENCIL EQUAL ACCEPTANCE ---");

            try (RenderPass pass = target.beginPass()) {

                pass.clear(0.0f, 0.0f, 0.0f, 1.0f);
                pass.clearDepth(1.0f);
                pass.clearStencil(0);

                pass.setDepthState(DepthState.DISABLED);

                pass.setStencilState(
                        new StencilState(
                                true,
                                StencilState.Comparison.ALWAYS,
                                1,
                                -1,
                                -1,
                                StencilState.Operation.KEEP,
                                StencilState.Operation.KEEP,
                                StencilState.Operation.REPLACE
                        )
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0,
                        3
                );

                pass.setStencilState(
                        new StencilState(
                                true,
                                StencilState.Comparison.EQUAL,
                                1,
                                -1,
                                -1,
                                StencilState.Operation.KEEP,
                                StencilState.Operation.KEEP,
                                StencilState.Operation.KEEP
                        )
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        3,
                        3
                );
            }

            int[] equalAcceptedPixel = readCenter(target);

            printPixel(
                    "Stencil EQUAL accepted pixel",
                    equalAcceptedPixel
            );

            check(
                    "Stencil EQUAL accepts matching reference",
                    isPixel(equalAcceptedPixel, 0, 255, 0, 255)
            );

            /*
             * TEST 3: STENCIL EQUAL REJECTION
             *
             * The stored stencil value is still 1.
             * EQUAL reference 0 must reject the blue triangle.
             * Green must remain visible.
             */

            System.out.println();
            System.out.println("--- STENCIL EQUAL REJECTION ---");

            try (RenderPass pass = target.beginPass()) {

                pass.setDepthState(DepthState.DISABLED);

                pass.setStencilState(
                        new StencilState(
                                true,
                                StencilState.Comparison.EQUAL,
                                0,
                                -1,
                                -1,
                                StencilState.Operation.KEEP,
                                StencilState.Operation.KEEP,
                                StencilState.Operation.KEEP
                        )
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        6,
                        3
                );
            }

            int[] equalRejectedPixel = readCenter(target);

            printPixel(
                    "Stencil EQUAL rejected pixel",
                    equalRejectedPixel
            );

            check(
                    "Stencil EQUAL rejects nonmatching reference",
                    isPixel(equalRejectedPixel, 0, 255, 0, 255)
            );

            /*
             * TEST 4: STENCIL NOT_EQUAL ACCEPTANCE
             *
             * Stored stencil = 1.
             * NOT_EQUAL reference 0 must accept the blue triangle.
             */

            System.out.println();
            System.out.println("--- STENCIL NOT_EQUAL ACCEPTANCE ---");

            try (RenderPass pass = target.beginPass()) {

                pass.setDepthState(DepthState.DISABLED);

                pass.setStencilState(
                        new StencilState(
                                true,
                                StencilState.Comparison.NOT_EQUAL,
                                0,
                                -1,
                                -1,
                                StencilState.Operation.KEEP,
                                StencilState.Operation.KEEP,
                                StencilState.Operation.KEEP
                        )
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        6,
                        3
                );
            }

            int[] notEqualAcceptedPixel = readCenter(target);

            printPixel(
                    "Stencil NOT_EQUAL accepted pixel",
                    notEqualAcceptedPixel
            );

            check(
                    "Stencil NOT_EQUAL accepts different reference",
                    isPixel(notEqualAcceptedPixel, 0, 0, 255, 255)
            );

            /*
             * TEST 5: STENCIL NOT_EQUAL REJECTION
             *
             * Stored stencil = 1.
             * NOT_EQUAL reference 1 must reject the red triangle.
             * Blue must remain visible.
             */

            System.out.println();
            System.out.println("--- STENCIL NOT_EQUAL REJECTION ---");

            try (RenderPass pass = target.beginPass()) {

                pass.setDepthState(DepthState.DISABLED);

                pass.setStencilState(
                        new StencilState(
                                true,
                                StencilState.Comparison.NOT_EQUAL,
                                1,
                                -1,
                                -1,
                                StencilState.Operation.KEEP,
                                StencilState.Operation.KEEP,
                                StencilState.Operation.KEEP
                        )
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0,
                        3
                );
            }

            int[] notEqualRejectedPixel = readCenter(target);

            printPixel(
                    "Stencil NOT_EQUAL rejected pixel",
                    notEqualRejectedPixel
            );

            check(
                    "Stencil NOT_EQUAL rejects matching reference",
                    isPixel(notEqualRejectedPixel, 0, 0, 255, 255)
            );

            shader.unbind();
            shaderBound = false;

            System.out.println();
            System.out.println("========== RESOURCE CLEANUP ==========");

            vertexArray.close();
            vertexArray = null;

            vertexBuffer.close();
            vertexBuffer = null;

            shader.close();
            shader = null;

            target.close();
            target = null;

            check(
                    "All GPU resources released",
                    backend.getActiveBufferCount() == 0
                            && backend.getActiveVertexArrayCount() == 0
                            && backend.getActiveShaderProgramCount() == 0
                            && backend.getActiveRenderTargetCount() == 0
                            && backend.getActiveTextureCount() == 0
            );

        } finally {

            if (shaderBound && shader != null) {
                shader.unbind();
            }

            if (vertexArray != null) {
                vertexArray.close();
            }

            if (vertexBuffer != null) {
                vertexBuffer.close();
            }

            if (shader != null) {
                shader.close();
            }

            if (target != null) {
                target.close();
            }

            if (device != null && device.isOpen()) {
                device.close();
            }
        }

        System.out.println();
        System.out.println("========== DEPTH / STENCIL RESULTS ==========");
        System.out.println("Tests passed: " + passed);
        System.out.println("Tests failed: " + failed);
        System.out.println("Tests total: " + (passed + failed));

        if (failed != 0) {
            throw new IllegalStateException(
                    "Depth/stencil GPU tests failed."
            );
        }

        System.out.println(
                "SUCCESS: Actual depth/stencil drawing behavior verified."
        );
    }

    private static void putTriangle(
            ByteBuffer buffer,
            float depth,
            float red,
            float green,
            float blue) {

        putVertex(buffer, -0.8f, -0.8f, depth, red, green, blue);
        putVertex(buffer, 0.8f, -0.8f, depth, red, green, blue);
        putVertex(buffer, 0.0f, 0.8f, depth, red, green, blue);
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

    private static int[] readCenter(RenderTarget target) {
        return ((LwjglRenderTarget) target).readPixel(32, 32);
    }

    private static boolean isPixel(
            int[] pixel,
            int red,
            int green,
            int blue,
            int alpha) {

        return pixel[0] == red
                && pixel[1] == green
                && pixel[2] == blue
                && pixel[3] == alpha;
    }

    private static void printPixel(String label, int[] pixel) {

        System.out.println(
                label + ": "
                        + pixel[0] + ", "
                        + pixel[1] + ", "
                        + pixel[2] + ", "
                        + pixel[3]
        );
    }

    private static void check(String description, boolean condition) {

        if (condition) {
            passed++;
            System.out.println("[PASS] " + description);
        } else {
            failed++;
            System.out.println("[FAIL] " + description);
        }
    }
}
