package com.glmb.tests;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import com.glmb.backend.lwjgl.LwjglPrevizAcceptanceDemo;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Camcorder Previz acceptance test: re-renders a CamcorderPreviz P-key capture on GLMB
 * and compares the trace, bloom and final picture with the sketch's own buffers.
 *
 * Skipped unless a capture is given:
 *   mvn -B test -pl glmb-tests -am "-Dtest=PrevizAcceptanceTest" "-Dsurefire.failIfNoSpecifiedTests=false"
 *       "-Dglimb.capture=C:\data\glimb_capture_....zip"
 */
@Tag("gpu")
class PrevizAcceptanceTest {

    @Test
    @Timeout(value = 600, unit = TimeUnit.SECONDS)
    void glmbReproducesTheCapture() throws Exception {
        String capture = System.getProperty("glimb.capture", "").trim();
        Assumptions.assumeTrue(!capture.isEmpty() && !capture.startsWith("${"),
                "No -Dglimb.capture=<zip> given; Previz acceptance test skipped.");
        Path zip = Path.of(capture);
        Assumptions.assumeTrue(Files.isRegularFile(zip), "Capture not found: " + zip);
        assertTrue(LwjglPrevizAcceptanceDemo.run(zip, LwjglPrevizAcceptanceDemo.defaultOutput(zip)),
                "GLMB did not reproduce the capture; see the stage results above and report.txt.");
    }
}
