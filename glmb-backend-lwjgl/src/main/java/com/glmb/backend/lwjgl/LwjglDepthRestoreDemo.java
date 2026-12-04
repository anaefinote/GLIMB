
package com.glmb.backend.lwjgl;

import org.lwjgl.opengl.GL11;

import com.glmb.core.DepthState;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.TextureFormat;

public final class LwjglDepthRestoreDemo {

    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;

    private static int passed = 0;
    private static int failed = 0;

    private LwjglDepthRestoreDemo() {
    }

    public static void main(String[] args) {

        GLMBDevice device = null;
        RenderTarget renderTarget = null;

        boolean originalDepthEnabled = false;
        int originalDepthFunction = GL11.GL_LESS;
        boolean originalDepthWriteMask = true;
        boolean originalStateCaptured = false;

        try {
            System.out.println();
            System.out.println("========== GLMB DEPTH TRANSITION AND RESTORATION TEST ==========");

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
                            true));

            System.out.println("Render target created.");

            // Capture the depth state that existed before this demo.
            originalDepthEnabled =
                    LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_DEPTH_TEST);

            originalDepthFunction =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_DEPTH_FUNC);

            originalDepthWriteMask =
                    LwjglGraphicsBackend.contextGL().glGetBoolean(GL11.GL_DEPTH_WRITEMASK);

            originalStateCaptured = true;

            System.out.println();
            System.out.println("Original OpenGL depth state:");
            printState(
                    originalDepthEnabled,
                    originalDepthFunction,
                    originalDepthWriteMask);

            // Install a deliberately unusual caller state.
            LwjglGraphicsBackend.contextGL().glEnable(GL11.GL_DEPTH_TEST);
            LwjglGraphicsBackend.contextGL().glDepthFunc(GL11.GL_GREATER);
            LwjglGraphicsBackend.contextGL().glDepthMask(false);

            boolean expectedEnabled =
                    LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_DEPTH_TEST);

            int expectedFunction =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_DEPTH_FUNC);

            boolean expectedWriteMask =
                    LwjglGraphicsBackend.contextGL().glGetBoolean(GL11.GL_DEPTH_WRITEMASK);

            System.out.println();
            System.out.println("Caller state installed before render pass:");
            printState(
                    expectedEnabled,
                    expectedFunction,
                    expectedWriteMask);

            System.out.println();
            System.out.println("Opening render pass...");

            try (RenderPass pass = renderTarget.beginPass()) {

                System.out.println();
                System.out.println("---- TRANSITION 1: LESS / WRITE ENABLED ----");

                pass.setDepthState(new DepthState(
                        true,
                        DepthState.Comparison.LESS,
                        true));

                assertDepthState(
                        "Transition 1",
                        true,
                        GL11.GL_LESS,
                        true);

                System.out.println();
                System.out.println("---- TRANSITION 2: LESS / WRITE DISABLED ----");

                pass.setDepthState(new DepthState(
                        true,
                        DepthState.Comparison.LESS,
                        false));

                assertDepthState(
                        "Transition 2",
                        true,
                        GL11.GL_LESS,
                        false);

                System.out.println();
                System.out.println("---- TRANSITION 3: DISABLED / ALWAYS / WRITE ENABLED ----");

                pass.setDepthState(new DepthState(
                        false,
                        DepthState.Comparison.ALWAYS,
                        true));

                assertDepthState(
                        "Transition 3",
                        false,
                        GL11.GL_ALWAYS,
                        true);

                System.out.println();
                System.out.println("---- TRANSITION 4: GREATER / WRITE ENABLED ----");

                pass.setDepthState(new DepthState(
                        true,
                        DepthState.Comparison.GREATER,
                        true));

                assertDepthState(
                        "Transition 4",
                        true,
                        GL11.GL_GREATER,
                        true);
            }

            System.out.println();
            System.out.println("Render pass closed.");

            // Verify that the caller's state was restored.
            System.out.println();
            System.out.println("---- RENDER-PASS RESTORATION ----");

            assertDepthState(
                    "Restored caller state",
                    expectedEnabled,
                    expectedFunction,
                    expectedWriteMask);

            printSummary();

            if (failed != 0) {
                throw new IllegalStateException(
                        "Depth transition/restoration verification failed.");
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: All depth transitions and restoration checks passed.");

        } finally {

            // Restore the state that existed before the demo.
            if (originalStateCaptured) {

                if (originalDepthEnabled) {
                    LwjglGraphicsBackend.contextGL().glEnable(GL11.GL_DEPTH_TEST);
                } else {
                    LwjglGraphicsBackend.contextGL().glDisable(GL11.GL_DEPTH_TEST);
                }

                LwjglGraphicsBackend.contextGL().glDepthFunc(originalDepthFunction);
                LwjglGraphicsBackend.contextGL().glDepthMask(originalDepthWriteMask);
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

    private static void assertDepthState(
            String testName,
            boolean expectedEnabled,
            int expectedFunction,
            boolean expectedWriteMask) {

        boolean actualEnabled =
                LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_DEPTH_TEST);

        int actualFunction =
                LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_DEPTH_FUNC);

        boolean actualWriteMask =
                LwjglGraphicsBackend.contextGL().glGetBoolean(GL11.GL_DEPTH_WRITEMASK);

        System.out.println("Checking: " + testName);

        check(
                testName + " - depth-test enablement",
                expectedEnabled,
                actualEnabled);

        check(
                testName + " - comparison function",
                depthFunctionName(expectedFunction),
                depthFunctionName(actualFunction));

        check(
                testName + " - depth-write mask",
                expectedWriteMask,
                actualWriteMask);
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
                        + " | " + (success ? "PASS" : "FAIL"));
    }

    private static void printState(
            boolean enabled,
            int function,
            boolean writeMask) {

        System.out.println("  Depth test enabled: " + enabled);
        System.out.println("  Depth function:     " + depthFunctionName(function));
        System.out.println("  Depth write mask:   " + writeMask);
    }

    private static String depthFunctionName(int function) {

        switch (function) {
            case GL11.GL_NEVER:
                return "NEVER";
            case GL11.GL_LESS:
                return "LESS";
            case GL11.GL_EQUAL:
                return "EQUAL";
            case GL11.GL_LEQUAL:
                return "LESS_EQUAL";
            case GL11.GL_GREATER:
                return "GREATER";
            case GL11.GL_NOTEQUAL:
                return "NOT_EQUAL";
            case GL11.GL_GEQUAL:
                return "GREATER_EQUAL";
            case GL11.GL_ALWAYS:
                return "ALWAYS";
            default:
                return "UNKNOWN (" + function + ")";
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
