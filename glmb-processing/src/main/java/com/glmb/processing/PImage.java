package com.glmb.processing;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import javax.imageio.ImageIO;

import com.glmb.backend.lwjgl.LwjglGraphicsBackend;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureUsage;

/**
 * Processing's PImage on GLIMB: ARGB pixels in memory, uploaded to a GPU texture when drawn
 * (only again after updatePixels()). Subclasses that already live on the GPU (GLGraphics'
 * GLTexture) override {@link #gpuTexture}.
 */
public class PImage {

    public int width, height, format;
    public int[] pixels;

    private Texture texture;
    private boolean dirty = true;

    public PImage() {
    }

    public PImage(int width, int height, int format) {
        this.width = width;
        this.height = height;
        this.format = format;
        pixels = new int[width * height];
        if (format == PSketch.RGB) {
            java.util.Arrays.fill(pixels, 0xFF000000);
        }
    }

    public void loadPixels() {
        if (pixels == null) {
            pixels = new int[width * height];
        }
    }

    public void updatePixels() {
        dirty = true;
    }

    public int get(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height || pixels == null) {
            return 0;
        }
        return pixels[y * width + x];
    }

    public void set(int x, int y, int c) {
        if (x >= 0 && y >= 0 && x < width && y < height && pixels != null) {
            pixels[y * width + x] = c;
            dirty = true;
        }
    }

    /** Saves as PNG (or the format the extension names: .png, .jpg, .bmp). Relative paths go to the sketch folder. */
    public boolean save(String path) {
        try {
            BufferedImage im = new BufferedImage(width, height, format == PSketch.ARGB ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
            im.setRGB(0, 0, width, height, pixels, 0, width);
            String ext = path.contains(".") ? path.substring(path.lastIndexOf('.') + 1).toLowerCase() : "png";
            if (ext.equals("tga") || ext.equals("tif") || ext.equals("tiff")) {
                ext = "png";
            }
            File f = new File(path);
            if (f.getParentFile() != null) {
                f.getParentFile().mkdirs();
            }
            return ImageIO.write(im, ext.equals("jpg") ? "jpeg" : ext, f);
        } catch (IOException e) {
            System.err.println("PImage.save(" + path + "): " + e);
            return false;
        }
    }

    /** The GPU texture of this image, uploading the pixels if they changed. */
    public Texture gpuTexture(LwjglGraphicsBackend backend) {
        if (texture == null || texture.getDescriptor().getWidth() != width || texture.getDescriptor().getHeight() != height) {
            if (texture != null) {
                texture.close();
            }
            texture = backend.createTexture(new TextureDescriptor(width, height, TextureFormat.RGBA8, TextureUsage.SAMPLED));
            dirty = true;
        }
        if (dirty && pixels != null) {
            ByteBuffer b = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder());
            // GL rows run bottom-up; PImage rows top-down. The 2D page draws with texcoords flipped to match.
            for (int y = 0; y < height; y++) {
                int row = (height - 1 - y) * width;
                for (int x = 0; x < width; x++) {
                    int c = pixels[row + x];
                    b.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c)
                     .put(format == PSketch.ARGB ? (byte) (c >>> 24) : (byte) 255);
                }
            }
            b.flip();
            texture.upload(b);
            dirty = false;
        }
        return texture;
    }
}
