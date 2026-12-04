
package com.glmb.backend.lwjgl;

import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.Texture;
import com.glmb.core.TextureFormat;

public final class LwjglResourceLifecycleDemo {

    private LwjglResourceLifecycleDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        GLMBDevice device = null;
        RenderTarget target = null;

        int[] results = new int[2]; // passed, failed

        try {

            System.out.println();
            System.out.println(
                    "========== GLMB RESOURCE LIFECYCLE TEST =========="
            );

            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            int initialTargets =
                    backend.getActiveRenderTargetCount();

            int initialTextures =
                    backend.getActiveTextureCount();

            int initialShaders =
                    backend.getActiveShaderProgramCount();

            int initialBuffers =
                    backend.getActiveBufferCount();

            int initialVertexArrays =
                    backend.getActiveVertexArrayCount();

            System.out.println();
            System.out.println("----- INITIAL RESOURCE COUNTS -----");
            printResourceCounts(backend);

            target = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            64,
                            64,
                            TextureFormat.RGBA8,
                            false,
                            false
                    )
            );

            final RenderTarget ownedTarget = target;

            Texture borrowedTexture =
                    ownedTarget.getColorTexture();

            System.out.println();
            System.out.println("64x64 render target created.");
            System.out.println("Borrowed color texture acquired.");

            System.out.println();
            System.out.println(
                    "----- RESOURCE REGISTRATION -----"
            );

            record(
                    "Render target registered with backend",
                    backend.getActiveRenderTargetCount()
                            == initialTargets + 1,
                    results
            );

            record(
                    "Borrowed color texture initially valid",
                    borrowedTexture.isValid(),
                    results
            );

            System.out.println();
            System.out.println(
                    "----- ACTIVE PASS OWNERSHIP PROTECTION -----"
            );

            try (RenderPass pass = ownedTarget.beginPass()) {

                record(
                        "Closing target during active pass rejected",
                        expectError(
                                "Close during active pass",
                                ownedTarget::close,
                                GraphicsError.INVALID_STATE
                        ),
                        results
                );

                record(
                        "Target remains valid after rejected close",
                        ownedTarget.isValid(),
                        results
                );

                record(
                        "Render pass remains active",
                        pass.isActive(),
                        results
                );
            }

            System.out.println();
            System.out.println(
                    "----- OWNER RELEASE -----"
            );

            ownedTarget.close();

            record(
                    "Render target invalid after close",
                    !ownedTarget.isValid(),
                    results
            );

            record(
                    "Borrowed texture invalid after owner closes",
                    !borrowedTexture.isValid(),
                    results
            );

            record(
                    "Render target registry restored to baseline",
                    backend.getActiveRenderTargetCount()
                            == initialTargets,
                    results
            );

            record(
                    "Texture registry restored to baseline",
                    backend.getActiveTextureCount()
                            == initialTextures,
                    results
            );

            System.out.println();
            System.out.println(
                    "----- REPEATED CLOSE -----"
            );

            boolean repeatedCloseSafe = true;

            try {
                ownedTarget.close();

            } catch (RuntimeException exception) {

                repeatedCloseSafe = false;

                System.out.println(
                        "Repeated close threw: "
                                + exception.getClass().getSimpleName()
                                + " - "
                                + exception.getMessage()
                );
            }

            record(
                    "Repeated target close is safe",
                    repeatedCloseSafe,
                    results
            );

            System.out.println();
            System.out.println(
                    "----- USE AFTER CLOSE -----"
            );

            record(
                    "Beginning a pass on a closed target rejected",
                    expectError(
                            "Begin pass on closed target",
                            () -> backend.beginRenderPass(ownedTarget),
                            GraphicsError.RESOURCE_NOT_READY
                    ),
                    results
            );

            System.out.println();
            System.out.println(
                    "----- REMAINING RESOURCE COUNTS -----"
            );

            printResourceCounts(backend);

            boolean allRegistriesRestored =
                    backend.getActiveRenderTargetCount()
                                    == initialTargets
                    && backend.getActiveTextureCount()
                                    == initialTextures
                    && backend.getActiveShaderProgramCount()
                                    == initialShaders
                    && backend.getActiveBufferCount()
                                    == initialBuffers
                    && backend.getActiveVertexArrayCount()
                                    == initialVertexArrays;

            record(
                    "All resource registries returned to baseline",
                    allRegistriesRestored,
                    results
            );

            System.out.println();
            System.out.println(
                    "----- BACKEND SHUTDOWN -----"
            );

            device.close();
            device = null;

            record(
                    "Backend successfully shut down",
                    !backend.isInitialized(),
                    results
            );

            boolean noRemainingResources =
                    backend.getActiveRenderTargetCount() == 0
                    && backend.getActiveTextureCount() == 0
                    && backend.getActiveShaderProgramCount() == 0
                    && backend.getActiveBufferCount() == 0
                    && backend.getActiveVertexArrayCount() == 0;

            record(
                    "No tracked GPU resources remain",
                    noRemainingResources,
                    results
            );

            System.out.println();
            System.out.println(
                    "========== RESOURCE LIFECYCLE RESULTS =========="
            );

            System.out.println("Tests passed: " + results[0]);
            System.out.println("Tests failed: " + results[1]);
            System.out.println(
                    "Tests total:  "
                            + (results[0] + results[1])
            );

            if (results[1] != 0) {
                throw new IllegalStateException(
                        "Resource lifecycle verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: GLMB resource ownership, invalidation, "
                            + "cleanup and shutdown checks passed."
            );

            System.out.println(
                    "================================================"
            );

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void record(
            String description,
            boolean success,
            int[] results) {

        if (success) {
            results[0]++;
        } else {
            results[1]++;
        }

        System.out.println(
                (success ? "PASS: " : "FAIL: ") + description
        );
    }

    private static boolean expectError(
            String description,
            Runnable operation,
            GraphicsError expectedError) {

        System.out.println(description);

        try {

            operation.run();

            System.out.println(
                    "FAIL: Operation was not rejected."
            );

            return false;

        } catch (GraphicsException exception) {

            boolean correctError =
                    exception.getError() == expectedError;

            System.out.println(
                    "Received: " + exception.getError()
            );

            System.out.println(
                    "Expected: " + expectedError
            );

            System.out.println(
                    correctError ? "PASS" : "FAIL"
            );

            return correctError;
        }
    }

    private static void printResourceCounts(
            LwjglGraphicsBackend backend) {

        System.out.println(
                "Render targets: "
                        + backend.getActiveRenderTargetCount()
        );

        System.out.println(
                "Textures: "
                        + backend.getActiveTextureCount()
        );

        System.out.println(
                "Shader programs: "
                        + backend.getActiveShaderProgramCount()
        );

        System.out.println(
                "GPU buffers: "
                        + backend.getActiveBufferCount()
        );

        System.out.println(
                "Vertex arrays: "
                        + backend.getActiveVertexArrayCount()
        );
    }
}
