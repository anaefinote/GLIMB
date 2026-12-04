
package com.glmb.graphics2d;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;

/**
 * Backend-neutral signed-distance-field font atlas for GLMB 2D.
 *
 * Printable ASCII glyphs are stored in a 960x960 RGBA atlas.
 * RGB is white; the alpha channel contains signed-distance data.
 *
 * Each glyph stores UV coordinates and metrics for its cropped,
 * SDF-padded rectangle, rather than its entire atlas cell.
 */
public final class GLMB2DFont {

    public static final int ATLAS_WIDTH = 960;
    public static final int ATLAS_HEIGHT = 960;
    public static final int CELL_SIZE = 96;
    public static final int GLYPH_COUNT = 95;
    public static final int FIRST_CHARACTER = 32;
    public static final int LAST_CHARACTER = 126;
    public static final int SDF_PADDING = 15;
    public static final float SDF_SPREAD = 12.0f;

    private static final int COLUMNS = 10;
    private static final int FONT_SIZE = 42;

    private final Glyph[] glyphs;
    private final ByteBuffer pixels;

    public record Glyph(
            char character,
            float u0,
            float v0,
            float u1,
            float v1,
            float leftBearing,
            float topBearing,
            float width,
            float height,
            float advance,
            boolean visible) {
    }

    private GLMB2DFont(Glyph[] glyphs, ByteBuffer pixels) {
        this.glyphs = glyphs.clone();
        this.pixels = pixels.asReadOnlyBuffer();
    }

    public static GLMB2DFont createDefault() {
        return create(Font.SANS_SERIF, Font.PLAIN, FONT_SIZE);
    }

    public static GLMB2DFont create(
            String family,
            int style,
            int size) {

        Objects.requireNonNull(family, "Font family cannot be null");

        if (family.isBlank()) {
            throw new IllegalArgumentException(
                    "Font family cannot be blank");
        }

        if (size <= 0) {
            throw new IllegalArgumentException(
                    "Font size must be positive");
        }

        if (style < Font.PLAIN || style > (Font.BOLD | Font.ITALIC)) {
            throw new IllegalArgumentException(
                    "Invalid font style");
        }

        return create(new Font(family, style, size));
    }

