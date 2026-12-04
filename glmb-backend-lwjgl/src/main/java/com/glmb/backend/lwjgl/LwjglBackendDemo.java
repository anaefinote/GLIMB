
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GPUBuffer;
import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.IndexFormat;
import com.glmb.core.PrimitiveTopology;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureUsage;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

public final class LwjglBackendDemo {

    private LwjglBackendDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        try {

            device = GLMB.initialize(backend);

            System.out.println();
            System.out.println("GLMB LWJGL Backend initialized.");

            System.out.println();
            System.out.println("========== THREAD SAFETY TEST ==========");

            try {

                Thread wrongThread = new Thread(() -> {
                    try {
                        backend.createTexture(
                                new TextureDescriptor(
                                        16, 16,
                                        TextureFormat.RGBA8,
                                        TextureUsage.SAMPLED
                                )
                        );

                        throw new IllegalStateException(
                                "Wrong-thread operation was not rejected."
                        );

                    } catch (GraphicsException exception) {

                        if (exception.getError() != GraphicsError.INVALID_STATE) {
                            throw exception;
                        }

                        System.out.println("Wrong-thread operation rejected.");
                        System.out.println("Error: " + exception.getError());
                        System.out.println("Message: " + exception.getMessage());
                    }
                });

                wrongThread.start();
                wrongThread.join();

            } catch (InterruptedException exception) {

                Thread.currentThread().interrupt();

                throw new IllegalStateException(
                        "Thread safety test was interrupted.",
                        exception
                );
            }

            System.out.println(
                    "Active textures: " + backend.getActiveTextureCount()
            );

            System.out.println("========================================");

            System.out.println();
            System.out.println("========== TEXTURE USAGE TEST ==========");

            Texture sampledTexture = backend.createTexture(
                    new TextureDescriptor(
                            64, 64,
                            TextureFormat.RGBA8,
                            TextureUsage.SAMPLED
                    )
            );

            System.out.println(
                    "SAMPLED texture accepted: " + sampledTexture.isValid()
            );

            try {

                backend.createTexture(
                        new TextureDescriptor(
                                64, 64,
                                TextureFormat.RGBA8,
                                TextureUsage.RENDER_TARGET
                        )
                );

                throw new IllegalStateException(
                        "RENDER_TARGET texture usage should have been rejected."
                );

            } catch (GraphicsException exception) {

                if (exception.getError() != GraphicsError.UNSUPPORTED_FEATURE) {
                    throw exception;
                }

                System.out.println("RENDER_TARGET correctly rejected.");
                System.out.println("Error: " + exception.getError());
            }

            try {

                backend.createTexture(
                        new TextureDescriptor(
                                64, 64,
                                TextureFormat.RGBA8,
                                TextureUsage.SAMPLED_AND_RENDER_TARGET
                        )
                );

                throw new IllegalStateException(
                        "SAMPLED_AND_RENDER_TARGET usage should have been rejected."
                );

            } catch (GraphicsException exception) {

                if (exception.getError() != GraphicsError.UNSUPPORTED_FEATURE) {
                    throw exception;
                }

                System.out.println(
                        "SAMPLED_AND_RENDER_TARGET correctly rejected."
                );

                System.out.println("Error: " + exception.getError());
            }

            sampledTexture.close();

            System.out.println(
                    "Active textures after tests: "
                            + backend.getActiveTextureCount()
            );

            System.out.println("========================================");

            System.out.println();
            System.out.println("========== TEXTURE UPLOAD TEST ==========");

            Texture uploadTexture = null;

            try {

                System.out.println("Creating 2x2 RGBA8 texture...");

                uploadTexture = backend.createTexture(
                        new TextureDescriptor(
                                2,
                                2,
                                TextureFormat.RGBA8,
                                TextureUsage.SAMPLED
                        )
                );

                System.out.println(
                        "Texture valid: " + uploadTexture.isValid()
                );

                // Four RGBA pixels:
                // Red, Green, Blue, and semi-transparent White.
                byte[] rgbaPixels = {
                        (byte) 255, 0, 0, (byte) 255,
                        0, (byte) 255, 0, (byte) 255,
                        0, 0, (byte) 255, (byte) 255,
                        (byte) 255, (byte) 255, (byte) 255, (byte) 128
                };

                System.out.println("Testing direct ByteBuffer upload...");

                ByteBuffer directPixels = ByteBuffer.allocateDirect(20);

                directPixels.putInt(0x12345678);
                directPixels.put(rgbaPixels);
                directPixels.flip();
                directPixels.position(4);

                int originalPosition = directPixels.position();

                uploadTexture.upload(directPixels);

                System.out.println("Direct texture upload succeeded.");

                System.out.println(
                        "Source position preserved: "
                                + (directPixels.position() == originalPosition)
                );

                if (directPixels.position() != originalPosition) {
                    throw new IllegalStateException(
                            "Texture upload modified the direct buffer position."
                    );
                }

                System.out.println("Testing heap ByteBuffer upload...");

                ByteBuffer heapPixels = ByteBuffer.wrap(rgbaPixels);

                int originalHeapPosition = heapPixels.position();

                uploadTexture.upload(heapPixels);

                System.out.println("Heap texture upload succeeded.");

                System.out.println(
                        "Heap buffer position preserved: "
                                + (heapPixels.position() == originalHeapPosition)
                );

                if (heapPixels.position() != originalHeapPosition) {
                    throw new IllegalStateException(
                            "Texture upload modified the heap buffer position."
                    );
                }

                System.out.println(
                        "Testing incorrect texture pixel data size..."
                );

                try {

                    uploadTexture.upload(
                            ByteBuffer.allocateDirect(15)
                    );

                    throw new IllegalStateException(
                            "Incorrect texture pixel data size was not rejected."
                    );

                } catch (GraphicsException exception) {

                    if (exception.getError() != GraphicsError.INVALID_ARGUMENT) {
                        throw exception;
                    }

                    System.out.println(
                            "Incorrect pixel data size correctly rejected."
                    );

                    System.out.println(
                            "Error: " + exception.getError()
                    );
                }

                System.out.println(
                        "RGBA alpha data included: "
                                + (rgbaPixels[15] & 0xFF)
                );

            } finally {

                if (uploadTexture != null) {
                    uploadTexture.close();
                }
            }

            System.out.println(
                    "Texture valid after close: "
                            + (uploadTexture != null && uploadTexture.isValid())
            );

            System.out.println(
                    "Active textures after disposal: "
                            + backend.getActiveTextureCount()
            );

            if (backend.getActiveTextureCount() != 0) {
                throw new IllegalStateException(
                        "Texture upload test leaked a tracked texture."
                );
            }

            System.out.println("Texture upload tests completed.");
            System.out.println("=========================================");

            System.out.println();
            System.out.println("========== GPU BUFFER TEST ==========");

            GPUBuffer vertexBuffer = null;
            GPUBuffer indexBuffer = null;

            try {

                System.out.println("Creating vertex buffer...");

                vertexBuffer = backend.createBuffer(
                        new BufferDescriptor(64, BufferUsage.VERTEX)
                );

                System.out.println(
                        "Vertex buffer valid: " + vertexBuffer.isValid()
                );

                System.out.println(
                        "Vertex buffer size: "
                                + vertexBuffer.getDescriptor().getSizeInBytes()
                );

                System.out.println("Creating index buffer...");

                indexBuffer = backend.createBuffer(
                        new BufferDescriptor(32, BufferUsage.INDEX)
                );

                System.out.println(
                        "Index buffer valid: " + indexBuffer.isValid()
                );

                System.out.println(
                        "Index buffer size: "
                                + indexBuffer.getDescriptor().getSizeInBytes()
                );

                System.out.println("Uploading vertex data...");

                ByteBuffer vertexData = ByteBuffer.allocateDirect(16)
                        .order(ByteOrder.nativeOrder());

                vertexData.putFloat(0.0f);
                vertexData.putFloat(0.5f);
                vertexData.putFloat(1.0f);
                vertexData.putFloat(1.0f);
                vertexData.flip();

                int originalVertexPosition = vertexData.position();
                vertexBuffer.upload(0, vertexData);

                System.out.println("Vertex upload succeeded.");

                System.out.println(
                        "Source buffer position preserved: "
                                + (vertexData.position() == originalVertexPosition)
                );

                if (vertexData.position() != originalVertexPosition) {
                    throw new IllegalStateException(
                            "Vertex upload modified the source buffer position."
                    );
                }

                System.out.println("Uploading index data...");

                ByteBuffer indexData = ByteBuffer.allocateDirect(12)
                        .order(ByteOrder.nativeOrder());

                indexData.putInt(0);
                indexData.putInt(1);
                indexData.putInt(2);
                indexData.flip();

                int originalIndexPosition = indexData.position();
                indexBuffer.upload(0, indexData);

                System.out.println("Index upload succeeded.");

                System.out.println(
                        "Index source buffer position preserved: "
                                + (indexData.position() == originalIndexPosition)
                );

                if (indexData.position() != originalIndexPosition) {
                    throw new IllegalStateException(
                            "Index upload modified the source buffer position."
                    );
                }

                System.out.println("Testing upload bounds...");

                try {

                    vertexBuffer.upload(
                            60,
                            ByteBuffer.allocateDirect(8)
                    );

                    throw new IllegalStateException(
                            "Out-of-bounds buffer upload was not rejected."
                    );

                } catch (GraphicsException exception) {

                    if (exception.getError() != GraphicsError.INVALID_ARGUMENT) {
                        throw exception;
                    }

                    System.out.println("Out-of-bounds upload correctly rejected.");
                    System.out.println("Error: " + exception.getError());
                }

                System.out.println("Testing unsupported storage buffers...");

                try {

                    backend.createBuffer(
                            new BufferDescriptor(64, BufferUsage.STORAGE)
                    );

                    throw new IllegalStateException(
                            "Unsupported storage buffer was not rejected."
                    );

                } catch (GraphicsException exception) {

                    if (exception.getError() != GraphicsError.UNSUPPORTED_FEATURE) {
                        throw exception;
                    }

                    System.out.println("Storage buffer correctly rejected.");
                    System.out.println("Error: " + exception.getError());
                }

            } finally {

                if (vertexBuffer != null) {
                    vertexBuffer.close();
                }

                if (indexBuffer != null) {
                    indexBuffer.close();
                }
            }

            System.out.println(
                    "Vertex buffer valid after close: "
                            + (vertexBuffer != null && vertexBuffer.isValid())
            );

            System.out.println(
                    "Index buffer valid after close: "
                            + (indexBuffer != null && indexBuffer.isValid())
            );

            System.out.println(
                    "Active GPU buffers after disposal: "
                            + backend.getActiveBufferCount()
            );

            if (backend.getActiveBufferCount() != 0) {
                throw new IllegalStateException(
                        "GPU buffers were not removed from backend tracking."
                );
            }

            System.out.println("====================================");

            System.out.println();
            System.out.println("========== VERTEX ARRAY TEST ==========");

            GPUBuffer vaoVertexBuffer = null;
            GPUBuffer vaoIndexBuffer = null;
            VertexArray vertexArray = null;

            try {

                vaoVertexBuffer = backend.createBuffer(
                        new BufferDescriptor(48, BufferUsage.VERTEX)
                );

                vaoIndexBuffer = backend.createBuffer(
                        new BufferDescriptor(12, BufferUsage.INDEX)
                );

                VertexLayout vertexLayout = new VertexLayout(
                        List.of(
                                new VertexAttribute(
                                        0,
                                        VertexFormat.FLOAT32X3,
                                        0
                                ),
                                new VertexAttribute(
                                        1,
                                        VertexFormat.FLOAT32,
                                        12
                                )
                        ),
                        16
                );

                VertexArrayDescriptor vertexArrayDescriptor =
                        new VertexArrayDescriptor(
                                vaoVertexBuffer,
                                vaoIndexBuffer,
                                vertexLayout
                        );

                System.out.println("Creating vertex array...");

                vertexArray = backend.createVertexArray(
                        vertexArrayDescriptor
                );

                System.out.println(
                        "Vertex array valid: " + vertexArray.isValid()
                );

                System.out.println(
                        "Vertex array has index buffer: "
                                + vertexArray.getDescriptor().hasIndexBuffer()
                );

                System.out.println(
                        "Vertex attribute count: "
                                + vertexArray.getDescriptor()
                                        .getLayout()
                                        .getAttributeCount()
                );

                System.out.println(
                        "Active vertex arrays: "
                                + backend.getActiveVertexArrayCount()
                );

                if (!vertexArray.isValid()) {
                    throw new IllegalStateException(
                            "Vertex array was not valid after creation."
                    );
                }

                if (backend.getActiveVertexArrayCount() != 1) {
                    throw new IllegalStateException(
                            "Vertex array was not registered correctly."
                    );
                }

                System.out.println("Vertex array creation succeeded.");

            } finally {

                if (vertexArray != null) {
                    vertexArray.close();
                }

                if (vaoVertexBuffer != null) {
                    vaoVertexBuffer.close();
                }

                if (vaoIndexBuffer != null) {
                    vaoIndexBuffer.close();
                }
            }

            System.out.println(
                    "Vertex array valid after close: "
                            + (vertexArray != null && vertexArray.isValid())
            );

            System.out.println(
                    "Active vertex arrays after disposal: "
                            + backend.getActiveVertexArrayCount()
            );

            if (backend.getActiveVertexArrayCount() != 0) {
                throw new IllegalStateException(
                        "Vertex arrays were not removed from backend tracking."
                );
            }

            System.out.println("Vertex array disposal succeeded.");
            System.out.println("======================================");

            System.out.println();
            System.out.println("========== FRAMEBUFFER TEST ==========");

            RenderTarget renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            256,
                            256,
                            TextureFormat.RGBA8
                    )
            );

            System.out.println("Render target valid: " + renderTarget.isValid());

            System.out.println(
                    "Target width: " + renderTarget.getDescriptor().getWidth()
            );

            System.out.println(
                    "Target height: " + renderTarget.getDescriptor().getHeight()
            );

            System.out.println(
                    "Color texture valid: "
                            + renderTarget.getColorTexture().isValid()
            );

            System.out.println(
                    "Active render targets: "
                            + backend.getActiveRenderTargetCount()
            );

            System.out.println(
                    "Active independently tracked textures: "
                            + backend.getActiveTextureCount()
            );

            System.out.println("======================================");

            System.out.println();
            System.out.println("========== RENDER PASS TEST ==========");

            System.out.println("Beginning offscreen render pass...");

            try (RenderPass pass = renderTarget.beginPass()) {

                System.out.println("Render pass active: " + pass.isActive());
                System.out.println("Clearing target to blue...");

                pass.clear(0.0f, 0.0f, 1.0f, 1.0f);

                System.out.println("GPU clear command submitted successfully.");
                System.out.println(
                        "Render pass still active: " + pass.isActive()
                );
            }

            System.out.println("Render pass closed successfully.");
            System.out.println("======================================");

            System.out.println();
            System.out.println("========== PIXEL READBACK TEST ==========");

            int[] pixel = ((LwjglRenderTarget) renderTarget).readPixel(
                    128,
                    128
            );

            System.out.println(
                    "Center pixel RGBA: "
                            + pixel[0] + ", "
                            + pixel[1] + ", "
                            + pixel[2] + ", "
                            + pixel[3]
            );

            boolean blueVerified =
                    pixel[0] == 0
                    && pixel[1] == 0
                    && pixel[2] == 255
                    && pixel[3] == 255;

            System.out.println(
                    "Expected blue pixel verified: " + blueVerified
            );

            if (!blueVerified) {
                throw new IllegalStateException(
                        "GPU pixel readback did not match the expected blue color."
                );
            }

            System.out.println("========================================");

            System.out.println();
            System.out.println("========== SHADER COMPILATION TEST ==========");

            String vertexShaderSource = """
                    #version 330 core

                    layout(location = 0) in vec3 position;

                    void main() {
                        gl_Position = vec4(position, 1.0);
                    }
                    """;

            String fragmentShaderSource = """
                    #version 330 core

                    out vec4 fragmentColor;

                    void main() {
                        fragmentColor = vec4(1.0, 0.0, 0.0, 1.0);
                    }
                    """;

            ShaderProgramDescriptor shaderDescriptor =
                    new ShaderProgramDescriptor(
                            vertexShaderSource,
                            fragmentShaderSource
                    );

            System.out.println("Creating vertex and fragment shader program...");

            ShaderProgram shaderProgram =
                    backend.createShaderProgram(shaderDescriptor);

            System.out.println(
                    "Shader program valid: " + shaderProgram.isValid()
            );

            System.out.println(
                    "Active shader programs: "
                            + backend.getActiveShaderProgramCount()
            );

            if (!shaderProgram.isValid()) {
                throw new IllegalStateException(
                        "Shader program was not valid after creation."
                );
            }

            System.out.println(
                    "Vertex shader compilation and fragment shader compilation succeeded."
            );

            System.out.println("Shader program linking succeeded.");
            System.out.println("=============================================");

            System.out.println();
            System.out.println("========== TRIANGLE RENDERING TEST ==========");

            GPUBuffer triangleVertexBuffer = null;
            VertexArray triangleVertexArray = null;

            try {

                System.out.println("Creating triangle vertex buffer...");

                triangleVertexBuffer = backend.createBuffer(
                        new BufferDescriptor(36, BufferUsage.VERTEX)
                );

                ByteBuffer triangleVertices = ByteBuffer.allocateDirect(36)
                        .order(ByteOrder.nativeOrder());

                // First vertex: bottom-left
                triangleVertices.putFloat(-0.8f);
                triangleVertices.putFloat(-0.8f);
                triangleVertices.putFloat(0.0f);

                // Second vertex: bottom-right
                triangleVertices.putFloat(0.8f);
                triangleVertices.putFloat(-0.8f);
                triangleVertices.putFloat(0.0f);

                // Third vertex: top-center
                triangleVertices.putFloat(0.0f);
                triangleVertices.putFloat(0.8f);
                triangleVertices.putFloat(0.0f);

                triangleVertices.flip();

                triangleVertexBuffer.upload(0, triangleVertices);

                System.out.println("Triangle vertex data uploaded.");

                VertexLayout triangleLayout = new VertexLayout(
                        List.of(
                                new VertexAttribute(
                                        0,
                                        VertexFormat.FLOAT32X3,
                                        0
                                )
                        ),
                        12
                );

                triangleVertexArray = backend.createVertexArray(
                        new VertexArrayDescriptor(
                                triangleVertexBuffer,
                                null,
                                triangleLayout
                        )
                );

                System.out.println(
                        "Triangle vertex array valid: "
                                + triangleVertexArray.isValid()
                );

                System.out.println("Binding triangle shader...");

                shaderProgram.bind();

                try (RenderPass pass = renderTarget.beginPass()) {

                    System.out.println("Clearing framebuffer to black...");

                    pass.clear(0.0f, 0.0f, 0.0f, 1.0f);

                    System.out.println("Submitting triangle draw command...");

                    pass.draw(
                            triangleVertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            3
                    );

                    System.out.println("Triangle draw command submitted.");
                }

                shaderProgram.unbind();

                System.out.println("Shader unbound.");

                int[] trianglePixel =
                        ((LwjglRenderTarget) renderTarget).readPixel(128, 128);

                System.out.println(
                        "Triangle center pixel RGBA: "
                                + trianglePixel[0] + ", "
                                + trianglePixel[1] + ", "
                                + trianglePixel[2] + ", "
                                + trianglePixel[3]
                );

                boolean triangleVerified =
                        trianglePixel[0] == 255
                        && trianglePixel[1] == 0
                        && trianglePixel[2] == 0
                        && trianglePixel[3] == 255;

                System.out.println(
                        "Red triangle pixel verified: " + triangleVerified
                );

                if (!triangleVerified) {
                    throw new IllegalStateException(
                            "Triangle rendering did not produce the expected red pixel."
                    );
                }

                System.out.println("Actual triangle rendering succeeded.");

            } finally {

                if (triangleVertexArray != null) {
                    triangleVertexArray.close();
                }

                if (triangleVertexBuffer != null) {
                    triangleVertexBuffer.close();
                }
            }

            System.out.println("==============================================");

            System.out.println();
            System.out.println("========== INDEXED TRIANGLE RENDERING TEST ==========");

            GPUBuffer indexedVertexBuffer = null;
            GPUBuffer indexedIndexBuffer = null;
            VertexArray indexedVertexArray = null;

            try {

                System.out.println("Creating indexed triangle vertex buffer...");

                indexedVertexBuffer = backend.createBuffer(
                        new BufferDescriptor(36, BufferUsage.VERTEX)
                );

                ByteBuffer indexedVertices = ByteBuffer.allocateDirect(36)
                        .order(ByteOrder.nativeOrder());

                // First vertex: bottom-left
                indexedVertices.putFloat(-0.8f);
                indexedVertices.putFloat(-0.8f);
                indexedVertices.putFloat(0.0f);

                // Second vertex: bottom-right
                indexedVertices.putFloat(0.8f);
                indexedVertices.putFloat(-0.8f);
                indexedVertices.putFloat(0.0f);

                // Third vertex: top-center
                indexedVertices.putFloat(0.0f);
                indexedVertices.putFloat(0.8f);
                indexedVertices.putFloat(0.0f);

                indexedVertices.flip();

                indexedVertexBuffer.upload(0, indexedVertices);

                System.out.println("Indexed triangle vertex data uploaded.");

                System.out.println("Creating triangle index buffer...");

                indexedIndexBuffer = backend.createBuffer(
                        new BufferDescriptor(6, BufferUsage.INDEX)
                );

                ByteBuffer indices = ByteBuffer.allocateDirect(6)
                        .order(ByteOrder.nativeOrder());

                indices.putShort((short) 0);
                indices.putShort((short) 1);
                indices.putShort((short) 2);
                indices.flip();

                indexedIndexBuffer.upload(0, indices);

                System.out.println("Triangle index data uploaded.");
                System.out.println("Index format: UINT16");
                System.out.println("Index count: 3");

                VertexLayout indexedLayout = new VertexLayout(
                        List.of(
                                new VertexAttribute(
                                        0,
                                        VertexFormat.FLOAT32X3,
                                        0
                                )
                        ),
                        12
                );

                indexedVertexArray = backend.createVertexArray(
                        new VertexArrayDescriptor(
                                indexedVertexBuffer,
                                indexedIndexBuffer,
                                indexedLayout
                        )
                );

                System.out.println(
                        "Indexed vertex array valid: "
                                + indexedVertexArray.isValid()
                );

                System.out.println(
                        "Indexed vertex array has index buffer: "
                                + indexedVertexArray.getDescriptor()
                                        .hasIndexBuffer()
                );

                System.out.println("Binding triangle shader...");

                shaderProgram.bind();

                try (RenderPass pass = renderTarget.beginPass()) {

                    System.out.println("Clearing framebuffer to black...");

                    pass.clear(0.0f, 0.0f, 0.0f, 1.0f);

                    System.out.println("Submitting indexed triangle draw command...");

                    pass.drawIndexed(
                            indexedVertexArray,
                            PrimitiveTopology.TRIANGLES,
                            IndexFormat.UINT16,
                            0,
                            3
                    );

                    System.out.println("Indexed triangle draw command submitted.");
                }

                shaderProgram.unbind();

                System.out.println("Shader unbound.");

                int[] indexedPixel =
                        ((LwjglRenderTarget) renderTarget).readPixel(128, 128);

                System.out.println(
                        "Indexed triangle center pixel RGBA: "
                                + indexedPixel[0] + ", "
                                + indexedPixel[1] + ", "
                                + indexedPixel[2] + ", "
                                + indexedPixel[3]
                );

                boolean indexedTriangleVerified =
                        indexedPixel[0] == 255
                        && indexedPixel[1] == 0
                        && indexedPixel[2] == 0
                        && indexedPixel[3] == 255;

                System.out.println(
                        "Red indexed triangle pixel verified: "
                                + indexedTriangleVerified
                );

                if (!indexedTriangleVerified) {
                    throw new IllegalStateException(
                            "Indexed triangle rendering did not produce the expected red pixel."
                    );
                }

                System.out.println("Actual indexed triangle rendering succeeded.");

            } finally {

                if (indexedVertexArray != null) {
                    indexedVertexArray.close();
                }

                if (indexedIndexBuffer != null) {
                    indexedIndexBuffer.close();
                }

                if (indexedVertexBuffer != null) {
                    indexedVertexBuffer.close();
                }
            }

            System.out.println("=====================================================");

            System.out.println();
            System.out.println("========== PER-VERTEX COLOR INTERPOLATION TEST ==========");

            ShaderProgram colorShader = null;
            GPUBuffer colorVertexBuffer = null;
            GPUBuffer colorIndexBuffer = null;
            VertexArray colorVertexArray = null;

            try {

                String colorVertexShaderSource = """
                        #version 330 core

                        layout(location = 0) in vec3 position;
                        layout(location = 1) in vec3 vertexColor;

                        out vec3 interpolatedColor;

                        void main() {
                            gl_Position = vec4(position, 1.0);
                            interpolatedColor = vertexColor;
                        }
                        """;

                String colorFragmentShaderSource = """
                        #version 330 core

                        in vec3 interpolatedColor;

                        out vec4 fragmentColor;

                        void main() {
                            fragmentColor = vec4(interpolatedColor, 1.0);
                        }
                        """;

                System.out.println("Creating RGB interpolation shader...");

                colorShader = backend.createShaderProgram(
                        new ShaderProgramDescriptor(
                                colorVertexShaderSource,
                                colorFragmentShaderSource
                        )
                );

                System.out.println(
                        "Color shader valid: " + colorShader.isValid()
                );

                System.out.println("Creating interleaved vertex buffer...");

                colorVertexBuffer = backend.createBuffer(
                        new BufferDescriptor(72, BufferUsage.VERTEX)
                );

                ByteBuffer colorVertices = ByteBuffer.allocateDirect(72)
                        .order(ByteOrder.nativeOrder());

                // Bottom-left vertex: RED
                colorVertices.putFloat(-0.8f);
                colorVertices.putFloat(-0.8f);
                colorVertices.putFloat(0.0f);

                colorVertices.putFloat(1.0f);
                colorVertices.putFloat(0.0f);
                colorVertices.putFloat(0.0f);

                // Bottom-right vertex: GREEN
                colorVertices.putFloat(0.8f);
                colorVertices.putFloat(-0.8f);
                colorVertices.putFloat(0.0f);

                colorVertices.putFloat(0.0f);
                colorVertices.putFloat(1.0f);
                colorVertices.putFloat(0.0f);

                // Top-center vertex: BLUE
                colorVertices.putFloat(0.0f);
                colorVertices.putFloat(0.8f);
                colorVertices.putFloat(0.0f);

                colorVertices.putFloat(0.0f);
                colorVertices.putFloat(0.0f);
                colorVertices.putFloat(1.0f);

                colorVertices.flip();

                colorVertexBuffer.upload(0, colorVertices);

                System.out.println("Interleaved vertex data uploaded.");

                System.out.println("Creating index buffer...");

                colorIndexBuffer = backend.createBuffer(
                        new BufferDescriptor(6, BufferUsage.INDEX)
                );

                ByteBuffer colorIndices = ByteBuffer.allocateDirect(6)
                        .order(ByteOrder.nativeOrder());

                colorIndices.putShort((short) 0);
                colorIndices.putShort((short) 1);
                colorIndices.putShort((short) 2);
                colorIndices.flip();

                colorIndexBuffer.upload(0, colorIndices);

                System.out.println("RGB triangle indices uploaded.");

                VertexLayout colorLayout = new VertexLayout(
                        List.of(
                                new VertexAttribute(
                                        0,
                                        VertexFormat.FLOAT32X3,
                                        0
                                ),
                                new VertexAttribute(
                                        1,
                                        VertexFormat.FLOAT32X3,
                                        12
                                )
                        ),
                        24
                );

                System.out.println(
                        "Vertex attribute count: "
                                + colorLayout.getAttributeCount()
                );

                colorVertexArray = backend.createVertexArray(
                        new VertexArrayDescriptor(
                                colorVertexBuffer,
                                colorIndexBuffer,
                                colorLayout
                        )
                );

                System.out.println(
                        "RGB vertex array valid: "
                                + colorVertexArray.isValid()
                );

                System.out.println("Binding RGB interpolation shader...");

                colorShader.bind();

                try (RenderPass pass = renderTarget.beginPass()) {

                    System.out.println("Clearing framebuffer to black...");

                    pass.clear(0.0f, 0.0f, 0.0f, 1.0f);

                    System.out.println(
                            "Submitting indexed RGB triangle draw..."
                    );

                    pass.drawIndexed(
                            colorVertexArray,
                            PrimitiveTopology.TRIANGLES,
                            IndexFormat.UINT16,
                            0,
                            3
                    );

                    System.out.println("RGB triangle draw submitted.");
                }

                colorShader.unbind();

                System.out.println("RGB shader unbound.");

                int[] rgbPixel =
                        ((LwjglRenderTarget) renderTarget).readPixel(
                                128,
                                128
                        );

                System.out.println(
                        "RGB triangle center pixel RGBA: "
                                + rgbPixel[0] + ", "
                                + rgbPixel[1] + ", "
                                + rgbPixel[2] + ", "
                                + rgbPixel[3]
                );

                boolean interpolationVerified =
                        rgbPixel[0] > 0
                        && rgbPixel[1] > 0
                        && rgbPixel[2] > 0
                        && rgbPixel[3] == 255;

                System.out.println(
                        "RGB color interpolation verified: "
                                + interpolationVerified
                );

                if (!interpolationVerified) {
                    throw new IllegalStateException(
                            "RGB vertex color interpolation did not produce "
                                    + "the expected mixed center pixel."
                    );
                }

                System.out.println(
                        "Actual per-vertex color interpolation succeeded."
                );

            } finally {

                if (colorVertexArray != null) {
                    colorVertexArray.close();
                }

                if (colorIndexBuffer != null) {
                    colorIndexBuffer.close();
                }

                if (colorVertexBuffer != null) {
                    colorVertexBuffer.close();
                }

                if (colorShader != null) {
                    colorShader.close();
                }
            }

            System.out.println(
                    "========================================================"
            );

            System.out.println();
            System.out.println("========== TEXTURED TRIANGLE TEST ==========");

            ShaderProgram textureShader = null;
            Texture sampledRenderTexture = null;
            GPUBuffer texturedVertexBuffer = null;
            VertexArray texturedVertexArray = null;

            try {

                String textureVertexShaderSource = """
                        #version 330 core

                        layout(location = 0) in vec3 position;
                        layout(location = 1) in vec2 textureCoordinate;

                        out vec2 interpolatedUV;

                        void main() {
                            gl_Position = vec4(position, 1.0);
                            interpolatedUV = textureCoordinate;
                        }
                        """;

                String textureFragmentShaderSource = """
                        #version 330 core

                        in vec2 interpolatedUV;

                        uniform sampler2D uTexture;

                        out vec4 fragmentColor;

                        void main() {
                            fragmentColor = texture(
                                    uTexture,
                                    interpolatedUV
                            );
                        }
                        """;

                System.out.println("Creating texture sampling shader...");

                textureShader = backend.createShaderProgram(
                        new ShaderProgramDescriptor(
                                textureVertexShaderSource,
                                textureFragmentShaderSource
                        )
                );

                System.out.println(
                        "Texture shader valid: " + textureShader.isValid()
                );

                System.out.println("Creating 1x1 RGBA8 sampled texture...");

                sampledRenderTexture = backend.createTexture(
                        new TextureDescriptor(
                                1,
                                1,
                                TextureFormat.RGBA8,
                                TextureUsage.SAMPLED
                        )
                );

                ByteBuffer texturePixel = ByteBuffer.allocateDirect(4);

                texturePixel.put((byte) 32);
                texturePixel.put((byte) 192);
                texturePixel.put((byte) 64);
                texturePixel.put((byte) 255);

                texturePixel.flip();

                sampledRenderTexture.upload(texturePixel);

                System.out.println("Texture pixel uploaded successfully.");
                System.out.println("Expected sampled RGBA: 32, 192, 64, 255");

                System.out.println("Creating textured triangle vertex buffer...");

                texturedVertexBuffer = backend.createBuffer(
                        new BufferDescriptor(60, BufferUsage.VERTEX)
                );

                ByteBuffer texturedVertices =
                        ByteBuffer.allocateDirect(60)
                                .order(ByteOrder.nativeOrder());

                // Bottom-left vertex.
                texturedVertices.putFloat(-0.8f);
                texturedVertices.putFloat(-0.8f);
                texturedVertices.putFloat(0.0f);
                texturedVertices.putFloat(0.0f);
                texturedVertices.putFloat(0.0f);

                // Bottom-right vertex.
                texturedVertices.putFloat(0.8f);
                texturedVertices.putFloat(-0.8f);
                texturedVertices.putFloat(0.0f);
                texturedVertices.putFloat(1.0f);
                texturedVertices.putFloat(0.0f);

                // Top-center vertex.
                texturedVertices.putFloat(0.0f);
                texturedVertices.putFloat(0.8f);
                texturedVertices.putFloat(0.0f);
                texturedVertices.putFloat(0.5f);
                texturedVertices.putFloat(1.0f);

                texturedVertices.flip();

                texturedVertexBuffer.upload(0, texturedVertices);

                System.out.println("Textured triangle vertex data uploaded.");

                VertexLayout texturedLayout = new VertexLayout(
                        List.of(
                                new VertexAttribute(
                                        0,
                                        VertexFormat.FLOAT32X3,
                                        0
                                ),
                                new VertexAttribute(
                                        1,
                                        VertexFormat.FLOAT32X2,
                                        12
                                )
                        ),
                        20
                );

                texturedVertexArray = backend.createVertexArray(
                        new VertexArrayDescriptor(
                                texturedVertexBuffer,
                                null,
                                texturedLayout
                        )
                );

                System.out.println(
                        "Textured vertex array valid: "
                                + texturedVertexArray.isValid()
                );

                System.out.println("Binding texture shader...");

                textureShader.bind();

                System.out.println("Binding sampled texture to unit 0...");

                textureShader.setTexture(
                        "uTexture",
                        0,
                        sampledRenderTexture
                );

                System.out.println("Shader texture binding succeeded.");

                try (RenderPass pass = renderTarget.beginPass()) {

                    System.out.println("Clearing framebuffer to black...");

                    pass.clear(0.0f, 0.0f, 0.0f, 1.0f);

                    System.out.println("Drawing textured triangle...");

                    pass.draw(
                            texturedVertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            3
                    );

                    System.out.println("Textured triangle draw submitted.");
                }

                textureShader.unbind();

                System.out.println("Texture shader unbound.");

                int[] texturedPixel =
                        ((LwjglRenderTarget) renderTarget).readPixel(
                                128,
                                128
                        );

                System.out.println(
                        "Textured triangle center pixel RGBA: "
                                + texturedPixel[0] + ", "
                                + texturedPixel[1] + ", "
                                + texturedPixel[2] + ", "
                                + texturedPixel[3]
                );

                boolean texturedTriangleVerified =
                        texturedPixel[0] == 32
                        && texturedPixel[1] == 192
                        && texturedPixel[2] == 64
                        && texturedPixel[3] == 255;

                System.out.println(
                        "Sampled texture color verified: "
                                + texturedTriangleVerified
                );

                if (!texturedTriangleVerified) {
                    throw new IllegalStateException(
                            "Textured triangle did not produce the expected "
                                    + "sampled texture color."
                    );
                }

                System.out.println(
                        "Actual GPU texture sampling and rendering succeeded."
                );

            } finally {

                if (texturedVertexArray != null) {
                    texturedVertexArray.close();
                }

                if (texturedVertexBuffer != null) {
                    texturedVertexBuffer.close();
                }

                if (textureShader != null) {
                    textureShader.close();
                }

                if (sampledRenderTexture != null) {
                    sampledRenderTexture.close();
                }
            }

            System.out.println(
                    "Active textures after textured triangle test: "
                            + backend.getActiveTextureCount()
            );

            System.out.println(
                    "Active shader programs after textured triangle test: "
                            + backend.getActiveShaderProgramCount()
            );

            System.out.println(
                    "Active GPU buffers after textured triangle test: "
                            + backend.getActiveBufferCount()
            );

            System.out.println(
                    "Active vertex arrays after textured triangle test: "
                            + backend.getActiveVertexArrayCount()
            );

            if (backend.getActiveTextureCount() != 0
                    || backend.getActiveShaderProgramCount() != 1
                    || backend.getActiveBufferCount() != 0
                    || backend.getActiveVertexArrayCount() != 0) {

                throw new IllegalStateException(
                        "Textured triangle test leaked one or more GPU resources."
                );
            }

            System.out.println("Textured triangle test cleanup succeeded.");
            System.out.println("=============================================");

            System.out.println();
            System.out.println("========== SHADER BINDING TEST ==========");

            shaderProgram.bind();
            System.out.println("First shader bound successfully.");

            ShaderProgram secondShader =
                    backend.createShaderProgram(shaderDescriptor);

            secondShader.bind();

            System.out.println("Second shader bound successfully.");
            System.out.println(
                    "Second shader replaced the previously bound shader."
            );

            try {

                shaderProgram.unbind();

                throw new IllegalStateException(
                        "An inactive shader incorrectly unbound another shader."
                );

            } catch (GraphicsException exception) {

                if (exception.getError() != GraphicsError.INVALID_STATE) {
                    throw exception;
                }

                System.out.println(
                        "Inactive shader correctly rejected unbind."
                );

                System.out.println("Error: " + exception.getError());
            }

            secondShader.unbind();
            System.out.println("Active shader unbound successfully.");

            try {

                secondShader.unbind();

                throw new IllegalStateException(
                        "An already-unbound shader was allowed to unbind again."
                );

            } catch (GraphicsException exception) {

                if (exception.getError() != GraphicsError.INVALID_STATE) {
                    throw exception;
                }

                System.out.println("Repeated unbind correctly rejected.");
                System.out.println("Error: " + exception.getError());
            }

            System.out.println("=========================================");

            System.out.println();
            System.out.println("========== SHADER DISPOSAL TEST ==========");

            shaderProgram.close();
            secondShader.close();

            System.out.println(
                    "First shader valid after close: " + shaderProgram.isValid()
            );

            System.out.println(
                    "Second shader valid after close: " + secondShader.isValid()
            );

            System.out.println(
                    "Active shader programs after disposal: "
                            + backend.getActiveShaderProgramCount()
            );

            if (backend.getActiveShaderProgramCount() != 0) {
                throw new IllegalStateException(
                        "Shader programs were not removed from backend tracking."
                );
            }

            System.out.println("==========================================");

            System.out.println();
            System.out.println("========== RENDER TARGET DISPOSAL TEST ==========");

            renderTarget.close();

            System.out.println(
                    "Render target valid after close: " + renderTarget.isValid()
            );

            System.out.println(
                    "Active render targets after close: "
                            + backend.getActiveRenderTargetCount()
            );

            System.out.println("===============================================");

            System.out.println();
            System.out.println("========== SHUTDOWN CLEANUP TEST ==========");

            RenderTarget shutdownTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            128,
                            128,
                            TextureFormat.RGBA8
                    )
            );

            ShaderProgram shutdownShader =
                    backend.createShaderProgram(shaderDescriptor);

            GPUBuffer shutdownBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            128,
                            BufferUsage.VERTEX
                    )
            );

            VertexLayout shutdownLayout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X3,
                                    0
                            )
                    ),
                    12
            );

            VertexArray shutdownVertexArray =
                    backend.createVertexArray(
                            new VertexArrayDescriptor(
                                    shutdownBuffer,
                                    null,
                                    shutdownLayout
                            )
                    );

            System.out.println(
                    "Target valid before shutdown: " + shutdownTarget.isValid()
            );

            System.out.println(
                    "Active render targets before shutdown: "
                            + backend.getActiveRenderTargetCount()
            );

            System.out.println(
                    "Active textures before shutdown: "
                            + backend.getActiveTextureCount()
            );

            System.out.println(
                    "Active shader programs before shutdown: "
                            + backend.getActiveShaderProgramCount()
            );

            System.out.println(
                    "Shutdown buffer valid before shutdown: "
                            + shutdownBuffer.isValid()
            );

            System.out.println(
                    "Active GPU buffers before shutdown: "
                            + backend.getActiveBufferCount()
            );

            System.out.println(
                    "Shutdown vertex array valid before shutdown: "
                            + shutdownVertexArray.isValid()
            );

            System.out.println(
                    "Active vertex arrays before shutdown: "
                            + backend.getActiveVertexArrayCount()
            );

            System.out.println("============================================");

            device.close();
            device = null;

            System.out.println();
            System.out.println("========== POST-SHUTDOWN CHECK ==========");

            System.out.println(
                    "Shutdown target valid: " + shutdownTarget.isValid()
            );

            System.out.println(
                    "Shutdown shader valid: " + shutdownShader.isValid()
            );

            System.out.println(
                    "Shutdown buffer valid: " + shutdownBuffer.isValid()
            );

            System.out.println(
                    "Shutdown vertex array valid: "
                            + shutdownVertexArray.isValid()
            );

            System.out.println(
                    "Remaining render targets: "
                            + backend.getActiveRenderTargetCount()
            );

            System.out.println(
                    "Remaining textures: "
                            + backend.getActiveTextureCount()
            );

            System.out.println(
                    "Remaining shader programs: "
                            + backend.getActiveShaderProgramCount()
            );

            System.out.println(
                    "Remaining GPU buffers: "
                            + backend.getActiveBufferCount()
            );

            System.out.println(
                    "Remaining vertex arrays: "
                            + backend.getActiveVertexArrayCount()
            );

            System.out.println("========================================");

            if (shutdownTarget.isValid()
                    || shutdownShader.isValid()
                    || shutdownBuffer.isValid()
                    || shutdownVertexArray.isValid()
                    || backend.getActiveRenderTargetCount() != 0
                    || backend.getActiveTextureCount() != 0
                    || backend.getActiveShaderProgramCount() != 0
                    || backend.getActiveBufferCount() != 0
                    || backend.getActiveVertexArrayCount() != 0) {

                throw new IllegalStateException(
                        "One or more GPU resources survived backend shutdown."
                );
            }

            System.out.println();
            System.out.println("GLMB demo finished successfully.");

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }
}
