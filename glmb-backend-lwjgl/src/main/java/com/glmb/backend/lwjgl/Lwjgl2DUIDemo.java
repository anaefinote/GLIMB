
package com.glmb.backend.lwjgl;

import com.glmb.core.*;
import com.glmb.graphics2d.*;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.nio.DoubleBuffer;
import java.nio.IntBuffer;
import java.util.Locale;

public final class Lwjgl2DUIDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 500;

    private Lwjgl2DUIDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();

        GLMBDevice device = null;
        GLMB2DGpuRenderer renderer = null;
        Texture fontTexture = null;

        try {
            System.out.println("====================================");
            System.out.println(" GLMB 2D INTERACTIVE UI DEMO");
            System.out.println("====================================");

            device = GLMB.initialize(backend);

            long window = backend.getWindowHandle();
            GLFW.glfwSwapInterval(1);

            System.out.println("Backend: " + device.getBackendName());

            GLMB2DFont font = GLMB2DFont.createDefault();

            fontTexture = backend.createTexture(
                    new TextureDescriptor(
                            font.width(),
                            font.height(),
                            TextureFormat.RGBA8,
                            TextureUsage.SAMPLED));

            fontTexture.upload(font.pixels());

            fontTexture.setSampler(
                    new TextureSamplerDescriptor(
                            TextureFilter.LINEAR,
                            TextureFilter.LINEAR,
                            TextureWrap.CLAMP_TO_EDGE,
                            TextureWrap.CLAMP_TO_EDGE));

            renderer = new GLMB2DGpuRenderer(
                    backend, WIDTH, HEIGHT, 12000);

            GLMB2DCanvas canvas =
                    new GLMB2DCanvas(WIDTH, HEIGHT);

            GLMB2DInput input = new GLMB2DInput();

            GLMB2DUI ui = new GLMB2DUI(
                    canvas, input, font);

            GLMB2DRenderer packetRenderer =
                    new GLMB2DRenderer();

            boolean running = true;
            boolean enabled = true;

            long frames = 0;
            long uploads = 0;
            long drawCalls = 0;

            System.out.println("Font atlas: "
                    + font.width() + " x " + font.height());

            System.out.println();
            System.out.println("Interactive controls:");
            System.out.println("  Drag the sliders");
            System.out.println("  Click ENABLE to toggle the state");
            System.out.println("  Click RESET to reset the sliders");
            System.out.println("  Close the window to finish");

            while (!GLFW.glfwWindowShouldClose(window)) {

                GLFW.glfwPollEvents();

                double mouseX;
                double mouseY;

                try (MemoryStack stack = MemoryStack.stackPush()) {
                    DoubleBuffer mx = stack.mallocDouble(1);
                    DoubleBuffer my = stack.mallocDouble(1);

                    GLFW.glfwGetCursorPos(window, mx, my);

                    mouseX = mx.get(0);
                    mouseY = my.get(0);

                    IntBuffer windowWidth = stack.mallocInt(1);
                    IntBuffer windowHeight = stack.mallocInt(1);

                    GLFW.glfwGetWindowSize(
                            window, windowWidth, windowHeight);

                    if (windowWidth.get(0) > 0
                            && windowHeight.get(0) > 0) {

                        mouseX *= WIDTH / (double) windowWidth.get(0);
                        mouseY *= HEIGHT / (double) windowHeight.get(0);
                    }
                }

                boolean mouseDown =
                        GLFW.glfwGetMouseButton(
                                window,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT)
                                == GLFW.GLFW_PRESS;

                input.update(mouseX, mouseY, mouseDown);

                canvas.beginFrame();

                GLMB2DCanvas.Color background =
                        new GLMB2DCanvas.Color(
                                0.025f, 0.035f, 0.052f, 1);

                GLMB2DCanvas.Color panel =
                        new GLMB2DCanvas.Color(
                                0.075f, 0.095f, 0.13f, 1);

                GLMB2DCanvas.Color white =
                        new GLMB2DCanvas.Color(
                                0.93f, 0.96f, 1, 1);

                GLMB2DCanvas.Color cyan =
                        new GLMB2DCanvas.Color(
                                0.20f, 0.78f, 1, 1);

                GLMB2DCanvas.Color muted =
                        new GLMB2DCanvas.Color(
                                0.57f, 0.65f, 0.76f, 1);

                canvas.rect(
                        0, 0, WIDTH, HEIGHT, background);

                ui.panel(
                        20, 20, 760, 460, 18,
                        panel,
                        new GLMB2DCanvas.Color(
                                0.15f, 0.21f, 0.30f, 1));

                ui.label(
                        "GLMB 2D CONTROL PANEL",
                        44, 67, 0.85f, white);

                ui.label(
                        "INTERACTIVE GPU USER INTERFACE",
                        44, 94, 0.48f, cyan);

                ui.divider(
                        44, 111, 712, 1,
                        new GLMB2DCanvas.Color(
                                0.19f, 0.27f, 0.37f, 1));

                ui.panel(
                        44, 132, 440, 220, 12,
                        new GLMB2DCanvas.Color(
                                0.055f, 0.072f, 0.10f, 1),
                        new GLMB2DCanvas.Color(
                                0.13f, 0.19f, 0.27f, 1));

                ui.label(
                        "LIVE PARAMETERS",
                        64, 165, 0.55f, muted);

                double aperture = ui.slider(
                        "aperture",
                        66, 183, 390, 58,
                        "APERTURE",
                        0.35,
                        0.48f);

                double focus = ui.slider(
                        "focus",
                        66, 259, 390, 58,
                        "FOCUS",
                        0.68,
                        0.48f);

                ui.panel(
                        504, 132, 252, 220, 12,
                        new GLMB2DCanvas.Color(
                                0.055f, 0.072f, 0.10f, 1),
                        new GLMB2DCanvas.Color(
                                0.13f, 0.19f, 0.27f, 1));

                ui.label(
                        "ACTIONS",
                        524, 165, 0.55f, muted);

                if (ui.button(
                        "enable",
                        524, 184, 212, 52,
                        9,
                        enabled ? "DISABLE" : "ENABLE",
                        0.58f)) {

                    enabled = !enabled;
                }

                if (ui.button(
                        "reset",
                        524, 250, 212, 52,
                        9,
                        "RESET",
                        0.58f)) {

                    ui.setSliderValue("aperture", 0.35);
                    ui.setSliderValue("focus", 0.68);
                }

                ui.label(
                        "SYSTEM STATUS",
                        44, 394, 0.55f, muted);

                String status = enabled
                        ? "INTERACTION ENABLED"
                        : "INTERACTION DISABLED";

                ui.label(
                        status,
                        44, 427, 0.65f,
                        enabled ? cyan : muted);

                String values = String.format(
                        Locale.ROOT,
                        "APERTURE %.2f     FOCUS %.2f",
                        aperture, focus);

                ui.label(
                        values,
                        44, 454, 0.46f, white);

                canvas.rect(
                        44, 466, 712, 1,
                        new GLMB2DCanvas.Color(
                                0.13f, 0.19f, 0.27f, 1));

                GLMB2DCanvas.Frame frame = canvas.finish();

                GLMB2DRenderer.RenderPacket packet =
                        packetRenderer.prepare(frame);

                GLMB2DGpuRenderer.RenderStats stats =
                        renderer.render(
                                packet,
                                null,
                                fontTexture,
                                0, 0, 0, 1);

                frames++;
                uploads += stats.uploads();
                drawCalls += stats.drawCalls();

                present(
                        window,
                        (LwjglRenderTarget)
                                renderer.getRenderTarget());

                GLFW.glfwSwapBuffers(window);
            }

            System.out.println();
            System.out.println("Runtime totals:");
            System.out.println("Frames: " + frames);
            System.out.println("Vertex uploads: " + uploads);
            System.out.println("Draw calls: " + drawCalls);

        } finally {
            if (renderer != null && renderer.isOpen()) {
                renderer.close();
            }

            if (fontTexture != null && fontTexture.isValid()) {
                fontTexture.close();
            }

            if (device != null && device.isOpen()) {
                device.close();
            }
        }

        System.out.println("GLMB 2D UI demo shut down.");
    }

    private static void present(
            long window,
            LwjglRenderTarget target) {

        int previousRead = GL11.glGetInteger(
                GL30.GL_READ_FRAMEBUFFER_BINDING);

        int previousDraw = GL11.glGetInteger(
                GL30.GL_DRAW_FRAMEBUFFER_BINDING);

        try {
            GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    target.getFramebufferId());

            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);

            GL30.glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER, 0);

            try (MemoryStack stack = MemoryStack.stackPush()) {
                IntBuffer width = stack.mallocInt(1);
                IntBuffer height = stack.mallocInt(1);

                GLFW.glfwGetFramebufferSize(
                        window, width, height);

                int w = width.get(0);
                int h = height.get(0);

                if (w > 0 && h > 0) {
                    GL30.glBlitFramebuffer(
                            0, 0, WIDTH, HEIGHT,
                            0, 0, w, h,
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_NEAREST);
                }
            }

        } finally {
            GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    previousRead);

            GL30.glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    previousDraw);
        }
    }
}
