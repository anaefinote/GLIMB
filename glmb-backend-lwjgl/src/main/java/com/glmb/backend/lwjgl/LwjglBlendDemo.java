
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BlendState;
import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GPUBuffer;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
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

public final class LwjglBlendDemo {

    private LwjglBlendDemo() {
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
            System.out.println("========== GLMB BLEND STATE TEST ==========");

            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            64,
                            64,
                            TextureFormat.RGBA8
                    )
            );

            System.out.println("64x64 render target created.");

            String vertexShaderSource = """
                    #version 330 core

                    layout(location = 0) in vec3 position;

                    void main() {
                        gl_Position = vec4(position, 1.0);
                    }
                    """;

            String fragmentShaderSource = """
                    #version 330 core

                    out vec4 fragmentColor;

                    void main() {
                        fragmentColor = vec4(
                                1.0,
                                0.0,
                                0.0,
                                0.5
                        );
                    }
                    """;

            shader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            vertexShaderSource,
                            fragmentShaderSource
                    )
            );

            System.out.println(
                    "Blend test shader valid: " + shader.isValid()
            );

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            36,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertices = ByteBuffer.allocateDirect(36)
                    .order(ByteOrder.nativeOrder());

            vertices.putFloat(-0.8f);
            vertices.putFloat(-0.8f);
            vertices.putFloat(0.0f);

            vertices.putFloat(0.8f);
            vertices.putFloat(-0.8f);
            vertices.putFloat(0.0f);

            vertices.putFloat(0.0f);
            vertices.putFloat(0.8f);
            vertices.putFloat(0.0f);

            vertices.flip();

            vertexBuffer.upload(0, vertices);

            VertexLayout layout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X3,
                                    0
                            )
                    ),
                    12
            );

            vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            layout
                    )
            );

            System.out.println("Triangle geometry created.");

            shader.bind();

            try (RenderPass pass = renderTarget.beginPass()) {

                System.out.println();
                System.out.println("========== BLEND FACTOR VALIDATION ==========");

                pass.clear(
                        0.0f,
                        0.0f,
                        1.0f,
                        1.0f
                );

                /*
                 * SOURCE_ALPHA_SATURATE is valid as the
                 * source RGB factor in OpenGL.
                 */
                BlendState validSaturateState = new BlendState(
                        true,
                        BlendState.Factor.SOURCE_ALPHA_SATURATE,
                        BlendState.Factor.ZERO,
                        BlendState.Operation.ADD,
                        BlendState.Factor.ONE,
                        BlendState.Factor.ZERO,
                        BlendState.Operation.ADD
                );

                pass.setBlendState(validSaturateState);

                System.out.println(
                        "PASS: SOURCE_ALPHA_SATURATE accepted "
                                + "as source color factor."
                );

                /*
                 * It must be rejected in the other three slots.
                 */
                expectInvalidBlendState(
                        pass,
                        new BlendState(
                                true,
                                BlendState.Factor.ONE,
                                BlendState.Factor.SOURCE_ALPHA_SATURATE,
                                BlendState.Operation.ADD,
                                BlendState.Factor.ONE,
                                BlendState.Factor.ZERO,
                                BlendState.Operation.ADD
                        ),
                        "destination color factor"
                );

                expectInvalidBlendState(
                        pass,
                        new BlendState(
                                true,
                                BlendState.Factor.ONE,
                                BlendState.Factor.ZERO,
                                BlendState.Operation.ADD,
                                BlendState.Factor.SOURCE_ALPHA_SATURATE,
                                BlendState.Factor.ZERO,
                                BlendState.Operation.ADD
                        ),
                        "source alpha factor"
                );

                expectInvalidBlendState(
                        pass,
                        new BlendState(
                                true,
                                BlendState.Factor.ONE,
                                BlendState.Factor.ZERO,
                                BlendState.Operation.ADD,
                                BlendState.Factor.ONE,
                                BlendState.Factor.SOURCE_ALPHA_SATURATE,
                                BlendState.Operation.ADD
                        ),
                        "destination alpha factor"
                );

                System.out.println();
                System.out.println("All blend factor validation checks passed.");

                /*
                 * Restore standard alpha blending for the
                 * actual GPU compositing test.
                 */
                System.out.println();
                System.out.println("========== GPU ALPHA BLENDING TEST ==========");

                pass.setBlendState(BlendState.ALPHA_BLENDING);

                System.out.println(
                        "Drawing 50% transparent red triangle "
                                + "over blue background."
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0,
                        3
                );

                System.out.println("Triangle draw submitted.");
            }

            shader.unbind();

            System.out.println("Render pass completed.");

            int[] pixel =
                    ((LwjglRenderTarget) renderTarget).readPixel(
                            32,
                            32
                    );

            System.out.println();
            System.out.println("========== BLENDING READBACK ==========");

            System.out.println(
                    "Center pixel RGBA: "
                            + pixel[0] + ", "
                            + pixel[1] + ", "
                            + pixel[2] + ", "
                            + pixel[3]
            );

            /*
             * Expected source-over blending:
             *
             * Source:      Red (255, 0, 0, 128)
             * Destination: Blue (0, 0, 255, 255)
             *
             * Result:
             * Red:   approximately 128
             * Green: 0
             * Blue:  approximately 127
             * Alpha: 255
             */
            boolean blendingVerified =
                    Math.abs(pixel[0] - 128) <= 1
                    && pixel[1] == 0
                    && Math.abs(pixel[2] - 127) <= 1
                    && pixel[3] == 255;

            System.out.println(
                    "Expected approximately: 128, 0, 127, 255"
            );

            System.out.println(
                    "Alpha blending verified: " + blendingVerified
            );

            if (!blendingVerified) {

                throw new IllegalStateException(
                        "GPU alpha blending did not produce the expected "
                                + "composited pixel."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: Blend validation and actual GPU "
                            + "alpha compositing verified."
            );

            System.out.println("============================================");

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

    private static void expectInvalidBlendState(
            RenderPass pass,
            BlendState blendState,
            String description) {

        try {

            pass.setBlendState(blendState);

        } catch (GraphicsException exception) {

            if (exception.getError() != GraphicsError.INVALID_ARGUMENT) {

                throw new IllegalStateException(
                        "Incorrect error for invalid "
                                + description
                                + ": "
                                + exception.getError(),
                        exception
                );
            }

            System.out.println(
                    "PASS: SOURCE_ALPHA_SATURATE rejected as "
                            + description
                            + " with INVALID_ARGUMENT."
            );

            return;
        }

        throw new IllegalStateException(
                "Invalid SOURCE_ALPHA_SATURATE usage was accepted as "
                        + description + "."
        );
    }
}
