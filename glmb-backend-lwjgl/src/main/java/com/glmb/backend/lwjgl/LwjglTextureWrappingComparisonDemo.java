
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
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

public final class LwjglTextureWrappingComparisonDemo {

    private static final int WIDTH = 1200;
    private static final int HEIGHT = 600;
    private static final int VIEW_WIDTH = WIDTH / 3;

    private static final int TEXTURE_SIZE = 512;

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

    private LwjglTextureWrappingComparisonDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend =
                new LwjglGraphicsBackend();

        GLMBDevice device = GLMB.initialize(backend);

        try {

            long window = backend.getWindowHandle();

            GLFW.glfwSetWindowSize(
                    window,
                    WIDTH,
                    HEIGHT
            );

            GLFW.glfwSetWindowTitle(
                    window,
                    "GLMB Texture Wrapping | REPEAT | CLAMP | MIRROR"
            );

            GLFW.glfwPollEvents();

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

            Texture repeatTexture =
                    createTexture(backend);

            Texture clampTexture =
                    createTexture(backend);

            Texture mirroredTexture =
                    createTexture(backend);

            ByteBuffer image =
                    createAsymmetricTexture();

            repeatTexture.upload(image.duplicate());
            clampTexture.upload(image.duplicate());
            mirroredTexture.upload(image.duplicate());

            configureTexture(
                    repeatTexture,
                    GL12.GL_REPEAT
            );

            configureTexture(
                    clampTexture,
                    GL12.GL_CLAMP_TO_EDGE
            );

            configureTexture(
                    mirroredTexture,
                    GL14.GL_MIRRORED_REPEAT
            );

            RenderTarget repeatTarget =
                    createTarget(backend);

            RenderTarget clampTarget =
                    createTarget(backend);

            RenderTarget mirroredTarget =
                    createTarget(backend);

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
            System.out.println(" GLMB TEXTURE WRAPPING COMPARISON");
            System.out.println("==========================================");
            System.out.println("LEFT:   GL_REPEAT");
            System.out.println("CENTER: GL_CLAMP_TO_EDGE");
            System.out.println("RIGHT:  GL_MIRRORED_REPEAT");
            System.out.println("------------------------------------------");
            System.out.println("Texture format: RGBA8");
            System.out.println("Texture dimensions: "
                    + TEXTURE_SIZE + " x " + TEXTURE_SIZE);
            System.out.println("Pattern: ASYMMETRIC DIRECTIONAL TEXTURE");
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
            System.out.println("UV coordinates: IDENTICAL");
            System.out.println("Shader: IDENTICAL");
            System.out.println("Camera: IDENTICAL");
            System.out.println("Minification: GL_LINEAR_MIPMAP_LINEAR");
            System.out.println("Magnification: GL_LINEAR");
            System.out.println("Mipmaps: GENERATED FOR ALL");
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
                        repeatTexture
                );

                renderFloor(
                        repeatTarget,
                        vertexArray
                );

                shader.setTexture(
                        "uTexture",
                        0,
                        clampTexture
                );

                renderFloor(
                        clampTarget,
                        vertexArray
                );

                shader.setTexture(
                        "uTexture",
                        0,
                        mirroredTexture
                );

                renderFloor(
                        mirroredTarget,
                        vertexArray
                );

                present(
                        repeatTarget,
                        clampTarget,
                        mirroredTarget
                );

                GLFW.glfwSwapBuffers(window);
                GLFW.glfwPollEvents();
            }

            shader.unbind();

        } finally {

            device.close();
        }
    }

    private static Texture createTexture(
            LwjglGraphicsBackend backend) {

        return backend.createTexture(
                new TextureDescriptor(
                        TEXTURE_SIZE,
                        TEXTURE_SIZE,
                        TextureFormat.RGBA8,
                        TextureUsage.SAMPLED
                )
        );
    }

    private static RenderTarget createTarget(
            LwjglGraphicsBackend backend) {

        return backend.createRenderTarget(
                new RenderTargetDescriptor(
                        VIEW_WIDTH,
                        HEIGHT,
                        TextureFormat.RGBA8,
                        true
                )
        );
    }

    private static void configureTexture(
            Texture texture,
            int wrappingMode) {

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
                    wrappingMode
            );

            GL11.glTexParameteri(
                    GL11.GL_TEXTURE_2D,
                    GL11.GL_TEXTURE_WRAP_T,
                    wrappingMode
            );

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

    private static ByteBuffer createAsymmetricTexture() {

        ByteBuffer pixels =
                ByteBuffer.allocateDirect(
                        TEXTURE_SIZE * TEXTURE_SIZE * 4
                ).order(ByteOrder.nativeOrder());

        for (int y = 0; y < TEXTURE_SIZE; y++) {

            for (int x = 0; x < TEXTURE_SIZE; x++) {

                int red = 18;
                int green = 28;
                int blue = 48;

                // Bright border makes clamp-to-edge obvious.
                boolean edge =
                        x < 4 ||
                        y < 4 ||
                        x >= TEXTURE_SIZE - 4 ||
                        y >= TEXTURE_SIZE - 4;

                if (edge) {

                    red = 255;
                    green = 55;
                    blue = 125;

                } else {

                    // Large directional arrow pointing right.
                    boolean shaft =
                            x >= 90 &&
                            x <= 355 &&
                            y >= 220 &&
                            y <= 292;

                    int distanceFromCenter =
                            Math.abs(y - 256);

                    boolean arrowHead =
                            x >= 310 &&
                            x <= 430 &&
                            distanceFromCenter <= (x - 310);

                    if (shaft || arrowHead) {

                        red = 245;
                        green = 210;
                        blue = 55;
                    }

                    // Asymmetric marker in the upper-left.
                    if (x >= 35 && x <= 105 &&
                            y >= 35 && y <= 115) {

                        red = 35;
                        green = 210;
                        blue = 245;
                    }

                    // Different marker in the lower-right.
                    if (x >= 380 && x <= 465 &&
                            y >= 380 && y <= 465) {

                        red = 235;
                        green = 65;
                        blue = 190;
                    }

                    // A horizontal orientation stripe.
                    if (y >= 155 && y <= 170) {

                        red = 75;
                        green = 235;
                        blue = 110;
                    }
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
            RenderTarget repeatTarget,
            RenderTarget clampTarget,
            RenderTarget mirroredTarget) {

        LwjglRenderTarget repeat =
                (LwjglRenderTarget) repeatTarget;

        LwjglRenderTarget clamp =
                (LwjglRenderTarget) clampTarget;

        LwjglRenderTarget mirrored =
                (LwjglRenderTarget) mirroredTarget;

        // LEFT: Repeat
        GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                repeat.getFramebufferId()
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

        // CENTER: Clamp to edge
        GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                clamp.getFramebufferId()
        );

        GL30.glBlitFramebuffer(
                0, 0, VIEW_WIDTH, HEIGHT,
                VIEW_WIDTH, 0, VIEW_WIDTH * 2, HEIGHT,
                GL11.GL_COLOR_BUFFER_BIT,
                GL11.GL_NEAREST
        );

        // RIGHT: Mirrored repeat
        GL30.glBindFramebuffer(
                GL30.GL_READ_FRAMEBUFFER,
                mirrored.getFramebufferId()
        );

        GL30.glBlitFramebuffer(
                0, 0, VIEW_WIDTH, HEIGHT,
                VIEW_WIDTH * 2, 0, WIDTH, HEIGHT,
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
