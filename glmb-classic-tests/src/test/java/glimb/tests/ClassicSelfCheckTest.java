package glimb.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import glimb.lwjgl.ClassicSelfCheck;

/** GLIMB classic on a real OpenGL ES 3.0 context. Needs a GPU (or Mesa) and a display; skip with -DexcludedGroups=gpu. */
@Tag("gpu")
class ClassicSelfCheckTest {

    @Test
    void classicCoreOnOpenGLES3() {
        assertEquals(0, new ClassicSelfCheck().run(), "GLIMB classic self-check failures (see [FAIL] lines above)");
    }
}
