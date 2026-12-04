
package com.glmb.graphics2d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Backend-neutral 2D pointer interaction and hit-testing.
 *
 * Coordinates use a top-left origin.
 * Slider values are normalized to the range 0.0 through 1.0.
 *
 * Controls are tested in registration order. The most recently
 * registered enabled control has the highest hit-test priority.
 */
public final class GLMB2DInput {

    public enum ControlType {
        BUTTON,
        SLIDER
    }

    public static final class Rect {

        private final double x;
        private final double y;
        private final double width;
        private final double height;

        public Rect(double x, double y, double width, double height) {
            if (!Double.isFinite(x) || !Double.isFinite(y)
                    || !Double.isFinite(width) || !Double.isFinite(height)) {
                throw new IllegalArgumentException(
                        "Rectangle values must be finite.");
            }

            if (width <= 0.0 || height <= 0.0) {
                throw new IllegalArgumentException(
                        "Rectangle dimensions must be positive.");
            }

            if (!Double.isFinite(x + width)
                    || !Double.isFinite(y + height)) {
                throw new IllegalArgumentException(
                        "Rectangle bounds overflow.");
            }

            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        public double x() {
            return x;
        }

        public double y() {
            return y;
        }

        public double width() {
            return width;
        }

        public double height() {
            return height;
        }

        public boolean contains(double px, double py) {
            return px >= x && py >= y
                    && px < x + width
                    && py < y + height;
        }
    }

    public static final class Control {

        private final String id;
        private final ControlType type;

        private Rect bounds;
        private boolean enabled = true;
        private boolean hovered;
        private boolean pressed;
        private double value;

        private Control(
                String id,
                ControlType type,
                Rect bounds,
                double value) {

            this.id = id;
            this.type = type;
            this.bounds = bounds;
            this.value = value;
        }

        public String id() {
            return id;
        }

        public ControlType type() {
            return type;
        }

        public Rect bounds() {
            return bounds;
        }

        public boolean enabled() {
            return enabled;
        }

        public boolean hovered() {
            return hovered;
        }

        public boolean pressed() {
            return pressed;
        }

        public double value() {
            return value;
        }
    }

    /**
     * Immutable snapshot of one pointer update.
     *
     * clickedId is populated on the frame a button activates.
     * changedSliderId is populated when a slider value changes.
     */
    public record InputFrame(
            double pointerX,
            double pointerY,
            boolean leftDown,
            boolean justPressed,
            boolean justReleased,
            String hoveredId,
            String capturedId,
            String clickedId,
            String changedSliderId,
            double changedSliderValue) {
    }

    private final Map<String, Control> controls =
            new LinkedHashMap<>();

    private Control captured;

    private boolean previousLeftDown;

    private double pointerX;
    private double pointerY;

    private InputFrame lastFrame = new InputFrame(
            0.0,
            0.0,
            false,
            false,
            false,
            null,
            null,
            null,
            null,
            Double.NaN);

    public Control registerButton(String id, Rect bounds) {
        return register(
                id,
                ControlType.BUTTON,
                bounds,
                0.0);
    }

    public Control registerSlider(
            String id,
            Rect bounds,
            double initialValue) {

        return register(
                id,
                ControlType.SLIDER,
                bounds,
                clamp01(initialValue));
    }

    private Control register(
            String id,
            ControlType type,
            Rect bounds,
            double value) {

        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(bounds, "bounds");

        if (id.isBlank()) {
            throw new IllegalArgumentException(
                    "Control id must not be blank.");
        }

        if (controls.containsKey(id)) {
            throw new IllegalArgumentException(
                    "Duplicate control id: " + id);
        }

        Control control = new Control(
                id,
                type,
                bounds,
                value);

        controls.put(id, control);

        return control;
    }

    /**
     * Removes a control and releases its pointer capture if necessary.
     */
    public boolean remove(String id) {
        Control removed = controls.remove(id);

        if (removed == null) {
            return false;
        }

        if (captured == removed) {
            captured.pressed = false;
            captured = null;
        }

        removed.hovered = false;
        removed.pressed = false;

        return true;
    }

    /**
     * Removes all controls and resets pointer interaction state.
     */
    public void clear() {
        for (Control control : controls.values()) {
            control.hovered = false;
            control.pressed = false;
        }

        controls.clear();
        captured = null;
        previousLeftDown = false;

        lastFrame = new InputFrame(
                pointerX,
                pointerY,
                false,
                false,
                false,
                null,
                null,
                null,
                null,
                Double.NaN);
    }

