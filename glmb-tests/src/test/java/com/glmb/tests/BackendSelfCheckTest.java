package com.glmb.tests;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Runs the self-checking GLMB backend demos as JUnit tests.
 *
 * <p>The demos themselves are unchanged and remain the source of truth.
 * Each one is run through its own {@code main} method, its console output
 * is captured (and still printed), and the demo's own verdict is read:</p>
 *
 * <ul>
 *   <li>pass: main returns normally, and the output reaches a summary
 *       ({@code Tests failed: 0}, {@code Failed: 0} or {@code SUCCESS:})</li>
 *   <li>fail: main throws, or the output reports a non-zero failure count,
 *       a {@code FAILURE:} line or a {@code [FAIL]} check, or never reaches
 *       a summary</li>
 * </ul>
 *
 * <p>These tests need a real OpenGL 3.3 context, so each opens a small window
 * briefly. They are tagged {@code gpu}; skip them on a machine without a GPU
 * or display with {@code mvn install -DexcludedGroups=gpu}.</p>
 *
 * <p>Purely visual demos (cubes, comparisons, interactive UI, Agreement
 * visuals) print no verdict and are deliberately not listed here.</p>
 */
@Tag("gpu")
class BackendSelfCheckTest {

    private static final String PACKAGE = "com.glmb.backend.lwjgl.";

    /** Demos and verifiers that check their own results. */
    static Stream<String> selfCheckingDemos() {
        return Stream.of(
                // Backend lifecycle
                "LwjglCapabilitiesDemo",
                "LwjglBackendFailureGuardDemo",
                "LwjglBackendInitializationRollbackDemo",
                "LwjglBackendReinitializationDemo",
                "LwjglResourceLifecycleDemo",

                // Buffers and vertex arrays
                "LwjglBufferLifecycleDemo",
                "LwjglBufferDependencyDemo",
                "LwjglVertexArrayDemo",

                // Shaders and uniforms
                "LwjglShaderProgramDemo",
                "LwjglShaderUniformDemo",
                "LwjglMatrixUniformDemo",

                // Textures and render targets
                "LwjglTextureFailureDemo",
                "LwjglTextureSamplerDemo",
                "LwjglFloatTextureDemo",
                "LwjglAttachmentValidationDemo",
                "LwjglRenderTargetOwnershipDemo",
                "LwjglRenderTargetFeedbackDemo",
                "LwjglFramebufferViewportRestoreDemo",

                // Pipeline state
                "LwjglBlendDemo",
                "LwjglBlendRestoreDemo",
                "LwjglCullDemo",
                "LwjglCullRestoreDemo",
                "LwjglDepthDemo",
                "LwjglDepthStateDemo",
                "LwjglDepthWriteDemo",
                "LwjglDepthRestoreDemo",
                "LwjglDepthValidationDemo",
                "LwjglDepthStencilDemo",
                "LwjglDepthStencilRenderingDemo",
                "LwjglStencilStateDemo",
                "LwjglStencilOperationDemo",
                "LwjglStencilMaskDemo",
                "LwjglStencilOnlyTargetDemo",
                "LwjglViewportScissorDemo",
                "LwjglViewportScissorRestoreDemo",

                // 2D on the GPU
                "Lwjgl2DGpuRendererDemo",
                "Lwjgl2DImageGpuDemo",
                "ClipStack2DVerification",
                "UiInput2DVerification",

                // The Agreement / COIL
                "LwjglAgreementCoilFirstPassDemo",
                "LwjglAgreementCoilEightLayerDemo"
        );
    }

    private static final Pattern NONZERO_FAILURES =
            Pattern.compile("(?m)^\\s*(Tests failed|Failed):\\s*[1-9]");

    private static final Pattern ZERO_FAILURES =
            Pattern.compile("(?m)^\\s*(Tests failed|Failed):\\s*0\\b");

    @ParameterizedTest(name = "{0}")
    @MethodSource("selfCheckingDemos")
    @Timeout(value = 120, unit = TimeUnit.SECONDS)
    void demoReportsNoFailures(String demoName) throws Exception {

        String output = runMain(demoName);

        assertFalse(
                NONZERO_FAILURES.matcher(output).find(),
                demoName + " reported a non-zero failure count.");

        assertFalse(
                output.contains("FAILURE:"),
                demoName + " printed a FAILURE line.");

        assertFalse(
                output.contains("[FAIL]"),
                demoName + " printed a [FAIL] check.");

        assertTrue(
                ZERO_FAILURES.matcher(output).find()
                        || output.contains("SUCCESS:"),
                demoName + " finished without printing a result summary.");
    }

    /**
     * Runs a demo's main method on the current thread, capturing System.out
     * while still echoing it to the console.
     */
    private static String runMain(String demoName) throws Exception {

        Class<?> demoClass = Class.forName(PACKAGE + demoName);
        Method main = demoClass.getMethod("main", String[].class);

        PrintStream originalOut = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();

        Charset consoleCharset = consoleCharset();

        PrintStream tee = new PrintStream(
                new TeeOutputStream(originalOut, captured),
                true,
                consoleCharset);

        System.setOut(tee);

        try {
            main.invoke(null, (Object) new String[0]);

        } catch (InvocationTargetException exception) {
            tee.flush();
            fail(demoName + " threw " + exception.getCause(),
                    exception.getCause());

        } finally {
            tee.flush();
            System.setOut(originalOut);
        }

        return captured.toString(consoleCharset);
    }

    /** Encoding the console expects, so demo text displays correctly on Windows. */
    private static Charset consoleCharset() {
        for (String key : new String[] {
                "stdout.encoding", "sun.stdout.encoding", "native.encoding"}) {
            String name = System.getProperty(key);
            if (name != null && Charset.isSupported(name)) {
                return Charset.forName(name);
            }
        }
        return Charset.defaultCharset();
    }

    private static final class TeeOutputStream extends OutputStream {

        private final OutputStream first;
        private final OutputStream second;

        TeeOutputStream(OutputStream first, OutputStream second) {
            this.first = first;
            this.second = second;
        }

        @Override
        public void write(int value) throws java.io.IOException {
            first.write(value);
            second.write(value);
        }

        @Override
        public void write(byte[] bytes, int offset, int length)
                throws java.io.IOException {
            first.write(bytes, offset, length);
            second.write(bytes, offset, length);
        }

        @Override
        public void flush() throws java.io.IOException {
            first.flush();
            second.flush();
        }
    }
}
