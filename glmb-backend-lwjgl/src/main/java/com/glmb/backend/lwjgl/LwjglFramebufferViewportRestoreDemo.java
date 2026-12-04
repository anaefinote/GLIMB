package com.glmb.backend.lwjgl;

import java.nio.IntBuffer;
import java.util.Arrays;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.TextureFormat;

public final class LwjglFramebufferViewportRestoreDemo {

    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;

    private LwjglFramebufferViewportRestoreDemo() {
    }

    public static void main(String[] args) {

        GLMBDevice device = null;
        RenderTarget renderTarget = null;

        int originalDrawFramebuffer = 0;
        int originalReadFramebuffer = 0;
        int[] originalViewport = new int[4];

        int testDrawFramebuffer = 0;
        int testReadFramebuffer = 0;

        boolean originalStateCaptured = false;

        try {
            System.out.println();
            System.out.println(
                    "========== GLMB FRAMEBUFFER / VIEWPORT RESTORATION TEST ==========");

            LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            System.out.println("GPU Vendor: "
                    + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_VENDOR));
            System.out.println("GPU Renderer: "
                    + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_RENDERER));
            System.out.println("OpenGL Version: "
                    + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_VERSION));

            renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8,
                            true));

            System.out.println("Render target created.");

            /*
             * Capture the original framebuffer bindings and viewport.
             */
            originalDrawFramebuffer =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);

            originalReadFramebuffer =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);

            IntBuffer viewportBuffer = BufferUtils.createIntBuffer(4);
            LwjglGraphicsBackend.contextGL().glGetIntegerv(GL11.GL_VIEWPORT, viewportBuffer);

            for (int i = 0; i < 4; i++) {
                originalViewport[i] = viewportBuffer.get(i);
            }

            originalStateCaptured = true;

            System.out.println();
            System.out.println("Original OpenGL state:");
            printState(
                    originalDrawFramebuffer,
                    originalReadFramebuffer,
                    originalViewport);

            /*
             * Create two separate framebuffer objects.
             *
             * They are used only as binding-state test values.
             * No rendering is performed into them.
             */
            testDrawFramebuffer = LwjglGraphicsBackend.contextGL().glGenFramebuffers();
            testReadFramebuffer = LwjglGraphicsBackend.contextGL().glGenFramebuffers();

            /*
             * Install deliberately unusual pre-pass state:
             *
             * Draw framebuffer: testDrawFramebuffer
             * Read framebuffer: testReadFramebuffer
             * Viewport:         7, 9, 31, 27
             */
            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    testDrawFramebuffer);

            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    testReadFramebuffer);

            LwjglGraphicsBackend.contextGL().glViewport(7, 9, 31, 27);

            int expectedDrawFramebuffer =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);

            int expectedReadFramebuffer =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);

            int[] expectedViewport = getViewport();

            System.out.println();
            System.out.println("State installed before render pass:");
            printState(
                    expectedDrawFramebuffer,
                    expectedReadFramebuffer,
                    expectedViewport);

            /*
             * Begin the render pass.
             *
             * The pass should bind its own framebuffer and set the
             * viewport to the render target dimensions.
             */
            System.out.println();
            System.out.println("Opening render pass...");

            try (com.glmb.core.RenderPass pass =
                         renderTarget.beginPass()) {

                System.out.println("Inside-pass framebuffer and viewport state:");

                printState(
                        LwjglGraphicsBackend.contextGL().glGetInteger(
                                GL30.GL_DRAW_FRAMEBUFFER_BINDING),
                        LwjglGraphicsBackend.contextGL().glGetInteger(
                                GL30.GL_READ_FRAMEBUFFER_BINDING),
                        getViewport());
            }

            System.out.println("Render pass closed.");

            /*
             * Query the state after closing the render pass.
             */
            int restoredDrawFramebuffer =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);

            int restoredReadFramebuffer =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);

            int[] restoredViewport = getViewport();

            System.out.println();
            System.out.println("State after render pass:");
            printState(
                    restoredDrawFramebuffer,
                    restoredReadFramebuffer,
                    restoredViewport);

            /*
             * Compare each restored state category with the
             * deliberately installed pre-pass state.
             */
            boolean drawFramebufferPassed =
                    restoredDrawFramebuffer == expectedDrawFramebuffer;

            boolean readFramebufferPassed =
                    restoredReadFramebuffer == expectedReadFramebuffer;

            boolean viewportPassed =
                    Arrays.equals(restoredViewport, expectedViewport);

            int passed = 0;
            int failed = 0;

            System.out.println();
            System.out.println("========== RESTORATION RESULTS ==========");

            if (drawFramebufferPassed) {
                passed++;
            } else {
                failed++;
            }

            printResult(
                    "Draw framebuffer binding",
                    expectedDrawFramebuffer,
                    restoredDrawFramebuffer,
                    drawFramebufferPassed);

            if (readFramebufferPassed) {
                passed++;
            } else {
                failed++;
            }

            printResult(
                    "Read framebuffer binding",
                    expectedReadFramebuffer,
                    restoredReadFramebuffer,
                    readFramebufferPassed);

            if (viewportPassed) {
                passed++;
            } else {
                failed++;
            }

            printResult(
                    "Viewport",
                    Arrays.toString(expectedViewport),
                    Arrays.toString(restoredViewport),
                    viewportPassed);

            System.out.println();
            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (passed == 3 && failed == 0) {
                System.out.println();
                System.out.println(
                        "SUCCESS: Framebuffer bindings and viewport were restored correctly.");
            } else {
                throw new IllegalStateException(
                        "Framebuffer/viewport restoration verification failed.");
            }

            System.out.println("=========================================");

        } finally {

            /*
             * Restore the OpenGL state that existed before this demo.
             */
            if (originalStateCaptured) {

                LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                        GL30.GL_DRAW_FRAMEBUFFER,
                        originalDrawFramebuffer);

                LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                        GL30.GL_READ_FRAMEBUFFER,
                        originalReadFramebuffer);

                LwjglGraphicsBackend.contextGL().glViewport(
                        originalViewport[0],
                        originalViewport[1],
                        originalViewport[2],
                        originalViewport[3]);
            }

            /*
             * Delete the temporary framebuffer objects.
             */
            if (testDrawFramebuffer != 0) {
                LwjglGraphicsBackend.contextGL().glDeleteFramebuffers(testDrawFramebuffer);
            }

            if (testReadFramebuffer != 0) {
                LwjglGraphicsBackend.contextGL().glDeleteFramebuffers(testReadFramebuffer);
            }

            if (renderTarget != null) {
                renderTarget.close();
            }

            if (device != null && device.isOpen()) {
                device.close();
            }

            System.out.println("GLMB LWJGL Backend shut down.");
        }
    }

    private static int[] getViewport() {

        IntBuffer viewportBuffer = BufferUtils.createIntBuffer(4);
        LwjglGraphicsBackend.contextGL().glGetIntegerv(GL11.GL_VIEWPORT, viewportBuffer);

        return new int[] {
                viewportBuffer.get(0),
                viewportBuffer.get(1),
                viewportBuffer.get(2),
                viewportBuffer.get(3)
        };
    }

    private static void printState(
            int drawFramebuffer,
            int readFramebuffer,
            int[] viewport) {

        System.out.println(
                "  Draw framebuffer: " + drawFramebuffer);

        System.out.println(
                "  Read framebuffer: " + readFramebuffer);

        System.out.println(
                "  Viewport:          " + Arrays.toString(viewport));
    }

    private static void printResult(
            String name,
            Object expected,
            Object actual,
            boolean passed) {

        System.out.println(
                name
                        + " | Expected: " + expected
                        + " | Actual: " + actual
                        + " | " + (passed ? "PASS" : "FAIL"));
    }
}