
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

public final class LwjglAgreementAtmosphereDemo {

    private static final int SIZE = 1200;
    private static final int LAYERS = 8;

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

            if (uIsTop == 1 && uMouse.z >= 1.0) {
                vec2 mUV = vec2(
                    uMouse.x / uResolution.x,
                    1.0 - uMouse.y / uResolution.y
                );

                float dist = length(uv - mUV);
                float strength = uMouse.z >= 1.5 ? 1.2 : 0.5;

                hNext += exp(-dist * dist * 150.0) * strength;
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

    private static final String DISPLAY = """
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

        out vec4 fragmentColor;

        void main() {

            vec2 uv = vTexCoord;

            vec4 s0 = texture(uLayer0, uv);
            vec4 s1 = texture(uLayer1, uv);
            vec4 s2 = texture(uLayer2, uv);
            vec4 s3 = texture(uLayer3, uv);
            vec4 s4 = texture(uLayer4, uv);
            vec4 s5 = texture(uLayer5, uv);
            vec4 s6 = texture(uLayer6, uv);
            vec4 s7 = texture(uLayer7, uv);

            float wave =
                abs(s0.r - 0.5) * 1.00
                + abs(s1.r - 0.5) * 0.80
                + abs(s2.r - 0.5) * 0.65
                + abs(s3.r - 0.5) * 0.50
                + abs(s4.r - 0.5) * 0.40
                + abs(s5.r - 0.5) * 0.30
                + abs(s6.r - 0.5) * 0.20
                + abs(s7.r - 0.5) * 0.15;

            float energy =
                s0.b * 0.25
                + s1.b * 0.20
                + s2.b * 0.16
                + s3.b * 0.13
                + s4.b * 0.11
                + s5.b * 0.08
                + s6.b * 0.05
                + s7.b * 0.04;

            float layerDifference =
                abs(s0.r - s1.r)
                + abs(s1.r - s2.r)
                + abs(s2.r - s3.r)
                + abs(s3.r - s4.r)
                + abs(s4.r - s5.r)
                + abs(s5.r - s6.r)
                + abs(s6.r - s7.r);

            float activity = clamp(
                wave * 1.7 + energy * 1.5,
                0.0,
                1.0
            );

            float deepActivity = smoothstep(
                0.015, 0.42, activity
            );

            float energyGlow = smoothstep(
                0.12, 0.65,
                energy + layerDifference * 0.25
            );

            // Entire surface uses the deep-blue family.
            vec3 deepColor = vec3(0.003, 0.012, 0.045);
            vec3 waterColor = vec3(0.0, 0.16, 0.42);
            vec3 brightColor = vec3(0.035, 0.58, 0.88);

            vec3 color = mix(
                deepColor,
                waterColor,
                deepActivity
            );

            color = mix(
                color,
                brightColor,
                smoothstep(0.25, 0.85, activity) * 0.8
            );

            // Energy now contributes blue illumination, never gold.
            vec3 energyColor = vec3(0.08, 0.42, 0.95);

            color = mix(
                color,
                energyColor,
                energyGlow * 0.42
            );

            // Preserve the original contour structure.
            float contours = 1.0 - smoothstep(
                0.0,
                0.018,
                abs(fract(s0.r * 22.0) - 0.5)
            );

            color += vec3(0.025, 0.22, 0.48)
                * contours * activity * 0.055;

            // Atmospheric detail from the top-layer surface slope.
            float slope = length(vec2(
                dFdx(s0.r),
                dFdy(s0.r)
            ));

            float surfaceActivity = smoothstep(
                0.015, 0.22, activity
            );

            float fineDetail = smoothstep(
                0.00015, 0.0035, slope
            ) * surfaceActivity;

            // Blue-only highlights.
            vec3 coolHighlight = vec3(0.035, 0.36, 0.82);
            vec3 cyanHighlight = vec3(0.12, 0.78, 1.0);

            float highlightMix = smoothstep(
                0.0005, 0.0030, slope
            );

            vec3 highlightColor = mix(
                coolHighlight,
                cyanHighlight,
                highlightMix
            );

            color += highlightColor * fineDetail * 0.10;

            float sheen = smoothstep(
                0.18, 0.55, activity
            ) * smoothstep(
                0.0003, 0.0035, slope
            );

            color += highlightColor * sheen * 0.035;

            fragmentColor = vec4(
                clamp(color, 0.0, 1.0),
                1.0
            );
        }
        """;

    private LwjglAgreementAtmosphereDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        try {
            System.out.println();
            System.out.println("==============================================");
            System.out.println(" THE AGREEMENT - BLUE HYBRID");
            System.out.println("==============================================");

            device = GLMB.initialize(backend);

            long window = backend.getWindowHandle();

            GLFW.glfwSetWindowTitle(
                window,
                "The Agreement - Blue Hybrid COIL"
            );

            System.out.println("GPU: " + GL11.glGetString(GL11.GL_RENDERER));
            System.out.println("OpenGL: " + GL11.glGetString(GL11.GL_VERSION));
            System.out.println("Simulation: " + SIZE + " x " + SIZE);
            System.out.println("Layers: " + LAYERS);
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
                new ShaderProgramDescriptor(VERTEX, DISPLAY)
            );

            if (!seedShader.isValid()
                    || !coilShader.isValid()
                    || !displayShader.isValid()) {
                throw new IllegalStateException(
                    "One or more Agreement shaders failed to compile."
                );
            }

            System.out.println("[PASS] Seed shader compiled");
            System.out.println("[PASS] COIL shader compiled");
            System.out.println("[PASS] Blue hybrid display shader compiled");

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

            seedLayers(current, seedShader, vertexArray);

            System.out.println();
            System.out.println("[READY] All eight layers seeded");
            System.out.println("[READY] Entering blue hybrid simulation");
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
        ShaderProgram shader,
        VertexArray vertexArray
    ) {

        shader.bind();

        try {
            shader.setVector2("uSeedResolution", SIZE, SIZE);

            for (int i = 0; i < LAYERS; i++) {

                shader.setInt("uDisturb", i == 0 ? 1 : 0);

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
                    mouseStrength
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
        float mouseStrength
    ) {

        for (int i = 0; i < LAYERS; i++) {

            RenderTarget above =
                i == 0 ? current[0] : destination[i - 1];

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

                shader.setVector3(
                    "uMouse",
                    mouseX,
                    mouseY,
                    i == 0 ? mouseStrength : 0.0f
                );

                shader.setFloat("uTime", elapsedTime);

                shader.setFloat(
                    "uDepth",
                    i / (float) (LAYERS - 1)
                );

                shader.setFloat(
                    "uCoupling",
                    i == 0 ? 0.0f : 0.5f
                );

                shader.setFloat("uDamping", 0.997f);
                shader.setFloat("uAmbient", 0.003f);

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
