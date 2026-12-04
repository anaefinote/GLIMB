package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.glmb.core.BlendState;
import com.glmb.core.BufferDescriptor;
import com.glmb.core.BufferUsage;
import com.glmb.core.GPUBuffer;
import com.glmb.core.GraphicsBackend;
import com.glmb.core.PrimitiveTopology;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.ShaderProgram;
import com.glmb.core.ShaderProgramDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.VertexArray;
import com.glmb.core.VertexArrayDescriptor;
import com.glmb.core.VertexAttribute;
import com.glmb.core.VertexFormat;
import com.glmb.core.VertexLayout;

/**
 * The Camcorder Previz render core on GLMB: trace, accumulate, bloom extract,
 * bloom blur, display. It follows CamcorderPreviz.pde's runSample(), runBloom(),
 * blurPass() and runDisplay() step for step, with the sketch's own shaders.
 *
 *   accumulation  two RGBA16F targets, ping-ponged (GLGraphics allocated RGBA16F)
 *   bloom         two RGBA16F targets: extract into A, then 3 x (blur A to B horizontally, B to A vertically)
 *   display       one RGBA8 target
 *
 * Every pass overwrites every pixel with blending off, as the sketch does.
 */
public final class PrevizRenderCore implements AutoCloseable {

    /** Sampler uniforms are bound with setTexture, never from recorded values. */
    static final Set<String> SAMPLERS = Set.of("uPrev", "uChannel0", "uChannel1");

    public final int width;
    public final int height;

    private final ShaderProgram trace;
    private final ShaderProgram extract;
    private final ShaderProgram blur;
    private final ShaderProgram display;

    private final Map<String, String> traceTypes;
    private final Map<String, String> displayTypes;

    private RenderTarget accumCurr;
    private RenderTarget accumPrev;          // newest accumulation after each sample, as in the sketch
    private final RenderTarget bloomA;
    private final RenderTarget bloomB;
    private final RenderTarget finalTarget;

    private final GPUBuffer vertexBuffer;
    private final VertexArray quad;

    int skippedUniforms;

    public PrevizRenderCore(
            GraphicsBackend backend,
            int width,
            int height,
            String raytraceGlsl,
            String extractGlsl,
            String blurGlsl,
            String displayGlsl) {

        this.width = width;
        this.height = height;

        trace = program(backend, raytraceGlsl);
        extract = program(backend, extractGlsl);
        blur = program(backend, blurGlsl);
        display = program(backend, displayGlsl);

        traceTypes = PrevizShaderTranslator.uniformTypes(raytraceGlsl);
        displayTypes = PrevizShaderTranslator.uniformTypes(displayGlsl);

        accumCurr = backend.createRenderTarget(new RenderTargetDescriptor(width, height, TextureFormat.RGBA16F));
        accumPrev = backend.createRenderTarget(new RenderTargetDescriptor(width, height, TextureFormat.RGBA16F));
        bloomA = backend.createRenderTarget(new RenderTargetDescriptor(width, height, TextureFormat.RGBA16F));
        bloomB = backend.createRenderTarget(new RenderTargetDescriptor(width, height, TextureFormat.RGBA16F));
        finalTarget = backend.createRenderTarget(new RenderTargetDescriptor(width, height, TextureFormat.RGBA8));

        // pass.vert drew a -1..1 quad with texcoords 0..1; a full-screen triangle gives the same vTexCoord at every pixel centre.
        vertexBuffer = backend.createBuffer(new BufferDescriptor(3L * 4L * Float.BYTES, BufferUsage.VERTEX));
        ByteBuffer v = ByteBuffer.allocateDirect(3 * 4 * Float.BYTES).order(ByteOrder.nativeOrder());
        v.putFloat(-1f).putFloat(-1f).putFloat(0f).putFloat(0f);
        v.putFloat(3f).putFloat(-1f).putFloat(2f).putFloat(0f);
        v.putFloat(-1f).putFloat(3f).putFloat(0f).putFloat(2f);
        v.flip();
        vertexBuffer.upload(0L, v);
        quad = backend.createVertexArray(new VertexArrayDescriptor(
                vertexBuffer,
                null,
                new VertexLayout(
                        List.of(
                                new VertexAttribute(0, VertexFormat.FLOAT32X2, 0),
                                new VertexAttribute(1, VertexFormat.FLOAT32X2, 2 * Float.BYTES)),
                        4 * Float.BYTES)));

        clear(accumCurr);
        clear(accumPrev);
    }

