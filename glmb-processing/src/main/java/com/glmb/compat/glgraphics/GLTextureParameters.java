package com.glmb.compat.glgraphics;

/** GLGraphics' texture parameters: plain public fields, as sketches set them (also by reflection). */
public class GLTextureParameters {

    public int format = GLConstants.COLOR;
    public int minFilter = GLConstants.LINEAR;
    public int magFilter = GLConstants.LINEAR;
    public int wrappingU = GLConstants.CLAMP;
    public int wrappingV = GLConstants.CLAMP;

    public GLTextureParameters() {
    }
}
