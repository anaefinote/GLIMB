package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GLMBCapabilities;
import com.glmb.core.GPUBuffer;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.GraphicsFeature;
import com.glmb.core.PrimitiveTopology;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFilter;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureSamplerDescriptor;
import com.glmb.core.TextureUsage;
import com.glmb.core.TextureWrap;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

/**
 * Verifies RGBA16F / RGBA32F support end to end on the GPU.
 *
 * Values outside the 0..1 range are written into float render targets,
 * uploaded into float textures, sampled by a shader and read back.
 * An RGBA8 target would clamp every one of these values, so exact
 * readback proves the float path is real rather than just reported.
 */
public final class LwjglFloatTextureDemo {

    private static int passed;
    private static int failed;

    private static final String VERTEX_SHADER =
            "#version 330 core\n"
            + "layout(location = 0) in vec2 position;\n"
            + "void main() { gl_Position = vec4(position, 0.0, 1.0); }\n";

    private static final String UNIFORM_FRAGMENT_SHADER =
            "#version 330 core\n"
            + "uniform vec4 uValue;\n"
            + "out vec4 fragmentColor;\n"
            + "void main() { fragmentColor = uValue; }\n";

    private static final String SAMPLE_FRAGMENT_SHADER =
            "#version 330 core\n"
            + "uniform sampler2D uSource;\n"
            + "out vec4 fragmentColor;\n"
            + "void main() { fragmentColor = texture(uSource, vec2(0.5)); }\n";

    private static final TextureSamplerDescriptor NEAREST_CLAMP =
            new TextureSamplerDescriptor(
                    TextureFilter.NEAREST,
                    TextureFilter.NEAREST,
                    TextureWrap.CLAMP_TO_EDGE,
                    TextureWrap.CLAMP_TO_EDGE
            );

    private LwjglFloatTextureDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();

        ShaderProgram uniformProgram = null;
        ShaderProgram sampleProgram = null;
        GPUBuffer vertexBuffer = null;
        VertexArray vertexArray = null;
        LwjglRenderTarget target32 = null;
        LwjglRenderTarget target16 = null;
        LwjglRenderTarget target8 = null;
        LwjglRenderTarget copyTarget = null;
        Texture texture32 = null;
        Texture texture16 = null;

