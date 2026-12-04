
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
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

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

public final class LwjglAgreementOriginalDeepDemo {

    private static final int SIZE = 1200;
    private static final int LAYERS = 8;

    private static final float[] LAYER_DEPTH = {
        0.00f, 0.14f, 0.28f, 0.42f,
        0.57f, 0.71f, 0.85f, 1.00f
    };

    private static final float[] LAYER_COUPLING = {
        0.00f, 0.18f, 0.14f, 0.10f,
        0.07f, 0.05f, 0.03f, 0.02f
    };

    private static final float[] LAYER_DAMPING = {
        0.997f, 0.996f, 0.995f, 0.994f,
        0.993f, 0.992f, 0.991f, 0.990f
    };

    private static final float[] LAYER_AMBIENT = {
        0.001f, 0.002f, 0.003f, 0.004f,
        0.005f, 0.006f, 0.007f, 0.008f
    };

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

        out vec4 fragmentColor;

        void main() {
            fragmentColor = vec4(0.5, 0.5, 0.0, 1.0);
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

            // Avoid sampling an attachment while rendering into it.
            // The original top layer has zero vertical coupling.
            float hAbove = hCur;

            if (uIsTop == 0) {
                hAbove = unpackHeight(
                    texture(uLayerAbove, uv).r
                );
            }

            float vertPush = (hAbove - hCur) * uCoupling;

            float velocity = hCur - hPrev;
            float resistance = 1.0 / (
                1.0 + abs(velocity) * 6.0
            );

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

            if (uIsTop == 1) {

                // Original six-frame automatic surface ripple.
                if (uFrame < 6) {
                    float dist = length(uv - vec2(0.5, 0.5));
                    hNext += exp(-dist * dist * 200.0) * 1.5;
                }

                // Original surface-only mouse interaction.
                if (uMouse.z >= 1.0) {
                    vec2 mUV = vec2(
                        uMouse.x / uResolution.x,
                        1.0 - uMouse.y / uResolution.y
                    );

                    float dist = length(uv - mUV);
                    float strength =
                        uMouse.z >= 1.5 ? 1.2 : 0.5;

                    hNext += exp(-dist * dist * 150.0)
                        * strength;
                }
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

    private static final String DISPLAY_DEEP = """
        #version 330 core

        in vec2 vTexCoord;

        uniform sampler2D uLayer0;
        uniform sampler2D uLayer1;
        uniform sampler2D uLayer2;
        uniform sampler2D uLayer3;
        uniform sampler2D uLayer4;
        uniform sampler2D uLayer5;
        uniform sampler2D uLayer6;
        uniform sampler2D uLayer7;

        uniform vec3 uResolution;

        out vec4 fragmentColor;

        float unpackH(float r) {
            return r * 2.0 - 1.0;
        }

        vec3 layerNormal(
            sampler2D tex,
            vec2 uv,
            vec2 texel
        ) {
            float hE = unpackH(texture(
                tex, uv + vec2(texel.x, 0.0)).r);

            float hW = unpackH(texture(
                tex, uv + vec2(-texel.x, 0.0)).r);

            float hN = unpackH(texture(
                tex, uv + vec2(0.0, texel.y)).r);

            float hS = unpackH(texture(
                tex, uv + vec2(0.0, -texel.y)).r);

            return normalize(vec3(
                hW - hE,
                hS - hN,
                0.08
            ));
        }

        void main() {
            vec2 uv = vTexCoord;
            vec2 texel = 1.0 / uResolution.xy;

            // Surface state.
            vec4 s0 = texture(uLayer0, uv);

            float h0 = unpackH(s0.r);
            float vel0 = h0 - unpackH(s0.g);
            float energy0 = s0.b;

            vec3 norm0 = layerNormal(
                uLayer0, uv, texel
            );

            // Progressive refraction through the layers.
            float ior = 0.12;
            vec2 ro = vec2(norm0.x, norm0.y) * ior;

            vec2 uv1 = clamp(uv + ro * 1.0, 0.0, 1.0);
            vec2 uv2 = clamp(uv + ro * 1.8, 0.0, 1.0);
            vec2 uv3 = clamp(uv + ro * 2.4, 0.0, 1.0);
            vec2 uv4 = clamp(uv + ro * 2.9, 0.0, 1.0);
            vec2 uv5 = clamp(uv + ro * 3.3, 0.0, 1.0);
            vec2 uv6 = clamp(uv + ro * 3.6, 0.0, 1.0);
            vec2 uv7 = clamp(uv + ro * 3.8, 0.0, 1.0);

            float h1 = unpackH(texture(uLayer1, uv1).r);
            float h2 = unpackH(texture(uLayer2, uv2).r);
            float h3 = unpackH(texture(uLayer3, uv3).r);
            float h4 = unpackH(texture(uLayer4, uv4).r);
            float h5 = unpackH(texture(uLayer5, uv5).r);
            float h6 = unpackH(texture(uLayer6, uv6).r);
            float h7 = unpackH(texture(uLayer7, uv7).r);

            float e1 = texture(uLayer1, uv1).b;
            float e2 = texture(uLayer2, uv2).b;
            float e3 = texture(uLayer3, uv3).b;
            float e4 = texture(uLayer4, uv4).b;
            float e5 = texture(uLayer5, uv5).b;
            float e6 = texture(uLayer6, uv6).b;
            float e7 = texture(uLayer7, uv7).b;

            // Original per-layer absorption.
            vec3 absorb = vec3(0.72, 0.88, 0.97);

            vec3 att0 = vec3(1.0);
            vec3 att1 = att0 * absorb;
            vec3 att2 = att1 * absorb;
            vec3 att3 = att2 * absorb;
            vec3 att4 = att3 * absorb;
            vec3 att5 = att4 * absorb;
            vec3 att6 = att5 * absorb;
            vec3 att7 = att6 * absorb;

            // Original depth colours.
            vec3 col0 = vec3(0.05, 0.20, 0.38);
            vec3 col1 = vec3(0.03, 0.16, 0.35);
            vec3 col2 = vec3(0.02, 0.13, 0.32);
            vec3 col3 = vec3(0.02, 0.10, 0.28);
            vec3 col4 = vec3(0.01, 0.07, 0.24);
            vec3 col5 = vec3(0.01, 0.05, 0.20);
            vec3 col6 = vec3(0.01, 0.03, 0.16);
            vec3 col7 = vec3(0.00, 0.02, 0.12);

            float c0 = clamp(h0 * 0.5 + 0.5, 0.0, 1.0);
            float c1 = clamp(h1 * 0.5 + 0.5, 0.0, 1.0);
            float c2 = clamp(h2 * 0.5 + 0.5, 0.0, 1.0);
            float c3 = clamp(h3 * 0.5 + 0.5, 0.0, 1.0);
            float c4 = clamp(h4 * 0.5 + 0.5, 0.0, 1.0);
            float c5 = clamp(h5 * 0.5 + 0.5, 0.0, 1.0);
            float c6 = clamp(h6 * 0.5 + 0.5, 0.0, 1.0);
            float c7 = clamp(h7 * 0.5 + 0.5, 0.0, 1.0);

            vec3 waterCol = vec3(0.0);

            waterCol += col0 * c0 * att0 * 0.35;
            waterCol += col1 * c1 * att1 * 0.25;
            waterCol += col2 * c2 * att2 * 0.15;
            waterCol += col3 * c3 * att3 * 0.10;
            waterCol += col4 * c4 * att4 * 0.06;
            waterCol += col5 * c5 * att5 * 0.04;
            waterCol += col6 * c6 * att6 * 0.03;
            waterCol += col7 * c7 * att7 * 0.02;

            // Energy glow.
            waterCol += vec3(0.04, 0.30, 0.50)
                * energy0 * 0.5;

            waterCol += vec3(0.02, 0.15, 0.35)
                * e1 * att1 * 0.3;

            waterCol += vec3(0.01, 0.08, 0.25)
                * e2 * att2 * 0.2;

            waterCol += vec3(0.01, 0.05, 0.20)
                * e3 * att3 * 0.15;

            waterCol += vec3(0.00, 0.03, 0.18)
                * (e4 + e5 + e6 + e7) * att4 * 0.08;

            // Surface lighting.
            vec3 sunDir = normalize(vec3(0.6, 0.8, 1.0));

            vec3 halfDir = normalize(
                sunDir + vec3(0.0, 0.0, 1.0)
            );

            float diff = max(dot(norm0, sunDir), 0.0);

            float spec = pow(
                max(dot(norm0, halfDir), 0.0),
                120.0
            ) * 1.8;

            float crest = clamp(h0 * 3.0, 0.0, 1.0);

            waterCol += vec3(0.55, 0.78, 0.95)
                * crest * diff * 0.5;

            waterCol += vec3(1.0, 0.97, 0.92) * spec;

            // Foam.
            float foam = clamp(
                abs(vel0) * 8.0 - 0.3,
                0.0,
                1.0
            );

            waterCol = mix(
                waterCol,
                vec3(0.85, 0.92, 1.0),
                foam * 0.6
            );

            // Surface curvature and caustics.
            float hE0 = unpackH(texture(
                uLayer0, uv + vec2(texel.x, 0.0)).r);

            float hW0 = unpackH(texture(
                uLayer0, uv + vec2(-texel.x, 0.0)).r);

            float hN0 = unpackH(texture(
                uLayer0, uv + vec2(0.0, texel.y)).r);

            float hS0 = unpackH(texture(
                uLayer0, uv + vec2(0.0, -texel.y)).r);

            float curv = clamp(
                (hN0 + hS0 + hE0 + hW0 - 4.0 * h0)
                * (-6.0),
                0.0,
                1.0
            );

            waterCol += vec3(0.8, 0.85, 0.7)
                * curv * att1 * 0.4;

            waterCol += vec3(0.5, 0.55, 0.5)
                * curv * att2 * 0.2;

            waterCol += vec3(0.3, 0.35, 0.4)
                * curv * att3 * 0.1;

            // Deep ambient breath.
            float deepMotion = abs(h6) + abs(h7);

            waterCol += vec3(0.0, 0.05, 0.15)
                * deepMotion * att7 * 0.8;

            // Original dark-blue edge fade.
            vec2 edge = abs(uv - 0.5) * 2.0;

            float edgeDist = max(edge.x, edge.y);
            float edgeFade = smoothstep(0.65, 1.0, edgeDist);

            waterCol = mix(
                waterCol,
                vec3(0.0, 0.01, 0.06),
                edgeFade
            );

            fragmentColor = vec4(
                clamp(waterCol, 0.0, 1.0),
                1.0
            );
        }
        """;

    private LwjglAgreementOriginalDeepDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        try {
            System.out.println();
            System.out.println("==============================================");
            System.out.println(" THE AGREEMENT — ORIGINAL DEEP / GLMB");
            System.out.println("==============================================");

            device = GLMB.initialize(backend);

            long window = backend.getWindowHandle();

            GLFW.glfwSetWindowTitle(
                window,
                "The Agreement - Original DEEP Renderer / GLMB"
            );

            System.out.println("GPU: " + GL11.glGetString(GL11.GL_RENDERER));
            System.out.println("OpenGL: " + GL11.glGetString(GL11.GL_VERSION));
            System.out.println("Simulation: " + SIZE + " x " + SIZE);
            System.out.println("Layers: " + LAYERS);
            System.out.println("Renderer: Original display_deep.glsl");
            System.out.println("Physics: Original per-layer COIL parameters");
            System.out.println("Mouse: move to disturb; hold left button for stronger disturbance.");

            RenderTarget[] current = new RenderTarget[LAYERS];
            RenderTarget[] destination = new RenderTarget[LAYERS];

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

                System.out.println("[ALLOCATED] COIL layer " + i);
            }

            RenderTarget displayTarget = backend.createRenderTarget(
                new RenderTargetDescriptor(
                    SIZE, SIZE, TextureFormat.RGBA8
                )
            );

            ShaderProgram seedShader = backend.createShaderProgram(
                new ShaderProgramDescriptor(VERTEX, SEED)
            );

            ShaderProgram coilShader = backend.createShaderProgram(
                new ShaderProgramDescriptor(VERTEX, COIL)
            );

            ShaderProgram displayShader = backend.createShaderProgram(
                new ShaderProgramDescriptor(VERTEX, DISPLAY_DEEP)
            );

            if (!seedShader.isValid()
                    || !coilShader.isValid()
                    || !displayShader.isValid()) {
                throw new IllegalStateException(
                    "One or more original Agreement shaders failed to compile."
                );
            }

            System.out.println("[PASS] Original seed shader compiled");
            System.out.println("[PASS] Original COIL physics shader compiled");
            System.out.println("[PASS] Original DEEP display shader compiled");

            GPUBuffer vertexBuffer = backend.createBuffer(
                new BufferDescriptor(
                    3L * 4L * Float.BYTES,
                    BufferUsage.VERTEX
                )
            );

            ByteBuffer vertexData = ByteBuffer
                .allocateDirect(3 * 4 * Float.BYTES)
                .order(ByteOrder.nativeOrder());

            putVertex(vertexData, -1, -1, 0, 0);
            putVertex(vertexData,  3, -1, 2, 0);
            putVertex(vertexData, -1,  3, 0, 2);

            vertexData.flip();
            vertexBuffer.upload(0L, vertexData);

            VertexLayout layout = new VertexLayout(
                List.of(
                    new VertexAttribute(
                        0, VertexFormat.FLOAT32X2, 0
                    ),
                    new VertexAttribute(
                        1, VertexFormat.FLOAT32X2,
                        2 * Float.BYTES
                    )
                ),
                4 * Float.BYTES
            );

            VertexArray vertexArray = backend.createVertexArray(
                new VertexArrayDescriptor(
                    vertexBuffer, null, layout
                )
            );

            seedLayers(current, destination, seedShader, vertexArray);

            System.out.println();
            System.out.println("[READY] All sixteen simulation targets seeded");
            System.out.println("[READY] Original DEEP renderer initialized");
            System.out.println("[READY] Entering interactive simulation");
            System.out.println();

            runAnimation(
                window,
                current,
                destination,
                displayTarget,
                coilShader,
                displayShader,
                vertexArray
            );

        } finally {
            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void seedLayers(
        RenderTarget[] current,
        RenderTarget[] destination,
        ShaderProgram shader,
        VertexArray vertexArray
    ) {

        shader.bind();

        try {
            for (int i = 0; i < LAYERS; i++) {

                try (RenderPass pass = current[i].beginPass()) {
                    pass.clear(0.5f, 0.5f, 0.0f, 1.0f);
                    pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0, 3
                    );
                }

                try (RenderPass pass = destination[i].beginPass()) {
                    pass.clear(0.5f, 0.5f, 0.0f, 1.0f);
                    pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0, 3
                    );
                }
            }

        } finally {
            shader.unbind();
        }
    }

