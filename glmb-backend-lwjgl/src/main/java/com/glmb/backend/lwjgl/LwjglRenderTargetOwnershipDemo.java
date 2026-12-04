package com.glmb.backend.lwjgl;

import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.Texture;
import com.glmb.core.TextureFormat;

public final class LwjglRenderTargetOwnershipDemo {

    private LwjglRenderTargetOwnershipDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        try {

            device = GLMB.initialize(backend);

            System.out.println();
            System.out.println("========== RENDER TARGET OWNERSHIP TEST ==========");

            RenderTarget renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            64,
                            64,
                            TextureFormat.RGBA8
                    )
            );

            Texture borrowedTexture = renderTarget.getColorTexture();

            System.out.println(
                    "Render target valid: " + renderTarget.isValid()
            );

            System.out.println(
                    "Borrowed color texture valid: " + borrowedTexture.isValid()
            );

            if (!renderTarget.isValid() || !borrowedTexture.isValid()) {
                throw new IllegalStateException(
                        "Render target or its color texture is invalid after creation."
                );
            }

            System.out.println();
            System.out.println("TEST 1: Reject independent texture disposal");

            boolean independentCloseRejected = false;

            try {

                borrowedTexture.close();

            } catch (GraphicsException exception) {

                if (exception.getError() != GraphicsError.INVALID_STATE) {
                    throw exception;
                }

                independentCloseRejected = true;

                System.out.println(
                        "Independent texture close rejected: "
                                + exception.getError()
                );
            }

            if (!independentCloseRejected) {
                throw new IllegalStateException(
                        "A borrowed render-target texture was independently closed."
                );
            }

            System.out.println();
            System.out.println("TEST 2: Verify rejected close preserves resources");

            boolean targetStillValid = renderTarget.isValid();
            boolean textureStillValid = borrowedTexture.isValid();

            System.out.println(
                    "Render target remains valid: " + targetStillValid
            );

            System.out.println(
                    "Borrowed texture remains valid: " + textureStillValid
            );

            if (!targetStillValid || !textureStillValid) {
                throw new IllegalStateException(
                        "Rejected independent close damaged an owned resource."
                );
            }

            System.out.println();
            System.out.println("TEST 3: Release resources through their owner");

            renderTarget.close();

            boolean targetInvalidAfterClose = !renderTarget.isValid();
            boolean textureInvalidAfterOwnerClose = !borrowedTexture.isValid();

            System.out.println(
                    "Render target invalid after close: "
                            + targetInvalidAfterClose
            );

            System.out.println(
                    "Borrowed texture invalid after owner close: "
                            + textureInvalidAfterOwnerClose
            );

            System.out.println(
                    "Remaining render targets: "
                            + backend.getActiveRenderTargetCount()
            );

            System.out.println(
                    "Remaining independently tracked textures: "
                            + backend.getActiveTextureCount()
            );

            if (!targetInvalidAfterClose
                    || !textureInvalidAfterOwnerClose
                    || backend.getActiveRenderTargetCount() != 0
                    || backend.getActiveTextureCount() != 0) {

                throw new IllegalStateException(
                        "Render-target ownership cleanup did not complete correctly."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: Render-target texture ownership verified."
            );

            System.out.println("===================================================");

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }
}