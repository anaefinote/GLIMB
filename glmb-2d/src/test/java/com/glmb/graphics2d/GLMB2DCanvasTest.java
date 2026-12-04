
package com.glmb.graphics2d;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GLMB2DCanvasTest {

    private static final GLMB2DCanvas.Color WHITE =
            GLMB2DCanvas.Color.WHITE;

    @Test
    void startsWithViewportClip() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(1000, 700);

        assertEquals(1, canvas.clipDepth());
        assertEquals(
                new GLMB2DCanvas.Rect(0, 0, 1000, 700),
                canvas.currentClip());
        assertEquals(0, canvas.vertexCount());
    }

    @Test
    void rectangleProducesSixVertices() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        canvas.rect(10, 20, 100, 50, WHITE);

        assertEquals(6, canvas.vertexCount());

        GLMB2DCanvas.Frame frame = canvas.finish();

        assertEquals(6, frame.vertexCount());
        assertEquals(1, frame.drawSegmentCount());

        assertEquals(10.0f, frame.vertices().get(0).x());
        assertEquals(20.0f, frame.vertices().get(0).y());

        assertEquals(
                GLMB2DCanvas.Mode.SOLID.shaderValue(),
                frame.vertices().get(0).mode());
    }

    @Test
    void imageProducesTexturedVertices() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        canvas.image(
                10, 20, 200, 100,
                0.0f, 0.0f, 1.0f, 1.0f,
                WHITE);

        GLMB2DCanvas.Frame frame = canvas.finish();

        assertEquals(6, frame.vertexCount());

        for (GLMB2DCanvas.Vertex vertex : frame.vertices()) {
            assertEquals(
                    GLMB2DCanvas.Mode.IMAGE.shaderValue(),
                    vertex.mode());
        }

        assertEquals(0.0f, frame.vertices().get(0).u());
        assertEquals(0.0f, frame.vertices().get(0).v());
    }

    @Test
    void roundedRectangleProducesTriangleFan() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        canvas.roundedRect(20, 30, 200, 100, 16, WHITE);

        GLMB2DCanvas.Frame frame = canvas.finish();

        assertEquals(108, frame.vertexCount());
    }

    @Test
    void circleProducesFortyEightTriangles() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        canvas.circle(100, 100, 40, WHITE);

        assertEquals(144, canvas.vertexCount());
    }

    @Test
    void lineProducesTwoTriangles() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        canvas.line(10, 10, 100, 100, 4, WHITE);

        assertEquals(6, canvas.vertexCount());
    }

    @Test
    void nestedClipsIntersectCorrectly() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(1000, 700);

        GLMB2DCanvas.Rect outer =
                canvas.pushClip(100, 100, 400, 300);

        assertEquals(
                new GLMB2DCanvas.Rect(100, 100, 400, 300),
                outer);

        GLMB2DCanvas.Rect inner =
                canvas.pushClip(250, 200, 300, 250);

        assertEquals(
                new GLMB2DCanvas.Rect(250, 200, 250, 200),
                inner);

        assertEquals(3, canvas.clipDepth());

        canvas.popClip();

        assertEquals(outer, canvas.currentClip());
        assertEquals(2, canvas.clipDepth());

        canvas.popClip();

        assertEquals(
                new GLMB2DCanvas.Rect(0, 0, 1000, 700),
                canvas.currentClip());
    }

    @Test
    void clipsAreIntersectedWithViewport() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        GLMB2DCanvas.Rect clip =
                canvas.pushClip(700, 500, 300, 300);

        assertEquals(
                new GLMB2DCanvas.Rect(700, 500, 100, 100),
                clip);
    }

    @Test
    void completelyOutsideClipBecomesEmpty() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        GLMB2DCanvas.Rect clip =
                canvas.pushClip(900, 700, 100, 100);

        assertTrue(clip.isEmpty());
        assertEquals(0, clip.width());
        assertEquals(0, clip.height());
    }

    @Test
    void clipChangesCreateOrderedDrawSegments() {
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

        GLMB2DCanvas.Frame frame = canvas.finish();

        assertEquals(5, frame.drawSegmentCount());

        assertEquals(0, frame.segments().get(0).firstVertex());
        assertEquals(6, frame.segments().get(0).vertexCount());

        assertEquals(6, frame.segments().get(1).firstVertex());
        assertEquals(6, frame.segments().get(1).vertexCount());

        assertEquals(12, frame.segments().get(2).firstVertex());
        assertEquals(144, frame.segments().get(2).vertexCount());

        assertEquals(156, frame.segments().get(3).firstVertex());
        assertEquals(6, frame.segments().get(3).vertexCount());

        assertEquals(162, frame.segments().get(4).firstVertex());
        assertEquals(6, frame.segments().get(4).vertexCount());

        assertEquals(
                new GLMB2DCanvas.Rect(100, 100, 400, 300),
                frame.segments().get(1).clip());

        assertEquals(
                new GLMB2DCanvas.Rect(200, 150, 100, 100),
                frame.segments().get(2).clip());
    }

    @Test
    void adjacentGeometryWithSameClipSharesSegment() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        canvas.rect(0, 0, 100, 100, WHITE);
        canvas.circle(200, 200, 20, WHITE);
        canvas.line(10, 10, 100, 100, 2, WHITE);

        GLMB2DCanvas.Frame frame = canvas.finish();

        assertEquals(1, frame.drawSegmentCount());
        assertEquals(156, frame.vertexCount());
    }

    @Test
    void frameIsAnImmutableSnapshot() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        canvas.rect(0, 0, 100, 100, WHITE);

        GLMB2DCanvas.Frame frame = canvas.finish();

        assertThrows(
                UnsupportedOperationException.class,
                () -> frame.vertices().clear());

        assertThrows(
                UnsupportedOperationException.class,
                () -> frame.segments().clear());
    }

    @Test
    void drawingAfterFinishIsRejected() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        canvas.finish();

        assertThrows(
                IllegalStateException.class,
                () -> canvas.rect(0, 0, 10, 10, WHITE));
    }

    @Test
    void beginFrameResetsGeometryAndClipStack() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        canvas.pushClip(100, 100, 200, 200);
        canvas.rect(100, 100, 100, 100, WHITE);
        canvas.finish();

        canvas.beginFrame();

        assertEquals(0, canvas.vertexCount());
        assertEquals(1, canvas.clipDepth());

        assertEquals(
                new GLMB2DCanvas.Rect(0, 0, 800, 600),
                canvas.currentClip());

        canvas.rect(0, 0, 20, 20, WHITE);

        assertEquals(6, canvas.vertexCount());
    }

    @Test
    void viewportDimensionsMustBePositive() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new GLMB2DCanvas(0, 600));

        assertThrows(
                IllegalArgumentException.class,
                () -> new GLMB2DCanvas(800, -1));
    }

    @Test
    void negativeClipDimensionsAreRejected() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        assertThrows(
                IllegalArgumentException.class,
                () -> canvas.pushClip(10, 10, -1, 20));
    }

    @Test
    void viewportClipCannotBePopped() {
        GLMB2DCanvas canvas = new GLMB2DCanvas(800, 600);

        assertThrows(
                IllegalStateException.class,
                canvas::popClip);
    }

    @Test
    void invalidColorComponentsAreRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new GLMB2DCanvas.Color(
                        1.2f, 0.0f, 0.0f, 1.0f));

        assertThrows(
                IllegalArgumentException.class,
                () -> new GLMB2DCanvas.Color(
                        0.0f, Float.NaN, 0.0f, 1.0f));
    }
}
