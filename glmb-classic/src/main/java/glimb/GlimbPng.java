package glimb;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * A small, exact PNG codec for 8-bit RGBA images (colour type 6, not interlaced) - the kind that
 * carries data in its pixels. Pure Java 7 (java.util.zip), so the bytes come out exactly as stored
 * on every platform: no colour management, no alpha premultiplication (Android's image decoder
 * would premultiply and destroy data pixels).
 *
 * Bytes after the IEND chunk are ignored by every PNG reader; {@link #trailer} returns them.
 */
public final class GlimbPng {

    private static final byte[] SIGNATURE = { (byte) 137, 80, 78, 71, 13, 10, 26, 10 };

    /** An RGBA8 image, rows top to bottom (PNG order), 4 bytes a pixel. */
    public static final class Image {
        public final int width, height;
        public final byte[] rgba;

        public Image(int width, int height, byte[] rgba) {
            if (rgba.length != width * height * 4) {
                throw new IllegalArgumentException("RGBA data is " + rgba.length + " bytes, expected " + (width * height * 4));
            }
            this.width = width;
            this.height = height;
            this.rgba = rgba;
        }
    }

    private GlimbPng() {
    }

    /** Encodes an RGBA8 image; extra bytes, if any, are written after IEND. */
    public static byte[] encode(Image im, byte[] afterIend) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(SIGNATURE);
        byte[] ihdr = new byte[13];
        putInt(ihdr, 0, im.width);
        putInt(ihdr, 4, im.height);
        ihdr[8] = 8;        // bit depth
        ihdr[9] = 6;        // RGBA
        chunk(out, "IHDR", ihdr);
        int stride = im.width * 4;
        byte[] raw = new byte[(stride + 1) * im.height];
        for (int y = 0; y < im.height; y++) {
            raw[y * (stride + 1)] = 0;                                  // filter: none (exact, simple)
            System.arraycopy(im.rgba, y * stride, raw, y * (stride + 1) + 1, stride);
        }
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        d.setInput(raw);
        d.finish();
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        while (!d.finished()) {
            int n = d.deflate(buf);
            z.write(buf, 0, n);
        }
        d.end();
        chunk(out, "IDAT", z.toByteArray());
        chunk(out, "IEND", new byte[0]);
        if (afterIend != null) {
            out.write(afterIend);
        }
        return out.toByteArray();
    }

    /** Decodes an 8-bit RGBA, non-interlaced PNG exactly. */
    public static Image decode(byte[] png) throws IOException {
        checkSignature(png);
        int pos = 8, width = 0, height = 0;
        ByteArrayOutputStream idat = new ByteArrayOutputStream();
        while (pos + 8 <= png.length) {
            int len = getInt(png, pos);
            String type = new String(png, pos + 4, 4, "ISO-8859-1");
            int data = pos + 8;
            if (type.equals("IHDR")) {
                width = getInt(png, data);
                height = getInt(png, data + 4);
                int depth = png[data + 8] & 255, colour = png[data + 9] & 255, interlace = png[data + 12] & 255;
                if (depth != 8 || colour != 6 || interlace != 0) {
                    throw new IOException("GlimbPng reads 8-bit RGBA, non-interlaced PNGs (this one: depth " + depth
                            + ", colour type " + colour + ", interlace " + interlace + ")");
                }
            } else if (type.equals("IDAT")) {
                idat.write(png, data, len);
            } else if (type.equals("IEND")) {
                break;
            }
            pos = data + len + 4;
        }
        int stride = width * 4;
        byte[] raw = new byte[(stride + 1) * height];
        Inflater inf = new Inflater();
        inf.setInput(idat.toByteArray());
        try {
            int got = 0;
            while (got < raw.length && !inf.finished()) {
                int n = inf.inflate(raw, got, raw.length - got);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) {
                    break;
                }
                got += n;
            }
            if (got != raw.length) {
                throw new IOException("PNG data is short: " + got + " of " + raw.length + " bytes");
            }
        } catch (DataFormatException e) {
            throw new IOException("PNG data is corrupt: " + e.getMessage());
        } finally {
            inf.end();
        }
        byte[] rgba = new byte[stride * height];
        byte[] prev = new byte[stride];
        for (int y = 0; y < height; y++) {
            int f = raw[y * (stride + 1)] & 255, src = y * (stride + 1) + 1, dst = y * stride;
            for (int x = 0; x < stride; x++) {
                int a = x >= 4 ? rgba[dst + x - 4] & 255 : 0;
                int b = prev[x] & 255;
                int c = x >= 4 ? prev[x - 4] & 255 : 0;
                int v = raw[src + x] & 255;
                switch (f) {
                    case 0: break;
                    case 1: v += a; break;
                    case 2: v += b; break;
                    case 3: v += (a + b) >> 1; break;
                    case 4: v += paeth(a, b, c); break;
                    default: throw new IOException("bad PNG filter " + f);
                }
                rgba[dst + x] = (byte) v;
            }
            System.arraycopy(rgba, dst, prev, 0, stride);
        }
        return new Image(width, height, rgba);
    }

    /** The bytes after the IEND chunk (empty if none). */
    public static byte[] trailer(byte[] png) throws IOException {
        checkSignature(png);
        int pos = 8;
        while (pos + 8 <= png.length) {
            int len = getInt(png, pos);
            String type = new String(png, pos + 4, 4, "ISO-8859-1");
            pos += 12 + len;
            if (type.equals("IEND")) {
                byte[] t = new byte[Math.max(0, png.length - pos)];
                System.arraycopy(png, pos, t, 0, t.length);
                return t;
            }
        }
        return new byte[0];
    }

    private static int paeth(int a, int b, int c) {
        int p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
        return pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
    }

    private static void checkSignature(byte[] png) throws IOException {
        for (int i = 0; i < 8; i++) {
            if (png.length < 8 || png[i] != SIGNATURE[i]) {
                throw new IOException("not a PNG");
            }
        }
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        byte[] len = new byte[4];
        putInt(len, 0, data.length);
        out.write(len);
        byte[] t = type.getBytes("ISO-8859-1");
        out.write(t);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(t);
        crc.update(data);
        byte[] c = new byte[4];
        putInt(c, 0, (int) crc.getValue());
        out.write(c);
    }

    private static void putInt(byte[] b, int o, int v) {
        b[o] = (byte) (v >>> 24);
        b[o + 1] = (byte) (v >>> 16);
        b[o + 2] = (byte) (v >>> 8);
        b[o + 3] = (byte) v;
    }

    private static int getInt(byte[] b, int o) {
        return ((b[o] & 255) << 24) | ((b[o + 1] & 255) << 16) | ((b[o + 2] & 255) << 8) | (b[o + 3] & 255);
    }
}
