package com.glmb.backend.lwjgl;

import java.nio.ByteBuffer;

import com.glmb.core.GraphicsError;
import com.glmb.core.GraphicsException;
import com.glmb.core.Texture;
import com.glmb.core.TextureDescriptor;
import com.glmb.core.TextureFilter;
import com.glmb.core.TextureFormat;
import com.glmb.core.TextureSamplerDescriptor;
import com.glmb.core.TextureUsage;
import com.glmb.core.TextureWrap;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;

public final class LwjglTextureSamplerDemo {

    private static int passed;
    private static int failed;

    private LwjglTextureSamplerDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        Texture texture = null;

        try {
            backend.initialize();

            System.out.println();
            System.out.println("========================================");
            System.out.println(" GLMB Texture Sampler GPU Demo");
            System.out.println("========================================");

            texture = backend.createTexture(
                    new TextureDescriptor(
                            4, 4, TextureFormat.RGBA8, TextureUsage.SAMPLED
                    )
            );

            final Texture activeTexture = texture;
            LwjglTexture lwjglTexture = (LwjglTexture) activeTexture;

            checkSamplerState(
                    "Default sampler is linear/clamp-to-edge",
                    lwjglTexture,
                    GL11.GL_LINEAR,
                    GL11.GL_LINEAR,
                    GL12.GL_CLAMP_TO_EDGE,
                    GL12.GL_CLAMP_TO_EDGE
            );

            TextureSamplerDescriptor nearestRepeat =
                    new TextureSamplerDescriptor(
                            TextureFilter.NEAREST,
                            TextureFilter.NEAREST,
                            TextureWrap.REPEAT,
                            TextureWrap.MIRRORED_REPEAT
                    );

            texture.setSampler(nearestRepeat);

            checkSamplerState(
                    "Nearest filtering and repeat/mirrored-repeat applied",
                    lwjglTexture,
                    GL11.GL_NEAREST,
                    GL11.GL_NEAREST,
                    GL11.GL_REPEAT,
                    GL14.GL_MIRRORED_REPEAT
            );

            TextureSamplerDescriptor linearClamp =
                    new TextureSamplerDescriptor(
                            TextureFilter.LINEAR,
                            TextureFilter.LINEAR,
                            TextureWrap.CLAMP_TO_EDGE,
                            TextureWrap.CLAMP_TO_EDGE
                    );

            texture.setSampler(linearClamp);

            checkSamplerState(
                    "Linear filtering and clamp-to-edge applied",
                    lwjglTexture,
                    GL11.GL_LINEAR,
                    GL11.GL_LINEAR,
                    GL12.GL_CLAMP_TO_EDGE,
                    GL12.GL_CLAMP_TO_EDGE
            );

            TextureSamplerDescriptor mipmapSampler =
                    new TextureSamplerDescriptor(
                            TextureFilter.LINEAR_MIPMAP_LINEAR,
                            TextureFilter.LINEAR,
                            TextureWrap.REPEAT,
                            TextureWrap.REPEAT
                    );

            expectGraphicsError(
                    "Mipmap filter rejected before mipmap generation",
                    GraphicsError.RESOURCE_NOT_READY,
                    () -> activeTexture.setSampler(mipmapSampler)
            );

            ByteBuffer pixels = ByteBuffer.allocateDirect(4 * 4 * 4);
            for (int i = 0; i < 4 * 4; i++) {
                pixels.put((byte) 255);
                pixels.put((byte) 128);
                pixels.put((byte) 64);
                pixels.put((byte) 255);
            }
            pixels.flip();

            texture.upload(pixels);
            texture.generateMipmaps();

            if (!LwjglGraphicsBackend.contextGL().supportsTexLevelParameterQuery()) {
                System.out.println("[SKIP] Mipmap level 1 generated at 2x2 (needs OpenGL ES 3.1 to query level sizes)");
                System.out.println("[SKIP] Mipmap level 2 generated at 1x1 (needs OpenGL ES 3.1 to query level sizes)");
            } else {
                check(
                        "Mipmap level 1 generated at 2x2",
                        getMipLevelWidth(lwjglTexture, 1) == 2
                                && getMipLevelHeight(lwjglTexture, 1) == 2
                );

                check(
                        "Mipmap level 2 generated at 1x1",
                        getMipLevelWidth(lwjglTexture, 2) == 1
                                && getMipLevelHeight(lwjglTexture, 2) == 1
                );
            }

            texture.setSampler(mipmapSampler);

            checkSamplerState(
                    "Trilinear mipmap filtering applied",
                    lwjglTexture,
                    GL11.GL_LINEAR_MIPMAP_LINEAR,
                    GL11.GL_LINEAR,
                    GL11.GL_REPEAT,
                    GL11.GL_REPEAT
            );

            texture.upload(pixels);

            expectGraphicsError(
                    "Upload invalidates mipmaps and blocks mipmap filtering",
                    GraphicsError.RESOURCE_NOT_READY,
                    () -> activeTexture.setSampler(mipmapSampler)
            );

            texture.generateMipmaps();
            texture.setSampler(mipmapSampler);

            check("Mipmap filtering works again after regeneration", true);

            TextureSamplerDescriptor invalidMagnification = null;
            try {
                invalidMagnification = new TextureSamplerDescriptor(
                        TextureFilter.LINEAR,
                        TextureFilter.LINEAR_MIPMAP_LINEAR,
                        TextureWrap.REPEAT,
                        TextureWrap.REPEAT
                );
                check("Mipmap magnification filter rejected", false);
            } catch (GraphicsException exception) {
                check(
                        "Mipmap magnification filter rejected",
                        exception.getError() == GraphicsError.INVALID_ARGUMENT
                );
            }

            System.out.println();
            System.out.println("Passed: " + passed);
            System.out.println("Failed: " + failed);
            System.out.println("Total:  " + (passed + failed));

            if (failed != 0) {
                throw new AssertionError("Texture sampler GPU demo failed.");
            }

        } finally {
            if (texture != null && texture.isValid()) {
                texture.close();
            }
            backend.shutdown();
        }

