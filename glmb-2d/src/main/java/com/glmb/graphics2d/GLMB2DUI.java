
package com.glmb.graphics2d;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Reusable UI drawing and interaction helpers for GLMB 2D.
 *
 * This class combines GLMB2DCanvas drawing with GLMB2DInput controls.
 * Controls are registered once and retain their state across frames.
 *
 * Coordinates use the canvas top-left coordinate system.
 */
public final class GLMB2DUI {

    private static final float DEFAULT_TRACKING = 0.15f;

    private final GLMB2DCanvas canvas;
    private final GLMB2DInput input;
    private final GLMB2DFont font;

    private final Map<String, GLMB2DInput.ControlType> registered =
            new HashMap<>();

    public GLMB2DUI(
            GLMB2DCanvas canvas,
            GLMB2DInput input,
            GLMB2DFont font) {

        this.canvas = Objects.requireNonNull(canvas, "canvas");
        this.input = Objects.requireNonNull(input, "input");
        this.font = Objects.requireNonNull(font, "font");
    }

    /**
     * Draws a bordered panel or card.
     */
    public void panel(
            float x,
            float y,
            float width,
            float height,
            float radius,
            GLMB2DCanvas.Color background,
            GLMB2DCanvas.Color border) {

        requireGeometry(x, y, width, height, radius);
        Objects.requireNonNull(background, "background");
        Objects.requireNonNull(border, "border");

        canvas.roundedRect(
                x, y, width, height, radius, border);

        float inset = 1.0f;

        if (width > inset * 2 && height > inset * 2) {
            canvas.roundedRect(
                    x + inset,
                    y + inset,
                    width - inset * 2,
                    height - inset * 2,
                    Math.max(0, radius - inset),
                    background);
        }
    }

    /**
     * Draws a text label at the supplied baseline.
     */
    public void label(
            String text,
            float x,
            float baselineY,
            float scale,
            GLMB2DCanvas.Color color) {

        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(color, "color");

        canvas.text(
                text,
                x,
                baselineY,
                font,
                color,
                DEFAULT_TRACKING,
                scale);
    }

    /**
     * Draws a horizontally centered label inside a rectangle.
     */
    public void centeredLabel(
            String text,
            float x,
            float y,
            float width,
            float height,
            float scale,
            GLMB2DCanvas.Color color) {

        requireGeometry(x, y, width, height, 0);
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(color, "color");

        float textWidth = canvas.textWidth(
                text, font, DEFAULT_TRACKING, scale);

        float textX = x + (width - textWidth) * 0.5f;
        float baselineY = centeredBaseline(y, height, scale);

        label(text, textX, baselineY, scale, color);
    }

    /**
     * Draws an interactive button.
     *
     * The button is registered with GLMB2DInput on first use.
     * Its hover and pressed appearance comes from the input state.
     *
     * @return true on the frame the button was clicked
     */
    public boolean button(
            String id,
            float x,
            float y,
            float width,
            float height,
            float radius,
            String text,
            float textScale) {

        requireGeometry(x, y, width, height, radius);
        Objects.requireNonNull(text, "text");

        registerButton(id);

        GLMB2DInput.Rect bounds =
                new GLMB2DInput.Rect(x, y, width, height);

        input.setBounds(id, bounds);

        GLMB2DInput.Control control = input.control(id);

        GLMB2DCanvas.Color border =
                new GLMB2DCanvas.Color(
                        0.22f, 0.31f, 0.43f, 1);

        GLMB2DCanvas.Color fill =
                new GLMB2DCanvas.Color(
                        0.105f, 0.135f, 0.18f, 1);

        GLMB2DCanvas.Color textColor =
                new GLMB2DCanvas.Color(
                        0.88f, 0.92f, 1, 1);

        if (!control.enabled()) {
            border = new GLMB2DCanvas.Color(
                    0.16f, 0.18f, 0.22f, 1);

            fill = new GLMB2DCanvas.Color(
                    0.075f, 0.085f, 0.105f, 1);

            textColor = new GLMB2DCanvas.Color(
                    0.38f, 0.42f, 0.49f, 1);

        } else if (control.pressed()) {
            border = new GLMB2DCanvas.Color(
                    0.20f, 0.70f, 0.92f, 1);

            fill = new GLMB2DCanvas.Color(
                    0.09f, 0.27f, 0.36f, 1);

        } else if (control.hovered()) {
            border = new GLMB2DCanvas.Color(
                    0.24f, 0.68f, 0.91f, 1);

            fill = new GLMB2DCanvas.Color(
                    0.12f, 0.20f, 0.28f, 1);
        }

        panel(
                x, y, width, height,
                radius, fill, border);

        centeredLabel(
                text,
                x, y, width, height,
                textScale, textColor);

        return id.equals(input.lastFrame().clickedId());
    }

