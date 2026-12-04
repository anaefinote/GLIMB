
package com.glmb.backend.lwjgl;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

import com.glmb.core.BlendState;
import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTarget;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.TextureFormat;

public final class LwjglBlendRestoreDemo {

    private static final int WIDTH = 64;
    private static final int HEIGHT = 64;

    private LwjglBlendRestoreDemo() {
    }

    public static void main(String[] args) {

        GLMBDevice device = null;
        RenderTarget renderTarget = null;

        boolean originalBlendEnabled = false;

        int originalSourceColorFactor = GL14.GL_ONE;
        int originalDestinationColorFactor = GL14.GL_ZERO;
        int originalSourceAlphaFactor = GL14.GL_ONE;
        int originalDestinationAlphaFactor = GL14.GL_ZERO;

        int originalColorOperation = GL14.GL_FUNC_ADD;
        int originalAlphaOperation = GL14.GL_FUNC_ADD;

        boolean originalStateCaptured = false;

        try {
            System.out.println();
            System.out.println("========== GLMB BLEND RESTORATION TEST ==========");

            LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
            device = GLMB.initialize(backend);

            System.out.println("GLMB initialized.");

            System.out.println("GPU Vendor: "
                    + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_VENDOR));
            System.out.println("GPU Renderer: "
                    + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_RENDERER));
            System.out.println("OpenGL Version: "
                    + LwjglGraphicsBackend.contextGL().glGetString(GL11.GL_VERSION));

            renderTarget = backend.createRenderTarget(
                    new RenderTargetDescriptor(
                            WIDTH,
                            HEIGHT,
                            TextureFormat.RGBA8,
                            true));

            System.out.println("Render target created.");

