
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
 * Full-resolution, multi-frame, eight-layer GPU COIL test.
 *
 * Uses the Agreement's configured 1200x1200 resolution.
 * Each frame calculates all eight layers, then swaps buffers.
 */
public final class LwjglAgreementCoilEightLayerDemo {

    private static final int SIZE = 1200;
    private static final int CENTER = SIZE / 2;
    private static final int LAYERS = 8;
    private static final int FRAME_COUNT = 12;

    private static final String VERTEX = """
            #version 330 core
            layout(location=0) in vec2 aPosition;
            layout(location=1) in vec2 aTexCoord;
            out vec2 vTexCoord;

            void main() {
                gl_Position = vec4(aPosition, 0.0, 1.0);
                vTexCoord = aTexCoord;
            }
            """;

    private static final String SEED = """
            #version 330 core

            uniform int uDisturb;
            uniform vec2 uSeedResolution;

            out vec4 fragmentColor;

            void main() {
                vec2 uv = gl_FragCoord.xy / uSeedResolution;
                float d = length(uv - vec2(0.5));
                float h = 0.0;

                if (uDisturb == 1) {
                    h = exp(-d * d * 160.0) * 0.35;
                }

                float p = clamp(h * 0.5 + 0.5, 0.0, 1.0);
                fragmentColor = vec4(p, p, 0.0, 1.0);
            }
            """;

