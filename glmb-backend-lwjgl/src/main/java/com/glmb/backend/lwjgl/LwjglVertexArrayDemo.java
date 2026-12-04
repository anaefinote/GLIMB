
package com.glmb.backend.lwjgl;

import java.util.Arrays;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GPUBuffer;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

public final class LwjglVertexArrayDemo {

    private static int passed;
    private static int failed;

    private LwjglVertexArrayDemo() {
    }

    public static void main(String[] args) {

        GLMBDevice device = null;
        LwjglGraphicsBackend backend = null;

        GPUBuffer vertexBuffer = null;
        GPUBuffer indexBuffer = null;
        VertexArray vertexArray = null;

        passed = 0;
        failed = 0;

        try {

            System.out.println();
            System.out.println(
                    "========== GLMB VERTEX ARRAY LIFECYCLE TEST =========="
            );

            backend = new LwjglGraphicsBackend();
            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            testInvalidLayouts();

            System.out.println();
            System.out.println("----- BUFFER CREATION -----");

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            128,
                            BufferUsage.VERTEX
                    )
            );

            indexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            64,
                            BufferUsage.INDEX
                    )
            );

            record(
                    "Create vertex buffer",
                    vertexBuffer.isValid()
            );

            record(
                    "Create index buffer",
                    indexBuffer.isValid()
            );

            record(
                    "Backend tracks both buffers",
                    backend.getActiveBufferCount() == 2
            );

            System.out.println();
            System.out.println("----- VERTEX LAYOUT -----");

            VertexLayout layout = new VertexLayout(
                    Arrays.asList(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X3,
                                    0
                            ),
                            new VertexAttribute(
                                    1,
                                    VertexFormat.UNORM8X4,
                                    12
                            ),
                            new VertexAttribute(
                                    2,
                                    VertexFormat.UINT8X4,
                                    16
                            )
                    ),
                    20
            );

            record(
                    "Create vertex layout",
                    layout.getAttributeCount() == 3
            );

            record(
                    "Vertex layout stride",
                    layout.getStride() == 20
            );

            record(
                    "Vertex layout attribute count",
                    layout.getAttributeCount() == 3
            );

            System.out.println();
            System.out.println("----- VERTEX ARRAY CREATION -----");

            VertexArrayDescriptor descriptor =
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            indexBuffer,
                            layout
                    );

            vertexArray = backend.createVertexArray(descriptor);

            record(
                    "Create vertex array",
                    vertexArray.isValid()
            );

            record(
                    "Backend tracks vertex array",
                    backend.getActiveVertexArrayCount() == 1
            );

            record(
                    "Vertex array retains its descriptor",
                    vertexArray.getDescriptor() == descriptor
            );

            record(
                    "Vertex array has an index buffer",
                    vertexArray.getDescriptor().hasIndexBuffer()
            );

            record(
                    "Vertex array references correct vertex buffer",
                    vertexArray.getDescriptor().getVertexBuffer()
                            == vertexBuffer
            );

            record(
                    "Vertex array references correct index buffer",
                    vertexArray.getDescriptor().getIndexBuffer()
                            == indexBuffer
            );

            System.out.println();
            System.out.println("----- BUFFER OWNERSHIP -----");

            testRejected(
                    "Cannot close referenced vertex buffer",
                    GraphicsError.INVALID_STATE,
                    vertexBuffer::close
            );

            testRejected(
                    "Cannot close referenced index buffer",
                    GraphicsError.INVALID_STATE,
                    indexBuffer::close
            );

            record(
                    "Vertex buffer remains valid after rejected close",
                    vertexBuffer.isValid()
            );

            record(
                    "Index buffer remains valid after rejected close",
                    indexBuffer.isValid()
            );

            System.out.println();
            System.out.println("----- VERTEX ARRAY DISPOSAL -----");

            vertexArray.close();

            record(
                    "Close vertex array",
                    !vertexArray.isValid()
            );

            record(
                    "Backend unregisters closed vertex array",
                    backend.getActiveVertexArrayCount() == 0
            );

            vertexArray.close();

            record(
                    "Closing vertex array twice is safe",
                    !vertexArray.isValid()
                            && backend.getActiveVertexArrayCount() == 0
            );

            System.out.println();
            System.out.println("----- BUFFER DISPOSAL AFTER VERTEX ARRAY -----");

            vertexBuffer.close();
            indexBuffer.close();

            record(
                    "Close vertex buffer after vertex array",
                    !vertexBuffer.isValid()
            );

            record(
                    "Close index buffer after vertex array",
                    !indexBuffer.isValid()
            );

            record(
                    "Backend unregisters both buffers",
                    backend.getActiveBufferCount() == 0
            );

            System.out.println();
            System.out.println("----- VERTEX ARRAY RESULTS -----");

            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (failed > 0) {
                throw new IllegalStateException(
                        "Vertex array lifecycle tests failed: "
                                + failed
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: All vertex array lifecycle tests passed."
            );

            System.out.println(
                    "======================================================"
            );

        } finally {

            if (vertexArray != null && vertexArray.isValid()) {
                vertexArray.close();
            }

            if (indexBuffer != null && indexBuffer.isValid()) {
                indexBuffer.close();
            }

            if (vertexBuffer != null && vertexBuffer.isValid()) {
                vertexBuffer.close();
            }

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void testInvalidLayouts() {

        System.out.println();
        System.out.println("----- INVALID VERTEX LAYOUTS -----");

        testRejected(
                "Reject empty vertex layout",
                GraphicsError.INVALID_ARGUMENT,
                () -> new VertexLayout(
                        java.util.Collections.emptyList(),
                        12
                )
        );

        testRejected(
                "Reject null vertex attributes",
                GraphicsError.INVALID_ARGUMENT,
                () -> new VertexLayout(null, 12)
        );

        testRejected(
                "Reject zero vertex stride",
                GraphicsError.INVALID_ARGUMENT,
                () -> new VertexLayout(
                        Arrays.asList(
                                new VertexAttribute(
                                        0,
                                        VertexFormat.FLOAT32,
                                        0
                                )
                        ),
                        0
                )
        );

        testRejected(
                "Reject negative vertex stride",
                GraphicsError.INVALID_ARGUMENT,
                () -> new VertexLayout(
                        Arrays.asList(
                                new VertexAttribute(
                                        0,
                                        VertexFormat.FLOAT32,
                                        0
                                )
                        ),
                        -1
                )
        );

        testRejected(
                "Reject duplicate attribute locations",
                GraphicsError.INVALID_ARGUMENT,
                () -> new VertexLayout(
                        Arrays.asList(
                                new VertexAttribute(
                                        0,
                                        VertexFormat.FLOAT32,
                                        0
                                ),
                                new VertexAttribute(
                                        0,
                                        VertexFormat.FLOAT32,
                                        4
                                )
                        ),
                        8
                )
        );

        testRejected(
                "Reject attribute exceeding stride",
                GraphicsError.INVALID_ARGUMENT,
                () -> new VertexLayout(
                        Arrays.asList(
                                new VertexAttribute(
                                        0,
                                        VertexFormat.FLOAT32X3,
                                        0
                                )
                        ),
                        8
                )
        );

        testRejected(
                "Reject negative attribute location",
                GraphicsError.INVALID_ARGUMENT,
                () -> new VertexAttribute(
                        -1,
                        VertexFormat.FLOAT32,
                        0
                )
        );

        testRejected(
                "Reject negative attribute offset",
                GraphicsError.INVALID_ARGUMENT,
                () -> new VertexAttribute(
                        0,
                        VertexFormat.FLOAT32,
                        -1
                )
        );
    }

    private static void testRejected(
            String name,
            GraphicsError expectedError,
            Runnable operation
    ) {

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
            boolean success
    ) {

        if (success) {
            passed++;
        } else {
            failed++;
        }

        System.out.println(
                name + " | " + (success ? "PASS" : "FAIL")
        );
    }
}
