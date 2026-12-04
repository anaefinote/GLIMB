
package com.glmb.graphics2d;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.Objects;

/**
 * Backend-neutral renderer preparation stage.
 *
 * Converts an immutable canvas frame into direct, interleaved
 * vertex memory while preserving ordered clipping segments.
 *
 * Vertex layout:
 * x, y, u, v, r, g, b, a, mode
 *
 * Nine floats / 36 bytes per vertex.
 */
public final class GLMB2DRenderer {

    public static final int FLOATS_PER_VERTEX = 9;
    public static final int BYTES_PER_FLOAT = Float.BYTES;
    public static final int BYTES_PER_VERTEX =
            FLOATS_PER_VERTEX * BYTES_PER_FLOAT;

    public static final class RenderPacket {

        private final int viewportWidth;
        private final int viewportHeight;
        private final int vertexCount;
        private final ByteBuffer vertexBytes;
        private final FloatBuffer vertexData;
        private final List<GLMB2DCanvas.Segment> segments;

        private RenderPacket(
                int viewportWidth,
                int viewportHeight,
                int vertexCount,
                ByteBuffer vertexBytes,
                List<GLMB2DCanvas.Segment> segments) {

            this.viewportWidth = viewportWidth;
            this.viewportHeight = viewportHeight;
            this.vertexCount = vertexCount;

            this.vertexBytes = vertexBytes
                    .asReadOnlyBuffer()
                    .order(ByteOrder.nativeOrder());

            this.vertexData = this.vertexBytes
                    .asFloatBuffer()
                    .asReadOnlyBuffer();

            this.segments = List.copyOf(segments);
        }

        public int viewportWidth() {
            return viewportWidth;
        }

        public int viewportHeight() {
            return viewportHeight;
        }

        public int vertexCount() {
            return vertexCount;
        }

        public int segmentCount() {
            return segments.size();
        }

        public int vertexStrideFloats() {
            return FLOATS_PER_VERTEX;
        }

        public int vertexStrideBytes() {
            return BYTES_PER_VERTEX;
        }

        public int dataSizeBytes() {
            return Math.multiplyExact(vertexCount, BYTES_PER_VERTEX);
        }

        /**
         * Direct read-only byte view, ready for GPUBuffer.upload().
         */
        public ByteBuffer vertexBytes() {
            ByteBuffer view = vertexBytes
                    .asReadOnlyBuffer()
                    .order(ByteOrder.nativeOrder());
            view.position(0);
            return view;
        }

        /**
         * Direct read-only float view for inspection and testing.
         */
        public FloatBuffer vertexData() {
            FloatBuffer view = vertexData.asReadOnlyBuffer();
            view.position(0);
            return view;
        }

        public List<GLMB2DCanvas.Segment> segments() {
            return segments;
        }
    }

    public RenderPacket prepare(GLMB2DCanvas.Frame frame) {
        Objects.requireNonNull(frame, "frame");

        List<GLMB2DCanvas.Vertex> vertices = frame.vertices();
        List<GLMB2DCanvas.Segment> segments = frame.segments();

        validateSegments(vertices.size(), segments);

        int floatCount = Math.multiplyExact(
                vertices.size(),
                FLOATS_PER_VERTEX);

        int byteCount = Math.multiplyExact(
                floatCount,
                BYTES_PER_FLOAT);

        ByteBuffer bytes = ByteBuffer
                .allocateDirect(byteCount)
                .order(ByteOrder.nativeOrder());

        FloatBuffer data = bytes.asFloatBuffer();

        for (GLMB2DCanvas.Vertex vertex : vertices) {
            data.put(vertex.x());
            data.put(vertex.y());
            data.put(vertex.u());
            data.put(vertex.v());
            data.put(vertex.r());
            data.put(vertex.g());
            data.put(vertex.b());
            data.put(vertex.a());
            data.put(vertex.mode());
        }

        bytes.limit(byteCount);
        bytes.position(0);

        return new RenderPacket(
                frame.viewportWidth(),
                frame.viewportHeight(),
                vertices.size(),
                bytes,
                segments);
    }

    private static void validateSegments(
            int vertexCount,
            List<GLMB2DCanvas.Segment> segments) {

        int expectedFirstVertex = 0;

        for (GLMB2DCanvas.Segment segment : segments) {
            Objects.requireNonNull(segment, "segment");

            if (segment.firstVertex() != expectedFirstVertex) {
                throw new IllegalArgumentException(
                        "Draw segments must be contiguous and ordered. "
                                + "Expected first vertex "
                                + expectedFirstVertex
                                + " but received "
                                + segment.firstVertex());
            }

            if (segment.vertexCount() <= 0) {
                throw new IllegalArgumentException(
                        "Draw segments must contain at least one vertex.");
            }

            if (segment.vertexCount() % 3 != 0) {
                throw new IllegalArgumentException(
                        "Triangle draw segment vertex count "
                                + "must be divisible by three.");
            }

            expectedFirstVertex = Math.addExact(
                    expectedFirstVertex,
                    segment.vertexCount());

            if (expectedFirstVertex > vertexCount) {
                throw new IllegalArgumentException(
                        "Draw segment extends beyond the vertex buffer.");
            }
        }

        if (expectedFirstVertex != vertexCount) {
            throw new IllegalArgumentException(
                    "Draw segments cover "
                            + expectedFirstVertex
                            + " vertices, but frame contains "
                            + vertexCount + ".");
        }

        if (vertexCount == 0 && !segments.isEmpty()) {
            throw new IllegalArgumentException(
                    "An empty frame cannot contain draw segments.");
        }
    }
}
