
package com.glmb.graphics2d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * Backend-neutral 2D geometry canvas.
 *
 * Coordinates use a top-left origin.
 * Vertex layout: x, y, u, v, r, g, b, a, mode.
 */
public final class GLMB2DCanvas {

    public enum Mode {
        SOLID(0.0f), TEXT(1.0f), IMAGE(2.0f);

        private final float shaderValue;

        Mode(float shaderValue) {
            this.shaderValue = shaderValue;
        }

        public float shaderValue() {
            return shaderValue;
        }
    }

    public record Color(float r, float g, float b, float a) {
        public static final Color WHITE = new Color(1, 1, 1, 1);
        public static final Color BLACK = new Color(0, 0, 0, 1);
        public static final Color TRANSPARENT = new Color(0, 0, 0, 0);

        public Color {
            requireUnit(r, "r");
            requireUnit(g, "g");
            requireUnit(b, "b");
            requireUnit(a, "a");
        }

        private static void requireUnit(float value, String name) {
            if (!Float.isFinite(value) || value < 0 || value > 1) {
                throw new IllegalArgumentException(
                        name + " must be finite and between 0 and 1");
            }
        }
    }

    public record Rect(int x, int y, int width, int height) {
        public Rect {
            if (width < 0 || height < 0) {
                throw new IllegalArgumentException(
                        "Rectangle dimensions cannot be negative");
            }
        }

        public boolean isEmpty() {
            return width == 0 || height == 0;
        }

        public Rect intersect(Rect other) {
            Objects.requireNonNull(other, "other");

            long left = Math.max((long) x, other.x);
            long top = Math.max((long) y, other.y);
            long right = Math.min(
                    (long) x + width,
                    (long) other.x + other.width);
            long bottom = Math.min(
                    (long) y + height,
                    (long) other.y + other.height);

            if (right <= left || bottom <= top) {
                return new Rect(clampToInt(left), clampToInt(top), 0, 0);
            }

            return new Rect(
                    clampToInt(left),
                    clampToInt(top),
                    clampToInt(right - left),
                    clampToInt(bottom - top));
        }

        private static int clampToInt(long value) {
            return (int) Math.max(
                    Integer.MIN_VALUE,
                    Math.min(Integer.MAX_VALUE, value));
        }
    }

    public record Vertex(
            float x, float y,
            float u, float v,
            float r, float g, float b, float a,
            float mode) {
    }

    public record Segment(
            int firstVertex,
            int vertexCount,
            Rect clip) {

        public Segment {
            if (firstVertex < 0 || vertexCount < 0) {
                throw new IllegalArgumentException(
                        "Vertex range cannot be negative");
            }
            Objects.requireNonNull(clip, "clip");
        }
    }

    public record Frame(
            int viewportWidth,
            int viewportHeight,
            List<Vertex> vertices,
            List<Segment> segments) {

        public Frame {
            if (viewportWidth <= 0 || viewportHeight <= 0) {
                throw new IllegalArgumentException(
                        "Viewport dimensions must be positive");
            }
            vertices = List.copyOf(vertices);
            segments = List.copyOf(segments);
        }

        public int vertexCount() {
            return vertices.size();
        }

        public int drawSegmentCount() {
            return segments.size();
        }
    }

    private static final int CORNER_SEGMENTS = 8;
    private static final float TWO_PI = (float) (Math.PI * 2.0);

    private final int viewportWidth;
    private final int viewportHeight;

    private final List<Vertex> vertices = new ArrayList<>();
    private final List<Segment> segments = new ArrayList<>();
    private final Deque<Rect> clips = new ArrayDeque<>();

    private boolean frameFinished;

    public GLMB2DCanvas(int viewportWidth, int viewportHeight) {
        if (viewportWidth <= 0 || viewportHeight <= 0) {
            throw new IllegalArgumentException(
                    "Viewport dimensions must be positive");
        }

        this.viewportWidth = viewportWidth;
        this.viewportHeight = viewportHeight;
        beginFrame();
    }

    public void beginFrame() {
        vertices.clear();
        segments.clear();
        clips.clear();
        clips.push(new Rect(0, 0, viewportWidth, viewportHeight));
        frameFinished = false;
    }

    public int viewportWidth() {
        return viewportWidth;
    }

    public int viewportHeight() {
        return viewportHeight;
    }

    public int vertexCount() {
        return vertices.size();
    }

    public int clipDepth() {
        return clips.size();
    }

    public Rect currentClip() {
        return clips.peek();
    }

    public Rect pushClip(int x, int y, int width, int height) {
        ensureRecording();

        Rect requested = new Rect(x, y, width, height);
        Rect effective = clips.peek().intersect(requested);

        clips.push(effective);
        return effective;
    }

    public void popClip() {
        ensureRecording();

        if (clips.size() <= 1) {
            throw new IllegalStateException(
                    "Cannot pop the viewport clip");
        }

        clips.pop();
    }

