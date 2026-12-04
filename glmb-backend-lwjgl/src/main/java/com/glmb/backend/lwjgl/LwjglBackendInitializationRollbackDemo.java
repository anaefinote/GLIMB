
package com.glmb.backend.lwjgl;

import org.lwjgl.glfw.GLFWErrorCallback;

import static org.lwjgl.glfw.GLFW.glfwSetErrorCallback;

public final class LwjglBackendInitializationRollbackDemo {

    private static int passed;
    private static int failed;

    private static void check(
            String description,
            boolean condition) {

        if (condition) {
            passed++;
            System.out.println("[PASS] " + description);
        } else {
            failed++;
            System.out.println("[FAIL] " + description);
        }
    }

    private static void testFailurePoint(
            LwjglGraphicsBackend backend,
            GLFWErrorCallback expectedCallback,
            LwjglGraphicsBackend.InitializationFailurePoint point) {

        System.out.println("\n--- TESTING " + point + " ---");

        backend.setInitializationFailurePoint(point);

        Throwable injectedFailure = null;

        try {
            backend.initialize();
        } catch (Throwable failure) {
            injectedFailure = failure;
        }

        String expectedMessage =
                "INJECTED_INITIALIZATION_FAILURE:" + point;

        check(
                "Injected failure reached the requested checkpoint",
                injectedFailure instanceof IllegalStateException
                        && expectedMessage.equals(injectedFailure.getMessage())
        );

        check(
                "Backend is not marked initialized after failure",
                !backend.isInitialized()
        );

        check(
                "GPU vendor metadata cleared after rollback",
                backend.getGpuVendor() == null
        );

        check(
                "GPU renderer metadata cleared after rollback",
                backend.getGpuRenderer() == null
        );

        check(
                "OpenGL version metadata cleared after rollback",
                backend.getOpenGLVersion() == null
        );

        check(
                "No tracked textures remain",
                backend.getActiveTextureCount() == 0
        );

        check(
                "No tracked render targets remain",
                backend.getActiveRenderTargetCount() == 0
        );

        check(
                "No tracked shader programs remain",
                backend.getActiveShaderProgramCount() == 0
        );

        check(
                "No tracked buffers remain",
                backend.getActiveBufferCount() == 0
        );

        check(
                "No tracked vertex arrays remain",
                backend.getActiveVertexArrayCount() == 0
        );

        GLFWErrorCallback displaced =
                glfwSetErrorCallback(expectedCallback);

        check(
                "Previous GLFW error callback was restored",
                displaced == expectedCallback
        );

        if (displaced != null && displaced != expectedCallback) {
            displaced.free();
        }

        System.out.println("\n--- RETRY AFTER " + point + " ---");

        backend.setInitializationFailurePoint(null);

        boolean retrySucceeded = false;

        try {

            backend.initialize();

            retrySucceeded = backend.isInitialized();

            check(
                    "Same backend instance successfully reinitialized",
                    retrySucceeded
            );

            if (retrySucceeded) {
                backend.shutdown();
            }

        } catch (Throwable retryFailure) {

            failed++;

            System.out.println(
                    "[FAIL] Reinitialization failed: " + retryFailure
            );

            retryFailure.printStackTrace();
        }

        check(
                "Backend is shut down after retry",
                !backend.isInitialized()
        );

        check(
                "Retry leaves no tracked textures",
                backend.getActiveTextureCount() == 0
        );

        check(
                "Retry leaves no tracked render targets",
                backend.getActiveRenderTargetCount() == 0
        );

        check(
                "Retry leaves no tracked shader programs",
                backend.getActiveShaderProgramCount() == 0
        );

        check(
                "Retry leaves no tracked buffers",
                backend.getActiveBufferCount() == 0
        );

        check(
                "Retry leaves no tracked vertex arrays",
                backend.getActiveVertexArrayCount() == 0
        );

        GLFWErrorCallback retryDisplaced =
                glfwSetErrorCallback(expectedCallback);

        check(
                "Previous GLFW callback survives successful retry and shutdown",
                retryDisplaced == expectedCallback
        );

        if (retryDisplaced != null
                && retryDisplaced != expectedCallback) {
            retryDisplaced.free();
        }
    }

    public static void main(String[] args) {

        System.out.println(
                "========== INITIALIZATION ROLLBACK TEST =========="
        );

        GLFWErrorCallback testCallback =
                GLFWErrorCallback.createPrint(System.err);

        GLFWErrorCallback originalCallback =
                glfwSetErrorCallback(testCallback);

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        try {

            for (
                    LwjglGraphicsBackend.InitializationFailurePoint point
                            : LwjglGraphicsBackend.InitializationFailurePoint.values()
            ) {

                testFailurePoint(
                        backend,
                        testCallback,
                        point
                );
            }

        } catch (Throwable failure) {

            failed++;

            System.out.println(
                    "[FAIL] Unexpected test exception: " + failure
            );

            failure.printStackTrace();

        } finally {

            try {
                backend.shutdown();
            } catch (Throwable cleanupFailure) {

                failed++;

                System.out.println(
                        "[FAIL] Final backend cleanup failed: "
                                + cleanupFailure
                );

                cleanupFailure.printStackTrace();
            }

            try {

                GLFWErrorCallback displaced =
                        glfwSetErrorCallback(originalCallback);

                check(
                        "Original process GLFW callback restored",
                        displaced == testCallback
                );

                testCallback.free();

                if (displaced != null
                        && displaced != testCallback) {
                    displaced.free();
                }

            } catch (Throwable callbackFailure) {

                failed++;

                System.out.println(
                        "[FAIL] Final callback cleanup failed: "
                                + callbackFailure
                );

                callbackFailure.printStackTrace();
            }
        }

        System.out.println(
                "\n========== INITIALIZATION ROLLBACK RESULTS =========="
        );

        System.out.println("Tests passed: " + passed);
        System.out.println("Tests failed: " + failed);
        System.out.println("Tests total: " + (passed + failed));

        if (failed == 0) {
            System.out.println(
                    "SUCCESS: Initialization rollback and recovery verified."
            );
        } else {
            System.out.println(
                    "FAILURE: Further investigation required."
            );
        }

        System.out.println(
                "======================================================"
        );

        if (failed != 0) {
            throw new AssertionError(
                    "Initialization rollback test failed."
            );
        }
    }
}