        try {
            System.out.println();
            System.out.println("========== GLMB FLOAT TEXTURE TEST ==========");

            backend.initialize();

            // ---------------------------------------------------------
            System.out.println();
            System.out.println("----- [1] CAPABILITY REPORT -----");

            GLMBCapabilities capabilities = backend.getCapabilities();

            check("TEXTURE_RGBA16F reported as supported",
                    capabilities.isSupported(GraphicsFeature.TEXTURE_RGBA16F));
            check("TEXTURE_RGBA32F reported as supported",
                    capabilities.isSupported(GraphicsFeature.TEXTURE_RGBA32F));
            check("FLOAT_TEXTURE_SAMPLING reported as supported",
                    capabilities.isSupported(GraphicsFeature.FLOAT_TEXTURE_SAMPLING));
            check("FLOAT_RENDER_TARGETS reported as supported",
                    capabilities.isSupported(GraphicsFeature.FLOAT_RENDER_TARGETS));

            // Shared full-screen triangle and programs.
            uniformProgram = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            VERTEX_SHADER,
                            UNIFORM_FRAGMENT_SHADER
                    )
            );

            sampleProgram = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            VERTEX_SHADER,
                            SAMPLE_FRAGMENT_SHADER
                    )
            );

            vertexBuffer = createFullScreenTriangle(backend);

            vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            new VertexLayout(
                                    List.of(
                                            new VertexAttribute(
                                                    0,
                                                    VertexFormat.FLOAT32X2,
                                                    0
                                            )
                                    ),
                                    2 * Float.BYTES
                            )
                    )
            );

            // ---------------------------------------------------------
            System.out.println();
            System.out.println("----- [2] RGBA32F RENDER TARGET -----");

            target32 = (LwjglRenderTarget) backend.createRenderTarget(
                    new RenderTargetDescriptor(4, 4, TextureFormat.RGBA32F)
            );

            check("RGBA32F render target created", target32.isValid());

            float[] value32 = {5.75f, -3.0f, 1000.0f, 0.25f};

            drawUniform(target32, uniformProgram, vertexArray, value32);

            checkFloats(
                    "RGBA32F target stores unclamped values exactly",
                    value32,
                    target32.readPixelFloat(2, 2),
                    0.0f
            );

            // ---------------------------------------------------------
            System.out.println();
            System.out.println("----- [3] RGBA16F RENDER TARGET -----");

            target16 = (LwjglRenderTarget) backend.createRenderTarget(
                    new RenderTargetDescriptor(4, 4, TextureFormat.RGBA16F)
            );

            check("RGBA16F render target created", target16.isValid());

            // All four values are exactly representable as half floats.
            float[] value16 = {3.5f, -2.0f, 512.0f, 0.75f};

            drawUniform(target16, uniformProgram, vertexArray, value16);

            checkFloats(
                    "RGBA16F target stores unclamped values exactly",
                    value16,
                    target16.readPixelFloat(2, 2),
                    0.0f
            );

            // ---------------------------------------------------------
            System.out.println();
            System.out.println("----- [4] RGBA8 CONTROL (MUST CLAMP) -----");

            target8 = (LwjglRenderTarget) backend.createRenderTarget(
                    new RenderTargetDescriptor(4, 4, TextureFormat.RGBA8)
            );

            drawUniform(target8, uniformProgram, vertexArray, value32);

            int[] clamped = target8.readPixel(2, 2);

            System.out.printf(
                    "RGBA8 readback of (5.75, -3.0, 1000.0, 0.25): %d, %d, %d, %d%n",
                    clamped[0], clamped[1], clamped[2], clamped[3]
            );

            check("RGBA8 target clamps the same values to 0..255",
                    clamped[0] == 255
                            && clamped[1] == 0
                            && clamped[2] == 255
                            && Math.abs(clamped[3] - 64) <= 1);

            // ---------------------------------------------------------
            System.out.println();
            System.out.println("----- [5] RGBA32F TEXTURE UPLOAD AND SAMPLING -----");

            texture32 = backend.createTexture(
                    new TextureDescriptor(
                            1, 1, TextureFormat.RGBA32F, TextureUsage.SAMPLED
                    )
            );

            texture32.setSampler(NEAREST_CLAMP);

            float[] texel32 = {2.5f, -1.25f, 100.0f, 0.5f};

            texture32.upload(floatPixel(texel32));

            check("RGBA32F texture accepts a 16-byte texel", texture32.isValid());

            drawSampled(target32, sampleProgram, vertexArray, texture32);

            checkFloats(
                    "RGBA32F texture samples back exactly",
                    texel32,
                    target32.readPixelFloat(2, 2),
                    0.0f
            );

            // ---------------------------------------------------------
            System.out.println();
            System.out.println("----- [6] RGBA16F TEXTURE UPLOAD AND SAMPLING -----");

            texture16 = backend.createTexture(
                    new TextureDescriptor(
                            1, 1, TextureFormat.RGBA16F, TextureUsage.SAMPLED
                    )
            );

            texture16.setSampler(NEAREST_CLAMP);

            float[] texel16 = {2.5f, -1.25f, 64.0f, 0.5f};

            texture16.upload(halfPixel(texel16));

            check("RGBA16F texture accepts an 8-byte half-float texel",
                    texture16.isValid());

            drawSampled(target32, sampleProgram, vertexArray, texture16);

            checkFloats(
                    "RGBA16F texture samples back exactly",
                    texel16,
                    target32.readPixelFloat(2, 2),
                    0.0f
            );

            // ---------------------------------------------------------
            System.out.println();
            System.out.println("----- [7] FLOAT RENDER TARGET AS A TEXTURE -----");

            drawUniform(target16, uniformProgram, vertexArray, value16);

            copyTarget = (LwjglRenderTarget) backend.createRenderTarget(
                    new RenderTargetDescriptor(4, 4, TextureFormat.RGBA32F)
            );

            Texture target16Color = target16.getColorTexture();
            target16Color.setSampler(NEAREST_CLAMP);

            drawSampled(copyTarget, sampleProgram, vertexArray, target16Color);

            checkFloats(
                    "RGBA16F target output samples into RGBA32F target exactly",
                    value16,
                    copyTarget.readPixelFloat(2, 2),
                    0.0f
            );

            // ---------------------------------------------------------
            System.out.println();
            System.out.println("----- [8] UPLOAD SIZE VALIDATION PER FORMAT -----");

            final Texture activeTexture32 = texture32;
            final Texture activeTexture16 = texture16;

            expectGraphicsError(
                    "RGBA32F rejects a 4-byte (RGBA8-sized) texel",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeTexture32.upload(direct(4))
            );

            expectGraphicsError(
                    "RGBA16F rejects a 16-byte (RGBA32F-sized) texel",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeTexture16.upload(direct(16))
            );

            // ---------------------------------------------------------
            System.out.println();
            System.out.println("----- [9] RESOURCE CLEANUP -----");

            texture32.close();
            texture16.close();
            copyTarget.close();
            target8.close();
            target16.close();
            target32.close();
            vertexArray.close();
            vertexBuffer.close();
            sampleProgram.close();
            uniformProgram.close();

            check("No textures remain", backend.getActiveTextureCount() == 0);
            check("No render targets remain",
                    backend.getActiveRenderTargetCount() == 0);
            check("No shader programs remain",
                    backend.getActiveShaderProgramCount() == 0);
            check("No buffers remain", backend.getActiveBufferCount() == 0);
            check("No vertex arrays remain",
                    backend.getActiveVertexArrayCount() == 0);

            System.out.println();
            System.out.println("========== FLOAT TEXTURE RESULTS ==========");
            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));
            System.out.println();

            if (failed != 0) {
                throw new AssertionError("Float texture verification failed.");
            }

            System.out.println(
                    "SUCCESS: RGBA16F and RGBA32F textures and render targets "
                            + "store, sample and read back unclamped values."
            );
            System.out.println("============================================");

        } finally {
            closeQuietly(texture32);
            closeQuietly(texture16);
            closeQuietly(copyTarget);
            closeQuietly(target8);
            closeQuietly(target16);
            closeQuietly(target32);

            if (vertexArray != null && vertexArray.isValid()) {
                vertexArray.close();
            }
            if (vertexBuffer != null && vertexBuffer.isValid()) {
                vertexBuffer.close();
            }
            if (sampleProgram != null && sampleProgram.isValid()) {
                sampleProgram.close();
            }
            if (uniformProgram != null && uniformProgram.isValid()) {
                uniformProgram.close();
            }

            backend.shutdown();
        }
    }

    private static void drawUniform(
            LwjglRenderTarget target,
            ShaderProgram program,
            VertexArray vertexArray,
            float[] value) {

        try (RenderPass pass = target.beginPass()) {
            pass.clear(0.0f, 0.0f, 0.0f, 0.0f);
            program.bind();
            program.setVector4("uValue", value[0], value[1], value[2], value[3]);
            pass.draw(vertexArray, PrimitiveTopology.TRIANGLES, 0, 3);
            program.unbind();
        }
    }

    private static void drawSampled(
            LwjglRenderTarget target,
            ShaderProgram program,
            VertexArray vertexArray,
            Texture source) {

        try (RenderPass pass = target.beginPass()) {
            pass.clear(0.0f, 0.0f, 0.0f, 0.0f);
            program.bind();
            program.setTexture("uSource", 0, source);
            pass.draw(vertexArray, PrimitiveTopology.TRIANGLES, 0, 3);
            program.unbind();
        }
    }

    private static GPUBuffer createFullScreenTriangle(
            LwjglGraphicsBackend backend) {

        float[] vertices = {
                -1.0f, -1.0f,
                 3.0f, -1.0f,
                -1.0f,  3.0f
        };

        ByteBuffer data = direct(vertices.length * Float.BYTES);

        for (float value : vertices) {
            data.putFloat(value);
        }
        data.flip();

        GPUBuffer buffer = backend.createBuffer(
                new BufferDescriptor(data.remaining(), BufferUsage.VERTEX)
        );

        buffer.upload(0L, data);

        return buffer;
    }

    private static ByteBuffer direct(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    }

    private static ByteBuffer floatPixel(float[] rgba) {
        ByteBuffer data = direct(4 * Float.BYTES);
        for (float value : rgba) {
            data.putFloat(value);
        }
        data.flip();
        return data;
    }

    private static ByteBuffer halfPixel(float[] rgba) {
        ByteBuffer data = direct(4 * Short.BYTES);
        for (float value : rgba) {
            data.putShort(toHalf(value));
        }
        data.flip();
        return data;
    }

    /**
     * Converts a float to IEEE 754 half precision.
     * Only used with values that are exactly representable
     * (normal range, at most 10 mantissa bits).
     */
    private static short toHalf(float value) {

        if (value == 0.0f) {
            return (short) (Float.floatToIntBits(value) >>> 16 & 0x8000);
        }

        int bits = Float.floatToIntBits(value);
        int sign = (bits >>> 16) & 0x8000;
        int exponent = ((bits >>> 23) & 0xFF) - 127 + 15;
        int mantissa = (bits >>> 13) & 0x3FF;

        if (exponent <= 0 || exponent >= 31 || (bits & 0x1FFF) != 0) {
            throw new IllegalArgumentException(
                    value + " is not exactly representable as a half float."
            );
        }

        return (short) (sign | (exponent << 10) | mantissa);
    }

    private static void checkFloats(
            String name,
            float[] expected,
            float[] actual,
            float tolerance) {

        boolean matches = true;

        for (int i = 0; i < 4; i++) {
            if (Math.abs(actual[i] - expected[i]) > tolerance) {
                matches = false;
                break;
            }
        }

        System.out.printf(
                "Expected: %s, %s, %s, %s | Actual: %s, %s, %s, %s%n",
                expected[0], expected[1], expected[2], expected[3],
                actual[0], actual[1], actual[2], actual[3]
        );

        check(name, matches);
    }

    private static void closeQuietly(Texture texture) {
        try {
            if (texture != null && texture.isValid()) {
                texture.close();
            }
        } catch (RuntimeException ignored) {
            // Cleanup after an earlier failure must not hide it.
        }
    }

    private static void closeQuietly(LwjglRenderTarget target) {
        try {
            if (target != null && target.isValid()) {
                target.close();
            }
        } catch (RuntimeException ignored) {
            // Cleanup after an earlier failure must not hide it.
        }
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
