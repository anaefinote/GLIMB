
package com.glmb.backend.lwjgl;

public final class UiInput2DVerification {

    private static int passed;
    private static int failed;

    private UiInput2DVerification() {
    }

    public static void main(String[] args) {
        System.out.println("========== GLMB 2D INPUT VERIFICATION ==========");

        testButtonHover();
        testButtonActivation();
        testButtonReleaseOutside();
        testSliderClick();
        testSliderDrag();
        testSliderCaptureOutside();
        testOverlappingControls();
        testDisabledControls();
        testRemoveCapturedControl();
        testRectangleBoundaries();
        testDuplicateIds();
        testInvalidSliderValues();

        System.out.println("-----------------------------------------------");
        System.out.println("Passed: " + passed);
        System.out.println("Failed: " + failed);

        if (failed != 0) {
            throw new AssertionError("GLMB 2D input verification failed.");
        }

        System.out.println("ALL INPUT TESTS PASSED");
    }

    private static void testButtonHover() {
        UiInput2D input = new UiInput2D();
        input.registerButton("save", new UiInput2D.Rect(10, 10, 100, 40));

        UiInput2D.InputFrame frame = input.update(20, 20, false);

        check("Button hover state", input.control("save").hovered());
        check("Hovered button ID", "save".equals(frame.hoveredId()));
    }

    private static void testButtonActivation() {
        UiInput2D input = new UiInput2D();
        input.registerButton("save", new UiInput2D.Rect(10, 10, 100, 40));

        UiInput2D.InputFrame press = input.update(20, 20, true);
        check("Button press detected", press.justPressed());
        check("Button captured while pressed", "save".equals(press.capturedId()));
        check("Button does not activate on press", press.clickedId() == null);

        UiInput2D.InputFrame release = input.update(20, 20, false);
        check("Button release detected", release.justReleased());
        check("Button activates on release", "save".equals(release.clickedId()));
        check("Button capture released", release.capturedId() == null);
    }

    private static void testButtonReleaseOutside() {
        UiInput2D input = new UiInput2D();
        input.registerButton("cancel", new UiInput2D.Rect(10, 10, 100, 40));

        input.update(20, 20, true);
        UiInput2D.InputFrame release = input.update(200, 200, false);

        check("Outside release does not activate button",
                release.clickedId() == null);
    }

    private static void testSliderClick() {
        UiInput2D input = new UiInput2D();
        input.registerSlider("aperture",
                new UiInput2D.Rect(100, 100, 100, 20), 0.5);

        UiInput2D.InputFrame frame = input.update(125, 110, true);

        checkNear("Slider click updates value",
                0.25, input.sliderValue("aperture"));
        check("Slider reports changed ID",
                "aperture".equals(frame.changedSliderId()));
        checkNear("Slider reports changed value",
                0.25, frame.changedSliderValue());
        check("Slider captures pointer",
                "aperture".equals(frame.capturedId()));
    }

    private static void testSliderDrag() {
        UiInput2D input = new UiInput2D();
        input.registerSlider("focus",
                new UiInput2D.Rect(100, 100, 200, 20), 0.0);

        input.update(150, 110, true);
        input.update(200, 110, true);

        checkNear("Slider follows pointer while dragging",
                0.5, input.sliderValue("focus"));
    }

    private static void testSliderCaptureOutside() {
        UiInput2D input = new UiInput2D();
        input.registerSlider("bokeh",
                new UiInput2D.Rect(100, 100, 100, 20), 0.0);

        input.update(150, 110, true);
        UiInput2D.InputFrame drag = input.update(250, 110, true);

        checkNear("Slider clamps above maximum",
                1.0, input.sliderValue("bokeh"));
        check("Slider retains capture outside bounds",
                "bokeh".equals(drag.capturedId()));

        input.update(50, 110, true);

        checkNear("Slider clamps below minimum",
                0.0, input.sliderValue("bokeh"));

        UiInput2D.InputFrame release = input.update(50, 110, false);

        check("Slider releases pointer capture",
                release.capturedId() == null);
    }

    private static void testOverlappingControls() {
        UiInput2D input = new UiInput2D();

        input.registerButton("bottom",
                new UiInput2D.Rect(10, 10, 100, 50));
        input.registerButton("top",
                new UiInput2D.Rect(30, 20, 100, 50));

        UiInput2D.InputFrame frame = input.update(40, 30, false);

        check("Most recently registered control is topmost",
                "top".equals(frame.hoveredId()));

        input.setEnabled("top", false);
        frame = input.update(40, 30, false);

        check("Disabled top control passes hit-test to lower control",
                "bottom".equals(frame.hoveredId()));
    }

    private static void testDisabledControls() {
        UiInput2D input = new UiInput2D();
        input.registerButton("disabled",
                new UiInput2D.Rect(10, 10, 100, 40));
        input.setEnabled("disabled", false);

        input.update(20, 20, true);
        UiInput2D.InputFrame release = input.update(20, 20, false);

        check("Disabled button cannot activate",
                release.clickedId() == null);
        check("Disabled button cannot hover",
                !input.control("disabled").hovered());
    }

    private static void testRemoveCapturedControl() {
        UiInput2D input = new UiInput2D();
        input.registerSlider("temporary",
                new UiInput2D.Rect(10, 10, 100, 20), 0.5);

        UiInput2D.InputFrame press = input.update(20, 15, true);
        check("Temporary slider captured",
                "temporary".equals(press.capturedId()));

        check("Captured slider can be removed",
                input.remove("temporary"));

        UiInput2D.InputFrame release = input.update(20, 15, false);

        check("Removed slider releases capture",
                release.capturedId() == null);
    }

    private static void testRectangleBoundaries() {
        UiInput2D.Rect rect = new UiInput2D.Rect(10, 20, 100, 50);

        check("Rectangle includes top-left edge",
                rect.contains(10, 20));
        check("Rectangle includes interior point",
                rect.contains(50, 40));
        check("Rectangle excludes right edge",
                !rect.contains(110, 40));
        check("Rectangle excludes bottom edge",
                !rect.contains(50, 70));
    }

    private static void testDuplicateIds() {
        UiInput2D input = new UiInput2D();
        input.registerButton("duplicate",
                new UiInput2D.Rect(0, 0, 20, 20));

        expectIllegalArgument("Duplicate control IDs", () ->
                input.registerButton("duplicate",
                        new UiInput2D.Rect(30, 30, 20, 20)));
    }

    private static void testInvalidSliderValues() {
        UiInput2D input = new UiInput2D();
        input.registerSlider("slider",
                new UiInput2D.Rect(0, 0, 100, 20), 0.5);

        input.setSliderValue("slider", 2.0);
        checkNear("Slider value clamps to one",
                1.0, input.sliderValue("slider"));

        input.setSliderValue("slider", -2.0);
        checkNear("Slider value clamps to zero",
                0.0, input.sliderValue("slider"));

        expectIllegalArgument("Non-finite slider values rejected", () ->
                input.setSliderValue("slider", Double.NaN));
    }

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("[PASS] " + name);
        } else {
            failed++;
            System.out.println("[FAIL] " + name);
        }
    }

    private static void checkNear(String name, double expected, double actual) {
        check(name, Math.abs(expected - actual) < 0.000001);
    }

    private static void expectIllegalArgument(String name, Runnable action) {
        boolean thrown = false;

        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            thrown = true;
        }

        check(name, thrown);
    }
}
