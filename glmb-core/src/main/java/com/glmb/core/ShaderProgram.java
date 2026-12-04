
package com.glmb.core;

/**
 * Represents a compiled and linked GPU shader program.
 *
 * The implementation is owned by the graphics backend.
 * Native shader and program handles are never exposed
 * through this interface.
 */
public interface ShaderProgram extends AutoCloseable {

    /**
     * Returns the descriptor used to create this program.
     */
    ShaderProgramDescriptor getDescriptor();

    /**
     * Returns whether this shader program is valid.
     */
    boolean isValid();

    /**
     * Activates this shader program for subsequent
     * graphics commands.
     *
     * The calling thread must own the graphics context.
     */
    void bind();

    /**
     * Deactivates this shader program.
     *
     * Texture units this program bound with setTexture are released
     * too (where they still hold that texture), so a texture sampled
     * in one pass never blocks rendering into its target in the next.
     *
     * This operation is only valid when this program
     * is currently bound.
     *
     * The calling thread must own the graphics context.
     */
    void unbind();

    /**
     * Associates a sampled texture with a shader sampler.
     *
     * The texture unit identifies the logical texture
     * binding slot used by the graphics backend.
     *
     * The shader program must currently be bound.
     * The texture must be valid and compatible with
     * the backend that owns this shader program.
     *
     * The texture remains associated with the selected
     * texture unit until that binding is changed.
     *
     * @param samplerName name of the shader sampler uniform
     * @param textureUnit logical texture binding slot
     * @param texture texture to associate with the sampler
     */
    void setTexture(
            String samplerName,
            int textureUnit,
            Texture texture
    );

    /**
     * Sets a signed integer uniform in this shader program.
     * The shader program must currently be bound.
     *
     * @param uniformName name of the integer uniform
     * @param value integer value to upload
     */
    void setInt(String uniformName, int value);

    /**
     * Sets a floating-point scalar uniform in this shader program.
     * The shader program must currently be bound.
     *
     * @param uniformName name of the float uniform
     * @param value floating-point value to upload
     */
    void setFloat(String uniformName, float value);

    /**
     * Whether the program has an active uniform with this name.
     * Drivers remove uniforms the shader never uses, and which ones
     * differs between drivers, so code that applies a recorded set of
     * uniforms can check first instead of catching INVALID_ARGUMENT.
     *
     * @param uniformName uniform name, for example "uColor" or "uLights[2]"
     * @return true if setting it would succeed
     */
    boolean hasUniform(String uniformName);

    /**
     * Sets a two-component floating-point vector uniform.
     * The shader program must currently be bound.
     */
    void setVector2(String uniformName, float x, float y);

    /**
     * Sets a three-component floating-point vector uniform.
     * The shader program must currently be bound.
     */
    void setVector3(String uniformName, float x, float y, float z);

    /**
     * Sets a four-component floating-point vector uniform.
     * The shader program must currently be bound.
     */
    void setVector4(String uniformName, float x, float y, float z, float w);

    /**
     * Sets a 4x4 matrix uniform in this shader program.
     *
     * The matrix uses GLMB's column-major storage convention.
     * The shader program must currently be bound.
     *
     * The matrix is copied into the backend's uniform state;
     * subsequent changes to other matrix instances do not
     * affect the uploaded value.
     *
     * @param uniformName name of the matrix uniform
     * @param matrix matrix value to upload
     */
    void setMatrix4(
            String uniformName,
            Matrix4 matrix
    );

    /**
     * Releases the shader program and its associated
     * backend resources.
     */
    @Override
    void close();
}
