
package com.glmb.graphics2d;

import com.glmb.core.*;

import java.util.List;
import java.util.Objects;

/**
 * GPU submission layer for GLMB 2D.
 *
 * Supports solid geometry, sampled images, and signed-distance-field text.
 * All geometry shares one vertex upload and preserves ordered clip segments.
 */
public final class GLMB2DGpuRenderer implements AutoCloseable {

    private final GraphicsBackend backend;
    private final int width;
    private final int height;
    private final int maxVertices;

    private final ShaderProgram shader;
    private final GPUBuffer vertexBuffer;
    private final VertexArray vertexArray;
    private final RenderTarget renderTarget;

    private boolean closed;

    public record RenderStats(
            int vertices,
            int drawCalls,
            int uploads,
            int segments) {
    }

    private record GeometryRequirements(
            boolean images,
            boolean text) {
    }

    // Shader bodies are version-less; the backend's ShaderLanguage
    // supplies the #version (and ES precision) header.
    private static final String VERTEX_SHADER = """
            layout(location = 0) in vec2 aPosition;
            layout(location = 1) in vec2 aUV;
            layout(location = 2) in vec4 aColor;
            layout(location = 3) in float aMode;

            uniform vec2 uViewport;

            out vec2 vUV;
            out vec4 vColor;
            flat out float vMode;

            void main() {
                vec2 ndc;
                ndc.x = (aPosition.x / uViewport.x) * 2.0 - 1.0;
                ndc.y = 1.0 - (aPosition.y / uViewport.y) * 2.0;

                gl_Position = vec4(ndc, 0.0, 1.0);

                vUV = aUV;
                vColor = aColor;
                vMode = aMode;
            }
            """;

    private static final String FRAGMENT_SHADER = """
            in vec2 vUV;
            in vec4 vColor;
            flat in float vMode;

            uniform sampler2D uImage;
            uniform sampler2D uFont;

            out vec4 fragmentColor;

            void main() {
                if (vMode > 1.5) {
                    // Image geometry.
                    fragmentColor = texture(uImage, vUV) * vColor;

                } else if (vMode > 0.5) {
                    // SDF text geometry. The distance field is in alpha.
                    float distanceValue = texture(uFont, vUV).a;
                    float pixelWidth = max(fwidth(distanceValue), 0.0005);

                    float coverage = smoothstep(
                            0.5 - pixelWidth,
                            0.5 + pixelWidth,
                            distanceValue);

                    fragmentColor = vec4(
                            vColor.rgb,
                            vColor.a * coverage);

                } else {
                    // Solid geometry.
                    fragmentColor = vColor;
                }
            }
            """;

    public GLMB2DGpuRenderer(
            GraphicsBackend backend,
            int width,
            int height,
            int maxVertices) {

        this.backend = Objects.requireNonNull(backend, "backend");

        if (!backend.isInitialized()) {
            throw new GraphicsException(
                    GraphicsError.INVALID_STATE,
                    "GLMB backend must be initialized before creating the 2D renderer.");
        }

        if (width <= 0 || height <= 0 || maxVertices <= 0) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Renderer dimensions and vertex capacity must be positive.");
        }

        this.width = width;
        this.height = height;
        this.maxVertices = maxVertices;

        ShaderProgram createdShader = null;
        GPUBuffer createdBuffer = null;
        VertexArray createdArray = null;
        RenderTarget createdTarget = null;

