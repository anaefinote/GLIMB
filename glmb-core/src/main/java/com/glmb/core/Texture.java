
package com.glmb.core;

import java.nio.ByteBuffer;

/**
 * Represents a backend-neutral GPU texture resource.
 *
 * Implementations are responsible for managing the
 * underlying graphics resource.
 */
public interface Texture extends AutoCloseable {

    /**
     * Returns the texture descriptor.
     */
    TextureDescriptor getDescriptor();

    /**
     * Returns whether the texture resource is valid
     * and available for use.
     */
    boolean isValid();

    /**
     * Uploads pixel data for the entire texture.
     *
     * Pixel data must be supplied in the format
     * described by the texture descriptor.
     *
     * The source buffer's position is not modified.
     *
     * @param pixelData pixel data to upload
     */
    void upload(ByteBuffer pixelData);

    /**
     * Applies filtering and wrapping parameters to this texture.
     *
     * @param sampler immutable sampler configuration
     */
    void setSampler(TextureSamplerDescriptor sampler);

    /**
     * Generates the complete mipmap chain from the texture's current
     * level-zero image. A subsequent successful upload invalidates
     * the generated mipmaps.
     */
    void generateMipmaps();

    /**
     * Releases the underlying graphics resource.
     */
    @Override
    void close();
}
