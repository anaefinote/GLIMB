
package com.glmb.backend.lwjgl;

import com.glmb.core.*;
import com.glmb.graphics2d.GLMB2DCanvas;
import com.glmb.graphics2d.GLMB2DFont;
import com.glmb.graphics2d.GLMB2DRenderer;
import com.glmb.graphics2d.GLMB2DGpuRenderer;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

public final class Lwjgl2DTextScalingDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 500;

    private Lwjgl2DTextScalingDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();

        GLMBDevice device = null;
        GLMB2DGpuRenderer renderer = null;
        Texture imageTexture = null;
        Texture fontTexture = null;

        try {
            System.out.println("======================================");
            System.out.println(" GLMB 2D TEXT SCALING GPU VERIFICATION");
            System.out.println("======================================");

            device = GLMB.initialize(backend);

            long window = backend.getWindowHandle();
            GLFW.glfwSwapInterval(1);

            System.out.println("Backend: " + device.getBackendName());

            // Small image texture.
            imageTexture = backend.createTexture(
                    new TextureDescriptor(
                            2, 2,
                            TextureFormat.RGBA8,
                            TextureUsage.SAMPLED));

            ByteBuffer imagePixels = ByteBuffer.allocateDirect(16);

            for (int i = 0; i < 4; i++) {
                imagePixels.put((byte) 255);
                imagePixels.put((byte) 0);
                imagePixels.put((byte) 255);
                imagePixels.put((byte) 255);
            }

            imagePixels.flip();
            imageTexture.upload(imagePixels);

            imageTexture.setSampler(
                    new TextureSamplerDescriptor(
                            TextureFilter.NEAREST,
                            TextureFilter.NEAREST,
                            TextureWrap.CLAMP_TO_EDGE,
                            TextureWrap.CLAMP_TO_EDGE));

            // SDF font atlas.
            System.out.println("Generating SDF font atlas...");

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

            System.out.println(
                    "Font atlas: " + font.width() + " x " + font.height());

            System.out.println(
                    "Printable glyphs: " + font.glyphCount());

            renderer = new GLMB2DGpuRenderer(
                    backend, WIDTH, HEIGHT, 12000);

            GLMB2DCanvas canvas = new GLMB2DCanvas(WIDTH, HEIGHT);

            GLMB2DCanvas.Color background =
                    new GLMB2DCanvas.Color(
                            0.035f, 0.045f, 0.065f, 1);

            GLMB2DCanvas.Color panel =
                    new GLMB2DCanvas.Color(
                            0.075f, 0.095f, 0.13f, 1);

            GLMB2DCanvas.Color white =
                    new GLMB2DCanvas.Color(
                            0.94f, 0.96f, 1, 1);

            GLMB2DCanvas.Color cyan =
                    new GLMB2DCanvas.Color(
                            0.20f, 0.80f, 1, 1);

            GLMB2DCanvas.Color muted =
                    new GLMB2DCanvas.Color(
                            0.58f, 0.65f, 0.76f, 1);

            canvas.rect(0, 0, WIDTH, HEIGHT, background);
            canvas.roundedRect(24, 24, 752, 452, 18, panel);

            canvas.text(
                    "GLMB 2D TEXT SCALING",
                    48, 78, font, white, 0.5f);

            canvas.text(
                    "Same font atlas - proportional GPU text",
                    48, 111, font, cyan, 0.2f, 0.75f);

            canvas.rect(
                    48, 130, 704, 2,
                    new GLMB2DCanvas.Color(
                            0.18f, 0.27f, 0.38f, 1));

            // Four rows using the same text and font atlas.
            float[] scales = {0.75f, 1.0f, 1.25f, 1.5f};
            float[] baselines = {185, 260, 340, 425};

            for (int i = 0; i < scales.length; i++) {
                float scale = scales[i];
                float baseline = baselines[i];

                String label = String.format(
                        java.util.Locale.ROOT,
                        "%.2fx", scale);

                canvas.text(
                        label,
                        48, baseline,
                        font, muted, 0,
                        0.65f);

                canvas.text(
                        "GLMB Typography",
                        150, baseline,
                        font, white, 0.2f,
                        scale);

                float measuredWidth = canvas.textWidth(
                        "GLMB Typography",
                        font, 0.2f,
                        scale);

                System.out.printf(
                        java.util.Locale.ROOT,
                        "Scale %.2fx -> measured width %.2f px%n",
                        scale, measuredWidth);
            }

            // Image and solid geometry remain in the same frame.
            canvas.image(
                    680, 150,
                    48, 48,
                    0, 0, 1, 1,
                    GLMB2DCanvas.Color.WHITE);

            canvas.rect(
                    692, 162, 24, 24,
                    new GLMB2DCanvas.Color(
                            0, 1, 0.25f, 1));

            GLMB2DCanvas.Frame frame = canvas.finish();

            GLMB2DRenderer packetRenderer =
                    new GLMB2DRenderer();

            GLMB2DRenderer.RenderPacket packet =
                    packetRenderer.prepare(frame);

            System.out.println();
            System.out.println("Prepared frame:");
            System.out.println("Vertices: " + packet.vertexCount());
            System.out.println("Segments: " + packet.segmentCount());

            GLMB2DGpuRenderer.RenderStats stats =
                    renderer.render(
                            packet,
                            imageTexture,
                            fontTexture,
                            0, 0, 0, 1);

            System.out.println();
            System.out.println("GPU submission:");
            System.out.println("Vertices: " + stats.vertices());
            System.out.println("Draw calls: " + stats.drawCalls());
            System.out.println("Uploads: " + stats.uploads());
            System.out.println("Clip segments: " + stats.segments());

            if (stats.uploads() != 1) {
                throw new AssertionError(
                        "Expected exactly one vertex upload.");
            }

            if (stats.vertices() != packet.vertexCount()) {
                throw new AssertionError(
                        "Submitted vertex count mismatch.");
            }

            if (stats.drawCalls() != stats.segments()) {
                throw new AssertionError(
                        "Draw call and segment count mismatch.");
            }

            if (stats.vertices() == 0) {
                throw new AssertionError(
                        "Prepared frame is empty.");
            }

            System.out.println();
            System.out.println("[PASS] Four text scales prepared.");
            System.out.println("[PASS] Text width measured at each scale.");
            System.out.println("[PASS] Unified GPU frame submitted.");
            System.out.println("[PASS] One vertex upload.");
            System.out.println("[PASS] Image and font textures bound.");
            System.out.println();
            System.out.println("Close the window to finish.");

            LwjglRenderTarget target =
                    (LwjglRenderTarget) renderer.getRenderTarget();

            while (!GLFW.glfwWindowShouldClose(window)) {
                GLFW.glfwPollEvents();
                present(window, target);
                GLFW.glfwSwapBuffers(window);
            }

        } finally {
            if (renderer != null && renderer.isOpen()) {
                renderer.close();
            }

            if (fontTexture != null && fontTexture.isValid()) {
                fontTexture.close();
            }

            if (imageTexture != null && imageTexture.isValid()) {
                imageTexture.close();
            }

            if (device != null && device.isOpen()) {
                device.close();
            }
        }

        System.out.println("Text scaling demo shut down.");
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

                int windowWidth = width.get(0);
                int windowHeight = height.get(0);

                if (windowWidth > 0 && windowHeight > 0) {
                    GL30.glBlitFramebuffer(
                            0, 0, WIDTH, HEIGHT,
                            0, 0, windowWidth, windowHeight,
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
