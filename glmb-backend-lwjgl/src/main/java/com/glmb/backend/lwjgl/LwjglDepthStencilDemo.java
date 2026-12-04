package com.glmb.backend.lwjgl;

import com.glmb.core.DepthState;
import com.glmb.core.GraphicsException;
import com.glmb.core.RenderPass;
import com.glmb.core.RenderTargetDescriptor;
import com.glmb.core.StencilState;
import com.glmb.core.TextureFormat;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

public final class LwjglDepthStencilDemo {

    private static int passed;
    private static int failed;

    private LwjglDepthStencilDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();

        try {
            backend.initialize();

            System.out.println();
            System.out.println("========== DEPTH / STENCIL GPU TEST ==========");

            testColorOnly(backend);
            testDepthOnly(backend);
            testStencilOnly(backend);
            testCombined(backend);

            System.out.println();
            System.out.println("==============================================");
            System.out.println("Tests passed: " + passed);
            System.out.println("Tests failed: " + failed);
            System.out.println("Tests total:  " + (passed + failed));

            if (failed != 0) {
                throw new IllegalStateException(
                        "Depth/stencil GPU tests failed."
                );
            }

            System.out.println(
                    "SUCCESS: Depth/stencil attachment tests passed."
            );

        } finally {
            backend.shutdown();
        }
    }

    private static void testColorOnly(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("--- COLOR ONLY ---");

        LwjglRenderTarget target =
                createTarget(backend, false, false);

        try {
            expectRejected(
                    target::getDepthRenderbufferId,
                    "Depth accessor rejects missing attachment"
            );

            expectRejected(
                    target::getStencilRenderbufferId,
                    "Stencil accessor rejects missing attachment"
            );

            RenderPass pass = backend.beginRenderPass(target);

            try {
                pass.clear(1.0f, 0.0f, 0.0f, 1.0f);

                expectRejected(
                        () -> pass.clearDepth(0.5f),
                        "Depth clear rejected without depth attachment"
                );

                expectRejected(
                        () -> pass.clearStencil(1),
                        "Stencil clear rejected without stencil attachment"
                );

            } finally {
                pass.close();
            }

            int[] pixel = target.readPixel(4, 4);

            check(
                    pixel[0] == 255
                            && pixel[1] == 0
                            && pixel[2] == 0
                            && pixel[3] == 255,
                    "Color-only framebuffer readback"
            );

        } finally {
            target.close();
        }

        check(!target.isValid(), "Color-only target released");
    }

    private static void testDepthOnly(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("--- COLOR + DEPTH ---");

        LwjglRenderTarget target =
                createTarget(backend, true, false);

        try {
            int renderbuffer = target.getDepthRenderbufferId();

            check(
                    renderbuffer != 0,
                    "Depth renderbuffer allocated"
            );

            expectRejected(
                    target::getStencilRenderbufferId,
                    "Stencil accessor rejects missing attachment"
            );

            RenderPass pass = backend.beginRenderPass(target);

            try {
                pass.clear(0.0f, 0.0f, 1.0f, 1.0f);
                pass.clearDepth(0.25f);
                pass.setDepthState(DepthState.DEFAULT);

                expectRejected(
                        () -> pass.clearStencil(1),
                        "Stencil clear rejected without stencil attachment"
                );

            } finally {
                pass.close();
            }

            if (backend.getApi() == GLApi.GLES_30) {
            System.out.println(
                    "[SKIP] Depth clear value verified by GPU readback (OpenGL ES 3.0 cannot read depth pixels; "
                            + "depth testing is verified by colour in the depth demos)"
            );
            } else {
                float depth = readDepth(target);

                System.out.println("Depth readback: " + depth);

                check(
                        Math.abs(depth - 0.25f) < 0.0001f,
                        "Depth clear value verified by GPU readback"
                );
            }

        } finally {
            target.close();
        }

        check(!target.isValid(), "Depth target released");
    }

    private static void testStencilOnly(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("--- COLOR + STENCIL ---");

        LwjglRenderTarget target =
                createTarget(backend, false, true);

        try {
            int renderbuffer = target.getStencilRenderbufferId();

            check(
                    renderbuffer != 0,
                    "Stencil renderbuffer allocated"
            );

            expectRejected(
                    target::getDepthRenderbufferId,
                    "Depth accessor rejects missing attachment"
            );

            RenderPass pass = backend.beginRenderPass(target);

            try {
                pass.clear(0.0f, 1.0f, 0.0f, 1.0f);
                pass.clearStencil(37);
                pass.setStencilState(StencilState.DEFAULT);

                expectRejected(
                        () -> pass.clearDepth(0.5f),
                        "Depth clear rejected without depth attachment"
                );

            } finally {
                pass.close();
            }

            if (backend.getApi() == GLApi.GLES_30) {
                System.out.println(
                        "[SKIP] Stencil clear value verified by GPU readback (OpenGL ES cannot read stencil pixels; "
                                + "stencil testing is verified by colour in the stencil demos)"
                );
            } else {
                int stencil = readStencil(target);

                System.out.println("Stencil readback: " + stencil);

                check(
                        stencil == 37,
                        "Stencil clear value verified by GPU readback"
                );
            }

        } finally {
            target.close();
        }

        check(!target.isValid(), "Stencil target released");
    }

    private static void testCombined(
            LwjglGraphicsBackend backend) {

        System.out.println();
        System.out.println("--- COLOR + DEPTH + STENCIL ---");

        LwjglRenderTarget target =
                createTarget(backend, true, true);

        try {
            int depthId = target.getDepthRenderbufferId();
            int stencilId = target.getStencilRenderbufferId();

            check(
                    depthId != 0,
                    "Combined depth attachment exists"
            );

            check(
                    stencilId != 0,
                    "Combined stencil attachment exists"
            );

            check(
                    depthId == stencilId,
                    "Depth and stencil share one renderbuffer"
            );

            RenderPass pass = backend.beginRenderPass(target);

            try {
                pass.clear(0.0f, 0.0f, 0.0f, 1.0f);
                pass.clearDepth(0.625f);
                pass.clearStencil(93);

                pass.setDepthState(DepthState.DEFAULT);
                pass.setStencilState(StencilState.DEFAULT);

            } finally {
                pass.close();
            }

            if (backend.getApi() == GLApi.GLES_30) {
                System.out.println(
                        "[SKIP] Combined depth value verified (OpenGL ES 3.0 cannot read depth pixels; "
                                + "depth testing is verified by colour in the depth demos)"
                );
                System.out.println(
                        "[SKIP] Combined stencil value verified (OpenGL ES cannot read stencil pixels; "
                                + "stencil testing is verified by colour in the stencil demos)"
                );
            } else {
                float depth = readDepth(target);

                System.out.println("Depth readback: " + depth);

                check(
                        Math.abs(depth - 0.625f) < 0.0001f,
                        "Combined depth value verified"
                );

                int stencil = readStencil(target);

                System.out.println("Stencil readback: " + stencil);

                check(
                        stencil == 93,
                        "Combined stencil value verified"
                );
            }

        } finally {
            target.close();
        }

        check(!target.isValid(), "Combined target released");
    }

    private static LwjglRenderTarget createTarget(
            LwjglGraphicsBackend backend,
            boolean depth,
            boolean stencil) {

        RenderTargetDescriptor descriptor =
                new RenderTargetDescriptor(
                        16,
                        16,
                        TextureFormat.RGBA8,
                        depth,
                        stencil
                );

        return (LwjglRenderTarget)
                backend.createRenderTarget(descriptor);
    }

    private static float readDepth(
            LwjglRenderTarget target) {

        int previousFramebuffer = LwjglGraphicsBackend.contextGL().glGetInteger(
                GL30.GL_READ_FRAMEBUFFER_BINDING
        );

        try (MemoryStack stack = MemoryStack.stackPush()) {

            FloatBuffer value = stack.mallocFloat(1);

            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    target.getFramebufferId()
            );

            LwjglGraphicsBackend.contextGL().glReadPixels(
                    4,
                    4,
                    1,
                    1,
                    GL11.GL_DEPTH_COMPONENT,
                    GL11.GL_FLOAT,
                    value
            );

            return value.get(0);

        } finally {
            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    previousFramebuffer
            );
        }
    }

    private static int readStencil(
            LwjglRenderTarget target) {

        int previousFramebuffer = LwjglGraphicsBackend.contextGL().glGetInteger(
                GL30.GL_READ_FRAMEBUFFER_BINDING
        );

        try (MemoryStack stack = MemoryStack.stackPush()) {

            ByteBuffer value = stack.malloc(1);

            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    target.getFramebufferId()
            );

            LwjglGraphicsBackend.contextGL().glReadPixels(
                    4,
                    4,
                    1,
                    1,
                    GL11.GL_STENCIL_INDEX,
                    GL11.GL_UNSIGNED_BYTE,
                    value
            );

            return value.get(0) & 0xFF;

        } finally {
            LwjglGraphicsBackend.contextGL().glBindFramebuffer(
                    GL30.GL_READ_FRAMEBUFFER,
                    previousFramebuffer
            );
        }
    }

    private static void expectRejected(
            Runnable operation,
            String description) {

        try {
            operation.run();

            check(false, description);

        } catch (GraphicsException expected) {

            check(true, description);
        }
    }

    private static void check(
            boolean condition,
            String description) {

        if (condition) {
            passed++;
            System.out.println("[PASS] " + description);
        } else {
            failed++;
            System.out.println("[FAIL] " + description);
        }
    }
}