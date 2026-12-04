package glimb.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import glimb.lwjgl.ClassicParamsCheck;

/** Scene parameters as exact-float pixels, bit-identical to uniforms. Runs only with -Dglimb.capture=<zip>. */
@Tag("gpu")
class ClassicParamsTest {

    @Test
    void sceneParametersAsPixels() throws Exception {
        String zip = System.getProperty("glimb.capture", "");
        assumeTrue(!zip.isBlank(), "no -Dglimb.capture given");
        Path p = Path.of(zip);
        assertEquals(0, new ClassicParamsCheck().run(p, p.toAbsolutePath().getParent().resolve("glimb_classic_params")));
    }
}
