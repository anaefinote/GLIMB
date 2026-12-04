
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

public final class LwjglAnisotropicFilteringComparisonDemo {

    private static final int WIDTH = 800;
    private static final int HEIGHT = 600;
    private static final int VIEW_WIDTH = WIDTH / 2;

    private static final int TEXTURE_SIZE = 512;
    private static final int CHECKER_SIZE = 4;

    private static final float CUBE_SCALE = 0.80f;
    private static final float CUBE_SEPARATION = 0.25f;

    private static final float CAMERA_CENTER = 7.0f;
    private static final float CAMERA_AMPLITUDE = 2.5f;
    private static final float CAMERA_SPEED = 0.35f;

    private static final int VERTEX_COUNT = 36;
    private static final int FLOATS_PER_VERTEX = 5;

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

    private LwjglAnisotropicFilteringComparisonDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        GLMBDevice device = GLMB.initialize(backend);

        try {

            long window = backend.getWindowHandle();

            GLFW.glfwSetWindowTitle(
                    window,
                    "GLMB Anisotropic Filtering | LEFT: 1X | RIGHT: MAX"
            );

            boolean anisotropySupported =
                    GL.getCapabilities().GL_EXT_texture_filter_anisotropic;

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

            float[] vertices = createCubeVertices();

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

            ByteBuffer checkerboard =
                    createCheckerboardTexture();

            standardTexture.upload(checkerboard);
            anisotropicTexture.upload(checkerboard);

            configureTrilinearFiltering(
                    standardTexture,
                    1.0f,
                    anisotropySupported
            );

            configureTrilinearFiltering(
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

            shader.bind();

            System.out.println();
            System.out.println("==========================================");
            System.out.println(" GLMB ANISOTROPIC FILTERING COMPARISON");
            System.out.println("==========================================");
            System.out.println("LEFT:  TRILINEAR - 1X ANISOTROPY");
            System.out.println("RIGHT: TRILINEAR - MAX ANISOTROPY");
            System.out.println("------------------------------------------");
            System.out.println("Texture format: RGBA8");
            System.out.println("Texture dimensions: "
                    + TEXTURE_SIZE + " x " + TEXTURE_SIZE);
            System.out.println("Checker size: "
                    + CHECKER_SIZE + " x " + CHECKER_SIZE);
            System.out.println("Cube scale: " + CUBE_SCALE);
            System.out.println("Camera distance: animated");
            System.out.println("Texture data: IDENTICAL");
            System.out.println("Geometry: IDENTICAL");
            System.out.println("Shader: IDENTICAL");
            System.out.println("Rotation: SHARED");
            System.out.println("Camera motion: SHARED");
            System.out.println("Minification: GL_LINEAR_MIPMAP_LINEAR");
            System.out.println("Mipmaps: GENERATED FOR BOTH");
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

                float time =
                        (float) GLFW.glfwGetTime();

                float cameraDistance =
                        CAMERA_CENTER
                                + CAMERA_AMPLITUDE
                                * (float) Math.sin(time * CAMERA_SPEED);

                Matrix4 view =
                        Matrix4.translation(
                                0.0f,
                                0.0f,
                                -cameraDistance
                        );

                Matrix4 rotationAndScale =
                        Matrix4.rotationY(time * 0.75f)
                                .multiply(
                                        Matrix4.rotationX(time * 0.45f)
                                )
                                .multiply(
                                        Matrix4.scale(
                                                CUBE_SCALE,
                                                CUBE_SCALE,
                                                CUBE_SCALE
                                        )
                                );

                Matrix4 standardModel =
                        Matrix4.translation(
                                -CUBE_SEPARATION,
                                0.0f,
                                0.0f
                        ).multiply(rotationAndScale);

                Matrix4 anisotropicModel =
                        Matrix4.translation(
                                CUBE_SEPARATION,
                                0.0f,
                                0.0f
                        ).multiply(rotationAndScale);

                shader.setMatrix4("uView", view);
                shader.setMatrix4("uProjection", projection);

                shader.setMatrix4("uModel", standardModel);

                shader.setTexture(
                        "uTexture",
                        0,
                        standardTexture
                );

                renderCube(
                        standardTarget,
                        vertexArray
                );

                shader.setMatrix4("uModel", anisotropicModel);

                shader.setTexture(
                        "uTexture",
                        0,
                        anisotropicTexture
                );

                renderCube(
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

    private static void renderCube(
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

    private static void configureTrilinearFiltering(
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
                    GL12.GL_CLAMP_TO_EDGE
            );

            GL11.glTexParameteri(
                    GL11.GL_TEXTURE_2D,
                    GL11.GL_TEXTURE_WRAP_T,
                    GL12.GL_CLAMP_TO_EDGE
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

    private static ByteBuffer createCheckerboardTexture() {

        ByteBuffer pixels =
                ByteBuffer.allocateDirect(
                        TEXTURE_SIZE * TEXTURE_SIZE * 4
                );

        for (int y = 0; y < TEXTURE_SIZE; y++) {

            for (int x = 0; x < TEXTURE_SIZE; x++) {

                int tileX = x / CHECKER_SIZE;
                int tileY = y / CHECKER_SIZE;

                boolean alternate =
                        ((tileX + tileY) & 1) != 0;

                int red;
                int green;
                int blue;

                if (alternate) {

                    red = 255;
                    green = 125;
                    blue = 35;

                } else {

                    red = 30;
                    green = 190;
                    blue = 245;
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

    private static float[] createCubeVertices() {

        float[][] faces = {

                // Front
                {
                        -1, -1,  1,
                         1, -1,  1,
                         1,  1,  1,
                        -1,  1,  1
                },

                // Back
                {
                         1, -1, -1,
                        -1, -1, -1,
                        -1,  1, -1,
                         1,  1, -1
                },

                // Right
                {
                         1, -1,  1,
                         1, -1, -1,
                         1,  1, -1,
                         1,  1,  1
                },

                // Left
                {
                        -1, -1, -1,
                        -1, -1,  1,
                        -1,  1,  1,
                        -1,  1, -1
                },

                // Top
                {
                        -1,  1,  1,
                         1,  1,  1,
                         1,  1, -1,
                        -1,  1, -1
                },

                // Bottom
                {
                        -1, -1, -1,
                         1, -1, -1,
                         1, -1,  1,
                        -1, -1,  1
                }
        };

        float[] uv = {
                0, 0,
                1, 0,
                1, 1,
                0, 1
        };

        int[] triangleOrder = {
                0, 1, 2,
                0, 2, 3
        };

        float[] result =
                new float[VERTEX_COUNT * FLOATS_PER_VERTEX];

        int output = 0;

        for (float[] face : faces) {

            for (int index : triangleOrder) {

                int positionOffset = index * 3;
                int uvOffset = index * 2;

                result[output++] = face[positionOffset];
                result[output++] = face[positionOffset + 1];
                result[output++] = face[positionOffset + 2];

                result[output++] = uv[uvOffset];
                result[output++] = uv[uvOffset + 1];
            }
        }

        return result;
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
