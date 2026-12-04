package glimb.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import glimb.lwjgl.ClassicAmbientCheck;

/** Hybrid animation on the ambient test scene (bird, grass, clouds). About a minute. Runs only with -Dglimb.ambient=true. */
@Tag("gpu")
class ClassicAmbientTest {

    @Test
    void ambientScene() throws Exception {
        assumeTrue(Boolean.getBoolean("glimb.ambient"), "no -Dglimb.ambient=true given");
        assertEquals(0, new ClassicAmbientCheck().run(Path.of("target", "glimb_ambient")));
    }
}
