
package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.DepthState;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GPUBuffer;
import com.glmb.core.Matrix4;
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

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

public final class LwjglAnisotropicLineComparisonDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int VIEW_WIDTH = WIDTH / 2;

    private static final int TEXTURE_SIZE = 512;

    // Parallel stripe pattern.
    private static final int LINE_PERIOD = 32;
    private static final int LINE_WIDTH = 8;

    private static final float FLOOR_HALF_WIDTH = 12.0f;
    private static final float FLOOR_NEAR_Z = 3.0f;
    private static final float FLOOR_FAR_Z = -28.0f;

    private static final float CAMERA_HEIGHT = 2.5f;
    private static final float CAMERA_DISTANCE = 4.0f;
    private static final float CAMERA_PITCH = 10.0f;

    private static final int VERTEX_COUNT = 6;
    private static final int FLOATS_PER_VERTEX = 5;

    private static final float MAX_TEXTURE_U = 8.0f;
    private static final float MAX_TEXTURE_V = 16.0f;

    private static final String VERTEX_SHADER = """
            #version 330 core

            layout(location = 0) in vec3 aPosition;
            layout(location = 1) in vec2 aTexCoord;

            uniform mat4 uModel;
            uniform mat4 uView;
            uniform mat4 uProjection;

            out vec2 vTexCoord;

            void main() {
                gl_Position =
                    uProjection *
                    uView *
                    uModel *
                    vec4(aPosition, 1.0);

                vTexCoord = aTexCoord;
            }
            """;

    private static final String FRAGMENT_SHADER = """
            #version 330 core

            in vec2 vTexCoord;

            uniform sampler2D uTexture;

            out vec4 fragmentColor;

            void main() {
                fragmentColor = texture(uTexture, vTexCoord);
            }
            """;

    private LwjglAnisotropicLineComparisonDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        GLMBDevice device = GLMB.initialize(backend);

        try {

            long window = backend.getWindowHandle();

            GLFW.glfwSetWindowTitle(
                    window,
                    "GLMB Anisotropic Lines | LEFT: 1X | RIGHT: MAX"
            );

            boolean anisotropySupported =
                    GL.getCapabilities()
                            .GL_EXT_texture_filter_anisotropic;

            float maxAnisotropy = 1.0f;

            if (anisotropySupported) {

                maxAnisotropy =
                        GL11.glGetFloat(
                                EXTTextureFilterAnisotropic
                                        .GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT
                        );

                maxAnisotropy = Math.max(1.0f, maxAnisotropy);
            }

            ShaderProgram shader =
                    backend.createShaderProgram(
                            new ShaderProgramDescriptor(
                                    VERTEX_SHADER,
                                    FRAGMENT_SHADER
                            )
                    );

            float[] vertices = createFloorVertices();

            GPUBuffer vertexBuffer =
                    backend.createBuffer(
                            new BufferDescriptor(
                                    vertices.length * Float.BYTES,
                                    BufferUsage.VERTEX
                            )
                    );

            vertexBuffer.upload(
                    0,
                    toByteBuffer(vertices)
            );

            VertexLayout layout =
                    new VertexLayout(
                            List.of(
                                    new VertexAttribute(
                                            0,
                                            VertexFormat.FLOAT32X3,
                                            0
                                    ),
                                    new VertexAttribute(
                                            1,
                                            VertexFormat.FLOAT32X2,
                                            3 * Float.BYTES
                                    )
                            ),
                            FLOATS_PER_VERTEX * Float.BYTES
                    );

            VertexArray vertexArray =
                    backend.createVertexArray(
                            new VertexArrayDescriptor(
                                    vertexBuffer,
                                    null,
                                    layout
                            )
                    );

            Texture standardTexture =
                    backend.createTexture(
                            new TextureDescriptor(
                                    TEXTURE_SIZE,
                                    TEXTURE_SIZE,
                                    TextureFormat.RGBA8,
                                    TextureUsage.SAMPLED
                            )
                    );

            Texture anisotropicTexture =
                    backend.createTexture(
                            new TextureDescriptor(
                                    TEXTURE_SIZE,
                                    TEXTURE_SIZE,
                                    TextureFormat.RGBA8,
                                    TextureUsage.SAMPLED
                            )
                    );

            ByteBuffer lineTexture =
                    createLineTexture();

            standardTexture.upload(lineTexture.duplicate());
            anisotropicTexture.upload(lineTexture.duplicate());

            configureTexture(
                    standardTexture,
                    1.0f,
                    anisotropySupported
            );

            configureTexture(
                    anisotropicTexture,
                    maxAnisotropy,
                    anisotropySupported
            );

            RenderTarget standardTarget =
                    backend.createRenderTarget(
                            new RenderTargetDescriptor(
                                    VIEW_WIDTH,
                                    HEIGHT,
                                    TextureFormat.RGBA8,
                                    true
                            )
                    );

            RenderTarget anisotropicTarget =
                    backend.createRenderTarget(
                            new RenderTargetDescriptor(
                                    VIEW_WIDTH,
                                    HEIGHT,
                                    TextureFormat.RGBA8,
                                    true
                            )
                    );

            Matrix4 projection =
                    Matrix4.perspective(
                            (float) Math.toRadians(45.0),
                            (float) VIEW_WIDTH / HEIGHT,
                            0.1f,
                            100.0f
                    );

            Matrix4 view =
                    Matrix4.rotationX(
                            (float) Math.toRadians(CAMERA_PITCH)
                    ).multiply(
                            Matrix4.translation(
                                    0.0f,
                                    -CAMERA_HEIGHT,
                                    -CAMERA_DISTANCE
                            )
                    );

            Matrix4 model = Matrix4.identity();

            shader.bind();

            System.out.println();
            System.out.println("==========================================");
            System.out.println(" GLMB ANISOTROPIC LINE COMPARISON");
            System.out.println("==========================================");
            System.out.println("LEFT:  TRILINEAR - 1X ANISOTROPY");
            System.out.println("RIGHT: TRILINEAR - MAX ANISOTROPY");
            System.out.println("------------------------------------------");
            System.out.println("Texture format: RGBA8");
            System.out.println("Texture dimensions: "
                    + TEXTURE_SIZE + " x " + TEXTURE_SIZE);
            System.out.println("Pattern: PARALLEL LINES");
            System.out.println("Line period: " + LINE_PERIOD + " texels");
            System.out.println("Line width: " + LINE_WIDTH + " texels");
            System.out.println("Floor width: "
                    + (FLOOR_HALF_WIDTH * 2.0f));
            System.out.println("Floor length: "
                    + (FLOOR_NEAR_Z - FLOOR_FAR_Z));
            System.out.println("Texture repetition: "
                    + MAX_TEXTURE_U + " x " + MAX_TEXTURE_V);
            System.out.println("Camera height: " + CAMERA_HEIGHT);
            System.out.println("Camera distance: " + CAMERA_DISTANCE);
            System.out.println("Camera pitch: " + CAMERA_PITCH);
            System.out.println("Texture data: IDENTICAL");
            System.out.println("Geometry: IDENTICAL");
            System.out.println("Shader: IDENTICAL");
            System.out.println("Camera: IDENTICAL");
            System.out.println("Minification: GL_LINEAR_MIPMAP_LINEAR");
            System.out.println("Mipmaps: GENERATED FOR BOTH");
            System.out.println("Texture wrapping: GL_REPEAT");
            System.out.println("Anisotropy extension: "
                    + (anisotropySupported
                    ? "SUPPORTED"
                    : "NOT SUPPORTED"));
            System.out.println("Maximum anisotropy: "
                    + maxAnisotropy + "x");
            System.out.println("Left anisotropy: 1.0x");
            System.out.println("Right anisotropy: "
                    + maxAnisotropy + "x");
            System.out.println("------------------------------------------");
            System.out.println("Press ESC to close.");
            System.out.println("==========================================");
            System.out.println();

            while (!GLFW.glfwWindowShouldClose(window)) {

                if (GLFW.glfwGetKey(
                        window,
                        GLFW.GLFW_KEY_ESCAPE
                ) == GLFW.GLFW_PRESS) {

                    GLFW.glfwSetWindowShouldClose(
                            window,
                            true
                    );
                }

                shader.setMatrix4("uView", view);
                shader.setMatrix4("uProjection", projection);
                shader.setMatrix4("uModel", model);

                shader.setTexture(
                        "uTexture",
                        0,
                        standardTexture
                );

                renderFloor(
                        standardTarget,
                        vertexArray
                );

                shader.setTexture(
                        "uTexture",
                        0,
                        anisotropicTexture
                );

                renderFloor(
                        anisotropicTarget,
                        vertexArray
                );

                present(
                        standardTarget,
                        anisotropicTarget
                );

                GLFW.glfwSwapBuffers(window);
                GLFW.glfwPollEvents();
            }

            shader.unbind();

        } finally {

            device.close();
        }
    }

    private static void renderFloor(
            RenderTarget target,
            VertexArray vertexArray) {

        try (RenderPass pass = target.beginPass()) {

            pass.clear(
                    0.035f,
                    0.045f,
                    0.075f,
                    1.0f
            );

            pass.clearDepth(1.0f);
            pass.setDepthState(DepthState.DEFAULT);

            pass.draw(
                    vertexArray,
                    PrimitiveTopology.TRIANGLES,
                    0,
                    VERTEX_COUNT
            );
        }
    }

    private static void configureTexture(
            Texture texture,
            float anisotropy,
            boolean anisotropySupported) {

        LwjglTexture lwjglTexture =
                (LwjglTexture) texture;

        int textureId =
                lwjglTexture.getTextureId();

        int previousBinding =
                GL11.glGetInteger(
                        GL11.GL_TEXTURE_BINDING_2D
                );

        try {

            GL11.glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    textureId
            );

            GL11.glTexParameteri(
                    GL11.GL_TEXTURE_2D,
                    GL11.GL_TEXTURE_MIN_FILTER,
                    GL11.GL_LINEAR_MIPMAP_LINEAR
            );

            GL11.glTexParameteri(
                    GL11.GL_TEXTURE_2D,
                    GL11.GL_TEXTURE_MAG_FILTER,
                    GL11.GL_LINEAR
            );

            GL11.glTexParameteri(
                    GL11.GL_TEXTURE_2D,
                    GL11.GL_TEXTURE_WRAP_S,
                    GL12.GL_REPEAT
            );

            GL11.glTexParameteri(
                    GL11.GL_TEXTURE_2D,
                    GL11.GL_TEXTURE_WRAP_T,
                    GL12.GL_REPEAT
            );

            if (anisotropySupported) {

                GL11.glTexParameterf(
                        GL11.GL_TEXTURE_2D,
                        EXTTextureFilterAnisotropic
                                .GL_TEXTURE_MAX_ANISOTROPY_EXT,
                        anisotropy
                );
            }

            GL30.glGenerateMipmap(
                    GL11.GL_TEXTURE_2D
            );

        } finally {

            GL11.glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    previousBinding
            );
        }
    }

    private static float[] createFloorVertices() {

        return new float[] {

                // Near-left
                -FLOOR_HALF_WIDTH, 0.0f, FLOOR_NEAR_Z,
                0.0f, 0.0f,

                // Near-right
                FLOOR_HALF_WIDTH, 0.0f, FLOOR_NEAR_Z,
                MAX_TEXTURE_U, 0.0f,

                // Far-right
                FLOOR_HALF_WIDTH, 0.0f, FLOOR_FAR_Z,
                MAX_TEXTURE_U, MAX_TEXTURE_V,

                // Near-left
                -FLOOR_HALF_WIDTH, 0.0f, FLOOR_NEAR_Z,
                0.0f, 0.0f,

                // Far-right
                FLOOR_HALF_WIDTH, 0.0f, FLOOR_FAR_Z,
                MAX_TEXTURE_U, MAX_TEXTURE_V,

                // Far-left
                -FLOOR_HALF_WIDTH, 0.0f, FLOOR_FAR_Z,
                0.0f, MAX_TEXTURE_V
        };
    }

    private static ByteBuffer createLineTexture() {

        ByteBuffer pixels =
                ByteBuffer.allocateDirect(
                        TEXTURE_SIZE * TEXTURE_SIZE * 4
                ).order(ByteOrder.nativeOrder());

        for (int y = 0; y < TEXTURE_SIZE; y++) {

            for (int x = 0; x < TEXTURE_SIZE; x++) {

                boolean line =
                        (x % LINE_PERIOD) < LINE_WIDTH;

                int red;
                int green;
                int blue;

                if (line) {

                    red = 240;
                    green = 240;
                    blue = 225;

                } else {

                    red = 18;
                    green = 25;
                    blue = 38;
                }

                pixels.put((byte) red);
                pixels.put((byte) green);
                pixels.put((byte) blue);
                pixels.put((byte) 255);
            }
        }

        pixels.flip();

        return pixels;
    }

    private static ByteBuffer toByteBuffer(float[] values) {

        ByteBuffer buffer =
                ByteBuffer.allocateDirect(
                        values.length * Float.BYTES
                ).order(ByteOrder.nativeOrder());

        for (float value : values) {
            buffer.putFloat(value);
        }

        buffer.flip();

        return buffer;
    }

    private static void present(
            RenderTarget standardTarget,
            RenderTarget anisotropicTarget) {

        LwjglRenderTarget standard =
                (LwjglRenderTarget) standardTarget;

        LwjglRenderTarget anisotropic =
                (LwjglRenderTarget) anisotropicTarget;

        GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                standard.getFramebufferId()
        );

        GL30.glBindFramebuffer(
                GL30.GL_DRAW_FRAMEBUFFER,
                0
        );

        GL30.glBlitFramebuffer(
                0, 0, VIEW_WIDTH, HEIGHT,
                0, 0, VIEW_WIDTH, HEIGHT,
                GL11.GL_COLOR_BUFFER_BIT,
                GL11.GL_NEAREST
        );

        GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                anisotropic.getFramebufferId()
        );

        GL30.glBlitFramebuffer(
                0, 0, VIEW_WIDTH, HEIGHT,
                VIEW_WIDTH, 0, WIDTH, HEIGHT,
                GL11.GL_COLOR_BUFFER_BIT,
                GL11.GL_NEAREST
        );

        GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                0
        );

        GL30.glBindFramebuffer(
                GL30.GL_DRAW_FRAMEBUFFER,
                0
        );
    }
}
