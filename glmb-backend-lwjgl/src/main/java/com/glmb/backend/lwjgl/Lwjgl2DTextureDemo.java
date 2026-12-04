
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GPUBuffer;
import com.glmb.core.PrimitiveTopology;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFilter;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureSamplerDescriptor;
import com.glmb.core.TextureUsage;
import com.glmb.core.TextureWrap;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;

public final class Lwjgl2DTextureDemo {

    private static final int WIDTH = 1000;
    private static final int HEIGHT = 700;

    private static final int IMAGE_WIDTH = 256;
    private static final int IMAGE_HEIGHT = 192;

    private static final int VERTEX_COUNT = 12;
    private static final int FLOATS_PER_VERTEX = 8;
    private static final int VERTEX_STRIDE =
            FLOATS_PER_VERTEX * Float.BYTES;

    private Lwjgl2DTextureDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        try {

            device = GLMB.initialize(backend);

            String vertexShaderSource = """
                    #version 330 core

                    layout(location = 0) in vec2 aPosition;
                    layout(location = 1) in vec2 aTexCoord;
                    layout(location = 2) in vec4 aTint;

                    out vec2 vTexCoord;
                    out vec4 vTint;

                    void main() {
                        gl_Position = vec4(aPosition, 0.0, 1.0);
                        vTexCoord = aTexCoord;
                        vTint = aTint;
                    }
                    """;

            String fragmentShaderSource = """
                    #version 330 core

                    in vec2 vTexCoord;
                    in vec4 vTint;

                    uniform sampler2D uTexture;

                    out vec4 fragmentColor;

                    void main() {
                        vec4 sampled = texture(uTexture, vTexCoord);
                        fragmentColor = sampled * vTint;
                    }
                    """;

            ShaderProgram shader = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            vertexShaderSource,
                            fragmentShaderSource
                    )
            );

            Texture texture = backend.createTexture(
                    new TextureDescriptor(
                            IMAGE_WIDTH,
                            IMAGE_HEIGHT,
                            TextureFormat.RGBA8,
                            TextureUsage.SAMPLED
                    )
            );

            texture.upload(createImageData());

            texture.setSampler(
                    new TextureSamplerDescriptor(
                            TextureFilter.LINEAR,
                            TextureFilter.LINEAR,
                            TextureWrap.CLAMP_TO_EDGE,
                            TextureWrap.CLAMP_TO_EDGE
                    )
            );

            GPUBuffer vertexBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            VERTEX_COUNT
                                    * VERTEX_STRIDE,
                            BufferUsage.VERTEX
                    )
            );

            VertexLayout layout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X2,
                                    0
                            ),
                            new VertexAttribute(
                                    1,
                                    VertexFormat.FLOAT32X2,
                                    2 * Float.BYTES
                            ),
                            new VertexAttribute(
                                    2,
                                    VertexFormat.FLOAT32X4,
                                    4 * Float.BYTES
                            )
                    ),
                    VERTEX_STRIDE
            );

            VertexArray vertexArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            vertexBuffer,
                            null,
                            layout
                    )
            );

            RenderTarget renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8
                    )
            );

            ByteBuffer vertexData = ByteBuffer.allocateDirect(
                    VERTEX_COUNT * VERTEX_STRIDE
            ).order(ByteOrder.nativeOrder());

            buildGeometry(vertexData);
            vertexBuffer.upload(0, vertexData);

            long window = backend.getWindowHandle();

            System.out.println();
            System.out.println("========== GLMB GPU TEXTURE TEST ==========");
            System.out.println("Backend: " + backend.getName());
            System.out.println("GPU: " + backend.getGpuRenderer());
            System.out.println("OpenGL: " + backend.getOpenGLVersion());
            System.out.println("Shader: " + shader.isValid());
            System.out.println("GPU texture: " + texture.isValid());
            System.out.println("Texture format: RGBA8");
            System.out.println("Texture size: "
                    + IMAGE_WIDTH + " x " + IMAGE_HEIGHT);
            System.out.println("Texture filtering: LINEAR");
            System.out.println("Texture wrapping: CLAMP_TO_EDGE");
            System.out.println("Vertex buffer: " + vertexBuffer.isValid());
            System.out.println("Vertex array: " + vertexArray.isValid());
            System.out.println("Render target: " + renderTarget.isValid());
            System.out.println("Vertices: " + VERTEX_COUNT);
            System.out.println("Draw calls per frame: 1");
            System.out.println();
            System.out.println("Two GPU-textured rectangles are running.");
            System.out.println("Close the window to stop.");
            System.out.println("============================================");

            run(
                    window,
                    renderTarget,
                    shader,
                    texture,
                    vertexArray
            );

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static ByteBuffer createImageData() {

        ByteBuffer pixels = ByteBuffer.allocateDirect(
                IMAGE_WIDTH * IMAGE_HEIGHT * 4
        );

        for (int y = 0; y < IMAGE_HEIGHT; y++) {

            for (int x = 0; x < IMAGE_WIDTH; x++) {

                float u = x / (float) (IMAGE_WIDTH - 1);
                float v = y / (float) (IMAGE_HEIGHT - 1);

                int red = (int) (25 + 35 * u);
                int green = (int) (55 + 100 * v);
                int blue = (int) (105 + 105 * (1.0f - u));

                boolean grid =
                        x % 32 < 2 || y % 32 < 2;

                boolean border =
                        x < 5
                                || y < 5
                                || x >= IMAGE_WIDTH - 5
                                || y >= IMAGE_HEIGHT - 5;

                if (grid) {
                    red += 25;
                    green += 30;
                    blue += 35;
                }

                if (border) {
                    red = 80;
                    green = 210;
                    blue = 245;
                }

                int centerX = IMAGE_WIDTH / 2;
                int centerY = IMAGE_HEIGHT / 2;

                int dx = x - centerX;
                int dy = y - centerY;

                if (dx * dx + dy * dy < 22 * 22) {
                    red = 35;
                    green = 225;
                    blue = 245;
                }

                pixels.put((byte) clamp(red));
                pixels.put((byte) clamp(green));
                pixels.put((byte) clamp(blue));
                pixels.put((byte) 255);
            }
        }

        pixels.flip();

        return pixels;
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private static void buildGeometry(ByteBuffer data) {

        data.clear();

        // Main preview rectangle.

        putVertex(data, -0.82f, -0.68f, 0.0f, 0.0f,
                1.0f, 1.0f, 1.0f, 1.0f);

        putVertex(data, 0.32f, -0.68f, 1.0f, 0.0f,
                1.0f, 1.0f, 1.0f, 1.0f);

        putVertex(data, 0.32f, 0.68f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f, 1.0f);

        putVertex(data, -0.82f, -0.68f, 0.0f, 0.0f,
                1.0f, 1.0f, 1.0f, 1.0f);

        putVertex(data, 0.32f, 0.68f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f, 1.0f);

        putVertex(data, -0.82f, 0.68f, 0.0f, 1.0f,
                1.0f, 1.0f, 1.0f, 1.0f);

        // Smaller tinted preview of the same GPU texture.

        putVertex(data, 0.48f, 0.05f, 0.0f, 0.0f,
                0.65f, 0.95f, 1.0f, 1.0f);

        putVertex(data, 0.88f, 0.05f, 1.0f, 0.0f,
                0.65f, 0.95f, 1.0f, 1.0f);

        putVertex(data, 0.88f, 0.55f, 1.0f, 1.0f,
                0.65f, 0.95f, 1.0f, 1.0f);

        putVertex(data, 0.48f, 0.05f, 0.0f, 0.0f,
                0.65f, 0.95f, 1.0f, 1.0f);

        putVertex(data, 0.88f, 0.55f, 1.0f, 1.0f,
                0.65f, 0.95f, 1.0f, 1.0f);

        putVertex(data, 0.48f, 0.55f, 0.0f, 1.0f,
                0.65f, 0.95f, 1.0f, 1.0f);

        data.flip();
    }

    private static void putVertex(
            ByteBuffer data,
            float x,
            float y,
            float u,
            float v,
            float r,
            float g,
            float b,
            float a) {

        data.putFloat(x);
        data.putFloat(y);
        data.putFloat(u);
        data.putFloat(v);
        data.putFloat(r);
        data.putFloat(g);
        data.putFloat(b);
        data.putFloat(a);
    }

    private static void run(
            long window,
            RenderTarget renderTarget,
            ShaderProgram shader,
            Texture texture,
            VertexArray vertexArray) {

        while (!GLFW.glfwWindowShouldClose(window)) {

            GLFW.glfwPollEvents();

            shader.bind();

            try {

                shader.setTexture("uTexture", 0, texture);

                try (RenderPass pass = renderTarget.beginPass()) {

                    pass.clear(
                            0.025f,
                            0.035f,
                            0.075f,
                            1.0f
                    );

                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            0,
                            VERTEX_COUNT
                    );
                }

            } finally {

                shader.unbind();
            }

            present(
                    window,
                    (LwjglRenderTarget) renderTarget
            );

            GLFW.glfwSwapBuffers(window);
        }
    }

    private static void present(
            long window,
            LwjglRenderTarget renderTarget) {

        int previousReadFramebuffer = GL11.glGetInteger(
                GL30.GL_READ_FRAMEBUFFER_BINDING
        );

        int previousDrawFramebuffer = GL11.glGetInteger(
                GL30.GL_DRAW_FRAMEBUFFER_BINDING
        );

        try {

            GL30.glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    renderTarget.getFramebufferId()
            );

            GL11.glReadBuffer(GL30.GL_COLOR_ATTACHMENT0);

            GL30.glBindFramebuffer(
                    GL30.GL_DRAW_FRAMEBUFFER,
                    0
            );

            try (MemoryStack stack = MemoryStack.stackPush()) {

                IntBuffer framebufferWidth = stack.mallocInt(1);
                IntBuffer framebufferHeight = stack.mallocInt(1);

                GLFW.glfwGetFramebufferSize(
                        window,
                        framebufferWidth,
                        framebufferHeight
                );

                int width = framebufferWidth.get(0);
                int height = framebufferHeight.get(0);

                if (width > 0 && height > 0) {

                    GL30.glBlitFramebuffer(
                            0,
                            0,
                            WIDTH,
                            HEIGHT,
                            0,
                            0,
                            width,
                            height,
                            GL11.GL_COLOR_BUFFER_BIT,
                            GL11.GL_LINEAR
                    );
                }
            }

        } finally {

            try {

                GL30.glBindFramebuffer(
                        GL30.GL_READ_FRAMEBUFFER,
                        previousReadFramebuffer
                );

            } finally {

                GL30.glBindFramebuffer(
                        GL30.GL_DRAW_FRAMEBUFFER,
                        previousDrawFramebuffer
                );
            }
        }
    }
}
