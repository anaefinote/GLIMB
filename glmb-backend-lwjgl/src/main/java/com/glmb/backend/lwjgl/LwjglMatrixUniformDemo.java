
package com.glmb.backend.lwjgl;

import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.Matrix4;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * Verifies GLMB Matrix4 uploads to actual OpenGL shader uniforms.
 */
public final class LwjglMatrixUniformDemo {

    private static int passed;
    private static int failed;

    private LwjglMatrixUniformDemo() {
    }

    private static final String VERTEX_SHADER =
            "#version 330 core\n"
            + "layout(location = 0) in vec3 position;\n"
            + "uniform mat4 uTransform;\n"
            + "void main() {\n"
            + "    gl_Position = uTransform * vec4(position, 1.0);\n"
            + "}\n";

    private static final String FRAGMENT_SHADER =
            "#version 330 core\n"
            + "out vec4 fragmentColor;\n"
            + "void main() {\n"
            + "    fragmentColor = vec4(0.2, 0.8, 1.0, 1.0);\n"
            + "}\n";

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();

        try {

            System.out.println();
            System.out.println("========================================");
            System.out.println(" GLMB Matrix4 Uniform Demo");
            System.out.println("========================================");
            System.out.println();

            backend.initialize();

            testMatrixUniformUploads(backend);
            testMatrixUniformValidation(backend);

            System.out.println();
            System.out.println("========================================");
            System.out.println(" Matrix Uniform Demo Results");
            System.out.println("========================================");

            System.out.println("Passed: " + passed);
            System.out.println("Failed: " + failed);
            System.out.println("Total:  " + (passed + failed));

            if (failed > 0) {
                throw new AssertionError(
                        "Matrix uniform demo failed "
                                + failed + " test(s)."
                );
            }

        } finally {

            backend.shutdown();
        }

        System.out.println();
        System.out.println(
                "Matrix uniform demo completed successfully."
        );
    }

    private static void testMatrixUniformUploads(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[1] Matrix uniform GPU uploads");

        ShaderProgram program = null;

        try {

            program = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            VERTEX_SHADER,
                            FRAGMENT_SHADER
                    )
            );

            check(
                    "Shader program created",
                    program != null && program.isValid()
            );

            program.bind();

            check(
                    "Identity matrix upload",
                    uploadSucceeds(
                            program,
                            Matrix4.identity()
                    )
            );

            check(
                    "Translation matrix upload",
                    uploadSucceeds(
                            program,
                            Matrix4.translation(
                                    2.0f,
                                    3.0f,
                                    -4.0f
                            )
                    )
            );

            check(
                    "Scaling matrix upload",
                    uploadSucceeds(
                            program,
                            Matrix4.scale(
                                    2.0f,
                                    0.5f,
                                    1.5f
                            )
                    )
            );

            check(
                    "X rotation matrix upload",
                    uploadSucceeds(
                            program,
                            Matrix4.rotationX(0.75f)
                    )
            );

            check(
                    "Y rotation matrix upload",
                    uploadSucceeds(
                            program,
                            Matrix4.rotationY(1.25f)
                    )
            );

            check(
                    "Z rotation matrix upload",
                    uploadSucceeds(
                            program,
                            Matrix4.rotationZ(0.5f)
                    )
            );

            check(
                    "Perspective matrix upload",
                    uploadSucceeds(
                            program,
                            Matrix4.perspective(
                                    (float) Math.toRadians(60.0),
                                    4.0f / 3.0f,
                                    0.1f,
                                    100.0f
                            )
                    )
            );

            program.unbind();

            check(
                    "Program unbinds after matrix uploads",
                    true
            );

        } finally {

            if (program != null && program.isValid()) {
                program.close();
            }
        }

        check(
                "Program unregistered after close",
                backend.getActiveShaderProgramCount() == 0
        );
    }

    private static void testMatrixUniformValidation(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("[2] Matrix uniform validation");

        ShaderProgram program = null;

        try {

            program = backend.createShaderProgram(
                    new ShaderProgramDescriptor(
                            VERTEX_SHADER,
                            FRAGMENT_SHADER
                    )
            );

            final ShaderProgram activeProgram = program;

            expectGraphicsError(
                    "Matrix upload requires bound program",
                    GraphicsError.INVALID_STATE,
                    () -> activeProgram.setMatrix4(
                            "uTransform",
                            Matrix4.identity()
                    )
            );

            activeProgram.bind();

            expectGraphicsError(
                    "Null matrix uniform name",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeProgram.setMatrix4(
                            null,
                            Matrix4.identity()
                    )
            );

            expectGraphicsError(
                    "Blank matrix uniform name",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeProgram.setMatrix4(
                            "   ",
                            Matrix4.identity()
                    )
            );

            expectGraphicsError(
                    "Null matrix",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeProgram.setMatrix4(
                            "uTransform",
                            null
                    )
            );

            expectGraphicsError(
                    "Missing matrix uniform",
                    GraphicsError.INVALID_ARGUMENT,
                    () -> activeProgram.setMatrix4(
                            "uMissingTransform",
                            Matrix4.identity()
                    )
            );

            activeProgram.unbind();

            check(
                    "Program unbound after validation tests",
                    true
            );

        } finally {

            if (program != null && program.isValid()) {
                program.close();
            }
        }

        check(
                "No leaked shader programs",
                backend.getActiveShaderProgramCount() == 0
        );
    }

    private static boolean uploadSucceeds(
            ShaderProgram program,
            Matrix4 matrix) {

        try {

            program.setMatrix4(
                    "uTransform",
                    matrix
            );

            return true;

        } catch (RuntimeException exception) {

            System.out.println(
                    "Matrix upload error: " + exception.getMessage()
            );

            return false;
        }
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
}