    public void rect(
            float x, float y,
            float width, float height,
            Color color) {

        ensureRecording();
        Objects.requireNonNull(color, "color");

        if (!positiveFinite(width) || !positiveFinite(height)) {
            return;
        }

        float x2 = x + width;
        float y2 = y + height;

        triangle(x, y, x2, y, x2, y2, color);
        triangle(x, y, x2, y2, x, y2, color);
    }

    public void roundedRect(
            float x, float y,
            float width, float height,
            float radius,
            Color color) {

        ensureRecording();
        Objects.requireNonNull(color, "color");

        if (!positiveFinite(width) || !positiveFinite(height)) {
            return;
        }

        if (!Float.isFinite(radius)) {
            throw new IllegalArgumentException(
                    "Radius must be finite");
        }

        float r = Math.max(
                0,
                Math.min(radius, Math.min(width, height) * 0.5f));

        if (r <= 0) {
            rect(x, y, width, height, color);
            return;
        }

        float centerX = x + width * 0.5f;
        float centerY = y + height * 0.5f;

        float[][] corners = {
                {x + width - r, y + r, -90},
                {x + width - r, y + height - r, 0},
                {x + r, y + height - r, 90},
                {x + r, y + r, 180}
        };

        List<float[]> perimeter = new ArrayList<>(
                CORNER_SEGMENTS * 4 + 1);

        for (float[] corner : corners) {
            float start = (float) Math.toRadians(corner[2]);

            for (int i = 0; i <= CORNER_SEGMENTS; i++) {
                float angle = start
                        + (float) (Math.PI * 0.5)
                        * i / CORNER_SEGMENTS;

                float px = corner[0]
                        + (float) Math.cos(angle) * r;
                float py = corner[1]
                        + (float) Math.sin(angle) * r;

                perimeter.add(new float[]{px, py});
            }
        }

        for (int i = 0; i < perimeter.size(); i++) {
            float[] p0 = perimeter.get(i);
            float[] p1 = perimeter.get((i + 1) % perimeter.size());

            triangle(
                    centerX, centerY,
                    p0[0], p0[1],
                    p1[0], p1[1],
                    color);
        }
    }

    public void circle(
            float centerX, float centerY,
            float radius,
            Color color) {

        ensureRecording();
        Objects.requireNonNull(color, "color");

        if (!Float.isFinite(radius)) {
            throw new IllegalArgumentException(
                    "Radius must be finite");
        }

        if (radius <= 0) {
            return;
        }

        int count = 48;

        for (int i = 0; i < count; i++) {
            float a0 = TWO_PI * i / count;
            float a1 = TWO_PI * (i + 1) / count;

            triangle(
                    centerX, centerY,
                    centerX + (float) Math.cos(a0) * radius,
                    centerY + (float) Math.sin(a0) * radius,
                    centerX + (float) Math.cos(a1) * radius,
                    centerY + (float) Math.sin(a1) * radius,
                    color);
        }
    }

    public void line(
            float x1, float y1,
            float x2, float y2,
            float thickness,
            Color color) {

        ensureRecording();
        Objects.requireNonNull(color, "color");

        if (!Float.isFinite(thickness) || thickness < 0) {
            throw new IllegalArgumentException(
                    "Line thickness must be finite and non-negative");
        }

        if (thickness == 0) {
            return;
        }

        float dx = x2 - x1;
        float dy = y2 - y1;
        float length = (float) Math.sqrt(dx * dx + dy * dy);

        if (length <= 0.00001f) {
            return;
        }

        float half = thickness * 0.5f;
        float nx = -dy / length * half;
        float ny = dx / length * half;

        float ax = x1 + nx;
        float ay = y1 + ny;
        float bx = x2 + nx;
        float by = y2 + ny;
        float cx = x2 - nx;
        float cy = y2 - ny;
        float dx2 = x1 - nx;
        float dy2 = y1 - ny;

        triangle(ax, ay, bx, by, cx, cy, color);
        triangle(ax, ay, cx, cy, dx2, dy2, color);
    }

    public void image(
            float x, float y,
            float width, float height,
            float u0, float v0,
            float u1, float v1,
            Color tint) {

        ensureRecording();
        Objects.requireNonNull(tint, "tint");

        if (!positiveFinite(width) || !positiveFinite(height)) {
            return;
        }

        float x2 = x + width;
        float y2 = y + height;

        imageTriangle(
                x, y, u0, v0,
                x2, y, u1, v0,
                x2, y2, u1, v1,
                tint);

        imageTriangle(
                x, y, u0, v0,
                x2, y2, u1, v1,
                x, y2, u0, v1,
                tint);
    }

    /**
     * Draws proportional SDF text at the original font size.
     * x is the pen position; baselineY is the text baseline.
     */
    public void text(
            String value,
            float x,
            float baselineY,
            GLMB2DFont font,
            Color color,
            float tracking) {

        text(value, x, baselineY, font, color, tracking, 1.0f);
    }