    private static void runAnimation(
        long window,
        RenderTarget[] current,
        RenderTarget[] destination,
        RenderTarget displayTarget,
        ShaderProgram coilShader,
        ShaderProgram displayShader,
        VertexArray vertexArray
    ) {

        int frame = 0;

        while (!GLFW.glfwWindowShouldClose(window)) {

            GLFW.glfwPollEvents();

            float elapsedTime = (float) GLFW.glfwGetTime();

            double[] mouseX = new double[1];
            double[] mouseY = new double[1];

            GLFW.glfwGetCursorPos(window, mouseX, mouseY);

            int[] windowWidth = new int[1];
            int[] windowHeight = new int[1];

            GLFW.glfwGetWindowSize(
                window,
                windowWidth,
                windowHeight
            );

            float mx = 0.0f;
            float my = 0.0f;
            float mouseStrength = 0.0f;

            if (windowWidth[0] > 0 && windowHeight[0] > 0
                    && mouseX[0] >= 0.0
                    && mouseY[0] >= 0.0
                    && mouseX[0] < windowWidth[0]
                    && mouseY[0] < windowHeight[0]) {

                mx = (float) (
                    mouseX[0] * SIZE / windowWidth[0]
                );

                my = (float) (
                    mouseY[0] * SIZE / windowHeight[0]
                );

                mouseStrength = GLFW.glfwGetMouseButton(
                    window,
                    GLFW.GLFW_MOUSE_BUTTON_LEFT
                ) == GLFW.GLFW_PRESS ? 2.0f : 1.0f;
            }

            coilShader.bind();

            try {
                runCoilFrame(
                    current,
                    destination,
                    coilShader,
                    vertexArray,
                    elapsedTime,
                    mx,
                    my,
                    mouseStrength,
                    frame
                );
            } finally {
                coilShader.unbind();
            }

            RenderTarget[] temporary = current;
            current = destination;
            destination = temporary;

            displayShader.bind();

            try {
                try (RenderPass pass = displayTarget.beginPass()) {

                    pass.clear(0, 0, 0, 1);

                    for (int i = 0; i < LAYERS; i++) {
                        displayShader.setTexture(
                            "uLayer" + i,
                            i,
                            current[i].getColorTexture()
                        );
                    }

                    displayShader.setVector3(
                        "uResolution",
                        SIZE, SIZE, 1
                    );

                    pass.draw(
                        vertexArray,
                        PrimitiveTopology.TRIANGLES,
                        0, 3
                    );
                }

            } finally {
                displayShader.unbind();
            }

            present(
                window,
                (LwjglRenderTarget) displayTarget
            );

            GLFW.glfwSwapBuffers(window);

            frame++;
        }
    }

