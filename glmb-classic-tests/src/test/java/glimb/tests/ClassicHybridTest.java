package glimb.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import glimb.lwjgl.ClassicHybridCheck;

/** Hybrid animation: merging contributions (RGBA32F), loop refinement and reprojection. Runs only with -Dglimb.capture=<zip>. */
@Tag("gpu")
class ClassicHybridTest {

    @Test
    void hybridAnimation() throws Exception {
        String zip = System.getProperty("glimb.capture", "");
        assumeTrue(!zip.isBlank(), "no -Dglimb.capture given");
        Path p = Path.of(zip);
        assertEquals(0, new ClassicHybridCheck().run(p, p.toAbsolutePath().getParent().resolve("glimb_classic_hybrid")));
    }
}