        try {
            createdShader = backend.createShaderProgram(
                    ShaderProgramDescriptor.forLanguage(
                            backend.getShaderLanguage(),
                            VERTEX_SHADER,
                            FRAGMENT_SHADER));

            createdBuffer = backend.createBuffer(
                    new BufferDescriptor(
                            Math.multiplyExact(
                                    (long) maxVertices,
                                    GLMB2DRenderer.BYTES_PER_VERTEX),
                            BufferUsage.VERTEX));

            VertexLayout layout = new VertexLayout(
                    List.of(
                            new VertexAttribute(
                                    0,
                                    VertexFormat.FLOAT32X2,
                                    0),
                            new VertexAttribute(
                                    1,
                                    VertexFormat.FLOAT32X2,
                                    2 * Float.BYTES),
                            new VertexAttribute(
                                    2,
                                    VertexFormat.FLOAT32X4,
                                    4 * Float.BYTES),
                            new VertexAttribute(
                                    3,
                                    VertexFormat.FLOAT32,
                                    8 * Float.BYTES)),
                    GLMB2DRenderer.BYTES_PER_VERTEX);

            createdArray = backend.createVertexArray(
                    new VertexArrayDescriptor(
                            createdBuffer,
                            null,
                            layout));

            createdTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            width,
                            height,
                            TextureFormat.RGBA8));

            shader = createdShader;
            vertexBuffer = createdBuffer;
            vertexArray = createdArray;
            renderTarget = createdTarget;

        } catch (RuntimeException failure) {
            closeQuietly(createdTarget);
            closeQuietly(createdArray);
            closeQuietly(createdBuffer);
            closeQuietly(createdShader);
            throw failure;
        }
    }

    /**
     * Backwards-compatible solid-only render entry point.
     */
    public RenderStats render(
            GLMB2DRenderer.RenderPacket packet,
            float clearRed,
            float clearGreen,
            float clearBlue,
            float clearAlpha) {

        return render(
                packet,
                null,
                null,
                clearRed,
                clearGreen,
                clearBlue,
                clearAlpha);
    }

    /**
     * Backwards-compatible solid and image render entry point.
     */
    public RenderStats render(
            GLMB2DRenderer.RenderPacket packet,
            Texture imageTexture,
            float clearRed,
            float clearGreen,
            float clearBlue,
            float clearAlpha) {

        return render(
                packet,
                imageTexture,
                null,
                clearRed,
                clearGreen,
                clearBlue,
                clearAlpha);
    }

    /**
     * Renders solid shapes, images, and SDF text.
     *
     * All image vertices use imageTexture.
     * All text vertices use fontTexture.
     *
     * The complete frame is uploaded once. Each ordered clip segment
     * is submitted as a separate draw call.
     */
    public RenderStats render(
            GLMB2DRenderer.RenderPacket packet,
            Texture imageTexture,
            Texture fontTexture,
            float clearRed,
            float clearGreen,
            float clearBlue,
            float clearAlpha) {

        ensureOpen();
        Objects.requireNonNull(packet, "packet");

        if (packet.viewportWidth() != width
                || packet.viewportHeight() != height) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Frame dimensions do not match the renderer target.");
        }

        validateClearColor(
                clearRed,
                clearGreen,
                clearBlue,
                clearAlpha);

        if (packet.vertexCount() > maxVertices) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    "Frame requires " + packet.vertexCount()
                            + " vertices, but renderer capacity is "
                            + maxVertices + ".");
        }

        GeometryRequirements requirements = validateGeometry(packet);

        if (requirements.images()) {
            validateSampledTexture(imageTexture, "Image");
        }

        if (requirements.text()) {
            validateSampledTexture(fontTexture, "Font");
        }

        int uploads = 0;

        if (packet.vertexCount() > 0) {
            vertexBuffer.upload(0, packet.vertexBytes());
            uploads = 1;
        }

        int drawCalls = 0;

        shader.bind();

        try {
            shader.setVector2(
                    "uViewport",
                    (float) width,
                    (float) height);

            if (requirements.images()) {
                shader.setTexture("uImage", 0, imageTexture);
            }

            if (requirements.text()) {
                shader.setTexture("uFont", 1, fontTexture);
            }

            try (RenderPass pass = renderTarget.beginPass()) {
                pass.setViewport(new Viewport(0, 0, width, height));
                pass.setDepthState(DepthState.DISABLED);
                pass.setCullState(CullState.DISABLED);
                pass.setBlendState(BlendState.ALPHA_BLENDING);
                pass.setScissorState(ScissorState.DISABLED);

                pass.clear(
                        clearRed,
                        clearGreen,
                        clearBlue,
                        clearAlpha);

                for (GLMB2DCanvas.Segment segment : packet.segments()) {
                    pass.setScissorState(
                            toScissorState(segment.clip()));

                    pass.draw(
                            vertexArray,
                            PrimitiveTopology.TRIANGLES,
                            segment.firstVertex(),
                            segment.vertexCount());

                    drawCalls++;
                }
            }

        } finally {
            shader.unbind();
        }

        return new RenderStats(
                packet.vertexCount(),
                drawCalls,
                uploads,
                packet.segmentCount());
    }

    private GeometryRequirements validateGeometry(
            GLMB2DRenderer.RenderPacket packet) {

        var data = packet.vertexData();

        boolean hasImages = false;
        boolean hasText = false;

        for (int vertex = 0; vertex < packet.vertexCount(); vertex++) {
            float mode = data.get(
                    vertex * GLMB2DRenderer.FLOATS_PER_VERTEX + 8);

            if (mode == GLMB2DCanvas.Mode.SOLID.shaderValue()) {
                continue;
            }

            if (mode == GLMB2DCanvas.Mode.IMAGE.shaderValue()) {
                hasImages = true;
                continue;
            }

            if (mode == GLMB2DCanvas.Mode.TEXT.shaderValue()) {
                hasText = true;
                continue;
            }

            throw new GraphicsException(
                    GraphicsError.UNSUPPORTED_FEATURE,
                    "The frame contains an unsupported 2D geometry mode: "
                            + mode);
        }

        return new GeometryRequirements(hasImages, hasText);
    }

    private void validateSampledTexture(
            Texture texture,
            String label) {

        if (texture == null) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    label + " geometry requires a sampled texture.");
        }

        if (!texture.isValid()) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_NOT_READY,
                    label + " texture is not valid.");
        }

        TextureUsage usage = texture.getDescriptor().getUsage();

        if (usage != TextureUsage.SAMPLED
                && usage != TextureUsage.SAMPLED_AND_RENDER_TARGET) {
            throw new GraphicsException(
                    GraphicsError.INVALID_ARGUMENT,
                    label + " texture must support sampling.");
        }
    }

    private ScissorState toScissorState(GLMB2DCanvas.Rect rect) {
        Objects.requireNonNull(rect, "clip rectangle");

        int bottomLeftY = height - rect.y() - rect.height();

        return new ScissorState(
                true,
                rect.x(),
                bottomLeftY,
                rect.width(),
                rect.height());
    }

    private static void validateClearColor(
            float red,
            float green,
            float blue,
            float alpha) {

        float[] values = {red, green, blue, alpha};

        for (float value : values) {
            if (!Float.isFinite(value)
                    || value < 0.0f
                    || value > 1.0f) {
                throw new GraphicsException(
                        GraphicsError.INVALID_ARGUMENT,
                        "Clear color components must be finite and between zero and one.");
            }
        }
    }

    public RenderTarget getRenderTarget() {
        ensureOpen();
        return renderTarget;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getMaxVertices() {
        return maxVertices;
    }

    public boolean isOpen() {
        return !closed;
    }

    private void ensureOpen() {
        if (closed) {
            throw new GraphicsException(
                    GraphicsError.RESOURCE_ALREADY_DISPOSED,
                    "GLMB 2D GPU renderer is closed.");
        }
    }

    private static void closeQuietly(AutoCloseable resource) {
        if (resource == null) {
            return;
        }

        try {
            resource.close();
        } catch (Exception ignored) {
            // Preserve the original resource-creation failure.
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }

        closed = true;

        closeQuietly(renderTarget);
        closeQuietly(vertexArray);
        closeQuietly(vertexBuffer);
        closeQuietly(shader);
    }
}
