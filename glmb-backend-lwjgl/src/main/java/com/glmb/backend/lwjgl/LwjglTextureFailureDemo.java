
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;

import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureUsage;

import org.lwjgl.opengl.GL11;

public final class LwjglTextureFailureDemo {

    private static int passed;
    private static int failed;

    private LwjglTextureFailureDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();

        try {

            System.out.println();
            System.out.println("========================================");
            System.out.println(" GLMB Texture Failure-Path Demo");
            System.out.println("========================================");

            backend.initialize();

            testDescriptorValidation();
            testCreationRollback(backend);
            testUploadFailureAndRecovery(backend);
            testDeletionFailure(backend);
            testSuccessfulUploads(backend);
            testFinalResourceTracking(backend);

            System.out.println();
            System.out.println("========================================");
            System.out.println(" Texture Failure Demo Results");
            System.out.println("========================================");

            System.out.println("Passed: " + passed);
            System.out.println("Failed: " + failed);
            System.out.println("Total:  " + (passed + failed));

            if (failed > 0) {
                throw new AssertionError(
                        "Texture failure demo failed "
                                + failed + " test(s)."
                );
            }

        } finally {

            LwjglTexture.setFailurePoint(null);
            backend.shutdown();
        }

        System.out.println();
        System.out.println("Texture failure-path demo completed successfully.");
    }

    private static TextureDescriptor descriptor() {

        return new TextureDescriptor(
                2,
                2,
                TextureFormat.RGBA8,
                TextureUsage.SAMPLED
        );
    }

    private static void testDescriptorValidation() {

        System.out.println();
        System.out.println("[1] Descriptor validation");

        expectGraphicsError(
                "Zero texture width rejected",
                GraphicsError.INVALID_ARGUMENT,
                () -> new TextureDescriptor(
                        0, 2,
                        TextureFormat.RGBA8,
                        TextureUsage.SAMPLED
                )
        );

        expectGraphicsError(
                "Zero texture height rejected",
                GraphicsError.INVALID_ARGUMENT,
                () -> new TextureDescriptor(
                        2, 0,
                        TextureFormat.RGBA8,
                        TextureUsage.SAMPLED
                )
        );
    }

    private static void testCreationRollback(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[2] Transactional creation rollback");

        Texture anchor = backend.createTexture(descriptor());

        int originalBinding = LwjglGraphicsBackend.contextGL().glGetInteger(
                GL11.GL_TEXTURE_BINDING_2D
        );

        LwjglGraphicsBackend.contextGL().glBindTexture(
                GL11.GL_TEXTURE_2D,
                ((LwjglTexture) anchor).getTextureId()
        );

        int expectedBinding = LwjglGraphicsBackend.contextGL().glGetInteger(
                GL11.GL_TEXTURE_BINDING_2D
        );

        LwjglTexture.FailurePoint[] points = {
                LwjglTexture.FailurePoint.AFTER_GENERATION,
                LwjglTexture.FailurePoint.AFTER_BINDING,
                LwjglTexture.FailurePoint.AFTER_STORAGE_ALLOCATION
        };

        for (LwjglTexture.FailurePoint point : points) {

            int initialCount = backend.getActiveTextureCount();

            LwjglTexture.setFailurePoint(point);

            expectGraphicsError(
                    "Creation failure injected at " + point,
                    GraphicsError.RESOURCE_CREATION_FAILED,
                    () -> backend.createTexture(descriptor())
            );

            check(
                    "Failed creation leaves registry unchanged at " + point,
                    backend.getActiveTextureCount() == initialCount
            );

            check(
                    "Previous texture binding restored at " + point,
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_TEXTURE_BINDING_2D)
                            == expectedBinding
            );
        }

        LwjglTexture.setFailurePoint(null);

        LwjglGraphicsBackend.contextGL().glBindTexture(
                GL11.GL_TEXTURE_2D,
                originalBinding
        );

        anchor.close();

        check(
                "Anchor texture released after creation tests",
                backend.getActiveTextureCount() == 0
        );
    }

    private static void testUploadFailureAndRecovery(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[3] Upload failure and recovery");

        Texture texture = backend.createTexture(descriptor());

        int originalBinding = LwjglGraphicsBackend.contextGL().glGetInteger(
                GL11.GL_TEXTURE_BINDING_2D
        );

        ByteBuffer pixels = ByteBuffer.allocateDirect(16);

        for (int i = 0; i < 16; i++) {
            pixels.put((byte) (i * 10));
        }

        pixels.flip();

        int originalPosition = pixels.position();
        int originalLimit = pixels.limit();

        LwjglTexture.setFailurePoint(
                LwjglTexture.FailurePoint.BEFORE_UPLOAD
        );

        expectGraphicsError(
                "Injected upload failure reported",
                GraphicsError.RESOURCE_CREATION_FAILED,
                () -> texture.upload(pixels)
        );

        check(
                "Texture remains valid after upload failure",
                texture.isValid()
        );

        check(
                "Texture remains registered after upload failure",
                backend.getActiveTextureCount() == 1
        );

        check(
                "Upload failure preserves caller buffer position",
                pixels.position() == originalPosition
        );

        check(
                "Upload failure preserves caller buffer limit",
                pixels.limit() == originalLimit
        );

        check(
                "Upload failure restores previous binding",
                LwjglGraphicsBackend.contextGL().glGetInteger(GL11.GL_TEXTURE_BINDING_2D)
                        == originalBinding
        );

        LwjglTexture.setFailurePoint(null);

        texture.upload(pixels);

        check(
                "Texture successfully uploads after injected failure",
                texture.isValid()
        );

        check(
                "Successful direct upload preserves caller position",
                pixels.position() == originalPosition
        );

        texture.close();

        check(
                "Upload test texture released",
                backend.getActiveTextureCount() == 0
        );
    }

    private static void testDeletionFailure(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[4] Deletion failure behavior");

        Texture texture = backend.createTexture(descriptor());

        LwjglTexture.setFailurePoint(
                LwjglTexture.FailurePoint.BEFORE_DELETE
        );

        expectGraphicsError(
                "Injected deletion failure reported",
                GraphicsError.RESOURCE_CREATION_FAILED,
                texture::close
        );

        check(
                "Texture remains valid after deletion failure",
                texture.isValid()
        );

        check(
                "Texture remains registered after deletion failure",
                backend.getActiveTextureCount() == 1
        );

        LwjglTexture.setFailurePoint(null);

        texture.close();

        check(
                "Texture successfully closes after deletion retry",
                !texture.isValid()
        );

        check(
                "Successful deletion unregisters texture",
                backend.getActiveTextureCount() == 0
        );

        texture.close();

        check(
                "Repeated close remains safe",
                !texture.isValid()
        );
    }

    private static void testSuccessfulUploads(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[5] Successful heap and direct uploads");

        Texture texture = backend.createTexture(descriptor());

        ByteBuffer heapPixels = ByteBuffer.allocate(16);

        for (int i = 0; i < 16; i++) {
            heapPixels.put((byte) 255);
        }

        heapPixels.flip();

        int heapPosition = heapPixels.position();

        texture.upload(heapPixels);

        check(
                "Heap-buffer upload succeeds",
                true
        );

        check(
                "Heap-buffer position preserved",
                heapPixels.position() == heapPosition
        );

        ByteBuffer directPixels = ByteBuffer.allocateDirect(16);

        for (int i = 0; i < 16; i++) {
            directPixels.put((byte) 127);
        }

        directPixels.flip();

        int directPosition = directPixels.position();

        texture.upload(directPixels);

        check(
                "Direct-buffer upload succeeds",
                true
        );

        check(
                "Direct-buffer position preserved",
                directPixels.position() == directPosition
        );

        texture.close();
    }

    private static void testFinalResourceTracking(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[6] Final resource tracking");

        check(
                "No leaked textures remain",
                backend.getActiveTextureCount() == 0
        );
    }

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

    private static void expectGraphicsError(
            String description,
            GraphicsError expectedError,
            Runnable operation) {

        try {

            operation.run();

            check(description, false);

        } catch (GraphicsException exception) {

            check(
                    description,
                    exception.getError() == expectedError
            );
        }
    }
}