    /**
     * Builds the SDF atlas from any AWT font, for example one loaded from a
     * TTF file with {@code Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(42f)}.
     * The font's point size is the atlas size (42 fits the 96 px cells);
     * draw at other sizes with the canvas's text scale.
     */
    public static GLMB2DFont create(Font font) {

        Objects.requireNonNull(font, "Font cannot be null");

        BufferedImage metricsImage = new BufferedImage(
                1, 1, BufferedImage.TYPE_INT_ARGB);

        Graphics2D metricsGraphics = metricsImage.createGraphics();
        metricsGraphics.setFont(font);

        FontRenderContext frc =
                metricsGraphics.getFontRenderContext();

        Glyph[] glyphs = new Glyph[128];

        ByteBuffer atlas = ByteBuffer.allocateDirect(
                ATLAS_WIDTH * ATLAS_HEIGHT * 4)
                .order(ByteOrder.nativeOrder());

        for (int i = 0; i < ATLAS_WIDTH * ATLAS_HEIGHT; i++) {
            atlas.put((byte) 255);
            atlas.put((byte) 255);
            atlas.put((byte) 255);
            atlas.put((byte) 0);
        }

        for (int character = FIRST_CHARACTER;
             character <= LAST_CHARACTER;
             character++) {

            char c = (char) character;
            int index = character - FIRST_CHARACTER;

            int cellX = (index % COLUMNS) * CELL_SIZE;
            int cellY = (index / COLUMNS) * CELL_SIZE;

            var vector = font.createGlyphVector(
                    frc, new char[]{c});

            Rectangle bounds =
                    vector.getGlyphPixelBounds(0, frc, 0, 0);

            float advance =
                    vector.getGlyphMetrics(0).getAdvanceX();

            boolean visible = !Character.isWhitespace(c)
                    && bounds.width > 0
                    && bounds.height > 0;

            if (!visible) {
                glyphs[character] = new Glyph(
                        c,
                        0, 0, 0, 0,
                        0, 0, 0, 0,
                        advance,
                        false);
                continue;
            }

            BufferedImage mask = new BufferedImage(
                    CELL_SIZE,
                    CELL_SIZE,
                    BufferedImage.TYPE_BYTE_GRAY);

            Graphics2D g = mask.createGraphics();
            g.setFont(font);

            g.setRenderingHint(
                    RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            g.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);

            int baselineX = SDF_PADDING - bounds.x;
            int baselineY = SDF_PADDING - bounds.y;

            g.drawString(
                    String.valueOf(c),
                    baselineX,
                    baselineY);

            g.dispose();

            boolean[] inside = new boolean[
                    CELL_SIZE * CELL_SIZE];

            int minX = CELL_SIZE;
            int minY = CELL_SIZE;
            int maxX = -1;
            int maxY = -1;

            /*
             * Find the actual rasterized ink bounds.
             * These are measured inside the glyph's atlas cell.
             */
            for (int y = 0; y < CELL_SIZE; y++) {
                for (int x = 0; x < CELL_SIZE; x++) {
                    boolean pixelInside =
                            mask.getRaster().getSample(x, y, 0) >= 128;

                    inside[y * CELL_SIZE + x] = pixelInside;

                    if (pixelInside) {
                        minX = Math.min(minX, x);
                        minY = Math.min(minY, y);
                        maxX = Math.max(maxX, x);
                        maxY = Math.max(maxY, y);
                    }
                }
            }

            if (maxX < minX || maxY < minY) {
                glyphs[character] = new Glyph(
                        c,
                        0, 0, 0, 0,
                        0, 0, 0, 0,
                        advance,
                        false);

                mask.flush();
                continue;
            }

            /*
             * Crop the atlas region to the actual ink plus SDF padding.
             * Clamp the crop to the glyph's own atlas cell.
             */
            int paddedMinX = Math.max(
                    0, minX - SDF_PADDING);

            int paddedMinY = Math.max(
                    0, minY - SDF_PADDING);

            int paddedMaxX = Math.min(
                    CELL_SIZE - 1,
                    maxX + SDF_PADDING);

            int paddedMaxY = Math.min(
                    CELL_SIZE - 1,
                    maxY + SDF_PADDING);

            /*
             * UVs point to the centers of the first and last texels.
             * This prevents neighboring atlas cells from bleeding
             * into the glyph when linear filtering is used.
             */
            float u0 = (
                    cellX + paddedMinX + 0.5f
            ) / ATLAS_WIDTH;

            float v0 = (
                    cellY + paddedMinY + 0.5f
            ) / ATLAS_HEIGHT;

            float u1 = (
                    cellX + paddedMaxX + 0.5f
            ) / ATLAS_WIDTH;

            float v1 = (
                    cellY + paddedMaxY + 0.5f
            ) / ATLAS_HEIGHT;

            /*
             * Convert the cropped cell coordinates into
             * baseline-relative glyph metrics.
             *
             * The baseline used to draw the mask is:
             * baselineX = SDF_PADDING - bounds.x
             * baselineY = SDF_PADDING - bounds.y
             */
            float leftBearing =
                    paddedMinX - baselineX;

            float topBearing =
                    paddedMinY - baselineY;

            float glyphWidth =
                    paddedMaxX - paddedMinX + 1;

            float glyphHeight =
                    paddedMaxY - paddedMinY + 1;

            /*
             * Compute the SDF over the complete cell.
             * Cropping happens only in the glyph metadata;
             * the underlying atlas pixels remain in their cells.
             */
            float[] distanceToInside =
                    distanceTransform(inside, CELL_SIZE);

            boolean[] outside = new boolean[inside.length];

            for (int i = 0; i < inside.length; i++) {
                outside[i] = !inside[i];
            }

            float[] distanceToOutside =
                    distanceTransform(outside, CELL_SIZE);

            for (int y = 0; y < CELL_SIZE; y++) {
                for (int x = 0; x < CELL_SIZE; x++) {

                    int local = y * CELL_SIZE + x;

                    float signedDistance =
                            (float) Math.sqrt(
                                    distanceToOutside[local])
                            - (float) Math.sqrt(
                                    distanceToInside[local]);

                    float normalized = 0.5f
                            + signedDistance
                            / (2.0f * SDF_SPREAD);

                    normalized = clamp(
                            normalized, 0.0f, 1.0f);

                    int sdf = Math.round(normalized * 255.0f);

                    int atlasX = cellX + x;
                    int atlasY = cellY + y;

                    int offset = (
                            atlasY * ATLAS_WIDTH + atlasX) * 4;

                    atlas.put(offset, (byte) 255);
                    atlas.put(offset + 1, (byte) 255);
                    atlas.put(offset + 2, (byte) 255);
                    atlas.put(offset + 3, (byte) sdf);
                }
            }

            glyphs[character] = new Glyph(
                    c,
                    u0, v0, u1, v1,
                    leftBearing,
                    topBearing,
                    glyphWidth,
                    glyphHeight,
                    advance,
                    true);

            mask.flush();
        }

        metricsGraphics.dispose();
        metricsImage.flush();

        atlas.position(0);
        atlas.limit(atlas.capacity());

        return new GLMB2DFont(glyphs, atlas);
    }

