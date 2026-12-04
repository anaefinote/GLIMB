
package com.glmb.core;

public interface GraphicsBackend {

    String getName();

    void initialize();

    GLMBCapabilities getCapabilities();

    boolean isInitialized();

    default Texture createTexture(TextureDescriptor descriptor) {
        throw new GraphicsException(
                GraphicsError.UNSUPPORTED_FEATURE,
                "Texture creation is not implemented by this backend."
        );
    }

    default RenderTarget createRenderTarget(
            RenderTargetDescriptor descriptor) {

        throw new GraphicsException(
                GraphicsError.UNSUPPORTED_FEATURE,
                "Render target creation is not implemented by this backend."
        );
    }

    default RenderPass beginRenderPass(RenderTarget target) {
        throw new GraphicsException(
                GraphicsError.UNSUPPORTED_FEATURE,
                "Render passes are not implemented by this backend."
        );
    }

    default ShaderProgram createShaderProgram(
            ShaderProgramDescriptor descriptor) {

        throw new GraphicsException(
                GraphicsError.UNSUPPORTED_FEATURE,
                "Shader program creation is not implemented by this backend."
        );
    }

    default GPUBuffer createBuffer(BufferDescriptor descriptor) {
        throw new GraphicsException(
                GraphicsError.UNSUPPORTED_FEATURE,
                "GPU buffer creation is not implemented by this backend."
        );
    }

    default VertexArray createVertexArray(
            VertexArrayDescriptor descriptor) {

        throw new GraphicsException(
                GraphicsError.UNSUPPORTED_FEATURE,
                "Vertex array creation is not implemented by this backend."
        );
    }

    void shutdown();
}
