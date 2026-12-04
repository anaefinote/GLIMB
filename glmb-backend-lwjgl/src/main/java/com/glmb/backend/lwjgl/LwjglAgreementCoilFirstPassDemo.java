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
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

/**
 * Runs the first real The Agreement COIL physics pass through GLMB.
 *
 * The original depth_layer.glsl equations are ported to GLSL 330 core.
 * The top-layer path deliberately skips the uLayerAbove texture sample:
 * the original sketch bound the active color attachment as uLayerAbove
 * for layer zero, which creates an OpenGL framebuffer feedback loop.
 *
 * A deterministic Gaussian height disturbance is rendered into the
 * source target. The COIL pass reads that state and writes a separate
 * destination target. GPU readback verifies the packed state channels.
 */
public final class LwjglAgreementCoilFirstPassDemo {

    private static final int SIZE = 32;
    private static final int CENTER = SIZE / 2;

    private static final String FULLSCREEN_VERTEX_SHADER = """
            #version 330 core

            layout(location = 0) in vec2 aPosition;
            layout(location = 1) in vec2 aTexCoord;

            out vec2 vTexCoord;

            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vTexCoord = aTexCoord;
            }
            """;

    /*
     * Test fixture only. The original Agreement seed.glsl initializes
     * a still state. This fixture introduces a reproducible disturbance
     * so the wave equation has something measurable to evolve.
     */
    private static final String DISTURBANCE_SEED_FRAGMENT_SHADER = """
            #version 330 core

            out vec4 fragmentColor;

            void main() {
                vec2 uv = gl_FragCoord.xy / vec2(32.0, 32.0);
                float distanceFromCenter = length(uv - vec2(0.5, 0.5));
                float height = exp(
                    -distanceFromCenter * distanceFromCenter * 160.0
                ) * 0.35;
                float packedHeight = clamp(
                    height * 0.5 + 0.5,
                    0.0,
                    1.0
                );

                fragmentColor = vec4(
                    packedHeight,
                    packedHeight,
                    0.0,
                    1.0
                );
            }
            """;

    /**
     * Port of The Agreement's depth_layer.glsl to GLSL 330 core.
     * The equations, weights, damping, ambient terms, and RGBA packing
     * are retained. Only legacy GLSL interfaces/functions are modernized,
     * and the top-layer feedback sample is conditionally skipped.
     */
    private static final String COIL_DEPTH_LAYER_FRAGMENT_SHADER = """
            #version 330 core

            in vec2 vTexCoord;

            uniform sampler2D uChannel1;
            uniform sampler2D uLayerAbove;
            uniform vec3 uResolution;
            uniform vec3 uMouse;
            uniform float uTime;
            uniform float uDepth;
            uniform float uCoupling;
            uniform float uDamping;
            uniform float uAmbient;
            uniform int uFrame;
            uniform int uIsTop;

            out vec4 fragmentColor;

            float unpackHeight(float r) {
                return r * 2.0 - 1.0;
            }

            float packHeight(float h) {
                return clamp(h * 0.5 + 0.5, 0.0, 1.0);
            }

            void main() {
                vec2 uv = vTexCoord;
                vec2 texel = 1.0 / uResolution.xy;

                // MEMORY
                vec4 state = texture(uChannel1, uv);
                float hCur = unpackHeight(state.r);
                float hPrev = unpackHeight(state.g);
                float energy = state.b;

                // NEGOTIATION — 8-point Laplacian (Moore neighborhood)
                float hN = unpackHeight(texture(
                    uChannel1, uv + vec2(0.0, texel.y)
                ).r);
                float hS = unpackHeight(texture(
                    uChannel1, uv + vec2(0.0, -texel.y)
                ).r);
                float hE = unpackHeight(texture(
                    uChannel1, uv + vec2(texel.x, 0.0)
                ).r);
                float hW = unpackHeight(texture(
                    uChannel1, uv + vec2(-texel.x, 0.0)
                ).r);

                float hNE = unpackHeight(texture(
                    uChannel1, uv + vec2(texel.x, texel.y)
                ).r);
                float hNW = unpackHeight(texture(
                    uChannel1, uv + vec2(-texel.x, texel.y)
                ).r);
                float hSE = unpackHeight(texture(
                    uChannel1, uv + vec2(texel.x, -texel.y)
                ).r);
                float hSW = unpackHeight(texture(
                    uChannel1, uv + vec2(-texel.x, -texel.y)
                ).r);

                float laplacian =
                    (hN + hS + hE + hW) * 0.15
                    + (hNE + hNW + hSE + hSW) * 0.10
                    - hCur;

                // VERTICAL COUPLING
                // The surface layer has no layer above it. Do not sample
                // uLayerAbove for the top layer: it would be a framebuffer
                // feedback read in the original layer-zero binding pattern.
                float hAbove = hCur;
                if (uIsTop == 0) {
                    hAbove = unpackHeight(texture(uLayerAbove, uv).r);
                }
                float vertPush = (hAbove - hCur) * uCoupling;

                // RESISTANCE
                float velocity = hCur - hPrev;
                float resistance = 1.0 / (1.0 + abs(velocity) * 6.0);

                // PURPOSE — wave equation
                float c2 = 0.5;
                float hNext = (
                    2.0 * hCur - hPrev
                    + (laplacian * c2 + vertPush)
                ) * resistance;

                hNext *= uDamping;

                // AMBIENT DEEP MOTION
                float ambientX = sin(
                    uv.x * 3.14159 * 4.0
                    + uTime * (0.3 + uDepth * 0.4)
                );
                float ambientY = sin(
                    uv.y * 3.14159 * 3.7
                    + uTime * (0.2 + uDepth * 0.3)
                );
                float ambient = ambientX * ambientY * uAmbient;
                ambient += sin(uv.x * 3.14159 * 9.1 + uTime * 0.17)
                    * sin(uv.y * 3.14159 * 7.3 + uTime * 0.23)
                    * uAmbient * 0.3;
                hNext += ambient;

                // SURFACE ONLY
                if (uIsTop == 1) {
                    if (uFrame < 6) {
                        float dist = length(uv - vec2(0.5, 0.5));
                        hNext += exp(-dist * dist * 200.0) * 1.5;
                    }

                    if (uMouse.z >= 1.0) {
                        vec2 mouseUV = vec2(
                            uMouse.x / uResolution.x,
                            1.0 - uMouse.y / uResolution.y
                        );
                        float dist = length(uv - mouseUV);
                        float strength = (uMouse.z >= 1.5) ? 1.2 : 0.5;
                        hNext += exp(-dist * dist * 150.0) * strength;
                    }
                }

                // PACK
                float newR = packHeight(hNext);
                float newG = packHeight(hCur);
                float newB = clamp(
                    energy * 0.995 + abs(hNext) * 0.08,
                    0.0,
                    1.0
                );

                fragmentColor = vec4(newR, newG, newB, 1.0);
            }
            """;

