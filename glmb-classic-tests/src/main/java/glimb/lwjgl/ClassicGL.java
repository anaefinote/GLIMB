package glimb.lwjgl;

/** Shared set-up for the classic checks: several checks may run in one JVM (Maven runs the test classes together). */
final class ClassicGL {

    private ClassicGL() {
    }

    /** Load OpenGL ES once per JVM; later checks reuse it. */
    static synchronized void createES() {
        try {
            org.lwjgl.opengles.GLES.create(org.lwjgl.glfw.GLFW::glfwGetProcAddress);
        } catch (IllegalStateException alreadyCreated) {
            // an earlier check in this JVM loaded it
        }
    }
}