            /*
             * Capture the original OpenGL blend state.
             */
            originalBlendEnabled =
                    LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_BLEND);

            originalSourceColorFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_SRC_RGB);

            originalDestinationColorFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_DST_RGB);

            originalSourceAlphaFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_SRC_ALPHA);

            originalDestinationAlphaFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_DST_ALPHA);

            originalColorOperation =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_BLEND_EQUATION_RGB);

            originalAlphaOperation =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);

            originalStateCaptured = true;

            System.out.println();
            System.out.println("Original OpenGL blend state:");

            printState(
                    originalBlendEnabled,
                    originalSourceColorFactor,
                    originalDestinationColorFactor,
                    originalColorOperation,
                    originalSourceAlphaFactor,
                    originalDestinationAlphaFactor,
                    originalAlphaOperation);

            /*
             * Install a deliberately unusual blend state.
             */
            LwjglGraphicsBackend.contextGL().glEnable(GL11.GL_BLEND);

            LwjglGraphicsBackend.contextGL().glBlendFuncSeparate(
                    GL14.GL_DST_COLOR,
                    GL14.GL_ONE_MINUS_SRC_COLOR,
                    GL14.GL_DST_ALPHA,
                    GL14.GL_ONE_MINUS_DST_ALPHA);

            LwjglGraphicsBackend.contextGL().glBlendEquationSeparate(
                    GL14.GL_FUNC_REVERSE_SUBTRACT,
                    GL14.GL_MAX);

            boolean expectedBlendEnabled =
                    LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_BLEND);

            int expectedSourceColorFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_SRC_RGB);

            int expectedDestinationColorFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_DST_RGB);

            int expectedSourceAlphaFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_SRC_ALPHA);

            int expectedDestinationAlphaFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_DST_ALPHA);

            int expectedColorOperation =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_BLEND_EQUATION_RGB);

            int expectedAlphaOperation =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);

            System.out.println();
            System.out.println("State installed before render pass:");

            printState(
                    expectedBlendEnabled,
                    expectedSourceColorFactor,
                    expectedDestinationColorFactor,
                    expectedColorOperation,
                    expectedSourceAlphaFactor,
                    expectedDestinationAlphaFactor,
                    expectedAlphaOperation);

            /*
             * Begin a render pass.
             *
             * The render pass constructor should save the blend state.
             * Change the state inside the pass.
             * Closing the pass should restore the saved state.
             */
            System.out.println();
            System.out.println("Opening render pass...");

            try (RenderPass pass = renderTarget.beginPass()) {

                pass.setBlendState(
                        new BlendState(
                                true,
                                BlendState.Factor.SOURCE_ALPHA,
                                BlendState.Factor.ONE_MINUS_SOURCE_ALPHA,
                                BlendState.Operation.ADD,
                                BlendState.Factor.ONE,
                                BlendState.Factor.ZERO,
                                BlendState.Operation.REVERSE_SUBTRACT));

                System.out.println("Blend state changed inside render pass.");

                System.out.println("Inside-pass blend state:");

                printState(
                        LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_BLEND),
                        LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_SRC_RGB),
                        LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_DST_RGB),
                        LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_BLEND_EQUATION_RGB),
                        LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_SRC_ALPHA),
                        LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_DST_ALPHA),
                        LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA));
            }

            System.out.println("Render pass closed.");

            /*
             * Query the blend state after closing the render pass.
             */
            boolean restoredBlendEnabled =
                    LwjglGraphicsBackend.contextGL().glIsEnabled(GL11.GL_BLEND);

            int restoredSourceColorFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_SRC_RGB);

            int restoredDestinationColorFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_DST_RGB);

            int restoredSourceAlphaFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_SRC_ALPHA);

            int restoredDestinationAlphaFactor =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL14.GL_BLEND_DST_ALPHA);

            int restoredColorOperation =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_BLEND_EQUATION_RGB);

            int restoredAlphaOperation =
                    LwjglGraphicsBackend.contextGL().glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);

            System.out.println();
            System.out.println("Blend state after render pass:");

            printState(
                    restoredBlendEnabled,
                    restoredSourceColorFactor,
                    restoredDestinationColorFactor,
                    restoredColorOperation,
                    restoredSourceAlphaFactor,
                    restoredDestinationAlphaFactor,
                    restoredAlphaOperation);

            /*
             * Compare every restored setting with the state installed
             * before opening the render pass.
             */
            boolean enabledPassed =
                    restoredBlendEnabled == expectedBlendEnabled;

            boolean sourceColorPassed =
                    restoredSourceColorFactor == expectedSourceColorFactor;

            boolean destinationColorPassed =
                    restoredDestinationColorFactor
                            == expectedDestinationColorFactor;

            boolean colorOperationPassed =
                    restoredColorOperation == expectedColorOperation;

            boolean sourceAlphaPassed =
                    restoredSourceAlphaFactor == expectedSourceAlphaFactor;

            boolean destinationAlphaPassed =
                    restoredDestinationAlphaFactor
                            == expectedDestinationAlphaFactor;

            boolean alphaOperationPassed =
                    restoredAlphaOperation == expectedAlphaOperation;

            int passed = 0;
            int failed = 0;

            System.out.println();
            System.out.println("========== RESTORATION RESULTS ==========");

            if (enabledPassed) {
                passed++;
            } else {
                failed++;
            }

            printResult(
                    "Blend enablement",
                    expectedBlendEnabled,
                    restoredBlendEnabled,
                    enabledPassed);

            if (sourceColorPassed) {
                passed++;
            } else {
                failed++;
            }

            printResult(
                    "Source RGB factor",
                    blendFactorName(expectedSourceColorFactor),
                    blendFactorName(restoredSourceColorFactor),
                    sourceColorPassed);

            if (destinationColorPassed) {
                passed++;
            } else {
                failed++;
            }

            printResult(
                    "Destination RGB factor",
                    blendFactorName(expectedDestinationColorFactor),
                    blendFactorName(restoredDestinationColorFactor),
                    destinationColorPassed);

            if (colorOperationPassed) {
                passed++;
            } else {
                failed++;
            }

            printResult(
                    "RGB blend operation",
                    blendOperationName(expectedColorOperation),
                    blendOperationName(restoredColorOperation),
                    colorOperationPassed);

            if (sourceAlphaPassed) {
                passed++;
            } else {
                failed++;
            }

            printResult(
                    "Source alpha factor",
                    blendFactorName(expectedSourceAlphaFactor),
                    blendFactorName(restoredSourceAlphaFactor),
                    sourceAlphaPassed);

            if (destinationAlphaPassed) {
                passed++;
            } else {
                failed++;
            }

            printResult(
                    "Destination alpha factor",
                    blendFactorName(expectedDestinationAlphaFactor),
                    blendFactorName(restoredDestinationAlphaFactor),
                    destinationAlphaPassed);

            if (alphaOperationPassed) {
                passed++;
            } else {
                failed++;
            }

            printResult(
                    "Alpha blend operation",
                    blendOperationName(expectedAlphaOperation),
                    blendOperationName(restoredAlphaOperation),
                    alphaOperationPassed);

            System.out.println();
            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (passed == 7 && failed == 0) {
                System.out.println();
                System.out.println(
                        "SUCCESS: All blend states were restored correctly.");
            } else {
                throw new IllegalStateException(
                        "Blend-state restoration verification failed.");
            }

            System.out.println("=========================================");

        } finally {

            /*
             * Restore the OpenGL state that existed before this demo.
             */
            if (originalStateCaptured) {

                if (originalBlendEnabled) {
                    LwjglGraphicsBackend.contextGL().glEnable(GL11.GL_BLEND);
                } else {
                    LwjglGraphicsBackend.contextGL().glDisable(GL11.GL_BLEND);
                }

                LwjglGraphicsBackend.contextGL().glBlendFuncSeparate(
                        originalSourceColorFactor,
                        originalDestinationColorFactor,
                        originalSourceAlphaFactor,
                        originalDestinationAlphaFactor);

                LwjglGraphicsBackend.contextGL().glBlendEquationSeparate(
                        originalColorOperation,
                        originalAlphaOperation);
            }

            if (renderTarget != null) {
                renderTarget.close();
            }

            if (device != null && device.isOpen()) {
                device.close();
            }

            System.out.println("GLMB LWJGL Backend shut down.");
        }
    }

    private static void printState(
            boolean enabled,
            int sourceColorFactor,
            int destinationColorFactor,
            int colorOperation,
            int sourceAlphaFactor,
            int destinationAlphaFactor,
            int alphaOperation) {

        System.out.println("  Blending enabled:          " + enabled);

        System.out.println("  Source RGB factor:         "
                + blendFactorName(sourceColorFactor));

        System.out.println("  Destination RGB factor:    "
                + blendFactorName(destinationColorFactor));

        System.out.println("  RGB operation:             "
                + blendOperationName(colorOperation));

        System.out.println("  Source alpha factor:       "
                + blendFactorName(sourceAlphaFactor));

        System.out.println("  Destination alpha factor:  "
                + blendFactorName(destinationAlphaFactor));

        System.out.println("  Alpha operation:           "
                + blendOperationName(alphaOperation));
    }

    private static String blendFactorName(int factor) {

        switch (factor) {
            case GL11.GL_ZERO:
                return "ZERO";
            case GL11.GL_ONE:
                return "ONE";
            case GL11.GL_SRC_COLOR:
                return "SOURCE_COLOR";
            case GL11.GL_ONE_MINUS_SRC_COLOR:
                return "ONE_MINUS_SOURCE_COLOR";
            case GL11.GL_DST_COLOR:
                return "DESTINATION_COLOR";
            case GL11.GL_ONE_MINUS_DST_COLOR:
                return "ONE_MINUS_DESTINATION_COLOR";
            case GL11.GL_SRC_ALPHA:
                return "SOURCE_ALPHA";
            case GL11.GL_ONE_MINUS_SRC_ALPHA:
                return "ONE_MINUS_SOURCE_ALPHA";
            case GL11.GL_DST_ALPHA:
                return "DESTINATION_ALPHA";
            case GL11.GL_ONE_MINUS_DST_ALPHA:
                return "ONE_MINUS_DESTINATION_ALPHA";
            case GL14.GL_SRC_ALPHA_SATURATE:
                return "SOURCE_ALPHA_SATURATE";
            default:
                return "UNKNOWN (" + factor + ")";
        }
    }

    private static String blendOperationName(int operation) {

        switch (operation) {
            case GL14.GL_FUNC_ADD:
                return "ADD";
            case GL14.GL_FUNC_SUBTRACT:
                return "SUBTRACT";
            case GL14.GL_FUNC_REVERSE_SUBTRACT:
                return "REVERSE_SUBTRACT";
            case GL14.GL_MIN:
                return "MIN";
            case GL14.GL_MAX:
                return "MAX";
            default:
                return "UNKNOWN (" + operation + ")";
        }
    }

    private static void printResult(
            String name,
            Object expected,
            Object actual,
            boolean passed) {

        System.out.println(
                name
                        + " | Expected: " + expected
                        + " | Actual: " + actual
                        + " | " + (passed ? "PASS" : "FAIL"));
    }
}
