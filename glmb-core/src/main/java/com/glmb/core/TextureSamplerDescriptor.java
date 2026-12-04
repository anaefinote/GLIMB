package com.glmb.core;

import java.util.Objects;

/**
 * Immutable filtering and wrapping configuration for a texture.
 *
 * Magnification filtering is restricted to NEAREST or LINEAR.
 * Mipmap filters are valid for minification only.
 */
public final class TextureSamplerDescriptor {

    private final TextureFilter minificationFilter;
    private final TextureFilter magnificationFilter;
    private final TextureWrap wrapS;
    private final TextureWrap wrapT;

    public TextureSamplerDescriptor(
            TextureFilter minificationFilter,
            TextureFilter magnificationFilter,
            TextureWrap wrapS,
            TextureWrap wrapT) {

        this.minificationFilter =
                Objects.requireNonNull(minificationFilter, "minificationFilter");
        this.magnificationFilter =
                Objects.requireNonNull(magnificationFilter, "magnificationFilter");
        this.wrapS = Objects.requireNonNull(wrapS, "wrapS");
        this.wrapT = Objects.requireNonNull(wrapT, "wrapT");

        if (magnificationFilter.requiresMipmaps()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Magnification filtering cannot use mipmap filters."
            );
        }
    }

    public TextureFilter getMinificationFilter() {
        return minificationFilter;
    }

    public TextureFilter getMagnificationFilter() {
        return magnificationFilter;
    }

    public TextureWrap getWrapS() {
        return wrapS;
    }

    public TextureWrap getWrapT() {
        return wrapT;
    }
}
