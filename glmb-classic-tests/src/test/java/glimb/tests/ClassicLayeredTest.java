package glimb.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import glimb.lwjgl.ClassicLayeredCheck;

/** Layered (cel-style) animation: held background, bird on twos, shadow layer, GLIMB composite. Runs only with -Dglimb.ambient=true. */
@Tag("gpu")
class ClassicLayeredTest {

    @Test
    void layeredAnimation() throws Exception {
        assumeTrue(Boolean.getBoolean("glimb.ambient"), "no -Dglimb.ambient=true given");
        assertEquals(0, new ClassicLayeredCheck().run(Path.of("target", "glimb_layered")));
    }
}
