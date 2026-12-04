
package com.glmb.backend.lwjgl;

import com.glmb.core.GLMB;
import com.glmb.core.GLMBDevice;
import com.glmb.core.GLMBCapabilities;
import com.glmb.core.GraphicsFeature;
import com.glmb.core.GraphicsSupport;

public final class LwjglCapabilitiesDemo {

    private LwjglCapabilitiesDemo() {
    }

    public static void main(String[] args) {

        LwjglGraphicsBackend backend = new LwjglGraphicsBackend();
        GLMBDevice device = null;

        try {

            device = GLMB.initialize(backend);

            GLMBCapabilities capabilities =
                    backend.getCapabilities();

            System.out.println();
            System.out.println("========== GLMB CAPABILITY REPORT ==========");

            int supported = 0;
            int restricted = 0;
            int emulated = 0;
            int unsupported = 0;
            int notTested = 0;

            for (GraphicsFeature feature : GraphicsFeature.values()) {

                GraphicsSupport support =
                        capabilities.getSupport(feature);

                System.out.printf(
                        "%-30s : %s%n",
                        feature,
                        support
                );

                switch (support) {
                    case SUPPORTED:
                        supported++;
                        break;
                    case SUPPORTED_WITH_RESTRICTIONS:
                        restricted++;
                        break;
                    case EMULATED:
                        emulated++;
                        break;
                    case UNSUPPORTED:
                        unsupported++;
                        break;
                    case NOT_TESTED:
                        notTested++;
                        break;
                    default:
                        throw new IllegalStateException(
                                "Unexpected capability classification: "
                                        + support
                        );
                }
            }

            System.out.println();
            System.out.println("========== CAPABILITY SUMMARY ==========");
            System.out.println("Supported:                  " + supported);
            System.out.println("Supported with restrictions: " + restricted);
            System.out.println("Emulated:                   " + emulated);
            System.out.println("Unsupported:                " + unsupported);
            System.out.println("Not tested:                 " + notTested);

            if (!capabilities.isSupported(
                    GraphicsFeature.FRAMEBUFFER_OBJECTS)
                    || !capabilities.isSupported(
                    GraphicsFeature.OFFSCREEN_RENDERING)
                    || !capabilities.isSupported(
                    GraphicsFeature.BLENDING)
                    || !capabilities.isSupported(
                    GraphicsFeature.DEPTH_BUFFER)
                    || !capabilities.isSupported(
                    GraphicsFeature.MULTIPLE_TEXTURE_UNITS)) {

                throw new IllegalStateException(
                        "One or more verified capabilities "
                                + "were not reported as supported."
                );
            }

            System.out.println();
            System.out.println(
                    "SUCCESS: Verified capabilities are reported correctly."
            );
            System.out.println("==========================================");

        } finally {

            if (device != null && device.isOpen()) {
                device.close();
            }
        }
    }
}