    /**
     * Draws a slider with a label, track, fill and knob.
     *
     * The slider's interactive hit area is the lower portion
     * of the supplied rectangle.
     *
     * @return current normalized slider value from 0.0 to 1.0
     */
    public double slider(
            String id,
            float x,
            float y,
            float width,
            float height,
            String text,
            double initialValue,
            float textScale) {

        requireGeometry(x, y, width, height, 0);
        Objects.requireNonNull(text, "text");

        if (!Double.isFinite(initialValue)) {
            throw new IllegalArgumentException(
                    "Initial slider value must be finite");
        }

        registerSlider(id, initialValue);

        float trackHeight = Math.max(8, height * 0.16f);
        float trackY = y + height * 0.72f;
        float trackWidth = width;

        GLMB2DInput.Rect bounds =
                new GLMB2DInput.Rect(
                        x,
                        trackY - trackHeight,
                        trackWidth,
                        trackHeight * 2.0f);

        input.setBounds(id, bounds);

        GLMB2DInput.Control control = input.control(id);
        double value = input.sliderValue(id);

        GLMB2DCanvas.Color labelColor =
                new GLMB2DCanvas.Color(
                        0.78f, 0.83f, 0.91f, 1);

        GLMB2DCanvas.Color trackColor =
                new GLMB2DCanvas.Color(
                        0.12f, 0.15f, 0.20f, 1);

        GLMB2DCanvas.Color fillColor =
                new GLMB2DCanvas.Color(
                        0.12f, 0.65f, 0.88f, 1);

        GLMB2DCanvas.Color knobColor =
                new GLMB2DCanvas.Color(
                        0.80f, 0.93f, 1, 1);

        if (!control.enabled()) {
            labelColor = new GLMB2DCanvas.Color(
                    0.38f, 0.42f, 0.49f, 1);

            fillColor = new GLMB2DCanvas.Color(
                    0.25f, 0.32f, 0.38f, 1);

            knobColor = new GLMB2DCanvas.Color(
                    0.48f, 0.53f, 0.59f, 1);

        } else if (control.hovered() || control.pressed()) {
            fillColor = new GLMB2DCanvas.Color(
                    0.18f, 0.78f, 1, 1);
        }

        label(text, x, y + height * 0.30f,
                textScale, labelColor);

        canvas.roundedRect(
                x,
                trackY - trackHeight * 0.5f,
                trackWidth,
                trackHeight,
                trackHeight * 0.5f,
                trackColor);

        float filledWidth = (float) (trackWidth * value);

        if (filledWidth > 0.5f) {
            canvas.roundedRect(
                    x,
                    trackY - trackHeight * 0.5f,
                    filledWidth,
                    trackHeight,
                    trackHeight * 0.5f,
                    fillColor);
        }

        float knobX = x + filledWidth;
        float knobRadius = Math.max(5, trackHeight * 0.85f);

        canvas.circle(
                knobX,
                trackY,
                knobRadius + 2,
                new GLMB2DCanvas.Color(
                        0.035f, 0.045f, 0.06f, 1));

        canvas.circle(
                knobX,
                trackY,
                knobRadius,
                knobColor);

        return value;
    }

    /**
     * Draws a horizontal divider.
     */
    public void divider(
            float x,
            float y,
            float width,
            float thickness,
            GLMB2DCanvas.Color color) {

        requireGeometry(x, y, width, thickness, 0);
        Objects.requireNonNull(color, "color");

        canvas.rect(
                x, y, width, thickness, color);
    }

    /**
     * Enables or disables a registered control.
     */
    public void setEnabled(String id, boolean enabled) {
        requireRegistered(id);
        input.setEnabled(id, enabled);
    }

    /**
     * Sets a registered slider's normalized value.
     */
    public void setSliderValue(String id, double value) {
        requireType(id, GLMB2DInput.ControlType.SLIDER);
        input.setSliderValue(id, value);
    }

    /**
     * Returns a registered slider's normalized value.
     */
    public double sliderValue(String id) {
        requireType(id, GLMB2DInput.ControlType.SLIDER);
        return input.sliderValue(id);
    }

    private void registerButton(String id) {
        register(id, GLMB2DInput.ControlType.BUTTON, 0);
    }

    private void registerSlider(String id, double initialValue) {
        register(id, GLMB2DInput.ControlType.SLIDER, initialValue);
    }

    private void register(
            String id,
            GLMB2DInput.ControlType type,
            double initialValue) {

        Objects.requireNonNull(id, "id");

        GLMB2DInput.ControlType existing = registered.get(id);

        if (existing != null) {
            if (existing != type) {
                throw new IllegalArgumentException(
                        "Control type changed for id: " + id);
            }
            return;
        }

        if (type == GLMB2DInput.ControlType.BUTTON) {
            input.registerButton(
                    id,
                    new GLMB2DInput.Rect(0, 0, 1, 1));
        } else {
            input.registerSlider(
                    id,
                    new GLMB2DInput.Rect(0, 0, 1, 1),
                    initialValue);
        }

        registered.put(id, type);
    }

    private void requireRegistered(String id) {
        Objects.requireNonNull(id, "id");

        if (!registered.containsKey(id)) {
            throw new IllegalArgumentException(
                    "Unknown UI control: " + id);
        }
    }

    private void requireType(
            String id,
            GLMB2DInput.ControlType expected) {

        requireRegistered(id);

        if (registered.get(id) != expected) {
            throw new IllegalArgumentException(
                    "Control " + id + " is not a " + expected);
        }
    }

    private float centeredBaseline(
            float y,
            float height,
            float scale) {

        GLMB2DFont.Glyph reference = font.glyph('H');

        return y
                + (height - reference.height() * scale) * 0.5f
                - reference.topBearing() * scale;
    }

    private static void requireGeometry(
            float x,
            float y,
            float width,
            float height,
            float radius) {

        if (!Float.isFinite(x)
                || !Float.isFinite(y)
                || !Float.isFinite(width)
                || !Float.isFinite(height)
                || !Float.isFinite(radius)) {

            throw new IllegalArgumentException(
                    "UI geometry must be finite");
        }

        if (width <= 0 || height <= 0 || radius < 0) {
            throw new IllegalArgumentException(
                    "UI dimensions must be positive and radius non-negative");
        }
    }
}
