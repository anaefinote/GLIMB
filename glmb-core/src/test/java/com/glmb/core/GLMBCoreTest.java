
package com.glmb.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GLMBCoreTest {

    private static class MockBackend implements GraphicsBackend {

        private boolean initialized;
        private boolean shutdown;
        private boolean failNextShutdown;
        private int shutdownAttempts;

        @Override
        public String getName() {
            return "GLMB Mock Backend";
        }

        @Override
        public void initialize() {
            initialized = true;
        }

        @Override
        public GLMBCapabilities getCapabilities() {
            return GLMBCapabilities.builder()
                    .set(
                            GraphicsFeature.OFFSCREEN_RENDERING,
                            GraphicsSupport.SUPPORTED
                    )
                    .set(
                            GraphicsFeature.TEXTURE_RGBA16F,
                            GraphicsSupport.NOT_TESTED
                    )
                    .build();
        }

        @Override
        public boolean isInitialized() {
            return initialized;
        }

        @Override
        public void shutdown() {

            shutdownAttempts++;

            if (failNextShutdown) {
                failNextShutdown = false;

                throw new RuntimeException(
                        "Simulated shutdown failure"
                );
            }

            initialized = false;
            shutdown = true;
        }
    }

    @Test
    void initializesBackendSuccessfully() {

        MockBackend backend = new MockBackend();

        GLMBDevice device = GLMB.initialize(backend);

        assertTrue(backend.initialized);
        assertTrue(device.isOpen());
        assertEquals("GLMB Mock Backend", device.getBackendName());

        device.close();
    }

    @Test
    void reportsGraphicsCapabilities() {

        MockBackend backend = new MockBackend();

        GLMBDevice device = GLMB.initialize(backend);

        GLMBCapabilities capabilities = device.getCapabilities();

        assertEquals(
                GraphicsSupport.SUPPORTED,
                capabilities.getSupport(
                        GraphicsFeature.OFFSCREEN_RENDERING
                )
        );

        assertEquals(
                GraphicsSupport.NOT_TESTED,
                capabilities.getSupport(
                        GraphicsFeature.TEXTURE_RGBA16F
                )
        );

        device.close();
    }

    @Test
    void closesBackendSuccessfully() {

        MockBackend backend = new MockBackend();

        GLMBDevice device = GLMB.initialize(backend);

        device.close();

        assertTrue(backend.shutdown);
        assertFalse(device.isOpen());
    }

    @Test
    void rejectsOperationsAfterDeviceIsClosed() {

        MockBackend backend = new MockBackend();

        GLMBDevice device = GLMB.initialize(backend);

        device.close();

        assertThrows(
                GraphicsException.class,
                device::getCapabilities
        );
    }

    @Test
    void failedShutdownKeepsDeviceOpen() {

        MockBackend backend = new MockBackend();

        GLMBDevice device = GLMB.initialize(backend);

        backend.failNextShutdown = true;

        assertThrows(
                RuntimeException.class,
                device::close
        );

        assertTrue(device.isOpen());
        assertTrue(backend.initialized);
        assertFalse(backend.shutdown);
    }

    @Test
    void retriesShutdownSuccessfullyAfterFailure() {

        MockBackend backend = new MockBackend();

        GLMBDevice device = GLMB.initialize(backend);

        backend.failNextShutdown = true;

        assertThrows(
                RuntimeException.class,
                device::close
        );

        assertTrue(device.isOpen());

        device.close();

        assertFalse(device.isOpen());
        assertFalse(backend.initialized);
        assertTrue(backend.shutdown);
        assertEquals(2, backend.shutdownAttempts);
    }

    @Test
    void repeatedCloseDoesNotShutdownBackendAgain() {

        MockBackend backend = new MockBackend();

        GLMBDevice device = GLMB.initialize(backend);

        device.close();
        device.close();
        device.close();

        assertFalse(device.isOpen());
        assertEquals(1, backend.shutdownAttempts);
    }

    @Test
    void shutsDownBackendWhenInitializationFails() {

        MockBackend backend = new MockBackend() {
            @Override
            public void initialize() {
                throw new RuntimeException(
                        "Simulated initialization failure"
                );
            }
        };

        GraphicsException exception = assertThrows(
                GraphicsException.class,
                () -> GLMB.initialize(backend)
        );

        assertEquals(
                GraphicsError.INITIALIZATION_FAILED,
                exception.getError()
        );

        assertTrue(backend.shutdown);
        assertFalse(backend.initialized);
    }

    // Texture descriptor tests

    @Test
    void createsValidTextureDescriptor() {

        TextureDescriptor descriptor = new TextureDescriptor(
                1024,
                512,
                TextureFormat.RGBA8,
                TextureUsage.SAMPLED
        );

        assertEquals(1024, descriptor.getWidth());
        assertEquals(512, descriptor.getHeight());
        assertEquals(TextureFormat.RGBA8, descriptor.getFormat());
        assertEquals(TextureUsage.SAMPLED, descriptor.getUsage());
    }

    @Test
    void rejectsZeroTextureWidth() {

        assertThrows(
                GraphicsException.class,
                () -> new TextureDescriptor(
                        0,
                        512,
                        TextureFormat.RGBA8,
                        TextureUsage.SAMPLED
                )
        );
    }

    @Test
    void rejectsNegativeTextureWidth() {

        assertThrows(
                GraphicsException.class,
                () -> new TextureDescriptor(
                        -1,
                        512,
                        TextureFormat.RGBA8,
                        TextureUsage.SAMPLED
                )
        );
    }

    @Test
    void rejectsZeroTextureHeight() {

        assertThrows(
                GraphicsException.class,
                () -> new TextureDescriptor(
                        1024,
                        0,
                        TextureFormat.RGBA8,
                        TextureUsage.SAMPLED
                )
        );
    }

    @Test
    void rejectsNegativeTextureHeight() {

        assertThrows(
                GraphicsException.class,
                () -> new TextureDescriptor(
                        1024,
                        -1,
                        TextureFormat.RGBA8,
                        TextureUsage.SAMPLED
                )
        );
    }

    @Test
    void rejectsNullTextureFormat() {

        assertThrows(
                NullPointerException.class,
                () -> new TextureDescriptor(
                        1024,
                        512,
                        null,
                        TextureUsage.SAMPLED
                )
        );
    }

    @Test
    void rejectsNullTextureUsage() {

        assertThrows(
                NullPointerException.class,
                () -> new TextureDescriptor(
                        1024,
                        512,
                        TextureFormat.RGBA8,
                        null
                )
        );
    }
}
