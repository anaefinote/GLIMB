
package com.glmb.backend.lwjgl;

import com.glmb.core.ScissorState;

/**
 * Standalone verification for ClipStack2D.
 */
public final class ClipStack2DVerification {

    private static int passed;
    private static int failed;

    private ClipStack2DVerification() {
    }

    public static void main(String[] args) {

        System.out.println();
        System.out.println("========== GLMB 2D CLIP STACK TEST ==========");

        ClipStack2D clips = new ClipStack2D(1000, 700);

        check(
                "Initial viewport",
                matches(clips.current(), 0, 0, 1000, 700)
        );

        check("Initial depth", clips.depth() == 0);

        ClipStack2D.Rect first = clips.push(
                100, 100, 400, 300
        );

        check(
                "First clip",
                matches(first, 100, 100, 400, 300)
        );

        ClipStack2D.Rect nested = clips.push(
                350, 250, 400, 300
        );

        check(
                "Nested rectangle intersection",
                matches(nested, 350, 250, 150, 150)
        );

        check("Nested depth", clips.depth() == 2);

        ScissorState scissor = clips.toScissorState();

        check(
                "Top-left to bottom-left conversion",
                scissor.isEnabled()
                        && scissor.getX() == 350
                        && scissor.getY() == 300
                        && scissor.getWidth() == 150
                        && scissor.getHeight() == 150
        );

        clips.pop();

        check(
                "Pop restores parent rectangle",
                matches(clips.current(), 100, 100, 400, 300)
        );

        check("Pop restores parent depth", clips.depth() == 1);

        ClipStack2D.Rect partial = clips.push(
                -50, -40, 100, 100
        );

        check(
                "Nested rectangle outside parent",
                partial.isEmpty()
        );

        clips.pop();
        clips.pop();

        ClipStack2D.Rect viewportPartial = clips.push(
                -20, -30, 80, 90
        );

        check(
                "Viewport intersection",
                matches(viewportPartial, 0, 0, 60, 60)
        );

        ClipStack2D.Rect outside = clips.push(
                1200, 800, 50, 50
        );

        check(
                "Fully outside viewport",
                outside.isEmpty()
        );

        check(
                "Empty clip has zero dimensions",
                outside.width() == 0 && outside.height() == 0
        );

        clips.clear();

        check(
                "Clear restores viewport",
                clips.depth() == 0
                        && matches(clips.current(), 0, 0, 1000, 700)
        );

        boolean rootPopRejected = false;

        try {
            clips.pop();
        } catch (IllegalStateException expected) {
            rootPopRejected = true;
        }

        check("Cannot pop viewport root", rootPopRejected);

        boolean negativeSizeRejected = false;

        try {
            clips.push(0, 0, -1, 10);
        } catch (IllegalArgumentException expected) {
            negativeSizeRejected = true;
        }

        check("Negative dimensions rejected", negativeSizeRejected);

        System.out.println("---------------------------------------------");
        System.out.println("Passed: " + passed);
        System.out.println("Failed: " + failed);
        System.out.println("---------------------------------------------");

        if (failed != 0) {
            throw new AssertionError(
                    "Clip stack verification failed."
            );
        }

        System.out.println("ALL CLIP STACK TESTS PASSED");
    }

    private static boolean matches(
            ClipStack2D.Rect rect,
            int x,
            int y,
            int width,
            int height) {

        return rect.x() == x
                && rect.y() == y
                && rect.width() == width
                && rect.height() == height;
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
}
