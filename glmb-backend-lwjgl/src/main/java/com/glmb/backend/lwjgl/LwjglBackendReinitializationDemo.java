
package com.glmb.backend.lwjgl;

public final class LwjglBackendReinitializationDemo {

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

        System.out.println("========== BACKEND REINITIALIZATION TEST ==========");

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();

        try {

            System.out.println("\n--- FIRST INITIALIZATION ---");

            backend.initialize();

            check(
                    "Backend initialized successfully",
                    backend.isInitialized()
            );

            check(
                    "OpenGL vendor information available",
                    backend.getGpuVendor() != null
            );

            check(
                    "OpenGL renderer information available",
                    backend.getGpuRenderer() != null
            );

            check(
                    "OpenGL version information available",
                    backend.getOpenGLVersion() != null
            );

            backend.shutdown();

            check(
                    "Backend shut down successfully",
                    !backend.isInitialized()
            );

            System.out.println("\n--- SECOND INITIALIZATION ---");

            backend.initialize();

            check(
                    "Same backend instance initialized again",
                    backend.isInitialized()
            );

            check(
                    "Second initialization has GPU information",
                    backend.getGpuVendor() != null
                            && backend.getGpuRenderer() != null
                            && backend.getOpenGLVersion() != null
            );

            backend.shutdown();

            check(
                    "Second shutdown completed",
                    !backend.isInitialized()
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

        } catch (Throwable failure) {

            failed++;

            System.out.println("[FAIL] Unexpected exception: " + failure);

            failure.printStackTrace();

        } finally {

            if (backend.isInitialized()) {

                try {
                    backend.shutdown();
                } catch (Throwable cleanupFailure) {
                    System.out.println(
                            "Cleanup failure: " + cleanupFailure
                    );
                    cleanupFailure.printStackTrace();
                }
            }
        }

        System.out.println("\n========== REINITIALIZATION RESULTS ==========");
        System.out.println("Tests passed: " + passed);
        System.out.println("Tests failed: " + failed);
        System.out.println("Tests total: " + (passed + failed));

        if (failed == 0) {
            System.out.println("SUCCESS: Backend reinitialization verified.");
        } else {
            System.out.println("FAILURE: Backend reinitialization needs investigation.");
        }

        System.out.println("===============================================");

        if (failed != 0) {
            throw new AssertionError("Backend reinitialization test failed.");
        }
    }
}
