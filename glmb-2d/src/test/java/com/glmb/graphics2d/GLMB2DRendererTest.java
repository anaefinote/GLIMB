
package com.glmb.graphics2d;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ReadOnlyBufferException;

import static org.junit.jupiter.api.Assertions.*;

class GLMB2DRendererTest {

    private final GLMB2DRenderer renderer =
            new GLMB2DRenderer();

    private static final GLMB2DCanvas.Color WHITE =
            GLMB2DCanvas.Color.WHITE;

    @Test
    void packsRectangleIntoNineFloatVertices() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);
        canvas.rect(10, 20, 100, 50, WHITE);

        GLMB2DRenderer.RenderPacket packet =
                renderer.prepare(canvas.finish());

        assertEquals(6, packet.vertexCount());
        assertEquals(9, packet.vertexStrideFloats());
        assertEquals(36, packet.vertexStrideBytes());
        assertEquals(216, packet.dataSizeBytes());
        assertEquals(1, packet.segmentCount());
    }

    @Test
    void preservesVertexAttributeOrder() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        GLMB2DCanvas.Color color =
                new GLMB2DCanvas.Color(
                        0.1f, 0.2f, 0.3f, 0.4f);

        canvas.triangle(
                11, 22,
                33, 44,
                55, 66,
                color);

        GLMB2DRenderer.RenderPacket packet =
                renderer.prepare(canvas.finish());

        FloatBuffer data = packet.vertexData();

        assertEquals(27, data.remaining());

        assertEquals(11.0f, data.get(0));
        assertEquals(22.0f, data.get(1));
        assertEquals(0.0f, data.get(2));
        assertEquals(0.0f, data.get(3));

        assertEquals(0.1f, data.get(4), 0.00001f);
        assertEquals(0.2f, data.get(5), 0.00001f);
        assertEquals(0.3f, data.get(6), 0.00001f);
        assertEquals(0.4f, data.get(7), 0.00001f);
        assertEquals(0.0f, data.get(8));
    }

    @Test
    void vertexDataIsDirectAndReadOnly() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);
        canvas.rect(0, 0, 100, 100, WHITE);

        GLMB2DRenderer.RenderPacket packet =
                renderer.prepare(canvas.finish());

        FloatBuffer data = packet.vertexData();

        assertTrue(data.isDirect());
        assertTrue(data.isReadOnly());

        assertThrows(
                ReadOnlyBufferException.class,
                () -> data.put(0, 123.0f));
    }

    @Test
    void vertexDataReturnsFreshPositionedView() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);
        canvas.rect(0, 0, 100, 100, WHITE);

        GLMB2DRenderer.RenderPacket packet =
                renderer.prepare(canvas.finish());

        FloatBuffer first = packet.vertexData();
        first.position(9);

        FloatBuffer second = packet.vertexData();

        assertEquals(0, second.position());
        assertEquals(54, second.remaining());
    }

    @Test
    void byteDataIsDirectReadOnlyAndCorrectlySized() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);
        canvas.rect(0, 0, 100, 100, WHITE);

        GLMB2DRenderer.RenderPacket packet =
                renderer.prepare(canvas.finish());

        ByteBuffer bytes = packet.vertexBytes();

        assertTrue(bytes.isDirect());
        assertTrue(bytes.isReadOnly());
        assertEquals(216, bytes.remaining());

        assertThrows(
                ReadOnlyBufferException.class,
                () -> bytes.put(0, (byte) 1));
    }

    @Test
    void byteAndFloatViewsShareTheSameData() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);
        canvas.rect(10, 20, 100, 50, WHITE);

        GLMB2DRenderer.RenderPacket packet =
                renderer.prepare(canvas.finish());

        assertEquals(
                packet.dataSizeBytes(),
                packet.vertexBytes().remaining());

        assertEquals(
                packet.vertexCount() * 9,
                packet.vertexData().remaining());
    }

    @Test
    void preservesViewportDimensions() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(1280, 720);
        canvas.rect(0, 0, 10, 10, WHITE);

        GLMB2DRenderer.RenderPacket packet =
                renderer.prepare(canvas.finish());

        assertEquals(1280, packet.viewportWidth());
        assertEquals(720, packet.viewportHeight());
    }

    @Test
    void preservesClipSegmentOrder() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(1000, 700);

        canvas.rect(0, 0, 1000, 700, WHITE);

        canvas.pushClip(100, 100, 400, 300);
        canvas.rect(100, 100, 400, 300, WHITE);

        canvas.pushClip(200, 150, 100, 100);
        canvas.circle(250, 200, 30, WHITE);

        canvas.popClip();
        canvas.line(100, 200, 500, 200, 3, WHITE);

        canvas.popClip();
        canvas.rect(0, 650, 1000, 50, WHITE);

        GLMB2DRenderer.RenderPacket packet =
                renderer.prepare(canvas.finish());

        assertEquals(5, packet.segmentCount());

        assertEquals(0, packet.segments().get(0).firstVertex());
        assertEquals(6, packet.segments().get(0).vertexCount());

        assertEquals(12, packet.segments().get(2).firstVertex());
        assertEquals(144, packet.segments().get(2).vertexCount());

        assertEquals(
                new GLMB2DCanvas.Rect(200, 150, 100, 100),
                packet.segments().get(2).clip());
    }

    @Test
    void imageModeSurvivesPacking() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        canvas.image(
                10, 20, 200, 100,
                0.0f, 0.0f, 1.0f, 1.0f,
                WHITE);

        GLMB2DRenderer.RenderPacket packet =
                renderer.prepare(canvas.finish());

        FloatBuffer data = packet.vertexData();

        for (int vertex = 0; vertex < 6; vertex++) {
            assertEquals(
                    GLMB2DCanvas.Mode.IMAGE.shaderValue(),
                    data.get(vertex * 9 + 8));
        }
    }

    @Test
    void handlesEmptyFrame() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        GLMB2DRenderer.RenderPacket packet =
                renderer.prepare(canvas.finish());

        assertEquals(0, packet.vertexCount());
        assertEquals(0, packet.segmentCount());
        assertEquals(0, packet.dataSizeBytes());
        assertEquals(0, packet.vertexData().remaining());
        assertEquals(0, packet.vertexBytes().remaining());
    }

    @Test
    void rejectsNullFrame() {
        assertThrows(
                NullPointerException.class,
                () -> renderer.prepare(null));
    }
}