    private static void runCoilFrame(
        RenderTarget[] current,
        RenderTarget[] destination,
        ShaderProgram shader,
        VertexArray vertexArray,
        float elapsedTime,
        float mouseX,
        float mouseY,
        float mouseStrength,
        int frame
    ) {

        for (int i = 0; i < LAYERS; i++) {

            RenderTarget above =
                i == 0 ? current[0] : destination[i - 1];

            try (RenderPass pass = destination[i].beginPass()) {

                pass.clear(0.5f, 0.5f, 0.0f, 1.0f);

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

                shader.setVector3(
                    "uMouse",
                    mouseX,
                    mouseY,
                    i == 0 ? mouseStrength : 0.0f
                );

                shader.setFloat("uTime", elapsedTime);
                shader.setFloat("uDepth", LAYER_DEPTH[i]);
                shader.setFloat("uCoupling", LAYER_COUPLING[i]);
                shader.setFloat("uDamping", LAYER_DAMPING[i]);
                shader.setFloat("uAmbient", LAYER_AMBIENT[i]);

                shader.setInt("uFrame", frame);
                shader.setInt("uIsTop", i == 0 ? 1 : 0);

                pass.draw(
                    vertexArray,
                    PrimitiveTopology.TRIANGLES,
                    0, 3
                );
            }
        }
    }

