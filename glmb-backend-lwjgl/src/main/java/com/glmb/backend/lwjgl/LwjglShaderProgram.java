
package com.glmb.backend.lwjgl;

import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.Matrix4;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.Texture;
import com.glmb.core.TextureUsage;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

public final class LwjglShaderProgram implements ShaderProgram {

    private final LwjglGraphicsBackend backend;
    private final ShaderProgramDescriptor descriptor;

    private int programId;
    private boolean valid;

    LwjglShaderProgram(
            LwjglGraphicsBackend backend,
            ShaderProgramDescriptor descriptor) {

        if (backend == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Shader program backend cannot be null."
            );
        }

        if (descriptor == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Shader program descriptor cannot be null."
            );
        }

        this.backend = backend;
        this.descriptor = descriptor;

        create();
    }

    private static RuntimeException attemptCleanup(
            RuntimeException primary,
            Runnable cleanup) {

        try {
            cleanup.run();

        } catch (RuntimeException cleanupFailure) {

            if (primary == null) {
                return cleanupFailure;
            }

            if (primary != cleanupFailure) {
                primary.addSuppressed(cleanupFailure);
            }
        }

        return primary;
    }

    private void create() {

        backend.assertContextCurrent();

        int vertexShaderId = 0;
        int fragmentShaderId = 0;
        int createdProgramId = 0;

        RuntimeException failure = null;

        try {

            vertexShaderId = compileShader(
                    GL20.GL_VERTEX_SHADER,
                    descriptor.getVertexSource(),
                    "vertex"
            );

            fragmentShaderId = compileShader(
                    GL20.GL_FRAGMENT_SHADER,
                    descriptor.getFragmentSource(),
                    "fragment"
            );

            createdProgramId = GL20.glCreateProgram();

            if (createdProgramId == 0) {
                throw new GraphicsException(
                        GraphicsError.RESOURCE_CREATION_FAILED,
                        "OpenGL failed to create a shader program."
                );
            }

            GL20.glAttachShader(
                    createdProgramId,
                    vertexShaderId
            );

            GL20.glAttachShader(
                    createdProgramId,
                    fragmentShaderId
            );

            GL20.glLinkProgram(createdProgramId);

            int linkStatus = GL20.glGetProgrami(
                    createdProgramId,
                    GL20.GL_LINK_STATUS
            );

            if (linkStatus == GL11.GL_FALSE) {

                String log = GL20.glGetProgramInfoLog(
                        createdProgramId
                );

                throw new GraphicsException(
                        GraphicsError.SHADER_LINK_FAILED,
                        "Shader program linking failed:\n" + log
                );
            }

            GL20.glDetachShader(
                    createdProgramId,
                    vertexShaderId
            );

            GL20.glDetachShader(
                    createdProgramId,
                    fragmentShaderId
            );

        } catch (RuntimeException exception) {

            failure = exception;

        } finally {

            if (vertexShaderId != 0) {

                final int shaderId = vertexShaderId;

                failure = attemptCleanup(
                        failure,
                        () -> GL20.glDeleteShader(shaderId)
                );
            }

            if (fragmentShaderId != 0) {

                final int shaderId = fragmentShaderId;

                failure = attemptCleanup(
                        failure,
                        () -> GL20.glDeleteShader(shaderId)
                );
            }

            /*
             * A program is published only after all temporary
             * shader resources have been released successfully.
             *
             * If any creation or cleanup operation failed,
             * the unpublished program is also released.
             */
            if (failure != null && createdProgramId != 0) {

                final int failedProgramId = createdProgramId;

                failure = attemptCleanup(
                        failure,
                        () -> GL20.glDeleteProgram(failedProgramId)
                );
            }
        }

        if (failure != null) {

            if (failure instanceof GraphicsException graphicsException) {
                throw graphicsException;
            }

            throw new GraphicsException(
                    GraphicsError.RESOURCE_CREATION_FAILED,
                    "Unexpected error while creating the OpenGL shader program.",
                    failure
            );
        }

        programId = createdProgramId;
        valid = true;
    }

    private int compileShader(
            int shaderType,
            String source,
            String stageName) {

        int shaderId = GL20.glCreateShader(shaderType);

        if (shaderId == 0) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_CREATION_FAILED,
                    "OpenGL failed to create the " + stageName + " shader."
            );
        }

        try {

            GL20.glShaderSource(shaderId, source);

            GL20.glCompileShader(shaderId);

            int compileStatus = GL20.glGetShaderi(
                    shaderId,
                    GL20.GL_COMPILE_STATUS
            );

            if (compileStatus == GL11.GL_FALSE) {

                String log = GL20.glGetShaderInfoLog(shaderId);

                throw new GraphicsException(
                        GraphicsError.SHADER_COMPILATION_FAILED,
                        "The " + stageName + " shader failed to compile:\n"
                                + log
                );
            }

            return shaderId;

        } catch (RuntimeException exception) {

            RuntimeException failure = attemptCleanup(
                    exception,
                    () -> GL20.glDeleteShader(shaderId)
            );

            throw failure;
        }
    }

    @Override
    public ShaderProgramDescriptor getDescriptor() {

        return descriptor;
    }

    @Override
    public boolean isValid() {

        return valid;
    }

    int getProgramId() {

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Shader program is not valid."
            );
        }

        return programId;
    }

    @Override
    public void bind() {

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot bind an invalid shader program."
            );
        }

        GL20.glUseProgram(programId);
    }

    @Override
    public void unbind() {

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot unbind an invalid shader program."
            );
        }

        int currentProgram = GL11.glGetInteger(
                GL20.GL_CURRENT_PROGRAM
        );

        if (currentProgram != programId) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Cannot unbind this shader program because it is not currently bound."
            );
        }

        GL20.glUseProgram(0);
    }

    @Override
    public void setTexture(
            String samplerName,
            int textureUnit,
            Texture texture) {

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot set a texture on an invalid shader program."
            );
        }

        if (samplerName == null || samplerName.isBlank()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Shader sampler name cannot be null or blank."
            );
        }

        if (texture == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Shader texture cannot be null."
            );
        }

        if (!(texture instanceof LwjglTexture lwjglTexture)) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Texture is not compatible with the LWJGL backend."
            );
        }

        if (!lwjglTexture.isValid()) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot bind an invalid texture."
            );
        }

        if (lwjglTexture.getBackend() != backend) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Texture belongs to a different graphics backend."
            );
        }

        TextureUsage usage =
                lwjglTexture.getDescriptor().getUsage();

        if (usage != TextureUsage.SAMPLED
                && usage != TextureUsage.SAMPLED_AND_RENDER_TARGET) {

            throw new GraphicsException(
                    GraphicsError.UNSUPPORTED_FEATURE,
                    "Texture usage does not permit shader sampling."
            );
        }

        backend.assertTextureCanBeSampled(lwjglTexture);

        int currentProgram = GL11.glGetInteger(
                GL20.GL_CURRENT_PROGRAM
        );

        if (currentProgram != programId) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Shader program must be bound before setting textures."
            );
        }

        if (textureUnit < 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Texture unit cannot be negative."
            );
        }

        int maximumTextureUnits = GL11.glGetInteger(
                GL20.GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS
        );

        if (textureUnit >= maximumTextureUnits) {
            throw new GraphicsException(
                    GraphicsError.UNSUPPORTED_FEATURE,
                    "Texture unit " + textureUnit
                            + " is outside the supported combined "
                            + "texture unit range of 0 to "
                            + (maximumTextureUnits - 1) + "."
            );
        }

        int uniformLocation = GL20.glGetUniformLocation(
                programId,
                samplerName
        );

        if (uniformLocation < 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Sampler uniform was not found or is inactive: "
                            + samplerName
            );
        }

        int previousActiveTexture = GL11.glGetInteger(
                GL13.GL_ACTIVE_TEXTURE
        );

        RuntimeException failure = null;

        try {

            GL20.glUniform1i(
                    uniformLocation,
                    textureUnit
            );

            GL13.glActiveTexture(
                    GL13.GL_TEXTURE0 + textureUnit
            );

            GL11.glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    lwjglTexture.getTextureId()
            );

        } catch (RuntimeException exception) {

            failure = exception;

        } finally {

            failure = attemptCleanup(
                    failure,
                    () -> GL13.glActiveTexture(previousActiveTexture)
            );
        }

        if (failure != null) {
            throw failure;
        }
    }

    private int getWritableUniformLocation(String uniformName) {

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot set a uniform on an invalid shader program."
            );
        }

        if (uniformName == null || uniformName.isBlank()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Shader uniform name cannot be null or blank."
            );
        }

        int currentProgram = GL11.glGetInteger(
                GL20.GL_CURRENT_PROGRAM
        );

        if (currentProgram != programId) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Shader program must be bound before setting uniforms."
            );
        }

        int uniformLocation = GL20.glGetUniformLocation(
                programId,
                uniformName
        );

        if (uniformLocation < 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Uniform was not found or is inactive: " + uniformName
            );
        }

        return uniformLocation;
    }

    @Override
    public void setInt(String uniformName, int value) {

        int location = getWritableUniformLocation(uniformName);
        GL20.glUniform1i(location, value);
    }

    @Override
    public void setFloat(String uniformName, float value) {

        int location = getWritableUniformLocation(uniformName);
        GL20.glUniform1f(location, value);
    }

    @Override
    public void setVector2(
            String uniformName,
            float x,
            float y) {

        int location = getWritableUniformLocation(uniformName);
        GL20.glUniform2f(location, x, y);
    }

    @Override
    public void setVector3(
            String uniformName,
            float x,
            float y,
            float z) {

        int location = getWritableUniformLocation(uniformName);
        GL20.glUniform3f(location, x, y, z);
    }

    @Override
    public void setVector4(
            String uniformName,
            float x,
            float y,
            float z,
            float w) {

        int location = getWritableUniformLocation(uniformName);
        GL20.glUniform4f(location, x, y, z, w);
    }

    @Override
    public void setMatrix4(
            String uniformName,
            Matrix4 matrix) {

        backend.assertContextCurrent();

        if (!valid) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    "Cannot set a matrix on an invalid shader program."
            );
        }

        if (uniformName == null || uniformName.isBlank()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Shader matrix uniform name cannot be null or blank."
            );
        }

        if (matrix == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Shader matrix cannot be null."
            );
        }

        int currentProgram = GL11.glGetInteger(
                GL20.GL_CURRENT_PROGRAM
        );

        if (currentProgram != programId) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Shader program must be bound before setting matrices."
            );
        }

        int uniformLocation = GL20.glGetUniformLocation(
                programId,
                uniformName
        );

        if (uniformLocation < 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Matrix uniform was not found or is inactive: "
                            + uniformName
            );
        }

        /*
         * GLMB Matrix4 stores elements in column-major order.
         * OpenGL therefore receives the matrix without transposition.
         */
        GL20.glUniformMatrix4fv(
                uniformLocation,
                false,
                matrix.toArray()
        );
    }

    @Override
    public void close() {

        if (!valid) {
            return;
        }

        backend.assertContextCurrent();

        int currentProgram = GL11.glGetInteger(
                GL20.GL_CURRENT_PROGRAM
        );

        if (currentProgram == programId) {
            GL20.glUseProgram(0);
        }

        /*
         * Only invalidate and unregister after deletion succeeds.
         * If deletion throws, the resource remains tracked and
         * another close attempt can be made.
         */
        GL20.glDeleteProgram(programId);

        programId = 0;
        valid = false;

        backend.unregisterShaderProgram(this);
    }
}
