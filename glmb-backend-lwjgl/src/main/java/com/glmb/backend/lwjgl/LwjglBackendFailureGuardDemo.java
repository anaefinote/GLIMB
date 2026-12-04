
package com.glmb.backend.lwjgl;

import com.glmb.core.GraphicsException;

import org.lwjgl.glfw.GLFWErrorCallback;

import static org.lwjgl.glfw.GLFW.glfwSetErrorCallback;

public final class LwjglBackendFailureGuardDemo {

    private static int passed;
    private static int failed;

    private static void check(String description, boolean condition) {

        if (condition) {
            passed++;
            System.out.println("[PASS] " + description);
        } else {
            failed++;
            System.out.println("[FAIL] " + description);
        }
    }

    public static void main(String[] args) {

        System.out.println("========== BACKEND FAILURE GUARD TEST ==========");

        GLFWErrorCallback testCallback =
                GLFWErrorCallback.createPrint(System.err);

        GLFWErrorCallback previousCallback =
                glfwSetErrorCallback(testCallback);

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        boolean callbackRestorationAttempted = false;

        try {

            System.out.println("\n--- INITIALIZATION ---");

            backend.initialize();

            check(
                    "Backend initialized",
                    backend.isInitialized()
            );

            System.out.println("\n--- DUPLICATE INITIALIZATION ---");

            boolean rejected = false;

            try {
                backend.initialize();
            } catch (GraphicsException expected) {
                rejected = true;
                System.out.println(
                        "Duplicate initialization rejected: "
                                + expected.getMessage()
                );
            }

            check(
                    "Duplicate initialization rejected",
                    rejected
            );

            check(
                    "Backend remains initialized after rejection",
                    backend.isInitialized()
            );

            System.out.println("\n--- SHUTDOWN ---");

            backend.shutdown();

            check(
                    "Backend shut down successfully",
                    !backend.isInitialized()
            );

            System.out.println("\n--- GLFW CALLBACK RESTORATION ---");

            GLFWErrorCallback displaced =
                    glfwSetErrorCallback(previousCallback);

            callbackRestorationAttempted = true;

            check(
                    "GLFW callback installed before GLMB was restored",
                    displaced == testCallback
            );

            testCallback.free();

        } catch (Throwable failure) {

            failed++;

            System.out.println(
                    "[FAIL] Unexpected exception: " + failure
            );

            failure.printStackTrace();

        } finally {

            if (backend.isInitialized()) {

                try {
                    backend.shutdown();
                } catch (Throwable cleanupFailure) {
                    System.out.println(
                            "Backend cleanup failure: " + cleanupFailure
                    );
                    cleanupFailure.printStackTrace();
                }
            }

            if (!callbackRestorationAttempted) {

                try {

                    GLFWErrorCallback displaced =
                            glfwSetErrorCallback(previousCallback);

                    if (displaced != null
                            && displaced == testCallback) {
                        testCallback.free();
                    }

                } catch (Throwable callbackFailure) {

                    System.out.println(
                            "Callback cleanup failure: " + callbackFailure
                    );
                    callbackFailure.printStackTrace();
                }
            }
        }

        System.out.println("\n========== FAILURE GUARD RESULTS ==========");
        System.out.println("Tests passed: " + passed);
        System.out.println("Tests failed: " + failed);
        System.out.println("Tests total: " + (passed + failed));

        if (failed == 0) {
            System.out.println("SUCCESS: Backend failure guards verified.");
        } else {
            System.out.println("FAILURE: Further investigation required.");
        }

        System.out.println("============================================");

        if (failed != 0) {
            throw new AssertionError("Backend failure guard test failed.");
        }
    }
}