    private static int passed;
    private static int failed;

    private LwjglAgreementCoilFirstPassDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        RenderTarget sourceTarget = null;
        RenderTarget destinationTarget = null;
        ShaderProgram seedShader = null;
        ShaderProgram coilShader = null;
        GPUBuffer vertexBuffer = null;
        VertexArray vertexArray = null;

        passed = 0;
        failed = 0;

        try {
            System.out.println();
            System.out.println("==============================================");
            System.out.println(" GLMB / THE AGREEMENT — FIRST COIL GPU PASS");
            System.out.println("==============================================");

            device = GLMB.initialize(backend);

            sourceTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            SIZE,
                            SIZE,
                            TextureFormat.RGBA8
                    )
            );

            destinationTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            SIZE,
                            SIZE,
                            TextureFormat.RGBA8
                    )
            );

            seedShader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            FULLSCREEN_VERTEX_SHADER,
                            DISTURBANCE_SEED_FRAGMENT_SHADER
                    )
            );

            coilShader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            FULLSCREEN_VERTEX_SHADER,
                            COIL_DEPTH_LAYER_FRAGMENT_SHADER
                    )
            );

            check(
                    "Agreement COIL GLSL 330 shader compiles",
                    coilShader.isValid()
            );

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            3L * 4L * Float.BYTES,
                            BufferUsage.VERTEX
                    )
            );

            ByteBuffer vertexData = ByteBuffer
                    .allocateDirect(3 * 4 * Float.BYTES)
                    .order(ByteOrder.nativeOrder());

            // Fullscreen triangle: position.xy followed by texcoord.xy.
            putVertex(vertexData, -1.0f, -1.0f, 0.0f, 0.0f);
            putVertex(vertexData,  3.0f, -1.0f, 2.0f, 0.0f);
            putVertex(vertexData, -1.0f,  3.0f, 0.0f, 2.0f);
            vertexData.flip();

            vertexBuffer.upload(0L, vertexData);

            VertexLayout vertexLayout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X2,
                                    0
                            ),
                            new VertexAttribute(
                                    1,
                                    VertexFormat.FLOAT32X2,
                                    2 * Float.BYTES
                            )
                    ),
                    4 * Float.BYTES
            );

            vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            vertexLayout
                    )
            );

            // Seed a known, localized height disturbance into the read target.
            seedShader.bind();
            try {
                try (RenderPass pass = sourceTarget.beginPass()) {
                    pass.clear(0.0f, 0.0f, 0.0f, 1.0f);
                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            3
                    );
                }
            } finally {
                seedShader.unbind();
            }

            int[] sourcePixel =
                    ((LwjglRenderTarget) sourceTarget).readPixel(
                            CENTER,
                            CENTER
                    );

            check(
                    "Seed pass writes a positive packed height disturbance",
                    sourcePixel[0] >= 168
                            && sourcePixel[0] <= 170
                            && sourcePixel[1] == sourcePixel[0]
                            && sourcePixel[2] == 0
                            && sourcePixel[3] == 255
            );

            // Run one Agreement top-layer COIL step: read source, write target.
            coilShader.bind();
            try {
                try (RenderPass pass = destinationTarget.beginPass()) {
                    pass.clear(0.0f, 0.0f, 0.0f, 1.0f);

                    // Both samplers refer to the previous-state target. The
                    // top-layer branch deliberately does not sample uLayerAbove.
                    // This is a legal read-from-A / write-to-B ping-pong pass.
                    coilShader.setTexture(
                            "uChannel1",
                            0,
                            sourceTarget.getColorTexture()
                    );
                    coilShader.setTexture(
                            "uLayerAbove",
                            1,
                            sourceTarget.getColorTexture()
                    );

                    coilShader.setVector3(
                            "uResolution",
                            (float) SIZE,
                            (float) SIZE,
                            1.0f
                    );
                    coilShader.setVector3(
                            "uMouse",
                            (float) CENTER,
                            (float) CENTER,
                            0.0f
                    );
                    coilShader.setFloat("uTime", 0.5f);
                    coilShader.setFloat("uDepth", 0.0f);
                    coilShader.setFloat("uCoupling", 0.0f);
                    coilShader.setFloat("uDamping", 0.997f);
                    coilShader.setFloat("uAmbient", 0.001f);
                    coilShader.setInt("uFrame", 10);
                    coilShader.setInt("uIsTop", 1);

                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            3
                    );
                }
            } finally {
                coilShader.unbind();
            }

            int[] destinationPixel =
                    ((LwjglRenderTarget) destinationTarget).readPixel(
                            CENTER,
                            CENTER
                    );

            System.out.println();
            System.out.println("========== GPU STATE READBACK ==========");
            printPixel("Previous state", sourcePixel);
            printPixel("Next state", destinationPixel);
            System.out.println("Expected center next-state red: about 165");
            System.out.println("========================================");

            check(
                    "COIL pass preserves previous height in the G channel",
                    Math.abs(destinationPixel[1] - sourcePixel[0]) <= 1
            );

            check(
                    "Eight-point wave calculation evolves the center height",
                    destinationPixel[0] > 128
                            && destinationPixel[0] < sourcePixel[0]
            );

            check(
                    "COIL center height matches the expected GPU result",
                    Math.abs(destinationPixel[0] - 165) <= 3
            );

            check(
                    "Energy history accumulates in the B channel",
                    destinationPixel[2] >= 4
                            && destinationPixel[2] <= 8
            );

            check(
                    "COIL output remains fully opaque",
                    destinationPixel[3] == 255
            );

            System.out.println();
            System.out.println("Passed: " + passed);
            System.out.println("Failed: " + failed);
            System.out.println("Total:  " + (passed + failed));

            if (failed != 0) {
                throw new IllegalStateException(
                        "The Agreement COIL first-pass GPU verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "The Agreement's first COIL physics pass ran successfully on the GPU."
            );

        } catch (RuntimeException exception) {
            System.err.println();
            System.err.println(
                    "COIL first-pass demo failed: " + exception.getMessage()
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
            float y,
            float u,
            float v) {

        buffer.putFloat(x);
        buffer.putFloat(y);
        buffer.putFloat(u);
        buffer.putFloat(v);
    }

    private static void check(String label, boolean condition) {

        if (condition) {
            passed++;
            System.out.println("[PASS] " + label);
        } else {
            failed++;
            System.out.println("[FAIL] " + label);
        }
    }

    private static void printPixel(String label, int[] pixel) {

        System.out.println(
                label + " RGBA: "
                        + pixel[0] + ", "
                        + pixel[1] + ", "
                        + pixel[2] + ", "
                        + pixel[3]
        );
    }
}