    /**
     * Draws proportional SDF text at a chosen scale.
     *
     * Scale affects glyph geometry, bearings, advance and tracking.
     * The baseline position itself remains unchanged.
     */
    public void text(
            String value,
            float x,
            float baselineY,
            GLMB2DFont font,
            Color color,
            float tracking,
            float scale) {

        ensureRecording();
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(font, "font");
        Objects.requireNonNull(color, "color");

        if (!Float.isFinite(x) || !Float.isFinite(baselineY)) {
            throw new IllegalArgumentException(
                    "Text position must be finite");
        }

        if (!Float.isFinite(tracking)) {
            throw new IllegalArgumentException(
                    "Text tracking must be finite");
        }

        requireScale(scale);

        float penX = x;

        for (int i = 0; i < value.length(); i++) {
            GLMB2DFont.Glyph glyph = font.glyph(value.charAt(i));

            if (glyph.visible()) {
                float left = penX
                        + glyph.leftBearing() * scale;

                float top = baselineY
                        + glyph.topBearing() * scale;

                float right = left + glyph.width() * scale;
                float bottom = top + glyph.height() * scale;

                textQuad(
                        left, top, right, bottom,
                        glyph.u0(), glyph.v0(),
                        glyph.u1(), glyph.v1(),
                        color);
            }

            penX += (glyph.advance() + tracking) * scale;
        }
    }

    /**
     * Returns the proportional text width at the original font size.
     */
    public float textWidth(
            String value,
            GLMB2DFont font,
            float tracking) {

        return textWidth(value, font, tracking, 1.0f);
    }

    /**
     * Returns proportional text width at the requested scale.
     */
    public float textWidth(
            String value,
            GLMB2DFont font,
            float tracking,
            float scale) {

        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(font, "font");

        if (!Float.isFinite(tracking)) {
            throw new IllegalArgumentException(
                    "Text tracking must be finite");
        }

        requireScale(scale);

        float width = 0;

        for (int i = 0; i < value.length(); i++) {
            width += font.glyph(value.charAt(i)).advance();

            if (i + 1 < value.length()) {
                width += tracking;
            }
        }

        return width * scale;
    }

    public void triangle(
            float x1, float y1,
            float x2, float y2,
            float x3, float y3,
            Color color) {

        ensureRecording();
        Objects.requireNonNull(color, "color");

        addVertex(x1, y1, 0, 0, color, Mode.SOLID);
        addVertex(x2, y2, 0, 0, color, Mode.SOLID);
        addVertex(x3, y3, 0, 0, color, Mode.SOLID);
    }

    public Frame finish() {
        ensureRecording();
        frameFinished = true;

        return new Frame(
                viewportWidth,
                viewportHeight,
                vertices,
                segments);
    }

    private void textQuad(
            float left, float top,
            float right, float bottom,
            float u0, float v0,
            float u1, float v1,
            Color color) {

        addVertex(left, top, u0, v0, color, Mode.TEXT);
        addVertex(right, top, u1, v0, color, Mode.TEXT);
        addVertex(right, bottom, u1, v1, color, Mode.TEXT);

        addVertex(left, top, u0, v0, color, Mode.TEXT);
        addVertex(right, bottom, u1, v1, color, Mode.TEXT);
        addVertex(left, bottom, u0, v1, color, Mode.TEXT);
    }

    private void imageTriangle(
            float x1, float y1, float u1, float v1,
            float x2, float y2, float u2, float v2,
            float x3, float y3, float u3, float v3,
            Color color) {

        addVertex(x1, y1, u1, v1, color, Mode.IMAGE);
        addVertex(x2, y2, u2, v2, color, Mode.IMAGE);
        addVertex(x3, y3, u3, v3, color, Mode.IMAGE);
    }

    private void addVertex(
            float x, float y,
            float u, float v,
            Color color,
            Mode mode) {

        ensureRecording();

        if (!Float.isFinite(x) || !Float.isFinite(y)
                || !Float.isFinite(u) || !Float.isFinite(v)) {
            throw new IllegalArgumentException(
                    "Vertex coordinates and UVs must be finite");
        }

        ensureSegment();

        vertices.add(new Vertex(
                x, y, u, v,
                color.r(), color.g(), color.b(), color.a(),
                mode.shaderValue()));

        Segment previous = segments.get(segments.size() - 1);

        segments.set(
                segments.size() - 1,
                new Segment(
                        previous.firstVertex(),
                        previous.vertexCount() + 1,
                        previous.clip()));
    }

    private void ensureSegment() {
        Rect clip = clips.peek();

        if (segments.isEmpty()) {
            segments.add(new Segment(vertices.size(), 0, clip));
            return;
        }

        Segment previous = segments.get(segments.size() - 1);
        int previousEnd = previous.firstVertex()
                + previous.vertexCount();

        if (!previous.clip().equals(clip)
                || previousEnd != vertices.size()) {
            segments.add(new Segment(vertices.size(), 0, clip));
        }
    }

    private void ensureRecording() {
        if (frameFinished) {
            throw new IllegalStateException(
                    "Frame is finished; call beginFrame() before drawing");
        }
    }

    private static void requireScale(float scale) {
        if (!Float.isFinite(scale) || scale <= 0) {
            throw new IllegalArgumentException(
                    "Text scale must be finite and greater than zero");
        }
    }

    private static boolean positiveFinite(float value) {
        return Float.isFinite(value) && value > 0;
    }
}
