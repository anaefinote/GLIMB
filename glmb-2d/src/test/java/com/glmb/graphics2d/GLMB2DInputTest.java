
package com.glmb.graphics2d;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GLMB2DInputTest {

    private static GLMB2DInput.Rect rect(
            double x, double y, double width, double height) {
        return new GLMB2DInput.Rect(x, y, width, height);
    }

    @Test
    void buttonCanBeHovered() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerButton("save", rect(10, 10, 100, 40));

        GLMB2DInput.InputFrame frame =
                input.update(20, 20, false);

        assertEquals("save", frame.hoveredId());
        assertTrue(input.control("save").hovered());
        assertFalse(input.control("save").pressed());
    }

    @Test
    void buttonActivatesOnReleaseInside() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerButton("save", rect(10, 10, 100, 40));

        GLMB2DInput.InputFrame press =
                input.update(20, 20, true);

        assertTrue(press.justPressed());
        assertEquals("save", press.capturedId());
        assertNull(press.clickedId());

        GLMB2DInput.InputFrame release =
                input.update(20, 20, false);

        assertTrue(release.justReleased());
        assertEquals("save", release.clickedId());
        assertNull(release.capturedId());
    }

    @Test
    void buttonDoesNotActivateWhenReleasedOutside() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerButton("save", rect(10, 10, 100, 40));

        input.update(20, 20, true);

        GLMB2DInput.InputFrame release =
                input.update(200, 200, false);

        assertNull(release.clickedId());
        assertNull(release.capturedId());
    }

    @Test
    void buttonDoesNotActivateOnPressAlone() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerButton("save", rect(10, 10, 100, 40));

        GLMB2DInput.InputFrame frame =
                input.update(20, 20, true);

        assertNull(frame.clickedId());
        assertTrue(input.control("save").pressed());
    }

    @Test
    void sliderClickUpdatesValue() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerSlider("aperture", rect(100, 20, 200, 20), 0.0);

        GLMB2DInput.InputFrame frame =
                input.update(200, 30, true);

        assertEquals("aperture", frame.changedSliderId());
        assertEquals(0.5, frame.changedSliderValue(), 0.0001);
        assertEquals(0.5, input.sliderValue("aperture"), 0.0001);
    }

    @Test
    void sliderFollowsPointerWhileDragging() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerSlider("focus", rect(100, 20, 200, 20), 0.0);

        input.update(120, 30, true);
        GLMB2DInput.InputFrame frame =
                input.update(250, 30, true);

        assertEquals("focus", frame.capturedId());
        assertEquals("focus", frame.changedSliderId());
        assertEquals(0.75, frame.changedSliderValue(), 0.0001);
        assertEquals(0.75, input.sliderValue("focus"), 0.0001);
    }

    @Test
    void capturedSliderContinuesOutsideBounds() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerSlider("focus", rect(100, 20, 200, 20), 0.5);

        input.update(200, 30, true);
        GLMB2DInput.InputFrame frame =
                input.update(400, 30, true);

        assertEquals("focus", frame.capturedId());
        assertEquals(1.0, input.sliderValue("focus"), 0.0001);
    }

    @Test
    void sliderClampsBelowMinimum() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerSlider("focus", rect(100, 20, 200, 20), 0.5);

        input.update(200, 30, true);
        input.update(0, 30, true);

        assertEquals(0.0, input.sliderValue("focus"), 0.0001);
    }

    @Test
    void sliderClampsAboveMaximum() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerSlider("focus", rect(100, 20, 200, 20), 0.5);

        input.update(200, 30, true);
        input.update(500, 30, true);

        assertEquals(1.0, input.sliderValue("focus"), 0.0001);
    }

    @Test
    void sliderReleasesPointerCapture() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerSlider("focus", rect(100, 20, 200, 20), 0.5);

        input.update(200, 30, true);
        GLMB2DInput.InputFrame frame =
                input.update(200, 30, false);

        assertTrue(frame.justReleased());
        assertNull(frame.capturedId());
        assertFalse(input.control("focus").pressed());
    }

    @Test
    void mostRecentlyRegisteredControlIsTopmost() {
        GLMB2DInput input = new GLMB2DInput();

        input.registerButton("bottom", rect(10, 10, 100, 50));
        input.registerButton("top", rect(10, 10, 100, 50));

        GLMB2DInput.InputFrame frame =
                input.update(20, 20, false);

        assertEquals("top", frame.hoveredId());
    }

    @Test
    void disabledTopControlDoesNotBlockLowerControl() {
        GLMB2DInput input = new GLMB2DInput();

        input.registerButton("bottom", rect(10, 10, 100, 50));
        input.registerButton("top", rect(10, 10, 100, 50));
        input.setEnabled("top", false);

        GLMB2DInput.InputFrame frame =
                input.update(20, 20, false);

        assertEquals("bottom", frame.hoveredId());
        assertFalse(input.control("top").hovered());
    }

    @Test
    void disabledButtonCannotActivate() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerButton("disabled", rect(10, 10, 100, 40));
        input.setEnabled("disabled", false);

        input.update(20, 20, true);
        GLMB2DInput.InputFrame frame =
                input.update(20, 20, false);

        assertNull(frame.clickedId());
        assertNull(frame.capturedId());
    }

    @Test
    void removingCapturedSliderReleasesCapture() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerSlider("temporary", rect(10, 10, 100, 20), 0.5);

        GLMB2DInput.InputFrame press =
                input.update(20, 20, true);

        assertEquals("temporary", press.capturedId());
        assertTrue(input.remove("temporary"));

        GLMB2DInput.InputFrame next =
                input.update(30, 20, true);

        assertNull(next.capturedId());
        assertNull(next.changedSliderId());
    }

    @Test
    void duplicateControlIdsAreRejected() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerButton("same", rect(0, 0, 10, 10));

        assertThrows(
                IllegalArgumentException.class,
                () -> input.registerButton(
                        "same", rect(20, 20, 10, 10)));
    }

    @Test
    void sliderValuesAreClampedWhenSet() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerSlider("value", rect(0, 0, 100, 20), 0.5);

        input.setSliderValue("value", 2.0);
        assertEquals(1.0, input.sliderValue("value"), 0.0001);

        input.setSliderValue("value", -1.0);
        assertEquals(0.0, input.sliderValue("value"), 0.0001);
    }

    @Test
    void nonFiniteSliderValuesAreRejected() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerSlider("value", rect(0, 0, 100, 20), 0.5);

        assertThrows(
                IllegalArgumentException.class,
                () -> input.setSliderValue("value", Double.NaN));

        assertThrows(
                IllegalArgumentException.class,
                () -> input.registerSlider(
                        "invalid", rect(0, 0, 100, 20), Double.POSITIVE_INFINITY));
    }

    @Test
    void rectangleUsesInclusiveTopLeftAndExclusiveBottomRight() {
        GLMB2DInput.Rect bounds = rect(10, 20, 100, 50);

        assertTrue(bounds.contains(10, 20));
        assertTrue(bounds.contains(50, 40));
        assertFalse(bounds.contains(110, 40));
        assertFalse(bounds.contains(50, 70));
    }

    @Test
    void nonFinitePointerCoordinatesAreRejected() {
        GLMB2DInput input = new GLMB2DInput();

        assertThrows(
                IllegalArgumentException.class,
                () -> input.update(Double.NaN, 0, false));

        assertThrows(
                IllegalArgumentException.class,
                () -> input.update(0, Double.POSITIVE_INFINITY, false));
    }

    @Test
    void clearRemovesControlsAndResetsCapture() {
        GLMB2DInput input = new GLMB2DInput();
        input.registerButton("action", rect(10, 10, 100, 40));

        input.update(20, 20, true);
        input.clear();

        assertTrue(input.controls().isEmpty());

        GLMB2DInput.InputFrame frame =
                input.update(20, 20, true);

        assertNull(frame.hoveredId());
        assertNull(frame.capturedId());
    }
}
