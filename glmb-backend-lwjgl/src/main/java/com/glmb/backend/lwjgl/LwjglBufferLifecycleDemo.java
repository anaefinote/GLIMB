
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GPUBuffer;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;

public final class LwjglBufferLifecycleDemo {

    private static int passed;
    private static int failed;

    private LwjglBufferLifecycleDemo() {
    }

    public static void main(String[] args) {

        GLMBDevice device = null;
        LwjglGraphicsBackend backend = null;
        GPUBuffer buffer = null;
        GPUBuffer indexBuffer = null;

        passed = 0;
        failed = 0;

        try {
            System.out.println();
            System.out.println("========== GLMB BUFFER LIFECYCLE TEST ==========");

            backend = new LwjglGraphicsBackend();
            device = GLMB.initialize(backend);

            final LwjglGraphicsBackend activeBackend = backend;

            System.out.println("GLMB initialized.");

            testInvalidDescriptors();

            System.out.println();
            System.out.println("----- VERTEX BUFFER CREATION -----");

            buffer = backend.createBuffer(
                    new BufferDescriptor(
                            64,
                            BufferUsage.VERTEX));

            record("Create vertex buffer", buffer.isValid());

            record(
                    "Backend tracks created vertex buffer",
                    backend.getActiveBufferCount() == 1);

            record(
                    "Vertex buffer descriptor size",
                    buffer.getDescriptor().getSizeInBytes() == 64);

            record(
                    "Vertex buffer descriptor usage",
                    buffer.getDescriptor().getUsage() == BufferUsage.VERTEX);

            System.out.println();
            System.out.println("----- VERTEX BUFFER UPLOAD -----");

            ByteBuffer uploadData = ByteBuffer.allocateDirect(16)
                    .order(ByteOrder.nativeOrder());

            uploadData.putFloat(1.0f);
            uploadData.putFloat(2.0f);
            uploadData.putFloat(3.0f);
            uploadData.putFloat(4.0f);
            uploadData.flip();

            int originalPosition = uploadData.position();

            buffer.upload(0, uploadData);

            record("Upload vertex buffer data", true);

            record(
                    "Upload preserves source position",
                    uploadData.position() == originalPosition);

            buffer.upload(48, uploadData);

            record(
                    "Upload ending exactly at buffer boundary",
                    true);

            testInvalidUploads(buffer);

            System.out.println();
            System.out.println("----- VERTEX BUFFER DISPOSAL -----");

            buffer.close();

            record("Close vertex buffer", !buffer.isValid());

            record(
                    "Backend unregisters closed vertex buffer",
                    backend.getActiveBufferCount() == 0);

            buffer.close();

            record(
                    "Closing vertex buffer twice is safe",
                    !buffer.isValid()
                            && backend.getActiveBufferCount() == 0);

            testUploadAfterClose(buffer);

            System.out.println();
            System.out.println("----- INDEX BUFFER CREATION -----");

            indexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            64,
                            BufferUsage.INDEX));

            record(
                    "Create index buffer",
                    indexBuffer.isValid());

            record(
                    "Backend tracks index buffer",
                    backend.getActiveBufferCount() == 1);

            record(
                    "Index buffer descriptor usage",
                    indexBuffer.getDescriptor().getUsage()
                            == BufferUsage.INDEX);

            System.out.println();
            System.out.println("----- INDEX BUFFER UPLOAD -----");

            ByteBuffer indexData = ByteBuffer.allocateDirect(12)
                    .order(ByteOrder.nativeOrder());

            indexData.putInt(0);
            indexData.putInt(1);
            indexData.putInt(2);
            indexData.flip();

            int indexOriginalPosition = indexData.position();

            indexBuffer.upload(0, indexData);

            record("Upload index buffer data", true);

            record(
                    "Index upload preserves source position",
                    indexData.position() == indexOriginalPosition);

            System.out.println();
            System.out.println("----- INDEX BUFFER DISPOSAL -----");

            indexBuffer.close();

            record(
                    "Close index buffer",
                    !indexBuffer.isValid());

            record(
                    "Backend unregisters closed index buffer",
                    backend.getActiveBufferCount() == 0);

            System.out.println();
            System.out.println("----- STORAGE BUFFER SUPPORT -----");

            testRejected(
                    "Reject unsupported storage buffer",
                    GraphicsError.UNSUPPORTED_FEATURE,
                    () -> activeBackend.createBuffer(
                            new BufferDescriptor(
                                    64,
                                    BufferUsage.STORAGE)));

            record(
                    "Rejected storage buffer is not registered",
                    backend.getActiveBufferCount() == 0);

            System.out.println();
            System.out.println("========== BUFFER LIFECYCLE RESULTS ==========");
            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (failed > 0) {
                throw new IllegalStateException(
                        "Buffer lifecycle tests failed: " + failed);
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: All buffer lifecycle tests passed.");

            System.out.println("===============================================");

        } finally {

            if (indexBuffer != null && indexBuffer.isValid()) {
                indexBuffer.close();
            }

            if (buffer != null && buffer.isValid()) {
                buffer.close();
            }

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void testInvalidDescriptors() {

        System.out.println();
        System.out.println("----- INVALID BUFFER DESCRIPTORS -----");

        testRejected(
                "Zero-sized buffer descriptor",
                GraphicsError.INVALID_ARGUMENT,
                () -> new BufferDescriptor(0, BufferUsage.VERTEX));

        testRejected(
                "Negative-sized buffer descriptor",
                GraphicsError.INVALID_ARGUMENT,
                () -> new BufferDescriptor(-1, BufferUsage.VERTEX));

        boolean rejected = false;

        try {
            new BufferDescriptor(64, null);
        } catch (NullPointerException expected) {
            rejected = true;
        }

        record("Null buffer usage", rejected);
    }

    private static void testInvalidUploads(GPUBuffer buffer) {

        System.out.println();
        System.out.println("----- INVALID BUFFER UPLOADS -----");

        ByteBuffer data = ByteBuffer.allocateDirect(8);

        testRejected(
                "Negative upload offset",
                GraphicsError.INVALID_ARGUMENT,
                () -> buffer.upload(-1, data));

        testRejected(
                "Upload exceeding buffer capacity",
                GraphicsError.INVALID_ARGUMENT,
                () -> buffer.upload(60, data));

        testRejected(
                "Upload starting beyond buffer capacity",
                GraphicsError.INVALID_ARGUMENT,
                () -> buffer.upload(65, data));

        testRejected(
                "Null upload data",
                GraphicsError.INVALID_ARGUMENT,
                () -> buffer.upload(0, null));
    }

    private static void testUploadAfterClose(GPUBuffer buffer) {

        testRejected(
                "Upload after buffer disposal",
                GraphicsError.RESOURCE_NOT_READY,
                () -> buffer.upload(
                        0,
                        ByteBuffer.allocateDirect(4)));
    }

    private static void testRejected(
            String name,
            GraphicsError expectedError,
            Runnable operation) {

        boolean rejectedCorrectly = false;

        try {
            operation.run();

        } catch (GraphicsException exception) {

            rejectedCorrectly =
                    exception.getError() == expectedError;
        }

        record(name, rejectedCorrectly);
    }

    private static void record(
            String name,
            boolean success) {

        if (success) {
            passed++;
        } else {
            failed++;
        }

        System.out.println(
                name + " | " + (success ? "PASS" : "FAIL"));
    }
}
