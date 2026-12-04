
package com.glmb.backend.lwjgl;

import com.glmb.core.DepthState;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.StencilState;
import com.glmb.core.TextureFormat;

public final class LwjglAttachmentValidationDemo {

    private LwjglAttachmentValidationDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        GLMBDevice device = null;
        RenderTarget target = null;

        int passed = 0;
        int failed = 0;

        try {

            System.out.println();
            System.out.println(
                    "========== GLMB ATTACHMENT VALIDATION TEST =========="
            );

            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            RenderTargetDescriptor descriptor =
                    new RenderTargetDescriptor(
                            64,
                            64,
                            TextureFormat.RGBA8,
                            false,
                            false
                    );

            target = backend.createRenderTarget(descriptor);

            System.out.println(
                    "64x64 color-only render target created."
            );

            System.out.println(
                    "Depth attachment: "
                            + (descriptor.hasDepthBuffer()
                                    ? "ENABLED"
                                    : "DISABLED")
            );

            System.out.println(
                    "Stencil attachment: "
                            + (descriptor.hasStencilBuffer()
                                    ? "ENABLED"
                                    : "DISABLED")
            );

            try (RenderPass pass = target.beginPass()) {

                System.out.println();
                System.out.println(
                        "Testing invalid attachment operations."
                );

                passed += expectInvalidState(
                        "CLEAR DEPTH WITHOUT DEPTH ATTACHMENT",
                        () -> pass.clearDepth(1.0f),
                        pass
                ) ? 1 : 0;

                failed += lastResult ? 0 : 1;

                passed += expectInvalidState(
                        "CLEAR STENCIL WITHOUT STENCIL ATTACHMENT",
                        () -> pass.clearStencil(0),
                        pass
                ) ? 1 : 0;

                failed += lastResult ? 0 : 1;

                passed += expectInvalidState(
                        "ENABLE DEPTH TEST WITHOUT DEPTH ATTACHMENT",
                        () -> pass.setDepthState(
                                DepthState.DEFAULT
                        ),
                        pass
                ) ? 1 : 0;

                failed += lastResult ? 0 : 1;

                passed += expectInvalidState(
                        "ENABLE STENCIL TEST WITHOUT STENCIL ATTACHMENT",
                        () -> pass.setStencilState(
                                StencilState.DEFAULT
                        ),
                        pass
                ) ? 1 : 0;

                failed += lastResult ? 0 : 1;

                System.out.println();
                System.out.println(
                        "----- PASS REMAINS USABLE -----"
                );

                boolean activeAfterRejections =
                        pass.isActive();

                if (activeAfterRejections) {
                    passed++;
                } else {
                    failed++;
                }

                System.out.println(
                        "Render pass active after rejected operations: "
                                + (activeAfterRejections ? "YES" : "NO")
                );

                System.out.println(
                        activeAfterRejections ? "PASS" : "FAIL"
                );

                /*
                 * A normal color clear must still work after
                 * all four invalid operations were rejected.
                 */
                pass.clear(
                        0.0f,
                        0.0f,
                        1.0f,
                        1.0f
                );

                System.out.println(
                        "Normal color clear after rejected operations: PASS"
                );
            }

            System.out.println();
            System.out.println(
                    "----- GPU READBACK AFTER REJECTIONS -----"
            );

            int[] pixel =
                    ((LwjglRenderTarget) target)
                            .readPixel(32, 32);

            boolean bluePixel =
                    pixel[0] == 0
                            && pixel[1] == 0
                            && pixel[2] == 255
                            && pixel[3] == 255;

            if (bluePixel) {
                passed++;
            } else {
                failed++;
            }

            System.out.println(
                    "Actual RGBA: "
                            + pixel[0] + ", "
                            + pixel[1] + ", "
                            + pixel[2] + ", "
                            + pixel[3]
            );

            System.out.println(
                    bluePixel
                            ? "PASS: GPU rendering remained functional."
                            : "FAIL: Unexpected GPU pixel."
            );

            System.out.println();
            System.out.println(
                    "========== ATTACHMENT VALIDATION RESULTS =========="
            );

            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (passed != 6 || failed != 0) {
                throw new IllegalStateException(
                        "Attachment validation verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: Invalid attachment operations were "
                            + "rejected without corrupting the active "
                            + "render pass or subsequent GPU rendering."
            );

            System.out.println(
                    "==================================================="
            );

        } catch (GraphicsException exception) {

            System.err.println(
                    "GLMB error: "
                            + exception.getError()
                            + " - "
                            + exception.getMessage()
            );

            throw exception;

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static boolean lastResult;

    private static boolean expectInvalidState(
            String testName,
            Runnable operation,
            RenderPass pass) {

        System.out.println();
        System.out.println(
                "----- " + testName + " -----"
        );

        boolean rejected = false;
        boolean correctError = false;

        try {

            operation.run();

            System.out.println(
                    "FAIL: Operation was not rejected."
            );

        } catch (GraphicsException exception) {

            rejected = true;

            correctError =
                    exception.getError() == GraphicsError.INVALID_STATE;

            System.out.println(
                    "Exception: " + exception.getClass().getSimpleName()
            );

            System.out.println(
                    "Error: " + exception.getError()
            );

            System.out.println(
                    "Message: " + exception.getMessage()
            );

            System.out.println(
                    "Correct INVALID_STATE error: "
                            + (correctError ? "YES" : "NO")
            );
        }

        boolean passStillActive = pass.isActive();

        System.out.println(
                "Render pass remains active: "
                        + (passStillActive ? "YES" : "NO")
        );

        lastResult =
                rejected && correctError && passStillActive;

        System.out.println(
                lastResult ? "PASS" : "FAIL"
        );

        return lastResult;
    }
}
