package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;

import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureUsage;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * Exercises shader program creation, binding, texture sampling,
 * error handling, resource tracking, and disposal.
 */
public final class LwjglShaderProgramDemo {

    private static int passed;
    private static int failed;

    private LwjglShaderProgramDemo() {
    }

    private static final String VALID_VERTEX_SHADER =
            "#version 330 core\n"
            + "layout(location = 0) in vec3 position;\n"
            + "layout(location = 1) in vec2 texCoord;\n"
            + "out vec2 fragmentTexCoord;\n"
            + "void main() {\n"
            + "    gl_Position = vec4(position, 1.0);\n"
            + "    fragmentTexCoord = texCoord;\n"
            + "}\n";

    private static final String VALID_FRAGMENT_SHADER =
            "#version 330 core\n"
            + "in vec2 fragmentTexCoord;\n"
            + "uniform sampler2D uTexture;\n"
            + "out vec4 fragmentColor;\n"
            + "void main() {\n"
            + "    fragmentColor = texture(uTexture, fragmentTexCoord);\n"
            + "}\n";

    private static final String INVALID_VERTEX_SHADER =
            "#version 330 core\n"
            + "void main() {\n"
            + "    this_is_not_valid_glsl;\n"
            + "}\n";

    private static final String INVALID_FRAGMENT_SHADER =
            "#version 330 core\n"
            + "out vec4 fragmentColor;\n"
            + "void main() {\n"
            + "    fragmentColor = vec4(1.0, 2.0, 3.0, 4.0)\n"
            + "}\n";

    private static final String LINK_FAILURE_VERTEX_SHADER =
            "#version 330 core\n"
            + "out vec3 sharedValue;\n"
            + "void main() {\n"
            + "    gl_Position = vec4(0.0, 0.0, 0.0, 1.0);\n"
            + "    sharedValue = vec3(1.0);\n"
            + "}\n";

    private static final String LINK_FAILURE_FRAGMENT_SHADER =
            "#version 330 core\n"
            + "in vec4 sharedValue;\n"
            + "out vec4 fragmentColor;\n"
            + "void main() {\n"
            + "    fragmentColor = sharedValue;\n"
            + "}\n";

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();

        try {

            System.out.println();
            System.out.println("========================================");
            System.out.println(" GLMB Shader Program Lifecycle Demo");
            System.out.println("========================================");
            System.out.println();

            backend.initialize();

            testDescriptorValidation();
            testShaderProgramLifecycle(backend);
            testTextureBinding(backend);
            testInvalidShaderCompilation(backend);
            testShaderLinkFailure(backend);
            testFailedCreationTracking(backend);

            System.out.println();
            System.out.println("========================================");
            System.out.println(" Shader Demo Results");
            System.out.println("========================================");

            System.out.println("Passed: " + passed);
            System.out.println("Failed: " + failed);
            System.out.println("Total:  " + (passed + failed));

            if (failed > 0) {
                throw new AssertionError(
                        "Shader demo failed " + failed + " test(s)."
                );
            }

        } finally {

            backend.shutdown();
        }