    private static ShaderProgram program(GraphicsBackend backend, String glsl120) {
        return backend.createShaderProgram(ShaderProgramDescriptor.forLanguage(
                backend.getShaderLanguage(),
                PrevizShaderTranslator.PASS_VERTEX_BODY,
                PrevizShaderTranslator.fragmentBody(glsl120)));
    }

    private void clear(RenderTarget t) {
        try (RenderPass pass = t.beginPass()) {
            pass.clear(0f, 0f, 0f, 0f);
        }
    }

    public RenderTarget accumulation() {
        return accumPrev;
    }

    public RenderTarget bloom() {
        return bloomA;
    }

    public RenderTarget output() {
        return finalTarget;
    }

    /**
     * Uploads the scene: every recorded uniform of the trace shader except the samplers
     * and the per-sample ones (uN, uFrame, uMoving), which traceSample sets.
     */
    public void setScene(Map<String, double[]> traceUniforms) {
        trace.bind();
        try {
            for (Map.Entry<String, double[]> e : traceUniforms.entrySet()) {
                String name = e.getKey();
                if (SAMPLERS.contains(name) || name.equals("uN") || name.equals("uFrame") || name.equals("uMoving")) {
                    continue;
                }
                apply(trace, traceTypes, name, e.getValue());
            }
            trace.setVector3("uResolution", (float) width, (float) height, 1f);
        } finally {
            trace.unbind();
        }
    }

    /** runSample(): one sample into accumCurr, reading accumPrev, then swap (newest is accumPrev). */
    public void traceSample(int n, int frame, boolean moving) {
        trace.bind();
        try {
            try (RenderPass pass = accumCurr.beginPass()) {
                pass.setBlendState(BlendState.DISABLED);
                trace.setTexture("uPrev", 1, accumPrev.getColorTexture());
                trace.setFloat("uN", (float) n);
                trace.setFloat("uFrame", (float) frame);
                trace.setFloat("uMoving", moving ? 1f : 0f);
                pass.draw(quad, PrimitiveTopology.TRIANGLES, 0, 3);
            }
        } finally {
            trace.unbind();
        }
        RenderTarget t = accumCurr;
        accumCurr = accumPrev;
        accumPrev = t;
    }

    /**
     * runSample() for a live sketch: one sample into accumCurr reading accumPrev (bound as uPrev
     * on unit 1), with every other uniform set by the caller while the trace program is bound;
     * then swap, so the newest accumulation is accumPrev again.
     */
    public void traceSample(java.util.function.Consumer<ShaderProgram> uniforms) {
        trace.bind();
        try {
            try (RenderPass pass = accumCurr.beginPass()) {
                pass.setBlendState(BlendState.DISABLED);
                trace.setTexture("uPrev", 1, accumPrev.getColorTexture());
                uniforms.accept(trace);
                pass.draw(quad, PrimitiveTopology.TRIANGLES, 0, 3);
            }
        } finally {
            trace.unbind();
        }
        RenderTarget t = accumCurr;
        accumCurr = accumPrev;
        accumPrev = t;
    }

    /** runDisplay() for a live sketch: accumulation on unit 0, bloom on unit 1, other uniforms by the caller. */
    public void displayPass(java.util.function.Consumer<ShaderProgram> uniforms) {
        display.bind();
        try {
            try (RenderPass pass = finalTarget.beginPass()) {
                pass.setBlendState(BlendState.DISABLED);
                display.setTexture("uChannel0", 0, accumPrev.getColorTexture());
                display.setTexture("uChannel1", 1, bloomA.getColorTexture());
                uniforms.accept(display);
                pass.draw(quad, PrimitiveTopology.TRIANGLES, 0, 3);
            }
        } finally {
            display.unbind();
        }
    }