    public void setBounds(String id, Rect bounds) {
        Control control = requireControl(id);
        control.bounds = Objects.requireNonNull(bounds, "bounds");
    }

    public void setEnabled(String id, boolean enabled) {
        Control control = requireControl(id);

        control.enabled = enabled;

        if (!enabled) {
            control.hovered = false;
            control.pressed = false;

            if (captured == control) {
                captured = null;
            }
        }
    }

    public void setSliderValue(String id, double value) {
        Control control = requireControl(id);

        if (control.type != ControlType.SLIDER) {
            throw new IllegalArgumentException(
                    id + " is not a slider.");
        }

        control.value = clamp01(value);
    }

    public double sliderValue(String id) {
        Control control = requireControl(id);

        if (control.type != ControlType.SLIDER) {
            throw new IllegalArgumentException(
                    id + " is not a slider.");
        }

        return control.value;
    }

    public Control control(String id) {
        return requireControl(id);
    }

    public List<Control> controls() {
        return Collections.unmodifiableList(
                new ArrayList<>(controls.values()));
    }

    public InputFrame lastFrame() {
        return lastFrame;
    }

    /**
     * Updates pointer interaction once per application frame.
     *
     * Call with logical canvas coordinates, not raw window coordinates,
     * and the current primary mouse-button state.
     */
    public InputFrame update(
            double x,
            double y,
            boolean leftDown) {

        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException(
                    "Pointer coordinates must be finite.");
        }

        pointerX = x;
        pointerY = y;

        boolean justPressed = leftDown && !previousLeftDown;
        boolean justReleased = !leftDown && previousLeftDown;

        Control topmost = findTopmost(x, y);

        String changedSliderId = null;
        double changedSliderValue = Double.NaN;
        String clickedId = null;

        if (justPressed) {
            captured = topmost;

            if (captured != null
                    && captured.type == ControlType.SLIDER) {

                double next = sliderValueAt(captured, x);

                if (Double.compare(next, captured.value) != 0) {
                    captured.value = next;
                    changedSliderId = captured.id;
                    changedSliderValue = next;
                }
            }
        }

        // A captured slider continues following the pointer outside
        // its original bounds until the pointer is released.
        if (leftDown
                && captured != null
                && captured.enabled
                && captured.type == ControlType.SLIDER) {

            double next = sliderValueAt(captured, x);

            if (Double.compare(next, captured.value) != 0) {
                captured.value = next;
                changedSliderId = captured.id;
                changedSliderValue = next;
            }
        }

        if (justReleased && captured != null) {

            if (captured.enabled
                    && captured.type == ControlType.BUTTON
                    && topmost == captured) {

                clickedId = captured.id;
            }

            captured.pressed = false;
            captured = null;
        }

        for (Control control : controls.values()) {
            control.hovered = control.enabled
                    && control.bounds.contains(x, y);

            control.pressed = leftDown
                    && captured == control
                    && control.enabled
                    && (control.type == ControlType.SLIDER
                        || control.hovered);
        }

        previousLeftDown = leftDown;

        lastFrame = new InputFrame(
                x,
                y,
                leftDown,
                justPressed,
                justReleased,
                topmost == null ? null : topmost.id,
                captured == null ? null : captured.id,
                clickedId,
                changedSliderId,
                changedSliderValue);

        return lastFrame;
    }

    private Control findTopmost(double x, double y) {
        List<Control> ordered =
                new ArrayList<>(controls.values());

        for (int i = ordered.size() - 1; i >= 0; i--) {
            Control control = ordered.get(i);

            if (control.enabled
                    && control.bounds.contains(x, y)) {
                return control;
            }
        }

        return null;
    }

    private static double sliderValueAt(
            Control slider,
            double x) {

        double normalized =
                (x - slider.bounds.x()) / slider.bounds.width();

        return clamp01(normalized);
    }

    private Control requireControl(String id) {
        Objects.requireNonNull(id, "id");

        Control control = controls.get(id);

        if (control == null) {
            throw new IllegalArgumentException(
                    "Unknown control: " + id);
        }

        return control;
    }

    private static double clamp01(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException(
                    "Value must be finite.");
        }

        return Math.max(0.0, Math.min(1.0, value));
    }
}
