package com.glmb.backend.lwjgl;

import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GPUBuffer;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

public final class LwjglBufferDependencyDemo {

    private LwjglBufferDependencyDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        GLMBDevice device = null;

        GPUBuffer vertexBuffer = null;
        GPUBuffer indexBuffer = null;
        VertexArray vertexArray = null;

        int[] results = new int[2];

        try {

            System.out.println();
            System.out.println(
                    "========== GLMB BUFFER DEPENDENCY TEST =========="
            );

            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            int initialBuffers =
                    backend.getActiveBufferCount();

            int initialVertexArrays =
                    backend.getActiveVertexArrayCount();

            int initialTargets =
                    backend.getActiveRenderTargetCount();

            int initialTextures =
                    backend.getActiveTextureCount();

            int initialShaders =
                    backend.getActiveShaderProgramCount();

            System.out.println();
            System.out.println("----- INITIAL RESOURCE COUNTS -----");

            printResourceCounts(backend);

            System.out.println();
            System.out.println("----- RESOURCE CREATION -----");

            vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            36,
                            BufferUsage.VERTEX
                    )
            );

            indexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            6,
                            BufferUsage.INDEX
                    )
            );

            VertexLayout layout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X3,
                                    0
                            )
                    ),
                    12
            );

            vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            indexBuffer,
                            layout
                    )
            );

            record(
                    "Vertex buffer created",
                    vertexBuffer.isValid(),
                    results
            );

            record(
                    "Index buffer created",
                    indexBuffer.isValid(),
                    results
            );

            record(
                    "Vertex array created",
                    vertexArray.isValid(),
                    results
            );

            record(
                    "Three resources registered",
                    backend.getActiveBufferCount()
                                    == initialBuffers + 2
                    && backend.getActiveVertexArrayCount()
                                    == initialVertexArrays + 1,
                    results
            );

            System.out.println();
            System.out.println(
                    "----- BUFFER DEPENDENCY PROTECTION -----"
            );

            final GPUBuffer protectedVertexBuffer =
                    vertexBuffer;

            final GPUBuffer protectedIndexBuffer =
                    indexBuffer;

            record(
                    "Closing referenced vertex buffer rejected",
                    expectError(
                            "Close referenced vertex buffer",
                            protectedVertexBuffer::close,
                            GraphicsError.INVALID_STATE
                    ),
                    results
            );

            record(
                    "Closing referenced index buffer rejected",
                    expectError(
                            "Close referenced index buffer",
                            protectedIndexBuffer::close,
                            GraphicsError.INVALID_STATE
                    ),
                    results
            );

            record(
                    "Vertex buffer remains valid",
                    vertexBuffer.isValid(),
                    results
            );

            record(
                    "Index buffer remains valid",
                    indexBuffer.isValid(),
                    results
            );

            record(
                    "Vertex array remains valid",
                    vertexArray.isValid(),
                    results
            );

            record(
                    "Both buffers remain registered",
                    backend.getActiveBufferCount()
                            == initialBuffers + 2,
                    results
            );

            System.out.println();
            System.out.println(
                    "----- DEPENDENCY RELEASE -----"
            );

            vertexArray.close();

            record(
                    "Vertex array invalid after close",
                    !vertexArray.isValid(),
                    results
            );

            record(
                    "Vertex array registry restored",
                    backend.getActiveVertexArrayCount()
                            == initialVertexArrays,
                    results
            );

            vertexBuffer.close();

            record(
                    "Vertex buffer closes after VAO release",
                    !vertexBuffer.isValid(),
                    results
            );

            indexBuffer.close();

            record(
                    "Index buffer closes after VAO release",
                    !indexBuffer.isValid(),
                    results
            );

            record(
                    "Buffer registry restored to baseline",
                    backend.getActiveBufferCount()
                            == initialBuffers,
                    results
            );

            System.out.println();
            System.out.println(
                    "----- REPEATED CLOSE -----"
            );

            boolean repeatedCloseSafe = true;

            try {

                vertexArray.close();
                vertexBuffer.close();
                indexBuffer.close();

            } catch (RuntimeException exception) {

                repeatedCloseSafe = false;

                System.out.println(
                        "Repeated close threw: "
                                + exception.getMessage()
                );
            }

            record(
                    "Repeated close of released resources is safe",
                    repeatedCloseSafe,
                    results
            );

            System.out.println();
            System.out.println(
                    "----- SHUTDOWN WITH LIVE RESOURCES -----"
            );

            GPUBuffer shutdownVertexBuffer =
                    backend.createBuffer(
                            new BufferDescriptor(
                                    36,
                                    BufferUsage.VERTEX
                            )
                    );

            GPUBuffer shutdownIndexBuffer =
                    backend.createBuffer(
                            new BufferDescriptor(
                                    6,
                                    BufferUsage.INDEX
                            )
                    );

            VertexArray shutdownVertexArray =
                    backend.createVertexArray(
                            new VertexArrayDescriptor(
                                    shutdownVertexBuffer,
                                    shutdownIndexBuffer,
                                    layout
                            )
                    );

            RenderTarget shutdownTarget =
                    backend.createRenderTarget(
                            new RenderTargetDescriptor(
                                    64,
                                    64,
                                    TextureFormat.RGBA8,
                                    false,
                                    false
                            )
                    );

            record(
                    "Live vertex array exists before shutdown",
                    shutdownVertexArray.isValid(),
                    results
            );

            record(
                    "Live buffers exist before shutdown",
                    shutdownVertexBuffer.isValid()
                            && shutdownIndexBuffer.isValid(),
                    results
            );

            record(
                    "Live render target exists before shutdown",
                    shutdownTarget.isValid(),
                    results
            );

            record(
                    "All expected resources registered before shutdown",
                    backend.getActiveBufferCount()
                                    == initialBuffers + 2
                    && backend.getActiveVertexArrayCount()
                                    == initialVertexArrays + 1
                    && backend.getActiveRenderTargetCount()
                                    == initialTargets + 1
                    && backend.getActiveTextureCount()
                                    == initialTextures,
                    results
            );

            System.out.println();
            System.out.println(
                    "Resource counts immediately before shutdown:"
            );

            printResourceCounts(backend);

            device.close();
            device = null;

            System.out.println();
            System.out.println(
                    "Backend shutdown completed."
            );

            record(
                    "Backend successfully shut down",
                    !backend.isInitialized(),
                    results
            );

            record(
                    "All GPU buffers released",
                    backend.getActiveBufferCount() == 0,
                    results
            );

            record(
                    "All vertex arrays released",
                    backend.getActiveVertexArrayCount() == 0,
                    results
            );

            record(
                    "All render targets released",
                    backend.getActiveRenderTargetCount() == 0,
                    results
            );

            record(
                    "All textures released",
                    backend.getActiveTextureCount() == 0,
                    results
            );

            record(
                    "All shader programs released",
                    backend.getActiveShaderProgramCount()
                            == initialShaders,
                    results
            );

            System.out.println();
            System.out.println(
                    "========== DEPENDENCY TEST RESULTS =========="
            );

            System.out.println(
                    "Tests passed: " + results[0]
            );

            System.out.println(
                    "Tests failed: " + results[1]
            );

            System.out.println(
                    "Tests total:  "
                            + (results[0] + results[1])
            );

            if (results[1] != 0) {

                throw new IllegalStateException(
                        "Buffer dependency verification failed."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: Buffer dependency protection, "
                            + "resource release and backend "
                            + "shutdown checks passed."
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
                (success ? "PASS: " : "FAIL: ")
                        + description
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