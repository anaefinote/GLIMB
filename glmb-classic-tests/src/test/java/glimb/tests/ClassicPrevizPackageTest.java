package glimb.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import glimb.lwjgl.ClassicPrevizCheck;

/**
 * A Previz scene package rendered by GLIMB classic on OpenGL ES 3.0 (the phone's code path) and
 * compared with Processing's picture. Runs only with -Dglimb.capture=<glimb_capture_....zip>.
 */
@Tag("gpu")
class ClassicPrevizPackageTest {

    @Test
    void previzPackageOnThePhoneCodePath() throws Exception {
        String zip = System.getProperty("glimb.capture", "");
        assumeTrue(!zip.isBlank(), "no -Dglimb.capture given");
        Path p = Path.of(zip);
        assertEquals(0, new ClassicPrevizCheck().run(p, p.toAbsolutePath().getParent().resolve("glimb_classic_previz")));
    }
}
