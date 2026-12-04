
package com.glmb.graphics2d;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GLMB2DFontTest {

    @Test
    void createsExpectedAtlasDimensions() {
        GLMB2DFont font = GLMB2DFont.createDefault();

        assertEquals(960, font.width());
        assertEquals(960, font.height());
        assertEquals(95, font.glyphCount());
    }

    @Test
    void createsDirectReadOnlyPixelBuffer() {
        GLMB2DFont font = GLMB2DFont.createDefault();
        ByteBuffer pixels = font.pixels();

        assertTrue(pixels.isDirect());
        assertTrue(pixels.isReadOnly());
        assertEquals(960 * 960 * 4, pixels.capacity());
        assertEquals(0, pixels.position());
    }

    @Test
    void providesValidMetricsForVisibleGlyph() {
        GLMB2DFont font = GLMB2DFont.createDefault();

        GLMB2DFont.Glyph glyph = font.glyph('A');

        assertEquals('A', glyph.character());
        assertTrue(glyph.visible());
        assertTrue(glyph.width() > 0);
        assertTrue(glyph.height() > 0);
        assertTrue(glyph.advance() > 0);
        assertTrue(glyph.u1() > glyph.u0());
        assertTrue(glyph.v1() > glyph.v0());
    }

    @Test
    void spaceHasAdvanceButNoVisibleBitmap() {
        GLMB2DFont font = GLMB2DFont.createDefault();

        GLMB2DFont.Glyph glyph = font.glyph(' ');

        assertEquals(' ', glyph.character());
        assertFalse(glyph.visible());
        assertTrue(glyph.advance() > 0);
    }

    @Test
    void unsupportedCharactersFallBackToQuestionMark() {
        GLMB2DFont font = GLMB2DFont.createDefault();

        GLMB2DFont.Glyph fallback = font.glyph('\u2603');
        GLMB2DFont.Glyph question = font.glyph('?');

        assertEquals(question, fallback);
    }

    @Test
    void providesEveryPrintableAsciiGlyph() {
        GLMB2DFont font = GLMB2DFont.createDefault();
        Set<Character> characters = new HashSet<>();

        for (int c = 32; c <= 126; c++) {
            GLMB2DFont.Glyph glyph = font.glyph((char) c);

            assertNotNull(glyph);
            assertEquals((char) c, glyph.character());

            characters.add(glyph.character());
        }

        assertEquals(95, characters.size());
    }

    @Test
    void sdfContainsInsideAndOutsideDistanceValues() {
        GLMB2DFont font = GLMB2DFont.createDefault();
        ByteBuffer pixels = font.pixels();

        boolean foundInside = false;
        boolean foundOutside = false;

        for (int i = 0; i < pixels.capacity(); i += 4) {
            int alpha = Byte.toUnsignedInt(pixels.get(i + 3));

            if (alpha > 128) {
                foundInside = true;
            }

            if (alpha < 128) {
                foundOutside = true;
            }

            if (foundInside && foundOutside) {
                break;
            }
        }

        assertTrue(foundInside, "SDF should contain inside values");
        assertTrue(foundOutside, "SDF should contain outside values");
    }

    @Test
    void atlasRgbChannelsRemainOpaqueWhite() {
        GLMB2DFont font = GLMB2DFont.createDefault();
        ByteBuffer pixels = font.pixels();

        for (int i = 0; i < pixels.capacity(); i += 4) {
            assertEquals(255, Byte.toUnsignedInt(pixels.get(i)));
            assertEquals(255, Byte.toUnsignedInt(pixels.get(i + 1)));
            assertEquals(255, Byte.toUnsignedInt(pixels.get(i + 2)));
        }
    }

    @Test
    void rejectsNonPositiveFontSize() {
        assertThrows(
                IllegalArgumentException.class,
                () -> GLMB2DFont.create("SansSerif", 0, 0));
    }

    @Test
    void rejectsBlankFontFamily() {
        assertThrows(
                IllegalArgumentException.class,
                () -> GLMB2DFont.create("   ", 0, 42));
    }
}
