package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.PrimitiveTopology;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

/**
 * Verifies scalar and vector shader uniform uploads by rendering
 * their values into an offscreen target and reading back a pixel.
 */
public final class LwjglShaderUniformDemo {

    private static int passed;
    private static int failed;

    private static final String VERTEX_SHADER =
            "#version 330 core\n"
            + "layout(location = 0) in vec2 position;\n"
            + "void main() { gl_Position = vec4(position, 0.0, 1.0); }\n";

    private static final String FRAGMENT_SHADER =
            "#version 330 core\n"
            + "uniform int uInt;\n"
            + "uniform float uFloat;\n"
            + "uniform vec2 uVec2;\n"
            + "uniform vec3 uVec3;\n"
            + "uniform vec4 uVec4;\n"
            + "out vec4 fragmentColor;\n"
            + "void main() {\n"
            + "  fragmentColor = vec4(\n"
            + "    float(uInt) / 255.0 * 0.25 + uFloat * 0.25 + uVec2.x * 0.25 + uVec3.x * 0.25 + uVec4.x * 0.25,\n"
            + "    uVec2.y * 0.25 + uVec3.y * 0.25 + uVec4.y * 0.25 + uFloat * 0.25,\n"
            + "    uVec3.z * 0.5 + uVec4.z * 0.5,\n"
            + "    uVec4.w);\n"
            + "}\n";

    private LwjglShaderUniformDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        ShaderProgram program = null;
        LwjglRenderTarget target = null;
        com.glmb.core.GPUBuffer vertexBuffer = null;
        VertexArray vertexArray = null;

        try {
            backend.initialize();

            System.out.println();
            System.out.println("========================================");
            System.out.println(" GLMB Shader Uniform GPU Demo");
            System.out.println("========================================");

            program = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            VERTEX_SHADER,
                            FRAGMENT_SHADER
                    )
            );

            target = (LwjglRenderTarget) backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            4, 4, TextureFormat.RGBA8
                    )
            );

            float[] vertices = {
                    -1.0f, -1.0f,
                     3.0f, -1.0f,
                    -1.0f,  3.0f
            };

            ByteBuffer vertexData = ByteBuffer.allocateDirect(
                    vertices.length * Float.BYTES
            ).order(ByteOrder.nativeOrder());

            for (float value : vertices) {
                vertexData.putFloat(value);
            }
            vertexData.flip();

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            vertexData.remaining(),
                            BufferUsage.VERTEX
                    )
            );

            // GPUBuffer.upload requires an explicit byte offset.
            vertexBuffer.upload(0L, vertexData);

            VertexLayout layout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X2,
                                    0
                            )
                    ),
                    2 * Float.BYTES
            );

            vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            layout
                    )
            );

            final ShaderProgram activeProgram = program;

            expectGraphicsError(
                    "Uniform upload requires the program to be bound",
                    GraphicsError.INVALID_STATE,
                    () -> activeProgram.setInt("uInt", 64)
            );

            try (RenderPass pass = target.beginPass()) {
                pass.clear(0.0f, 0.0f, 0.0f, 1.0f);
                program.bind();

                program.setInt("uInt", 64);
                program.setFloat("uFloat", 0.25f);
                program.setVector2("uVec2", 0.25f, 0.50f);
                program.setVector3("uVec3", 0.25f, 0.50f, 0.75f);
                program.setVector4("uVec4", 0.25f, 0.50f, 0.75f, 1.0f);

                pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0,
                        3
                );

                program.unbind();
            }

            int[] pixel = target.readPixel(2, 2);

            System.out.printf(
                    "GPU readback RGBA: %d, %d, %d, %d%n",
                    pixel[0], pixel[1], pixel[2], pixel[3]
            );

            check(
                    "Integer, float and vec2/vec3/vec4 uniforms reach the GPU",
                    near(pixel[0], 80, 2)
                            && near(pixel[1], 112, 2)
                            && near(pixel[2], 191, 2)
                            && near(pixel[3], 255, 1)
            );

            expectGraphicsError(
                    "Blank uniform name rejected",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> {
                        activeProgram.bind();
                        try {
                            activeProgram.setFloat("  ", 1.0f);
                        } finally {
                            activeProgram.unbind();
                        }
                    }
            );

            expectGraphicsError(
                    "Missing uniform rejected",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> {
                        activeProgram.bind();
                        try {
                            activeProgram.setFloat("uDoesNotExist", 1.0f);
                        } finally {
                            activeProgram.unbind();
                        }
                    }
            );

            System.out.println();
            System.out.println("Passed: " + passed);
            System.out.println("Failed: " + failed);
            System.out.println("Total:  " + (passed + failed));

            if (failed != 0) {
                throw new AssertionError("Shader uniform GPU demo failed.");
            }

        } finally {
            if (program != null && program.isValid()) {
                program.close();
            }
            if (vertexArray != null && vertexArray.isValid()) {
                vertexArray.close();
            }
            if (vertexBuffer != null && vertexBuffer.isValid()) {
                vertexBuffer.close();
            }
            if (target != null && target.isValid()) {
                target.close();
            }
            backend.shutdown();
        }

        System.out.println("Shader uniform GPU demo completed successfully.");
    }

    private static boolean near(int actual, int expected, int tolerance) {
        return Math.abs(actual - expected) <= tolerance;
    }

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("[PASS] " + name);
        } else {
            failed++;
            System.out.println("[FAIL] " + name);
        }
    }

    private static void expectGraphicsError(
            String name,
            GraphicsError expected,
            Runnable action) {

        try {
            action.run();
            check(name, false);
        } catch (GraphicsException exception) {
            check(name, exception.getError() == expected);
        }
    }
}