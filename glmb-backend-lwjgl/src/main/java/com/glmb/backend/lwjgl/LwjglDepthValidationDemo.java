
package com.glmb.backend.lwjgl;

import com.glmb.core.DepthState;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GraphicsException;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.TextureFormat;

public final class LwjglDepthValidationDemo {

    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;

    private static int passed;
    private static int failed;

    private LwjglDepthValidationDemo() {
    }

    public static void main(String[] args) {

        GLMBDevice device = null;
        RenderTarget depthTarget = null;
        RenderTarget colorOnlyTarget = null;

        passed = 0;
        failed = 0;

        try {
            System.out.println();
            System.out.println("========== GLMB DEPTH VALIDATION TEST ==========");

            LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            depthTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8,
                            true));

            colorOnlyTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8,
                            false));

            System.out.println("Depth-enabled render target created.");
            System.out.println("Color-only render target created.");

            /*
             * TEST GROUP 1
             *
             * Invalid depth clear values.
             *
             * Valid depth values are in the inclusive range [0, 1].
             */
            System.out.println();
            System.out.println("----- INVALID DEPTH CLEAR VALUES -----");

            testInvalidClear(depthTarget, -0.1f, "Negative depth");
            testInvalidClear(depthTarget, 1.1f, "Depth greater than 1");
            testInvalidClear(depthTarget, Float.NaN, "NaN depth");
            testInvalidClear(depthTarget, Float.POSITIVE_INFINITY,
                    "Positive infinity");
            testInvalidClear(depthTarget, Float.NEGATIVE_INFINITY,
                    "Negative infinity");

            /*
             * TEST GROUP 2
             *
             * A valid depth clear value should be accepted when a
             * depth attachment exists.
             */
            System.out.println();
            System.out.println("----- VALID DEPTH CLEAR VALUES -----");

            testValidClear(depthTarget, 0.0f, "Depth clear 0.0");
            testValidClear(depthTarget, 0.5f, "Depth clear 0.5");
            testValidClear(depthTarget, 1.0f, "Depth clear 1.0");

            /*
             * TEST GROUP 3
             *
             * Depth operations must be rejected when the render target
             * has no depth attachment.
             */
            System.out.println();
            System.out.println("----- MISSING DEPTH ATTACHMENT -----");

            testMissingDepthClear(colorOnlyTarget);
            testMissingDepthState(colorOnlyTarget);

            /*
             * RESULTS
             */
            System.out.println();
            System.out.println("========== DEPTH VALIDATION RESULTS ==========");
            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (failed == 0) {
                System.out.println();
                System.out.println(
                        "SUCCESS: All depth validation tests passed.");
            } else {
                throw new IllegalStateException(
                        "Depth validation tests failed: " + failed);
            }

            System.out.println("===============================================");

        } finally {

            if (colorOnlyTarget != null) {
                colorOnlyTarget.close();
            }

            if (depthTarget != null) {
                depthTarget.close();
            }

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }

    private static void testInvalidClear(
            RenderTarget target,
            float value,
            String name) {

        boolean rejected = false;

        try (RenderPass pass = target.beginPass()) {
            pass.clearDepth(value);
        } catch (GraphicsException expected) {
            rejected = true;
        }

        record(name, "GraphicsException", rejected);
    }

    private static void testValidClear(
            RenderTarget target,
            float value,
            String name) {

        boolean accepted = false;

        try (RenderPass pass = target.beginPass()) {
            pass.clearDepth(value);
            accepted = true;
        } catch (GraphicsException exception) {
            System.out.println(
                    name + " threw GraphicsException: "
                            + exception.getMessage());
        }

        record(name, "Accepted", accepted);
    }

    private static void testMissingDepthClear(RenderTarget target) {

        boolean rejected = false;

        try (RenderPass pass = target.beginPass()) {
            pass.clearDepth(0.5f);
        } catch (GraphicsException expected) {
            rejected = true;
        }

        record(
                "Clear depth without depth attachment",
                "GraphicsException",
                rejected);
    }

    private static void testMissingDepthState(RenderTarget target) {

        boolean rejected = false;

        try (RenderPass pass = target.beginPass()) {

            pass.setDepthState(
                    new DepthState(
                            true,
                            DepthState.Comparison.LESS,
                            true));

        } catch (GraphicsException expected) {
            rejected = true;
        }

        record(
                "Enable depth testing without depth attachment",
                "GraphicsException",
                rejected);
    }

    private static void record(
            String name,
            String expected,
            boolean success) {

        if (success) {
            passed++;
        } else {
            failed++;
        }

        System.out.println(
                name
                        + " | Expected: " + expected
                        + " | " + (success ? "PASS" : "FAIL"));
    }
}