    /**
     * Several fonts sharing one texture: their atlases stacked vertically
     * (ATLAS_WIDTH x ATLAS_HEIGHT * n), and copies of the fonts whose glyph
     * UVs point into their own slice. One texture can then draw text in
     * all of them in a single 2D frame.
     */
    public record Stack(java.util.List<GLMB2DFont> fonts, ByteBuffer pixels, int width, int height) {
    }

    public static Stack stack(java.util.List<GLMB2DFont> fonts) {
        Objects.requireNonNull(fonts, "fonts");
        int n = fonts.size();
        if (n == 0) {
            throw new IllegalArgumentException("Need at least one font to stack");
        }
        int slice = ATLAS_WIDTH * ATLAS_HEIGHT * 4;
        ByteBuffer all = ByteBuffer.allocateDirect(slice * n).order(ByteOrder.nativeOrder());
        java.util.List<GLMB2DFont> remapped = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            GLMB2DFont f = fonts.get(i);
            ByteBuffer src = f.pixels();
            all.position(i * slice);
            all.put(src);
            Glyph[] g = new Glyph[f.glyphs.length];
            for (int k = 0; k < g.length; k++) {
                Glyph o = f.glyphs[k];
                if (o == null) {
                    continue;
                }
                g[k] = o.visible()
                        ? new Glyph(o.character(), o.u0(), (i + o.v0()) / n, o.u1(), (i + o.v1()) / n,
                                o.leftBearing(), o.topBearing(), o.width(), o.height(), o.advance(), true)
                        : o;
            }
            remapped.add(new GLMB2DFont(g, f.pixels));
        }
        all.position(0);
        return new Stack(java.util.List.copyOf(remapped), all.asReadOnlyBuffer(), ATLAS_WIDTH, ATLAS_HEIGHT * n);
    }

    public Glyph glyph(char character) {
        if (character < FIRST_CHARACTER
                || character > LAST_CHARACTER) {
            character = '?';
        }

        return glyphs[character];
    }

    public int width() {
        return ATLAS_WIDTH;
    }

    public int height() {
        return ATLAS_HEIGHT;
    }

    public int glyphCount() {
        return GLYPH_COUNT;
    }

    public ByteBuffer pixels() {
        ByteBuffer view = pixels.asReadOnlyBuffer();
        view.position(0);
        return view;
    }

    private static float clamp(
            float value,
            float minimum,
            float maximum) {

        return Math.max(minimum, Math.min(maximum, value));
    }

    private static float[] distanceTransform(
            boolean[] features,
            int size) {

        float[] firstPass = new float[size * size];
        float[] result = new float[size * size];

        float[] input = new float[size];
        float[] output = new float[size];

        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                input[x] = features[y * size + x]
                        ? 0.0f : 1.0e20f;
            }

            edt1d(input, output, size);

            for (int x = 0; x < size; x++) {
                firstPass[y * size + x] = output[x];
            }
        }

        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                input[y] = firstPass[y * size + x];
            }

            edt1d(input, output, size);

            for (int y = 0; y < size; y++) {
                result[y * size + x] = output[y];
            }
        }

        return result;
    }

    private static void edt1d(
            float[] input,
            float[] output,
            int length) {

        int[] sites = new int[length];
        float[] boundaries = new float[length + 1];

        int k = 0;

        sites[0] = 0;
        boundaries[0] = Float.NEGATIVE_INFINITY;
        boundaries[1] = Float.POSITIVE_INFINITY;

        for (int q = 1; q < length; q++) {
            float intersection;

            while (true) {
                int p = sites[k];

                intersection = (
                        (input[q] + q * q)
                        - (input[p] + p * p))
                        / (2.0f * (q - p));

                if (intersection > boundaries[k] || k == 0) {
                    break;
                }

                k--;
            }

            if (intersection <= boundaries[k]) {
                k = 0;
                sites[0] = q;
                boundaries[0] = Float.NEGATIVE_INFINITY;
                boundaries[1] = Float.POSITIVE_INFINITY;
            } else {
                k++;
                sites[k] = q;
                boundaries[k] = intersection;
                boundaries[k + 1] = Float.POSITIVE_INFINITY;
            }
        }

        k = 0;

        for (int q = 0; q < length; q++) {
            while (boundaries[k + 1] < q) {
                k++;
            }

            float delta = q - sites[k];
            output[q] = delta * delta + input[sites[k]];
        }
    }
}