        System.out.println();
        System.out.println("Shader lifecycle demo completed successfully.");
    }

    private static void testDescriptorValidation() {

        System.out.println();
        System.out.println("[1] Shader descriptor validation");

        expectException(
                "Null vertex source",
                NullPointerException.class,
                () -> new ShaderProgramDescriptor(
                        null,
                        VALID_FRAGMENT_SHADER
                )
        );

        expectGraphicsError(
                "Blank vertex source",
                GraphicsError.INVALID_ARGUMENT,
                () -> new ShaderProgramDescriptor(
                        "   ",
                        VALID_FRAGMENT_SHADER
                )
        );

        expectException(
                "Null fragment source",
                NullPointerException.class,
                () -> new ShaderProgramDescriptor(
                        VALID_VERTEX_SHADER,
                        null
                )
        );

        expectGraphicsError(
                "Blank fragment source",
                GraphicsError.INVALID_ARGUMENT,
                () -> new ShaderProgramDescriptor(
                        VALID_VERTEX_SHADER,
                        "   "
                )
        );
    }

    private static void testShaderProgramLifecycle(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[2] Shader program lifecycle");

        ShaderProgramDescriptor descriptor =
                new ShaderProgramDescriptor(
                        VALID_VERTEX_SHADER,
                        VALID_FRAGMENT_SHADER
                );

        ShaderProgram program = null;

        try {

            program = backend.createShaderProgram(descriptor);

            check(
                    "Shader program created",
                    program != null
            );

            check(
                    "Shader program is valid",
                    program.isValid()
            );

            check(
                    "Shader descriptor retained",
                    program.getDescriptor() == descriptor
            );

            check(
                    "Program registered with backend",
                    backend.getActiveShaderProgramCount() == 1
            );

            expectGraphicsError(
                    "Unbind when program is not bound",
                    GraphicsError.INVALID_STATE,
                    program::unbind
            );

            program.bind();

            check(
                    "Shader program binds successfully",
                    true
            );

            program.unbind();

            check(
                    "Shader program unbinds successfully",
                    true
            );

            program.bind();

            program.close();

            check(
                    "Closing bound program invalidates it",
                    !program.isValid()
            );

            check(
                    "Closing bound program unregisters it",
                    backend.getActiveShaderProgramCount() == 0
            );

            program.close();

            check(
                    "Repeated close is safe",
                    !program.isValid()
            );

            expectGraphicsError(
                    "Binding closed program",
                    GraphicsError.RESOURCE_NOT_READY,
                    program::bind
            );

            expectGraphicsError(
                    "Unbinding closed program",
                    GraphicsError.RESOURCE_NOT_READY,
                    program::unbind
            );

        } finally {

            if (program != null && program.isValid()) {
                program.close();
            }
        }
    }

    private static void testTextureBinding(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[3] Shader sampler texture binding");

        ShaderProgram program = null;
        Texture texture = null;

        try {

            ShaderProgramDescriptor descriptor =
                    new ShaderProgramDescriptor(
                            VALID_VERTEX_SHADER,
                            VALID_FRAGMENT_SHADER
                    );

            program = backend.createShaderProgram(descriptor);

            texture = backend.createTexture(
                    new TextureDescriptor(
                            1,
                            1,
                            TextureFormat.RGBA8,
                            TextureUsage.SAMPLED
                    )
            );

            // Final aliases allow use inside test lambdas.
            final ShaderProgram activeProgram = program;
            final Texture activeTexture = texture;

            check(
                    "Sampled texture created",
                    activeTexture.isValid()
            );

            check(
                    "Texture registered with backend",
                    backend.getActiveTextureCount() == 1
            );

            ByteBuffer pixel = ByteBuffer.allocateDirect(4);

            pixel.put((byte) 255);
            pixel.put((byte) 0);
            pixel.put((byte) 0);
            pixel.put((byte) 255);
            pixel.flip();

            activeTexture.upload(pixel);

            check(
                    "Texture pixel upload succeeds",
                    true
            );

            expectGraphicsError(
                    "Texture binding requires bound program",
                    GraphicsError.INVALID_STATE,
                    () -> activeProgram.setTexture(
                            "uTexture",
                            0,
                            activeTexture
                    )
            );

            activeProgram.bind();

            activeProgram.setTexture(
                    "uTexture",
                    0,
                    activeTexture
            );

            check(
                    "Sampler texture binding succeeds",
                    true
            );

            expectGraphicsError(
                    "Negative texture unit",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeProgram.setTexture(
                            "uTexture",
                            -1,
                            activeTexture
                    )
            );

            expectGraphicsError(
                    "Missing sampler uniform",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeProgram.setTexture(
                            "missingSampler",
                            0,
                            activeTexture
                    )
            );

            expectGraphicsError(
                    "Null sampler name",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeProgram.setTexture(
                            null,
                            0,
                            activeTexture
                    )
            );

            expectGraphicsError(
                    "Blank sampler name",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeProgram.setTexture(
                            "   ",
                            0,
                            activeTexture
                    )
            );

            expectGraphicsError(
                    "Null texture",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeProgram.setTexture(
                            "uTexture",
                            0,
                            null
                    )
            );

            int maximumTextureUnits = LwjglGraphicsBackend.contextGL().glGetInteger(
                    GL20.GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS
            );

            expectGraphicsError(
                    "Texture unit beyond hardware limit",
                    GraphicsError.UNSUPPORTED_FEATURE,
                    () -> activeProgram.setTexture(
                            "uTexture",
                            maximumTextureUnits,
                            activeTexture
                    )
            );

            activeProgram.unbind();

            check(
                    "Program unbound after sampler tests",
                    true
            );

        } finally {

            if (program != null && program.isValid()) {
                program.close();
            }

            if (texture != null && texture.isValid()) {
                texture.close();
            }
        }

        check(
                "Texture unregistered after close",
                backend.getActiveTextureCount() == 0
        );

        check(
                "Program unregistered after close",
                backend.getActiveShaderProgramCount() == 0
        );
    }

    private static void testInvalidShaderCompilation(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[4] Shader compilation failures");

        int initialCount =
                backend.getActiveShaderProgramCount();

        expectGraphicsError(
                "Invalid vertex shader compilation",
                GraphicsError.SHADER_COMPILATION_FAILED,
                () -> backend.createShaderProgram(
                        new ShaderProgramDescriptor(
                                INVALID_VERTEX_SHADER,
                                VALID_FRAGMENT_SHADER
                        )
                )
        );

        check(
                "Vertex compilation failure does not register program",
                backend.getActiveShaderProgramCount() == initialCount
        );

        expectGraphicsError(
                "Invalid fragment shader compilation",
                GraphicsError.SHADER_COMPILATION_FAILED,
                () -> backend.createShaderProgram(
                        new ShaderProgramDescriptor(
                                VALID_VERTEX_SHADER,
                                INVALID_FRAGMENT_SHADER
                        )
                )
        );

        check(
                "Fragment compilation failure does not register program",
                backend.getActiveShaderProgramCount() == initialCount
        );
    }

    private static void testShaderLinkFailure(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[5] Shader linking failure");

        int initialCount =
                backend.getActiveShaderProgramCount();

        expectGraphicsError(
                "Incompatible shader interface",
                GraphicsError.SHADER_LINK_FAILED,
                () -> backend.createShaderProgram(
                        new ShaderProgramDescriptor(
                                LINK_FAILURE_VERTEX_SHADER,
                                LINK_FAILURE_FRAGMENT_SHADER
                        )
                )
        );

        check(
                "Link failure does not register program",
                backend.getActiveShaderProgramCount() == initialCount
        );
    }

    private static void testFailedCreationTracking(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[6] Failed creation resource tracking");

        check(
                "No leaked shader programs",
                backend.getActiveShaderProgramCount() == 0
        );

        check(
                "No leaked textures",
                backend.getActiveTextureCount() == 0
        );
    }

    private static void check(
            String description,
            boolean condition) {

        if (condition) {

            passed++;

            System.out.println(
                    "[PASS] " + description
            );

        } else {

            failed++;

            System.out.println(
                    "[FAIL] " + description
            );
        }
    }

    private static void expectGraphicsError(
            String description,
            GraphicsError expectedError,
            Runnable operation) {

        try {

            operation.run();

            check(
                    description,
                    false
            );

        } catch (GraphicsException exception) {

            check(
                    description,
                    exception.getError() == expectedError
            );
        }
    }

    private static void expectException(
            String description,
            Class<? extends RuntimeException> expectedType,
            Runnable operation) {

        try {

            operation.run();

            check(
                    description,
                    false
            );

        } catch (RuntimeException exception) {

            check(
                    description,
                    expectedType.isInstance(exception)
            );
        }
    }
}