    /** runBloom(): extract the over-bright part of the newest accumulation, then 3 x (horizontal + vertical) box blur. */
    public void bloomPasses(float threshold, int radius) {
        extract.bind();
        try {
            try (RenderPass pass = bloomA.beginPass()) {
                pass.setBlendState(BlendState.DISABLED);
                extract.setTexture("uChannel0", 1, accumPrev.getColorTexture());
                extract.setFloat("uThresh", threshold);
                pass.draw(quad, PrimitiveTopology.TRIANGLES, 0, 3);
            }
        } finally {
            extract.unbind();
        }
        for (int i = 0; i < 3; i++) {
            blurPass(bloomB, bloomA, 1f / width, 0f, radius);
            blurPass(bloomA, bloomB, 0f, 1f / height, radius);
        }
    }

    private void blurPass(RenderTarget dst, RenderTarget src, float dx, float dy, int radius) {
        blur.bind();
        try {
            try (RenderPass pass = dst.beginPass()) {
                pass.setBlendState(BlendState.DISABLED);
                blur.setTexture("uChannel0", 1, src.getColorTexture());
                blur.setVector3("uDir", dx, dy, 0f);
                blur.setFloat("uRad", (float) radius);
                pass.draw(quad, PrimitiveTopology.TRIANGLES, 0, 3);
            }
        } finally {
            blur.unbind();
        }
    }

    /**
     * runDisplay(): accumulation (unit 0) + bloom (unit 1) to the RGBA8 output.
     * The recorded display uniforms are applied; uTexel is set exactly from the size.
     */
    public void displayPass(Map<String, double[]> displayUniforms) {
        display.bind();
        try {
            try (RenderPass pass = finalTarget.beginPass()) {
                pass.setBlendState(BlendState.DISABLED);
                for (Map.Entry<String, double[]> e : displayUniforms.entrySet()) {
                    if (!SAMPLERS.contains(e.getKey())) {
                        apply(display, displayTypes, e.getKey(), e.getValue());
                    }
                }
                display.setVector3("uTexel", 1f / width, 1f / height, 0f);
                display.setTexture("uChannel0", 0, accumPrev.getColorTexture());
                display.setTexture("uChannel1", 1, bloomA.getColorTexture());
                pass.draw(quad, PrimitiveTopology.TRIANGLES, 0, 3);
            }
        } finally {
            display.unbind();
        }
    }

    /** Sets one recorded uniform by its declared GLSL type; skips uniforms this driver removed. */
    private void apply(ShaderProgram p, Map<String, String> types, String name, double[] v) {
        if (!p.hasUniform(name)) {
            skippedUniforms++;
            return;
        }
        String type = types.get(PrevizShaderTranslator.baseName(name));
        if (type == null) {
            throw new IllegalStateException("No declaration found for uniform " + name);
        }
        switch (type) {
            case "float":
                p.setFloat(name, (float) v[0]);
                break;
            case "vec2":
                p.setVector2(name, (float) v[0], (float) v[1]);
                break;
            case "vec3":
                p.setVector3(name, (float) v[0], (float) v[1], (float) v[2]);
                break;
            case "vec4":
                p.setVector4(name, (float) v[0], (float) v[1], (float) v[2], (float) v[3]);
                break;
            case "int":
            case "bool":
                p.setInt(name, (int) Math.round(v[0]));
                break;
            default:
                throw new IllegalStateException("Uniform " + name + " has unsupported type " + type);
        }
    }

    @Override
    public void close() {
        quad.close();
        vertexBuffer.close();
        finalTarget.close();
        bloomB.close();
        bloomA.close();
        accumPrev.close();
        accumCurr.close();
        display.close();
        blur.close();
        extract.close();
        trace.close();
    }
}