    private static final String COIL = """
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

                vec4 state = texture(uChannel1, uv);
                float hCur = unpackHeight(state.r);
                float hPrev = unpackHeight(state.g);
                float energy = state.b;

                float hN = unpackHeight(texture(
                    uChannel1, uv + vec2(0.0, texel.y)).r);
                float hS = unpackHeight(texture(
                    uChannel1, uv - vec2(0.0, texel.y)).r);
                float hE = unpackHeight(texture(
                    uChannel1, uv + vec2(texel.x, 0.0)).r);
                float hW = unpackHeight(texture(
                    uChannel1, uv - vec2(texel.x, 0.0)).r);

                float hNE = unpackHeight(texture(
                    uChannel1, uv + vec2(texel.x, texel.y)).r);
                float hNW = unpackHeight(texture(
                    uChannel1, uv + vec2(-texel.x, texel.y)).r);
                float hSE = unpackHeight(texture(
                    uChannel1, uv + vec2(texel.x, -texel.y)).r);
                float hSW = unpackHeight(texture(
                    uChannel1, uv - vec2(texel.x, texel.y)).r);

                float laplacian =
                    (hN + hS + hE + hW) * 0.15
                    + (hNE + hNW + hSE + hSW) * 0.10
                    - hCur;

                // Never sample the active framebuffer on the top layer.
                float hAbove = hCur;

                if (uIsTop == 0) {
                    hAbove = unpackHeight(
                        texture(uLayerAbove, uv).r
                    );
                }

                float vertPush = (hAbove - hCur) * uCoupling;
                float velocity = hCur - hPrev;
                float resistance = 1.0 / (1.0 + abs(velocity) * 6.0);

                float hNext = (
                    2.0 * hCur - hPrev
                    + (laplacian * 0.5 + vertPush)
                ) * resistance;

                hNext *= uDamping;

                float ambientX = sin(
                    uv.x * 3.14159 * 4.0
                    + uTime * (0.3 + uDepth * 0.4)
                );

                float ambientY = sin(
                    uv.y * 3.14159 * 3.7
                    + uTime * (0.2 + uDepth * 0.3)
                );

                float ambient = ambientX * ambientY * uAmbient;

                ambient += sin(
                    uv.x * 3.14159 * 9.1 + uTime * 0.17
                ) * sin(
                    uv.y * 3.14159 * 7.3 + uTime * 0.23
                ) * uAmbient * 0.3;

                hNext += ambient;

                if (uIsTop == 1 && uFrame < 6) {
                    float d = length(uv - vec2(0.5));
                    hNext += exp(-d * d * 200.0) * 1.5;
                }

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

    private LwjglAgreementCoilEightLayerDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        RenderTarget[] current = new RenderTarget[LAYERS];
        RenderTarget[] destination = new RenderTarget[LAYERS];

        passed = 0;
        failed = 0;

        try {
            System.out.println();
            System.out.println("================================================");
            System.out.println(" THE AGREEMENT — 1200x1200 COIL GPU TEST");
            System.out.println("================================================");
            System.out.println("Resolution: " + SIZE + " x " + SIZE);
            System.out.println("Layers: " + LAYERS);
            System.out.println("Frames: " + FRAME_COUNT);
            System.out.println("Render targets: " + (LAYERS * 2));

            device = GLMB.initialize(backend);

            for (int i = 0; i < LAYERS; i++) {
                current[i] = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                        SIZE, SIZE, TextureFormat.RGBA8
                    )
                );

                destination[i] = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                        SIZE, SIZE, TextureFormat.RGBA8
                    )
                );

                System.out.println(
                    "[ALLOCATED] Layer " + i + " ping-pong targets"
                );
            }

            ShaderProgram seedShader = backend.createShaderProgram(
                new ShaderProgramDescriptor(VERTEX, SEED)
            );

            ShaderProgram coilShader = backend.createShaderProgram(
                new ShaderProgramDescriptor(VERTEX, COIL)
            );

            check(
                "Full-resolution COIL shader compiles",
                coilShader.isValid()
            );

            GPUBuffer vertexBuffer = backend.createBuffer(
                new BufferDescriptor(
                    3L * 4L * Float.BYTES,
                    BufferUsage.VERTEX
                )
            );

            ByteBuffer data = ByteBuffer
                .allocateDirect(3 * 4 * Float.BYTES)
                .order(ByteOrder.nativeOrder());

            putVertex(data, -1, -1, 0, 0);
            putVertex(data,  3, -1, 2, 0);
            putVertex(data, -1,  3, 0, 2);
            data.flip();

            vertexBuffer.upload(0L, data);

            VertexLayout layout = new VertexLayout(
                List.of(
                    new VertexAttribute(
                        0, VertexFormat.FLOAT32X2, 0
                    ),
                    new VertexAttribute(
                        1, VertexFormat.FLOAT32X2, 2 * Float.BYTES
                    )
                ),
                4 * Float.BYTES
            );

            VertexArray vertexArray = backend.createVertexArray(
                new VertexArrayDescriptor(
                    vertexBuffer, null, layout
                )
            );

            // Seed all eight current layers.
            // Only the top layer receives the initial disturbance.
            seedShader.bind();

            try {
                seedShader.setVector2(
                    "uSeedResolution", SIZE, SIZE
                );

                for (int i = 0; i < LAYERS; i++) {
                    seedShader.setInt(
                        "uDisturb",
                        i == 0 ? 1 : 0
                    );

                    try (RenderPass pass = current[i].beginPass()) {
                        pass.clear(0, 0, 0, 1);

                        pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0, 3
                        );
                    }
                }
            } finally {
                seedShader.unbind();
            }

            int[][] firstFramePixels = null;
            int[][] precedingFramePixels = null;
            int[][] finalPixels = null;

            int completedFrames = 0;

            System.out.println();
            System.out.println("Beginning full-resolution simulation...");

            coilShader.bind();

            try {
                for (int frame = 0; frame < FRAME_COUNT; frame++) {

                    System.out.println();
                    System.out.println(
                        "Running frame " + (frame + 1)
                        + " of " + FRAME_COUNT
                    );

                    runCoilFrame(
                        current,
                        destination,
                        coilShader,
                        vertexArray,
                        frame
                    );

                    // Swap only after all eight layers complete.
                    RenderTarget[] temporary = current;
                    current = destination;
                    destination = temporary;

                    completedFrames++;

                    System.out.println(
                        "[PASS] Frame " + (frame + 1)
                        + " completed; buffers swapped"
                    );

                    if (frame == 0) {
                        firstFramePixels = readPixels(current);
                    }

                    if (frame == FRAME_COUNT - 2) {
                        precedingFramePixels = readPixels(current);
                    }

                    if (frame == FRAME_COUNT - 1) {
                        finalPixels = readPixels(current);
                    }
                }
            } finally {
                coilShader.unbind();
            }

            System.out.println();
            System.out.println("========== FIRST FRAME READBACK ==========");

            printPixels(firstFramePixels);

            System.out.println();
            System.out.println("========== FINAL FRAME READBACK ==========");

            printPixels(finalPixels);

            System.out.println("==========================================");

            // First-frame top layer.
            check(
                "First-frame top layer evolves its seeded disturbance",
                firstFramePixels[0][0] >= 160
                    && firstFramePixels[0][0] <= 180
            );

            check(
                "First-frame top layer preserves its previous height",
                Math.abs(firstFramePixels[0][1] - 172) <= 1
            );

            check(
                "First lower layer receives vertical influence",
                firstFramePixels[1][0] > 128
            );

            boolean propagationOrder = true;

            for (int i = 1; i < LAYERS - 1; i++) {
                if (firstFramePixels[i][0]
                        < firstFramePixels[i + 1][0]) {
                    propagationOrder = false;
                }
            }

            check(
                "Vertical influence diminishes through the layer stack",
                propagationOrder
            );

            boolean firstFrameOpaque = true;
            boolean firstFramePreservesPrevious = true;

            for (int i = 0; i < LAYERS; i++) {
                firstFrameOpaque &=
                    firstFramePixels[i][3] == 255;

                firstFramePreservesPrevious &=
                    Math.abs(
                        firstFramePixels[i][1]
                        - (i == 0 ? 172 : 128)
                    ) <= 1;
            }

            check(
                "All first-frame outputs remain fully opaque",
                firstFrameOpaque
            );

            check(
                "All first-frame layers preserve their previous-height channel",
                firstFramePreservesPrevious
            );

            // Multi-frame verification.
            check(
                "All twelve simulation frames executed",
                completedFrames == FRAME_COUNT
            );

            boolean temporalEvolution = false;

            for (int i = 0; i < LAYERS; i++) {
                if (finalPixels[i][0] != firstFramePixels[i][0]
                        || finalPixels[i][2] != firstFramePixels[i][2]) {
                    temporalEvolution = true;
                    break;
                }
            }

            check(
                "GPU state evolves between first and final frames",
                temporalEvolution
            );

            boolean previousFrameChannelsCorrect = true;

            for (int i = 0; i < LAYERS; i++) {
                if (Math.abs(
                        finalPixels[i][1]
                        - precedingFramePixels[i][0]
                    ) > 1) {
                    previousFrameChannelsCorrect = false;
                }
            }

            check(
                "All layers retain the immediately preceding frame",
                previousFrameChannelsCorrect
            );

            boolean finalFrameOpaque = true;

            for (int i = 0; i < LAYERS; i++) {
                finalFrameOpaque &= finalPixels[i][3] == 255;
            }

            check(
                "All final-frame outputs remain fully opaque",
                finalFrameOpaque
            );

            System.out.println();
            System.out.println("================================================");
            System.out.println(" 1200x1200 COIL VERIFICATION RESULTS");
            System.out.println("================================================");
            System.out.println("Passed: " + passed);
            System.out.println("Failed: " + failed);
            System.out.println("Total:  " + (passed + failed));

            if (failed != 0) {
                throw new IllegalStateException(
                    "1200x1200 COIL verification failed."
                );
            }

            System.out.println();
            System.out.println(
                "All eight COIL layers completed "
                + FRAME_COUNT
                + " full-resolution GPU frames."
            );

        } catch (RuntimeException exception) {
            System.err.println(
                "1200x1200 COIL demo failed: "
                + exception.getMessage()
            );

            throw exception;
        } finally {
            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void runCoilFrame(
        RenderTarget[] current,
        RenderTarget[] destination,
        ShaderProgram shader,
        VertexArray vertexArray,
        int frame
    ) {

        for (int i = 0; i < LAYERS; i++) {

            RenderTarget above =
                (i == 0) ? current[0] : destination[i - 1];

            try (RenderPass pass = destination[i].beginPass()) {
                pass.clear(0, 0, 0, 1);

                shader.setTexture(
                    "uChannel1",
                    0,
                    current[i].getColorTexture()
                );

                shader.setTexture(
                    "uLayerAbove",
                    1,
                    above.getColorTexture()
                );

                shader.setVector3(
                    "uResolution",
                    SIZE, SIZE, 1
                );

                shader.setFloat(
                    "uTime",
                    0.5f + frame * 0.016f
                );

                shader.setFloat(
                    "uDepth",
                    i / (float) (LAYERS - 1)
                );

                shader.setFloat(
                    "uCoupling",
                    i == 0 ? 0.0f : 0.5f
                );

                shader.setFloat("uDamping", 0.997f);
                shader.setFloat("uAmbient", 0.0f);
                shader.setInt("uFrame", 10 + frame);

                shader.setInt(
                    "uIsTop",
                    i == 0 ? 1 : 0
                );

                pass.draw(
                    vertexArray,
                    PrimitiveTopology.TRIANGLES,
                    0, 3
                );
            }

            System.out.println(
                "  [PASS] Layer " + i + " calculated"
            );
        }
    }

    private static int[][] readPixels(RenderTarget[] targets) {

        int[][] pixels = new int[LAYERS][];

        for (int i = 0; i < LAYERS; i++) {
            pixels[i] = ((LwjglRenderTarget) targets[i]).readPixel(
                CENTER, CENTER
            );
        }

        return pixels;
    }

    private static void printPixels(int[][] pixels) {

        for (int i = 0; i < LAYERS; i++) {
            System.out.println(
                "Layer " + i + " RGBA: "
                + pixels[i][0] + ", "
                + pixels[i][1] + ", "
                + pixels[i][2] + ", "
                + pixels[i][3]
            );
        }
    }

    private static void putVertex(
        ByteBuffer buffer,
        float x,
        float y,
        float u,
        float v
    ) {
        buffer.putFloat(x);
        buffer.putFloat(y);
        buffer.putFloat(u);
        buffer.putFloat(v);
    }

    private static void check(
        String label,
        boolean condition
    ) {
        if (condition) {
            passed++;
            System.out.println("[PASS] " + label);
        } else {
            failed++;
            System.out.println("[FAIL] " + label);
        }
    }
}
