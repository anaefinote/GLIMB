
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
import com.glmb.core.TextureFormat;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

public final class LwjglDepthDemo {

    private LwjglDepthDemo() {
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
            System.out.println("========== GLMB DEPTH TEST ==========");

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

            System.out.println(
                    "Depth test shader valid: " + shader.isValid()
            );

            /*
             * Six vertices:
             *
             * Triangle 1:
             * Near plane, green, z = -0.5
             *
             * Triangle 2:
             * Far plane, red, z = +0.5
             *
             * Both triangles occupy the same screen area.
             */

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            144,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertices = ByteBuffer.allocateDirect(144)
                    .order(ByteOrder.nativeOrder());

            // Near triangle: green.

            vertices.putFloat(-0.8f);
            vertices.putFloat(-0.8f);
            vertices.putFloat(-0.5f);
            vertices.putFloat(0.0f);
            vertices.putFloat(1.0f);
            vertices.putFloat(0.0f);

            vertices.putFloat(0.8f);
            vertices.putFloat(-0.8f);
            vertices.putFloat(-0.5f);
            vertices.putFloat(0.0f);
            vertices.putFloat(1.0f);
            vertices.putFloat(0.0f);

            vertices.putFloat(0.0f);
            vertices.putFloat(0.8f);
            vertices.putFloat(-0.5f);
            vertices.putFloat(0.0f);
            vertices.putFloat(1.0f);
            vertices.putFloat(0.0f);

            // Far triangle: red.

            vertices.putFloat(-0.8f);
            vertices.putFloat(-0.8f);
            vertices.putFloat(0.5f);
            vertices.putFloat(1.0f);
            vertices.putFloat(0.0f);
            vertices.putFloat(0.0f);

            vertices.putFloat(0.8f);
            vertices.putFloat(-0.8f);
            vertices.putFloat(0.5f);
            vertices.putFloat(1.0f);
            vertices.putFloat(0.0f);
            vertices.putFloat(0.0f);

            vertices.putFloat(0.0f);
            vertices.putFloat(0.8f);
            vertices.putFloat(0.5f);
            vertices.putFloat(1.0f);
            vertices.putFloat(0.0f);
            vertices.putFloat(0.0f);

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

            System.out.println("Overlapping triangle geometry created.");

            shader.bind();

            try (RenderPass pass = renderTarget.beginPass()) {

                System.out.println("Clearing background to black.");

                pass.clear(
                        0.0f,
                        0.0f,
                        0.0f,
                        1.0f
                );

                System.out.println("Clearing depth buffer to 1.0.");

                pass.clearDepth(1.0f);

                System.out.println("Enabling default depth testing.");

                pass.setDepthState(DepthState.DEFAULT);

                System.out.println(
                        "Drawing near green triangle first."
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0,
                        3
                );

                System.out.println(
                        "Drawing far red triangle second."
                );

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        3,
                        3
                );

                System.out.println("Both triangle draws submitted.");
            }

            shader.unbind();

            System.out.println("Render pass completed.");

            int[] pixel =
                    ((LwjglRenderTarget) renderTarget).readPixel(
                            32,
                            32
                    );

            System.out.println();
            System.out.println("========== DEPTH READBACK ==========");

            System.out.println(
                    "Center pixel RGBA: "
                            + pixel[0] + ", "
                            + pixel[1] + ", "
                            + pixel[2] + ", "
                            + pixel[3]
            );

            /*
             * Expected result:
             *
             * Near green triangle:
             * RGBA = 0, 255, 0, 255
             *
             * Far red triangle:
             * Rejected by GL_LESS depth testing.
             *
             * The center pixel must remain green.
             */

            boolean depthVerified =
                    pixel[0] == 0
                    && pixel[1] == 255
                    && pixel[2] == 0
                    && pixel[3] == 255;

            System.out.println(
                    "Expected: 0, 255, 0, 255"
            );

            System.out.println(
                    "Depth testing verified: " + depthVerified
            );

            if (!depthVerified) {

                throw new IllegalStateException(
                        "GPU depth testing did not produce the "
                                + "expected center pixel."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: Actual GPU depth testing verified."
            );

            System.out.println("====================================");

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
}
