
package com.glmb.backend.lwjgl;

import org.lwjgl.opengl.GL11;

import com.glmb.core.CullState;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.TextureFormat;

public final class LwjglCullRestoreDemo {

    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;

    private static int passed = 0;
    private static int failed = 0;

    private LwjglCullRestoreDemo() {
    }

    public static void main(String[] args) {

        GLMBDevice device = null;
        RenderTarget renderTarget = null;

        boolean originalCullEnabled = false;
        int originalCullFace = GL11.GL_BACK;
        int originalFrontFace = GL11.GL_CCW;
        boolean originalStateCaptured = false;

        try {

            System.out.println();
            System.out.println(
                    "========== GLMB CULL TRANSITION AND RESTORATION TEST =========="
            );

            LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");
            System.out.println("GPU Vendor: " + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_VENDOR));
            System.out.println("GPU Renderer: " + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_RENDERER));
            System.out.println("OpenGL Version: " + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_VERSION));

            renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8,
                            false
                    )
            );

            System.out.println("Render target created.");

            // Capture the culling state that existed before this demo.
            originalCullEnabled =
                    LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_CULL_FACE);

            originalCullFace =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_CULL_FACE_MODE);

            originalFrontFace =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_FRONT_FACE);

            originalStateCaptured = true;

            System.out.println();
            System.out.println("Original OpenGL culling state:");

            printState(
                    originalCullEnabled,
                    originalCullFace,
                    originalFrontFace
            );

            // Install a deliberately unusual caller state.
            LwjglGraphicsBackend.contextGL().glEnable(GL11.GL_CULL_FACE);
            LwjglGraphicsBackend.contextGL().glCullFace(GL11.GL_FRONT);
            LwjglGraphicsBackend.contextGL().glFrontFace(GL11.GL_CW);

            boolean expectedEnabled =
                    LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_CULL_FACE);

            int expectedCullFace =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_CULL_FACE_MODE);

            int expectedFrontFace =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_FRONT_FACE);

            System.out.println();
            System.out.println("Caller state installed before render pass:");

            printState(
                    expectedEnabled,
                    expectedCullFace,
                    expectedFrontFace
            );

            System.out.println();
            System.out.println("Opening render pass...");

            try (RenderPass pass = renderTarget.beginPass()) {

                System.out.println();
                System.out.println(
                        "---- TRANSITION 1: BACK / COUNTER-CLOCKWISE ----"
                );

                pass.setCullState(
                        new CullState(
                                true,
                                CullState.Face.BACK,
                                CullState.Winding.COUNTER_CLOCKWISE
                        )
                );

                assertCullState(
                        "Transition 1",
                        true,
                        GL11.GL_BACK,
                        GL11.GL_CCW
                );

                System.out.println();
                System.out.println(
                        "---- TRANSITION 2: FRONT / CLOCKWISE ----"
                );

                pass.setCullState(
                        new CullState(
                                true,
                                CullState.Face.FRONT,
                                CullState.Winding.CLOCKWISE
                        )
                );

                assertCullState(
                        "Transition 2",
                        true,
                        GL11.GL_FRONT,
                        GL11.GL_CW
                );

                System.out.println();
                System.out.println(
                        "---- TRANSITION 3: FRONT_AND_BACK / COUNTER-CLOCKWISE ----"
                );

                pass.setCullState(
                        new CullState(
                                true,
                                CullState.Face.FRONT_AND_BACK,
                                CullState.Winding.COUNTER_CLOCKWISE
                        )
                );

                assertCullState(
                        "Transition 3",
                        true,
                        GL11.GL_FRONT_AND_BACK,
                        GL11.GL_CCW
                );

                System.out.println();
                System.out.println(
                        "---- TRANSITION 4: CULLING DISABLED ----"
                );

                pass.setCullState(CullState.DISABLED);

                assertCullState(
                        "Transition 4",
                        false,
                        GL11.GL_BACK,
                        GL11.GL_CCW
                );
            }

            System.out.println();
            System.out.println("Render pass closed.");

            // Verify that the caller's state was restored.
            System.out.println();
            System.out.println("---- RENDER-PASS RESTORATION ----");

            assertCullState(
                    "Restored caller state",
                    expectedEnabled,
                    expectedCullFace,
                    expectedFrontFace
            );

            printSummary();

            if (failed != 0) {
                throw new IllegalStateException(
                        "Culling transition/restoration verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: All culling transitions and restoration checks passed."
            );

        } finally {

            // Restore the state that existed before the demo.
            if (originalStateCaptured) {

                LwjglGraphicsBackend.contextGL().glCullFace(originalCullFace);
                LwjglGraphicsBackend.contextGL().glFrontFace(originalFrontFace);

                if (originalCullEnabled) {
                    LwjglGraphicsBackend.contextGL().glEnable(GL11.GL_CULL_FACE);
                } else {
                    LwjglGraphicsBackend.contextGL().glDisable(GL11.GL_CULL_FACE);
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

    private static void assertCullState(
            String testName,
            boolean expectedEnabled,
            int expectedCullFace,
            int expectedFrontFace) {

        boolean actualEnabled =
                LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_CULL_FACE);

        int actualCullFace =
                LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_CULL_FACE_MODE);

        int actualFrontFace =
                LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_FRONT_FACE);

        System.out.println("Checking: " + testName);

        check(
                testName + " - culling enablement",
                expectedEnabled,
                actualEnabled
        );

        check(
                testName + " - cull-face selection",
                cullFaceName(expectedCullFace),
                cullFaceName(actualCullFace)
        );

        check(
                testName + " - front-face winding",
                frontFaceName(expectedFrontFace),
                frontFaceName(actualFrontFace)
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

    private static void printState(
            boolean enabled,
            int cullFace,
            int frontFace) {

        System.out.println("  Culling enabled:  " + enabled);
        System.out.println("  Cull face:        " + cullFaceName(cullFace));
        System.out.println("  Front-face order: " + frontFaceName(frontFace));
    }

    private static String cullFaceName(int face) {

        switch (face) {
            case GL11.GL_FRONT:
                return "FRONT";
            case GL11.GL_BACK:
                return "BACK";
            case GL11.GL_FRONT_AND_BACK:
                return "FRONT_AND_BACK";
            default:
                return "UNKNOWN (" + face + ")";
        }
    }

    private static String frontFaceName(int winding) {

        switch (winding) {
            case GL11.GL_CW:
                return "CLOCKWISE";
            case GL11.GL_CCW:
                return "COUNTER_CLOCKWISE";
            default:
                return "UNKNOWN (" + winding + ")";
        }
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