        System.out.println("Texture sampler GPU demo completed successfully.");
    }

    private static int getMipLevelWidth(LwjglTexture texture, int level) {
        return queryLevel(texture, level, GL11.GL_TEXTURE_WIDTH);
    }

    private static int getMipLevelHeight(LwjglTexture texture, int level) {
        return queryLevel(texture, level, GL11.GL_TEXTURE_HEIGHT);
    }

    private static int queryLevel(
            LwjglTexture texture,
            int level,
            int parameter) {

        int previousBinding = LwjglGraphicsBackend.contextGL().glGetInteger(
                GL11.GL_TEXTURE_BINDING_2D
        );

        try {
            LwjglGraphicsBackend.contextGL().glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    texture.getTextureId()
            );
            return LwjglGraphicsBackend.contextGL().glGetTexLevelParameteri(
                    GL11.GL_TEXTURE_2D,
                    level,
                    parameter
            );
        } finally {
            LwjglGraphicsBackend.contextGL().glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    previousBinding
            );
        }
    }

    private static void checkSamplerState(
            String name,
            LwjglTexture texture,
            int expectedMin,
            int expectedMag,
            int expectedWrapS,
            int expectedWrapT) {

        int previousBinding = LwjglGraphicsBackend.contextGL().glGetInteger(
                GL11.GL_TEXTURE_BINDING_2D
        );

        boolean matches;

        try {
            LwjglGraphicsBackend.contextGL().glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    texture.getTextureId()
            );

            matches =
                    LwjglGraphicsBackend.contextGL().glGetTexParameteri(
                            GL11.GL_TEXTURE_2D,
                            GL11.GL_TEXTURE_MIN_FILTER
                    ) == expectedMin
                    && LwjglGraphicsBackend.contextGL().glGetTexParameteri(
                            GL11.GL_TEXTURE_2D,
                            GL11.GL_TEXTURE_MAG_FILTER
                    ) == expectedMag
                    && LwjglGraphicsBackend.contextGL().glGetTexParameteri(
                            GL11.GL_TEXTURE_2D,
                            GL11.GL_TEXTURE_WRAP_S
                    ) == expectedWrapS
                    && LwjglGraphicsBackend.contextGL().glGetTexParameteri(
                            GL11.GL_TEXTURE_2D,
                            GL11.GL_TEXTURE_WRAP_T
                    ) == expectedWrapT;

        } finally {
            LwjglGraphicsBackend.contextGL().glBindTexture(
                    GL11.GL_TEXTURE_2D,
                    previousBinding
            );
        }

        check(name, matches);
    }

    private static void expectGraphicsError(
            String name,
            GraphicsError expected,
            Runnable action) {

        try {
            action.run();
            check(name, false);
        } catch (GraphicsException exception) {
            check(name, exception.getError() == expected);
        }
    }

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
            System.out.println("[PASS] " + name);
        } else {
            failed++;
            System.out.println("[FAIL] " + name);
        }
    }

}
