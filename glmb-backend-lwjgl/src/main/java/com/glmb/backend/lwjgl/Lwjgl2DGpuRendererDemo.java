
package com.glmb.backend.lwjgl;

import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.graphics2d.GLMB2DCanvas;
import com.glmb.graphics2d.GLMB2DGpuRenderer;
import com.glmb.graphics2d.GLMB2DRenderer;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;

public final class Lwjgl2DGpuRendererDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int MAX_VERTICES = 12000;

    private static final float CLEAR_R = 0.02f;
    private static final float CLEAR_G = 0.03f;
    private static final float CLEAR_B = 0.05f;

    private static int passed;
    private static int failed;

    private Lwjgl2DGpuRendererDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;
        GLMB2DGpuRenderer gpuRenderer = null;

        try {
            System.out.println();
            System.out.println("==========================================");
            System.out.println(" GLMB 2D GPU RENDERER VERIFICATION");
            System.out.println("==========================================");

            device = GLMB.initialize(backend);

            long window = backend.getWindowHandle();

            GLFW.glfwSetWindowTitle(
                    window,
                    "GLMB 2D GPU Renderer Verification"
            );

            System.out.println("GPU: "
                    + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_RENDERER));
            System.out.println("OpenGL: "
                    + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_VERSION));

            gpuRenderer = new GLMB2DGpuRenderer(
                    backend,
                    WIDTH,
                    HEIGHT,
                    MAX_VERTICES
            );

            GLMB2DCanvas canvas = buildScene();

            GLMB2DRenderer packetBuilder = new GLMB2DRenderer();

            GLMB2DRenderer.RenderPacket packet =
                    packetBuilder.prepare(canvas.finish());

            System.out.println();
            System.out.println("Frame prepared:");
            System.out.println("Vertices: " + packet.vertexCount());
            System.out.println("Segments: " + packet.segmentCount());
            System.out.println("Vertex bytes: " + packet.dataSizeBytes());

            GLMB2DGpuRenderer.RenderStats stats =
                    gpuRenderer.render(
                            packet,
                            CLEAR_R,
                            CLEAR_G,
                            CLEAR_B,
                            1.0f
                    );

            System.out.println();
            System.out.println("GPU submission:");
            System.out.println("Vertices: " + stats.vertices());
            System.out.println("Draw calls: " + stats.drawCalls());
            System.out.println("Buffer uploads: " + stats.uploads());
            System.out.println("Clip segments: " + stats.segments());

            check(
                    "One vertex upload for the complete frame",
                    1,
                    stats.uploads()
            );

            check(
                    "One draw call per ordered clip segment",
                    stats.segments(),
                    stats.drawCalls()
            );

            check(
                    "Multiple clip segments generated",
                    true,
                    stats.segments() >= 3
            );

            LwjglRenderTarget target =
                    (LwjglRenderTarget) gpuRenderer.getRenderTarget();

            System.out.println();
            System.out.println("Framebuffer pixel verification:");

            checkPixelTopLeft(
                    target,
                    90, 120,
                    new int[]{20, 26, 36, 255},
                    "Panel remains visible outside clipping"
            );

            checkPixelTopLeft(
                    target,
                    110, 120,
                    new int[]{13, 191, 230, 255},
                    "Outer clip displays cyan geometry"
            );

            checkPixelTopLeft(
                    target,
                    170, 160,
                    new int[]{255, 82, 15, 255},
                    "Nested clip displays orange geometry"
            );

            checkPixelTopLeft(
                    target,
                    270, 160,
                    new int[]{13, 191, 230, 255},
                    "Nested clip restores outer geometry"
            );

            checkPixelTopLeft(
                    target,
                    410, 120,
                    new int[]{20, 26, 36, 255},
                    "Outer clip prevents drawing beyond its boundary"
            );

            checkPixelTopLeft(
                    target,
                    10, 10,
                    new int[]{5, 8, 13, 255},
                    "Clear color outside the panel"
            );

            System.out.println();
            System.out.println("------------------------------------------");
            System.out.println("GPU VERIFICATION RESULTS");
            System.out.println("Passed: " + passed);
            System.out.println("Failed: " + failed);
            System.out.println("------------------------------------------");

            if (failed != 0) {
                throw new IllegalStateException(
                        "GPU verification failed."
                );
            }

            System.out.println();
            System.out.println("All GPU checks passed.");
            System.out.println("Close the window to finish the demo.");

            // Automated test runs set -Dglmb.autoClose=true to skip the interactive loop.
            if (Boolean.getBoolean("glmb.autoClose")) {
                GLFW.glfwSetWindowShouldClose(window, true);
            }

            while (!GLFW.glfwWindowShouldClose(window)) {
                GLFW.glfwPollEvents();

                present(
                        window,
                        target
                );

                GLFW.glfwSwapBuffers(window);
            }

        } finally {

            if (gpuRenderer != null && gpuRenderer.isOpen()) {
                gpuRenderer.close();
            }

            if (device != null && device.isOpen()) {
                device.close();
            }

            System.out.println("GLMB 2D GPU demo shut down.");
        }
    }

    private static GLMB2DCanvas buildScene() {

        GLMB2DCanvas canvas =
                new GLMB2DCanvas(WIDTH, HEIGHT);

        GLMB2DCanvas.Color panel =
                new GLMB2DCanvas.Color(
                        0.08f, 0.10f, 0.14f, 1.0f
                );

        GLMB2DCanvas.Color header =
                new GLMB2DCanvas.Color(
                        0.13f, 0.18f, 0.25f, 1.0f
                );

        GLMB2DCanvas.Color cyan =
                new GLMB2DCanvas.Color(
                        0.05f, 0.75f, 0.90f, 1.0f
                );

        GLMB2DCanvas.Color orange =
                new GLMB2DCanvas.Color(
                        1.0f, 0.32f, 0.06f, 1.0f
                );

        GLMB2DCanvas.Color white =
                GLMB2DCanvas.Color.WHITE;

        GLMB2DCanvas.Color muted =
                new GLMB2DCanvas.Color(
                        0.35f, 0.43f, 0.54f, 1.0f
                );

        // Main application panel.
        canvas.roundedRect(
                40, 40, 720, 520, 24, panel
        );

        // Header.
        canvas.rect(
                40, 40, 720, 70, header
        );

        canvas.circle(
                80, 75, 10, cyan
        );

        canvas.circle(
                110, 75, 6, orange
        );

        canvas.circle(
                135, 75, 6, muted
        );

        // Stage panel.
        canvas.roundedRect(
                65, 130, 420, 300, 16,
                new GLMB2DCanvas.Color(
                        0.055f, 0.075f, 0.105f, 1.0f
                )
        );

        // Right-hand control panel.
        canvas.roundedRect(
                510, 130, 225, 300, 16,
                new GLMB2DCanvas.Color(
                        0.11f, 0.14f, 0.19f, 1.0f
                )
        );

        // Nested clipping test.
        canvas.pushClip(100, 110, 300, 200);

        canvas.rect(
                70, 90, 400, 260, cyan
        );

        canvas.pushClip(160, 150, 100, 80);

        canvas.roundedRect(
                130, 130, 240, 180, 12, orange
        );

        canvas.popClip();

        // This area must return to the outer clip.
        canvas.popClip();

        // Additional interface geometry.
        canvas.roundedRect(
                535, 165, 175, 58, 10,
                new GLMB2DCanvas.Color(
                        0.16f, 0.21f, 0.28f, 1.0f
                )
        );

        canvas.rect(
                550, 190, 130, 4, muted
        );

        canvas.roundedRect(
                535, 245, 175, 58, 10,
                new GLMB2DCanvas.Color(
                        0.16f, 0.21f, 0.28f, 1.0f
                )
        );

        canvas.rect(
                550, 270, 130, 4, muted
        );

        canvas.circle(
                620, 272, 9, cyan
        );

        // Bottom control buttons.
        canvas.roundedRect(
                70, 465, 190, 55, 12, header
        );

        canvas.roundedRect(
                280, 465, 190, 55, 12, header
        );

        canvas.circle(
                105, 492, 9, cyan
        );

        canvas.circle(
                315, 492, 9, orange
        );

        canvas.circle(
                680, 490, 13, white
        );

        return canvas;
    }

    private static void checkPixelTopLeft(
            LwjglRenderTarget target,
            int x,
            int y,
            int[] expected,
            String description) {

        int[] actual = target.readPixel(
                x,
                HEIGHT - 1 - y
        );

        boolean matches = true;

        for (int i = 0; i < 4; i++) {
            if (Math.abs(actual[i] - expected[i]) > 3) {
                matches = false;
                break;
            }
        }

        check(
                description,
                true,
                matches
        );

        System.out.printf(
                "%-48s expected=%s actual=%s%n",
                description,
                java.util.Arrays.toString(expected),
                java.util.Arrays.toString(actual)
        );
    }

    private static void check(
            String description,
            boolean expected,
            boolean actual) {

        if (expected == actual) {
            passed++;
            System.out.println("[PASS] " + description);
        } else {
            failed++;
            System.out.println("[FAIL] " + description);
        }
    }

    private static void check(
            String description,
            int expected,
            int actual) {

        check(
                description,
                expected == actual,
                true
        );
    }

    private static void present(
            long window,
            LwjglRenderTarget target) {

        int previousReadFramebuffer =
                LwjglGraphicsBackend.contextGL().glGetInteger(
                        GL30.GL_READ_FRAMEBUFFER_BINDING
                );

        int previousDrawFramebuffer =
                LwjglGraphicsBackend.contextGL().glGetInteger(
                        GL30.GL_DRAW_FRAMEBUFFER_BINDING
                );

        try {

            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    target.getFramebufferId()
            );

            LwjglGraphicsBackend.contextGL().glReadBuffer(
                    GL30.GL_COLOR_ATTACHMENT0
            );

            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    0
            );

            try (MemoryStack stack = MemoryStack.stackPush()) {

                IntBuffer framebufferWidth =
                        stack.mallocInt(1);

                IntBuffer framebufferHeight =
                        stack.mallocInt(1);

                GLFW.glfwGetFramebufferSize(
                        window,
                        framebufferWidth,
                        framebufferHeight
                );

                int width = framebufferWidth.get(0);
                int height = framebufferHeight.get(0);

                if (width > 0 && height > 0) {

                    LwjglGraphicsBackend.contextGL().glBlitFramebuffer(
                            0, 0,
                            WIDTH, HEIGHT,
                            0, 0,
                            width, height,
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_LINEAR
                    );
                }
            }

        } finally {

            try {
                LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                        GL30.GL_READ_FRAMEBUFFER,
                        previousReadFramebuffer
                );
            } finally {
                LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                        GL30.GL_DRAW_FRAMEBUFFER,
                        previousDrawFramebuffer
                );
            }
        }
    }
}
