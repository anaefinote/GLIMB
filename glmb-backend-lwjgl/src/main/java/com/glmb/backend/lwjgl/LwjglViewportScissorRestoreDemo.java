
package com.glmb.backend.lwjgl;

import java.nio.IntBuffer;
import java.util.Arrays;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ScissorState;
import com.glmb.core.TextureFormat;
import com.glmb.core.Viewport;

public final class LwjglViewportScissorRestoreDemo {

    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;

    private static int passed;
    private static int failed;

    private LwjglViewportScissorRestoreDemo() {
    }

    public static void main(String[] args) {

        GLMBDevice device = null;
        RenderTarget renderTarget = null;

        int[] originalViewport = null;
        int[] originalScissorBox = null;
        boolean originalScissorEnabled = false;
        boolean originalStateCaptured = false;

        try {

            System.out.println();
            System.out.println(
                    "========== GLMB VIEWPORT / SCISSOR RESTORATION TEST =========="
            );

            LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");
            System.out.println("GPU Vendor: " + GL11.glGetString(GL11.GL_VENDOR));
            System.out.println("GPU Renderer: " + GL11.glGetString(GL11.GL_RENDERER));
            System.out.println("OpenGL Version: " + GL11.glGetString(GL11.GL_VERSION));

            renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8,
                            false
                    )
            );

            System.out.println("Render target created.");

