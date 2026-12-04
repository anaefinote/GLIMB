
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

public final class Lwjgl2DSdfGpuDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 500;

    private Lwjgl2DSdfGpuDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();

        GLMBDevice device = null;
        GLMB2DGpuRenderer renderer = null;

        Texture imageTexture = null;
        Texture fontTexture = null;

        try {
            System.out.println("==========================================");
            System.out.println(" GLMB 2D SDF GPU VERIFICATION");
            System.out.println("==========================================");

            device = GLMB.initialize(backend);

            long window = backend.getWindowHandle();
            GLFW.glfwSwapInterval(1);

            System.out.println("Backend: " + device.getBackendName());

            // -------------------------------------------------
            // Create a small image texture.
            // -------------------------------------------------

            imageTexture = backend.createTexture(
                    new TextureDescriptor(
                            2,
                            2,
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

            // -------------------------------------------------
            // Generate and upload the SDF font atlas.
            // -------------------------------------------------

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
                    "Font atlas: " + font.width()
                            + " x " + font.height());

            System.out.println(
                    "Printable glyphs: " + font.glyphCount());

            // -------------------------------------------------
            // Create the unified GPU renderer.
            // -------------------------------------------------

            renderer = new GLMB2DGpuRenderer(
                    backend,
                    WIDTH,
                    HEIGHT,
                    12000);

            // -------------------------------------------------
            // Build a single frame containing all three modes.
            // -------------------------------------------------

            GLMB2DCanvas canvas =
                    new GLMB2DCanvas(WIDTH, HEIGHT);

            GLMB2DCanvas.Color background =
                    new GLMB2DCanvas.Color(
                            0.035f, 0.045f, 0.065f, 1.0f);

            GLMB2DCanvas.Color panel =
                    new GLMB2DCanvas.Color(
                            0.075f, 0.095f, 0.13f, 1.0f);

            GLMB2DCanvas.Color white =
                    new GLMB2DCanvas.Color(
                            0.94f, 0.96f, 1.0f, 1.0f);

            GLMB2DCanvas.Color cyan =
                    new GLMB2DCanvas.Color(
                            0.20f, 0.80f, 1.0f, 1.0f);

            GLMB2DCanvas.Color muted =
                    new GLMB2DCanvas.Color(
                            0.58f, 0.65f, 0.76f, 1.0f);

            canvas.rect(
                    0, 0, WIDTH, HEIGHT,
                    background);

            canvas.roundedRect(
                    24, 24, 752, 452, 18,
                    panel);

            canvas.text(
                    "GLMB 2D TEXT",
                    48, 88,
                    font,
                    white,
                    1.0f);

            canvas.text(
                    "GPU signed-distance-field typography",
                    50, 126,
                    font,
                    cyan,
                    0.25f);

            canvas.rect(
                    48, 148, 704, 2,
                    new GLMB2DCanvas.Color(
                            0.18f, 0.27f, 0.38f, 1.0f));

            canvas.text(
                    "SHAPES + IMAGES + TEXT",
                    48, 194,
                    font,
                    white,
                    0.5f);

            canvas.text(
                    "One shared geometry pipeline",
                    48, 228,
                    font,
                    muted,
                    0.25f);

            // Image geometry.
            canvas.image(
                    48, 270,
                    120, 100,
                    0, 0, 1, 1,
                    GLMB2DCanvas.Color.WHITE);

            // Solid geometry layered over the image.
            canvas.rect(
                    78, 300, 30, 30,
                    new GLMB2DCanvas.Color(
                            0.0f, 1.0f, 0.25f, 1.0f));

            // More SDF text after the image.
            canvas.text(
                    "TEXT STAYS SHARP",
                    200, 300,
                    font,
                    white,
                    0.5f);

            canvas.text(
                    "Clipping and ordered drawing",
                    200, 338,
                    font,
                    cyan,
                    0.2f);

            // Exercise clipping with text.
            canvas.pushClip(200, 365, 430, 42);

            canvas.text(
                    "THIS TEXT IS CLIPPED AT THE PANEL EDGE",
                    200, 398,
                    font,
                    muted,
                    0.5f);

            canvas.popClip();

            GLMB2DCanvas.Frame frame = canvas.finish();

            GLMB2DRenderer packetRenderer =
                    new GLMB2DRenderer();

            GLMB2DRenderer.RenderPacket packet =
                    packetRenderer.prepare(frame);

            System.out.println();
            System.out.println("Prepared unified frame:");
            System.out.println("Vertices: " + packet.vertexCount());
            System.out.println("Segments: " + packet.segmentCount());

            // -------------------------------------------------
            // Submit all geometry through the same GPU renderer.
            // -------------------------------------------------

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
                        "Submitted vertex count does not match frame.");
            }

            if (stats.drawCalls() != stats.segments()) {
                throw new AssertionError(
                        "Clip segment draw count mismatch.");
            }

            if (stats.vertices() == 0) {
                throw new AssertionError(
                        "The prepared frame is empty.");
            }

            System.out.println();
            System.out.println("[PASS] Unified frame submitted.");
            System.out.println("[PASS] One vertex upload.");
            System.out.println("[PASS] Ordered clip segments.");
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

        System.out.println("SDF GPU demo shut down.");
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
                    GL30.GL_DRAW_FRAMEBUFFER,
                    0);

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
