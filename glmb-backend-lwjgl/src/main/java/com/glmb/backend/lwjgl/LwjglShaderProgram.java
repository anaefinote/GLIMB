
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

    /** texture unit -> texture id, for every unit setTexture bound while this program was in use */
    private final java.util.Map<Integer, Integer> boundTextureUnits = new java.util.LinkedHashMap<>();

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

            createdProgramId = backend.gl().glCreateProgram();

            if (createdProgramId == 0) {
                throw new GraphicsException(
                        GraphicsError.RESOURCE_CREATION_FAILED,
                        "OpenGL failed to create a shader program."
                );
            }

            backend.gl().glAttachShader(
                    createdProgramId,
                    vertexShaderId
            );

            backend.gl().glAttachShader(
                    createdProgramId,
                    fragmentShaderId
            );

            backend.gl().glLinkProgram(createdProgramId);

            int linkStatus = backend.gl().glGetProgrami(
                    createdProgramId,
                    GL20.GL_LINK_STATUS
            );

            if (linkStatus == GL11.GL_FALSE) {

                String log = backend.gl().glGetProgramInfoLog(
                        createdProgramId
                );

                throw new GraphicsException(
                        GraphicsError.SHADER_LINK_FAILED,
                        "Shader program linking failed:\n" + log
                );
            }

            backend.gl().glDetachShader(
                    createdProgramId,
                    vertexShaderId
            );

            backend.gl().glDetachShader(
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
                        () -> backend.gl().glDeleteShader(shaderId)
                );
            }

            if (fragmentShaderId != 0) {

                final int shaderId = fragmentShaderId;

                failure = attemptCleanup(
                        failure,
                        () -> backend.gl().glDeleteShader(shaderId)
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
                        () -> backend.gl().glDeleteProgram(failedProgramId)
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

        int shaderId = backend.gl().glCreateShader(shaderType);

        if (shaderId == 0) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_CREATION_FAILED,
                    "OpenGL failed to create the " + stageName + " shader."
            );
        }

        try {

            backend.gl().glShaderSource(
                    shaderId,
                    backend.adaptShaderSource(
                            source,
                            shaderType == GL20.GL_FRAGMENT_SHADER
                    )
            );

            backend.gl().glCompileShader(shaderId);

            int compileStatus = backend.gl().glGetShaderi(
                    shaderId,
                    GL20.GL_COMPILE_STATUS
            );

            if (compileStatus == GL11.GL_FALSE) {

                String log = backend.gl().glGetShaderInfoLog(shaderId);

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
                    () -> backend.gl().glDeleteShader(shaderId)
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

        backend.gl().glUseProgram(programId);
        backend.noteProgram(programId);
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

        if (!isCurrent()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Cannot unbind this shader program because it is not currently bound."
            );
        }

        backend.gl().glUseProgram(0);
        backend.noteProgram(0);
        releaseBoundTextures();
    }

    /**
     * Unbinds the textures this program bound with setTexture, on units that
     * still hold them. Without this, a texture sampled in one pass stays bound,
     * and a ping-pong loop that next renders INTO that texture's target is
     * (correctly) rejected by the render-target feedback guard.
     */
    private void releaseBoundTextures() {
        if (boundTextureUnits.isEmpty()) {
            return;
        }
        int previousActiveTexture = backend.gl().glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        RuntimeException failure = null;
        try {
            for (java.util.Map.Entry<Integer, Integer> e : boundTextureUnits.entrySet()) {
                backend.gl().glActiveTexture(GL13.GL_TEXTURE0 + e.getKey());
                if (backend.gl().glGetInteger(GL11.GL_TEXTURE_BINDING_2D) == e.getValue()) {
                    backend.gl().glBindTexture(GL11.GL_TEXTURE_2D, 0);
                }
            }
        } catch (RuntimeException exception) {
            failure = exception;
        } finally {
            boundTextureUnits.clear();
            failure = attemptCleanup(
                    failure,
                    () -> backend.gl().glActiveTexture(previousActiveTexture)
            );
        }
        if (failure != null) {
            throw failure;
        }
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

        if (!isCurrent()) {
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

        int maximumTextureUnits = backend.gl().glGetInteger(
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

        int uniformLocation = location(samplerName);

        if (uniformLocation < 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Sampler uniform was not found or is inactive: "
                            + samplerName
            );
        }

        int previousActiveTexture = backend.gl().glGetInteger(
                GL13.GL_ACTIVE_TEXTURE
        );

        RuntimeException failure = null;

        try {

            backend.gl().glUniform1i(
                    uniformLocation,
                    textureUnit
            );

            backend.gl().glActiveTexture(
                    GL13.GL_TEXTURE0 + textureUnit
            );

            backend.gl().glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    lwjglTexture.getTextureId()
            );

            boundTextureUnits.put(textureUnit, lwjglTexture.getTextureId());
            backend.noteTextureUnit(textureUnit);

        } catch (RuntimeException exception) {

            failure = exception;

        } finally {

            failure = attemptCleanup(
                    failure,
                    () -> backend.gl().glActiveTexture(previousActiveTexture)
            );
        }

        if (failure != null) {
            throw failure;
        }
    }

    /**
     * Whether this program is the one in use. GLMB's own record answers first; only when it says
     * no is the driver asked (that keeps programs bound by raw GL code working). Code that changes
     * the program with raw GL calls while GLMB has one bound must rebind it through GLMB.
     */
    private boolean isCurrent() {
        if (backend.trackedProgram() == programId) {
            return true;
        }
        int current = backend.gl().glGetInteger(GL20.GL_CURRENT_PROGRAM);
        backend.noteProgram(current);
        return current == programId;
    }

    /** Uniform locations never change after linking, so each name is looked up once. */
    private final java.util.HashMap<String, Integer> locations = new java.util.HashMap<>();

    private int location(String uniformName) {
        Integer loc = locations.get(uniformName);
        if (loc == null) {
            loc = backend.gl().glGetUniformLocation(programId, uniformName);
            locations.put(uniformName, loc);
        }
        return loc;
    }

    @Override
    public boolean hasUniform(String uniformName) {

        backend.assertContextCurrent();

        if (!valid || uniformName == null || uniformName.isBlank()) {
            return false;
        }

        return location(uniformName) >= 0;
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

        if (!isCurrent()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Shader program must be bound before setting uniforms."
            );
        }

        int uniformLocation = location(uniformName);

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
        backend.gl().glUniform1i(location, value);
    }

    @Override
    public void setFloat(String uniformName, float value) {

        int location = getWritableUniformLocation(uniformName);
        backend.gl().glUniform1f(location, value);
    }

    @Override
    public void setVector2(
            String uniformName,
            float x,
            float y) {

        int location = getWritableUniformLocation(uniformName);
        backend.gl().glUniform2f(location, x, y);
    }

    @Override
    public void setVector3(
            String uniformName,
            float x,
            float y,
            float z) {

        int location = getWritableUniformLocation(uniformName);
        backend.gl().glUniform3f(location, x, y, z);
    }

    @Override
    public void setVector4(
            String uniformName,
            float x,
            float y,
            float z,
            float w) {

        int location = getWritableUniformLocation(uniformName);
        backend.gl().glUniform4f(location, x, y, z, w);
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

        if (!isCurrent()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "Shader program must be bound before setting matrices."
            );
        }

        int uniformLocation = location(uniformName);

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
        backend.gl().glUniformMatrix4fv(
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

        if (isCurrent()) {
            backend.gl().glUseProgram(0);
            backend.noteProgram(0);
        }

        /*
         * Only invalidate and unregister after deletion succeeds.
         * If deletion throws, the resource remains tracked and
         * another close attempt can be made.
         */
        backend.gl().glDeleteProgram(programId);

        programId = 0;
        valid = false;

        backend.unregisterShaderProgram(this);
    }
}
