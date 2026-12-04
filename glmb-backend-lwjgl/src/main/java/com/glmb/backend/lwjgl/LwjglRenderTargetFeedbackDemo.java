package com.glmb.backend.lwjgl;

import com.glmb.core.GraphicsException;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.TextureFormat;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * GPU verification for render-target texture feedback protection.
 *
 * The demo exercises the backend guard directly so it does not require
 * a shader descriptor. LwjglShaderProgram.setTexture invokes the same
 * guard before changing a sampler binding.
 */
public final class LwjglRenderTargetFeedbackDemo {

    private static int passed;
    private static int failed;

    private LwjglRenderTargetFeedbackDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();

        RenderTarget first = null;
        RenderTarget second = null;

        int previousActiveTexture = 0;
        int previousTextureBinding = 0;
        boolean textureStateCaptured = false;

        try {

            backend.initialize();

            first = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            4,
                            4,
                            TextureFormat.RGBA8
                    )
            );

            second = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            4,
                            4,
                            TextureFormat.RGBA8
                    )
            );

            LwjglTexture firstTexture =
                    (LwjglTexture) first.getColorTexture();

            LwjglTexture secondTexture =
                    (LwjglTexture) second.getColorTexture();

            previousActiveTexture = LwjglGraphicsBackend.contextGL().glGetInteger(
                    GL13.GL_ACTIVE_TEXTURE
            );

            LwjglGraphicsBackend.contextGL().glActiveTexture(GL13.GL_TEXTURE0);

            previousTextureBinding = LwjglGraphicsBackend.contextGL().glGetInteger(
                    GL11.GL_TEXTURE_BINDING_2D
            );

            textureStateCaptured = true;

            /*
             * A target whose color texture is already bound must not
             * become the active draw destination.
             */
            LwjglGraphicsBackend.contextGL().glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    firstTexture.getTextureId()
            );

            LwjglGraphicsBackend.contextGL().glActiveTexture(GL13.GL_TEXTURE3);

            boolean rejectedPreboundTarget = expectRejection(
                    first::beginPass
            );

            check(
                    rejectedPreboundTarget,
                    "Beginning a pass rejects its color texture when pre-bound"
            );

            check(
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL13.GL_ACTIVE_TEXTURE)
                            == GL13.GL_TEXTURE3,
                    "Pre-bound rejection restores the active texture unit"
            );

            /*
             * Bind the second target's texture instead. Rendering to the
             * first target is now safe, and sampling the second texture
             * remains permitted while the first pass is active.
             */
            LwjglGraphicsBackend.contextGL().glActiveTexture(GL13.GL_TEXTURE0);

            LwjglGraphicsBackend.contextGL().glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    secondTexture.getTextureId()
            );

            LwjglGraphicsBackend.contextGL().glActiveTexture(previousActiveTexture);

            try (RenderPass pass = first.beginPass()) {

                check(
                        pass.isActive(),
                        "A target can render while a different texture is bound"
                );

                check(
                        expectRejection(
                                () -> backend.assertTextureCanBeSampled(
                                        firstTexture
                                )
                        ),
                        "Sampling the active target's color attachment is rejected"
                );

                boolean otherTextureAllowed = true;

                try {
                    backend.assertTextureCanBeSampled(secondTexture);
                } catch (GraphicsException exception) {
                    otherTextureAllowed = false;
                }

                check(
                        otherTextureAllowed,
                        "Sampling a different target's texture remains permitted"
                );
            }

            /*
             * Ping-pong direction: bind the first texture, then render
             * into the second target.
             */
            LwjglGraphicsBackend.contextGL().glActiveTexture(GL13.GL_TEXTURE0);

            LwjglGraphicsBackend.contextGL().glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    firstTexture.getTextureId()
            );

            LwjglGraphicsBackend.contextGL().glActiveTexture(previousActiveTexture);

            try (RenderPass pass = second.beginPass()) {

                check(
                        pass.isActive(),
                        "Ping-pong rendering can switch to the second target"
                );

                check(
                        expectRejection(
                                () -> backend.assertTextureCanBeSampled(
                                        secondTexture
                                )
                        ),
                        "The second active target's attachment is rejected"
                );

                boolean firstTextureAllowed = true;

                try {
                    backend.assertTextureCanBeSampled(firstTexture);
                } catch (GraphicsException exception) {
                    firstTextureAllowed = false;
                }

                check(
                        firstTextureAllowed,
                        "The previous target's texture can be sampled during ping-pong"
                );
            }

        } catch (Throwable failure) {

            failed++;
            System.err.println("[FAIL] Unexpected demo failure: " + failure);
            failure.printStackTrace();

        } finally {

            if (textureStateCaptured && backend.isInitialized()) {

                try {
                    LwjglGraphicsBackend.contextGL().glActiveTexture(GL13.GL_TEXTURE0);
                    LwjglGraphicsBackend.contextGL().glBindTexture(
                            GL11.GL_TEXTURE_2D,
                            previousTextureBinding
                    );
                    LwjglGraphicsBackend.contextGL().glActiveTexture(previousActiveTexture);

                } catch (Throwable restorationFailure) {

                    failed++;
                    System.err.println(
                            "[FAIL] Texture binding restoration: "
                                    + restorationFailure
                    );
                }
            }

            if (backend.isInitialized()) {

                try {
                    backend.shutdown();

                } catch (Throwable shutdownFailure) {

                    failed++;
                    System.err.println(
                            "[FAIL] Backend shutdown: " + shutdownFailure
                    );
                }
            }
        }

        System.out.println();
        System.out.println("Passed: " + passed);
        System.out.println("Failed: " + failed);
        System.out.println("Total:  " + (passed + failed));

        if (failed > 0) {
            throw new IllegalStateException(
                    "Render-target feedback demo failed."
            );
        }

        System.out.println(
                "Render-target feedback GPU demo completed successfully."
        );
    }

    private static boolean expectRejection(Runnable operation) {

        try {

            operation.run();
            return false;

        } catch (GraphicsException expected) {

            return true;
        }
    }

    private static void check(boolean condition, String description) {

        if (condition) {

            passed++;
            System.out.println("[PASS] " + description);

        } else {

            failed++;
            System.out.println("[FAIL] " + description);
        }
    }
}
