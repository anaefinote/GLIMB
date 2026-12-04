
package com.glmb.backend.lwjgl;

import com.glmb.core.*;
import com.glmb.graphics2d.GLMB2DCanvas;
import com.glmb.graphics2d.GLMB2DRenderer;
import com.glmb.graphics2d.GLMB2DGpuRenderer;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;

public final class Lwjgl2DImageGpuDemo {

    private static int passed;
    private static int failed;

    private static final int WIDTH = 320;
    private static final int HEIGHT = 240;

    private Lwjgl2DImageGpuDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;
        GLMB2DGpuRenderer renderer = null;
        Texture imageTexture = null;

        try {
            System.out.println("==========================================");
            System.out.println(" GLMB 2D IMAGE GPU VERIFICATION");
            System.out.println("==========================================");

            device = GLMB.initialize(backend);

            long window = backend.getWindowHandle();

            GLFW.glfwSwapInterval(1);

            System.out.println("Backend: " + device.getBackendName());
            System.out.println("Creating a 2x2 RGBA8 image texture...");

            imageTexture = backend.createTexture(
                    new TextureDescriptor(
                            2,
                            2,
                            TextureFormat.RGBA8,
                            TextureUsage.SAMPLED));

            ByteBuffer pixels = ByteBuffer.allocateDirect(16);

            for (int i = 0; i < 4; i++) {
                pixels.put((byte) 255);
                pixels.put((byte) 0);
                pixels.put((byte) 255);
                pixels.put((byte) 255);
            }

            pixels.flip();
            imageTexture.upload(pixels);

            imageTexture.setSampler(
                    new TextureSamplerDescriptor(
                            TextureFilter.NEAREST,
                            TextureFilter.NEAREST,
                            TextureWrap.CLAMP_TO_EDGE,
                            TextureWrap.CLAMP_TO_EDGE));

            System.out.println("Texture uploaded and configured.");

            renderer = new GLMB2DGpuRenderer(
                    backend,
                    WIDTH,
                    HEIGHT,
                    256);

            GLMB2DCanvas canvas = new GLMB2DCanvas(WIDTH, HEIGHT);

            canvas.rect(
                    0, 0, WIDTH, HEIGHT,
                    new GLMB2DCanvas.Color(
                            0.02f, 0.03f, 0.05f, 1.0f));

            canvas.pushClip(80, 70, 80, 60);

            canvas.image(
                    40, 40,
                    160, 120,
                    0, 0, 1, 1,
                    GLMB2DCanvas.Color.WHITE);

            canvas.popClip();

            canvas.rect(
                    100, 90, 20, 20,
                    new GLMB2DCanvas.Color(
                            0.0f, 1.0f, 0.0f, 1.0f));

            GLMB2DCanvas.Frame frame = canvas.finish();

            GLMB2DRenderer packetRenderer = new GLMB2DRenderer();

            GLMB2DRenderer.RenderPacket packet =
                    packetRenderer.prepare(frame);

            System.out.println();
            System.out.println("Prepared frame:");
            System.out.println("Vertices: " + packet.vertexCount());
            System.out.println("Segments: " + packet.segmentCount());

            GLMB2DGpuRenderer.RenderStats stats = renderer.render(
                    packet,
                    imageTexture,
                    0, 0, 0, 1);

            System.out.println();
            System.out.println("GPU submission:");
            System.out.println("Vertices: " + stats.vertices());
            System.out.println("Draw calls: " + stats.drawCalls());
            System.out.println("Uploads: " + stats.uploads());
            System.out.println("Clip segments: " + stats.segments());

            check(
                    "Image and solid geometry share one frame upload",
                    stats.uploads() == 1);

            check(
                    "Ordered clip segments submitted",
                    stats.drawCalls() == stats.segments()
                            && stats.segments() >= 2);

            LwjglRenderTarget target =
                    (LwjglRenderTarget) renderer.getRenderTarget();

            System.out.println();
            System.out.println("Framebuffer pixel verification:");

            int[] imagePixel = readTopPixel(target, 90, 80);
            int[] outsideClip = readTopPixel(target, 50, 50);
            int[] solidOverlay = readTopPixel(target, 110, 100);
            int[] background = readTopPixel(target, 10, 10);

            checkPixel(
                    "Textured image appears inside clip",
                    imagePixel,
                    new int[]{255, 0, 255, 255});

            checkPixel(
                    "Image is hidden outside clip",
                    outsideClip,
                    new int[]{5, 8, 13, 255});

            checkPixel(
                    "Solid geometry draws over the image",
                    solidOverlay,
                    new int[]{0, 255, 0, 255});

            checkPixel(
                    "Background remains visible",
                    background,
                    new int[]{5, 8, 13, 255});

            System.out.println();
            System.out.println("------------------------------------------");
            System.out.println("IMAGE GPU VERIFICATION RESULTS");
            System.out.println("Passed: " + passed);
            System.out.println("Failed: " + failed);
            System.out.println("------------------------------------------");

            if (failed != 0) {
                throw new AssertionError(
                        "GLMB 2D image GPU verification failed.");
            }

            System.out.println();
            System.out.println("All image GPU checks passed.");
            System.out.println("Presenting continuously with VSync.");
            System.out.println("Close the window to finish the demo.");

            // Automated test runs set -Dglmb.autoClose=true to skip the interactive loop.
            if (Boolean.getBoolean("glmb.autoClose")) {
                GLFW.glfwSetWindowShouldClose(window, true);
            }

            // Every swap must be preceded by a fresh presentation.
            while (!GLFW.glfwWindowShouldClose(window)) {

                GLFW.glfwPollEvents();

                present(window, target);

                GLFW.glfwSwapBuffers(window);
            }

        } finally {
            if (renderer != null && renderer.isOpen()) {
                renderer.close();
            }

            if (imageTexture != null && imageTexture.isValid()) {
                imageTexture.close();
            }

            if (device != null && device.isOpen()) {
                device.close();
            }
        }

        System.out.println("GLMB 2D image GPU demo shut down.");
    }

    private static int[] readTopPixel(
            LwjglRenderTarget target,
            int x,
            int topY) {

        return target.readPixel(
                x,
                HEIGHT - topY - 1);
    }

    private static void checkPixel(
            String label,
            int[] actual,
            int[] expected) {

        boolean matches = true;

        for (int i = 0; i < 4; i++) {
            if (Math.abs(actual[i] - expected[i]) > 1) {
                matches = false;
                break;
            }
        }

        check(label, matches);

        System.out.printf(
                "%-43s expected=%s actual=%s%n",
                label,
                Arrays.toString(expected),
                Arrays.toString(actual));
    }

    private static void check(
            String label,
            boolean condition) {

        if (condition) {
            passed++;
            System.out.println("[PASS] " + label);
        } else {
            failed++;
            System.out.println("[FAIL] " + label);
        }
    }

    private static void present(
            long window,
            LwjglRenderTarget target) {

        int previousRead = LwjglGraphicsBackend.contextGL().glGetInteger(
                GL30.GL_READ_FRAMEBUFFER_BINDING);

        int previousDraw = LwjglGraphicsBackend.contextGL().glGetInteger(
                GL30.GL_DRAW_FRAMEBUFFER_BINDING);

        try {
            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    target.getFramebufferId());

            LwjglGraphicsBackend.contextGL().glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);

            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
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

                    LwjglGraphicsBackend.contextGL().glBlitFramebuffer(
                            0, 0, WIDTH, HEIGHT,
                            0, 0, windowWidth, windowHeight,
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_NEAREST);
                }
            }

        } finally {
            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    previousRead);

            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    previousDraw);
        }
    }
}