    private static void present(
        long window,
        LwjglRenderTarget renderTarget
    ) {

        int previousReadFramebuffer = GL11.glGetInteger(
            GL30.GL_READ_FRAMEBUFFER_BINDING
        );

        int previousDrawFramebuffer = GL11.glGetInteger(
            GL30.GL_DRAW_FRAMEBUFFER_BINDING
        );

        try {

            GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                renderTarget.getFramebufferId()
            );

            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);

            GL30.glBindFramebuffer(
                GL30.GL_DRAW_FRAMEBUFFER,
                0
            );

            try (MemoryStack stack = MemoryStack.stackPush()) {

                IntBuffer framebufferWidth = stack.mallocInt(1);
                IntBuffer framebufferHeight = stack.mallocInt(1);

                GLFW.glfwGetFramebufferSize(
                    window,
                    framebufferWidth,
                    framebufferHeight
                );

                int width = framebufferWidth.get(0);
                int height = framebufferHeight.get(0);

                if (width > 0 && height > 0) {
                    GL30.glBlitFramebuffer(
                        0, 0,
                        SIZE, SIZE,
                        0, 0,
                        width, height,
                        GL11.GL_COLOR_BUFFER_BIT,
                        GL11.GL_LINEAR
                    );
                }
            }

        } finally {

            try {
                GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    previousReadFramebuffer
                );
            } finally {
                GL30.glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    previousDrawFramebuffer
                );
            }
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
}
