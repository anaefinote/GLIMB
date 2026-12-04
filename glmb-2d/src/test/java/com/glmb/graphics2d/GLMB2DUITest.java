
package com.glmb.graphics2d;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GLMB2DUITest {

    private GLMB2DCanvas canvas;
    private GLMB2DInput input;
    private GLMB2DFont font;
    private GLMB2DUI ui;

    @BeforeEach
    void setUp() {
        canvas = new GLMB2DCanvas(400, 300);
        input = new GLMB2DInput();
        font = GLMB2DFont.createDefault();
        ui = new GLMB2DUI(canvas, input, font);
    }

    @Test
    void buttonRegistersAndDraws() {
        assertFalse(ui.button(
                "play", 10, 10, 120, 40,
                8, "PLAY", 0.5f));

        assertEquals(1, input.controls().size());
        assertEquals(
                GLMB2DInput.ControlType.BUTTON,
                input.control("play").type());

        assertTrue(canvas.vertexCount() > 0);
    }

    @Test
    void buttonActivatesOnReleaseInside() {
        ui.button(
                "play", 10, 10, 120, 40,
                8, "PLAY", 0.5f);

        input.update(50, 25, true);
        input.update(50, 25, false);

        canvas.beginFrame();

        assertTrue(ui.button(
                "play", 10, 10, 120, 40,
                8, "PLAY", 0.5f));
    }

    @Test
    void buttonDoesNotActivateWhenReleasedOutside() {
        ui.button(
                "play", 10, 10, 120, 40,
                8, "PLAY", 0.5f);

        input.update(50, 25, true);
        input.update(200, 200, false);

        canvas.beginFrame();

        assertFalse(ui.button(
                "play", 10, 10, 120, 40,
                8, "PLAY", 0.5f));
    }

    @Test
    void sliderRegistersAndPreservesValue() {
        double initial = ui.slider(
                "aperture", 10, 10, 200, 40,
                "APERTURE", 0.25, 0.5f);

        assertEquals(0.25, initial, 0.0001);
        assertEquals(1, input.controls().size());

        ui.setSliderValue("aperture", 0.72);

        canvas.beginFrame();

        double next = ui.slider(
                "aperture", 10, 10, 200, 40,
                "APERTURE", 0.10, 0.5f);

        assertEquals(0.72, next, 0.0001);
        assertEquals(0.72, ui.sliderValue("aperture"), 0.0001);
        assertEquals(1, input.controls().size());
    }

    @Test
    void sliderRespondsToPointerDrag() {
        ui.slider(
                "focus", 10, 10, 200, 40,
                "FOCUS", 0.2, 0.5f);

        // The slider hit area is Y=30.8 through Y=46.8.
        // X=110 is halfway along the 200-pixel track.
        input.update(110, 38.8, true);

        canvas.beginFrame();

        double value = ui.slider(
                "focus", 10, 10, 200, 40,
                "FOCUS", 0.2, 0.5f);

        assertEquals(0.5, value, 0.0001);
    }

    @Test
    void disabledButtonCannotActivate() {
        ui.button(
                "reset", 10, 10, 120, 40,
                8, "RESET", 0.5f);

        ui.setEnabled("reset", false);

        input.update(50, 25, true);
        input.update(50, 25, false);

        canvas.beginFrame();

        assertFalse(ui.button(
                "reset", 10, 10, 120, 40,
                8, "RESET", 0.5f));

        assertFalse(input.control("reset").enabled());
    }

    @Test
    void rejectsChangingControlType() {
        ui.button(
                "action", 10, 10, 120, 40,
                8, "ACTION", 0.5f);

        assertThrows(
                IllegalArgumentException.class,
                () -> ui.slider(
                        "action", 10, 60, 200, 40,
                        "SLIDER", 0.5, 0.5f));
    }

    @Test
    void rejectsUnknownControl() {
        assertThrows(
                IllegalArgumentException.class,
                () -> ui.setEnabled("missing", false));
    }
}