            originalViewport = getIntegerState(GL11.GL_VIEWPORT);
            originalScissorBox = getIntegerState(GL11.GL_SCISSOR_BOX);
            originalScissorEnabled =
                    GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);

            originalStateCaptured = true;

            System.out.println();
            System.out.println("Original OpenGL viewport:");
            printRectangle(originalViewport);

            System.out.println("Original OpenGL scissor state:");
            printScissorState(
                    originalScissorEnabled,
                    originalScissorBox
            );

            int[] callerViewport = {7, 9, 41, 37};
            int[] callerScissorBox = {-3, 5, 29, 31};
            boolean callerScissorEnabled = true;

            GL11.glViewport(
                    callerViewport[0],
                    callerViewport[1],
                    callerViewport[2],
                    callerViewport[3]
            );

            GL11.glScissor(
                    callerScissorBox[0],
                    callerScissorBox[1],
                    callerScissorBox[2],
                    callerScissorBox[3]
            );

            GL11.glEnable(GL11.GL_SCISSOR_TEST);

            System.out.println();
            System.out.println("Caller state installed before render pass:");

            printRectangle(getIntegerState(GL11.GL_VIEWPORT));

            printScissorState(
                    GL11.glIsEnabled(GL11.GL_SCISSOR_TEST),
                    getIntegerState(GL11.GL_SCISSOR_BOX)
            );

            System.out.println();
            System.out.println("Opening render pass...");

            try (RenderPass pass = renderTarget.beginPass()) {

                System.out.println();
                System.out.println(
                        "---- INITIAL RENDER-PASS VIEWPORT ----"
                );

                assertIntegerState(
                        "Initial render-pass viewport",
                        new int[]{0, 0, WIDTH, HEIGHT},
                        getIntegerState(GL11.GL_VIEWPORT)
                );

                System.out.println();
                System.out.println(
                        "---- VIEWPORT TRANSITIONS ----"
                );

                testViewport(
                        "Viewport transition 1",
                        pass,
                        new Viewport(4, 8, 40, 32)
                );

                testViewport(
                        "Viewport transition 2",
                        pass,
                        new Viewport(0, 0, 64, 64)
                );

                testViewport(
                        "Viewport transition 3",
                        pass,
                        new Viewport(16, 12, 24, 36)
                );

                testViewport(
                        "Viewport transition 4",
                        pass,
                        new Viewport(-4, 6, 40, 50)
                );

                System.out.println();
                System.out.println(
                        "---- SCISSOR TRANSITIONS ----"
                );

                testScissor(
                        "Scissor transition 1",
                        pass,
                        new ScissorState(true, 3, 5, 27, 29),
                        true,
                        new int[]{3, 5, 27, 29}
                );

                testScissor(
                        "Scissor transition 2",
                        pass,
                        new ScissorState(true, -4, 7, 35, 41),
                        true,
                        new int[]{-4, 7, 35, 41}
                );

                testScissor(
                        "Scissor transition 3",
                        pass,
                        new ScissorState(false, 11, 13, 17, 19),
                        false,
                        new int[]{11, 13, 17, 19}
                );

                testScissor(
                        "Scissor transition 4",
                        pass,
                        ScissorState.DISABLED,
                        false,
                        new int[]{0, 0, 0, 0}
                );
            }

            System.out.println();
            System.out.println("Render pass closed.");

            System.out.println();
            System.out.println(
                    "---- RENDER-PASS STATE RESTORATION ----"
            );

            assertIntegerState(
                    "Restored caller viewport",
                    callerViewport,
                    getIntegerState(GL11.GL_VIEWPORT)
            );

            assertScissorState(
                    "Restored caller scissor state",
                    callerScissorEnabled,
                    callerScissorBox,
                    GL11.glIsEnabled(GL11.GL_SCISSOR_TEST),
                    getIntegerState(GL11.GL_SCISSOR_BOX)
            );

            printSummary();

            if (failed != 0) {
                throw new IllegalStateException(
                        "Viewport/scissor transition or restoration verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: All viewport/scissor transitions and restoration checks passed."
            );

        } finally {

            if (originalStateCaptured) {

                GL11.glViewport(
                        originalViewport[0],
                        originalViewport[1],
                        originalViewport[2],
                        originalViewport[3]
                );

                GL11.glScissor(
                        originalScissorBox[0],
                        originalScissorBox[1],
                        originalScissorBox[2],
                        originalScissorBox[3]
                );

                if (originalScissorEnabled) {
                    GL11.glEnable(GL11.GL_SCISSOR_TEST);
                } else {
                    GL11.glDisable(GL11.GL_SCISSOR_TEST);
                }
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

    private static void testViewport(
            String testName,
            RenderPass pass,
            Viewport viewport) {

        pass.setViewport(viewport);

        int[] expected = {
                viewport.getX(),
                viewport.getY(),
                viewport.getWidth(),
                viewport.getHeight()
        };

        assertIntegerState(
                testName,
                expected,
                getIntegerState(GL11.GL_VIEWPORT)
        );
    }

    private static void testScissor(
            String testName,
            RenderPass pass,
            ScissorState state,
            boolean expectedEnabled,
            int[] expectedBox) {

        pass.setScissorState(state);

        assertScissorState(
                testName,
                expectedEnabled,
                expectedBox,
                GL11.glIsEnabled(GL11.GL_SCISSOR_TEST),
                getIntegerState(GL11.GL_SCISSOR_BOX)
        );
    }

    private static int[] getIntegerState(int parameter) {

        IntBuffer buffer = BufferUtils.createIntBuffer(4);

        GL11.glGetIntegerv(parameter, buffer);

        return new int[]{
                buffer.get(0),
                buffer.get(1),
                buffer.get(2),
                buffer.get(3)
        };
    }

    private static void assertIntegerState(
            String testName,
            int[] expected,
            int[] actual) {

        check(
                testName,
                Arrays.toString(expected),
                Arrays.toString(actual)
        );
    }

    private static void assertScissorState(
            String testName,
            boolean expectedEnabled,
            int[] expectedBox,
            boolean actualEnabled,
            int[] actualBox) {

        check(
                testName + " - scissor enablement",
                expectedEnabled,
                actualEnabled
        );

        check(
                testName + " - scissor rectangle",
                Arrays.toString(expectedBox),
                Arrays.toString(actualBox)
        );
    }

    private static void check(
            String name,
            Object expected,
            Object actual) {

        boolean success = expected.equals(actual);

        if (success) {
            passed++;
        } else {
            failed++;
        }

        System.out.println(
                name
                        + " | Expected: " + expected
                        + " | Actual: " + actual
                        + " | " + (success ? "PASS" : "FAIL")
        );
    }

    private static void printRectangle(int[] rectangle) {

        System.out.println(
                "  X: " + rectangle[0]
                        + ", Y: " + rectangle[1]
                        + ", Width: " + rectangle[2]
                        + ", Height: " + rectangle[3]
        );
    }

    private static void printScissorState(
            boolean enabled,
            int[] rectangle) {

        System.out.println("  Scissor enabled: " + enabled);
        printRectangle(rectangle);
    }

    private static void printSummary() {

        System.out.println();
        System.out.println("========== TEST RESULTS ==========");
        System.out.println("Tests passed: " + passed);
        System.out.println("Tests failed: " + failed);
        System.out.println("Tests total:  " + (passed + failed));
        System.out.println("==================================");
    }
}
