package glimb.lwjgl;

import static org.lwjgl.glfw.GLFW.*;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import glimb.GL;
import glimb.Glimb;
import glimb.GlimbPackage;
import glimb.GlimbParams;
import glimb.GlimbPng;
import glimb.GlimbPreviz;

/**
 * The plumbing: Previz's scene parameters as exact-float pixels (RxGxBxA, one float32 per RGBA8
 * texel) instead of uniforms. On OpenGL ES 3.0 (the phone's code path):
 *   1. the trace is bit-identical to the uniform path
 *   2. through a PNG and back (pure-Java codec) it is still bit-identical
 *   3. a two-frame clip: selecting row 1 renders exactly what uniforms set to frame 1 render
 *   4. GL calls to change the scene: uniforms vs one row index
 *
 *   java ... glimb.lwjgl.ClassicParamsCheck <glimb_capture_....zip> [output folder]
 */
public final class ClassicParamsCheck {

    private static final int SAMPLES = 12;
    private int passed, failed;
    private int calls;

    public static void main(String[] args) throws Exception {
        Path out = args.length > 1 ? Path.of(args[1]) : Path.of("classic_params_out");
        System.exit(new ClassicParamsCheck().run(Path.of(args[0]), out) == 0 ? 0 : 1);
    }

    public int run(Path zip, Path outDir) throws Exception {
        org.lwjgl.system.Configuration.OPENGLES_EXPLICIT_INIT.set(true);
        if (!glfwInit()) {
            System.out.println("[FAIL] GLFW could not start");
            return 1;
        }
        long window = 0;
        try {
            glfwDefaultWindowHints();
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CLIENT_API, GLFW_OPENGL_ES_API);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 0);
            window = glfwCreateWindow(64, 64, "GLIMB params", 0, 0);
            glfwMakeContextCurrent(window);
            org.lwjgl.opengles.GLES.create(org.lwjgl.glfw.GLFW::glfwGetProcAddress);
            org.lwjgl.opengles.GLES.createCapabilities();
            checks(zip, outDir);
        } catch (Throwable t) {
            check("unexpected " + t, false);
            t.printStackTrace(System.out);
        } finally {
            if (window != 0) {
                glfwDestroyWindow(window);
            }
            glfwTerminate();
        }
        System.out.println();
        System.out.println("Tests passed: " + passed);
        System.out.println("Tests failed: " + failed);
        return failed;
    }

    private void checks(Path zip, Path outDir) throws Exception {
        GlimbPackage pkg;
        try (java.io.InputStream in = Files.newInputStream(zip)) {
            pkg = GlimbPackage.read(in);
        }
        GL real = new LwjglES3GL();
        GL counting = (GL) Proxy.newProxyInstance(GL.class.getClassLoader(), new Class<?>[] { GL.class },
                (InvocationHandler) (proxy, m, a) -> {
                    calls++;
                    try {
                        return m.invoke(real, a);
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        Glimb glimb = new Glimb(counting);
        Map<String, double[]> scene = pkg.uniforms("raytrace");
        String rt = pkg.shader("raytrace.glsl");

        GlimbPreviz uni = make(glimb, pkg, false);
        GlimbPreviz par = make(glimb, pkg, true);
        GlimbParams layout = par.parameters();
        System.out.println("Parameter row: " + layout.slots().size() + " parameters (arrays included) in " + layout.texels() + " texels ("
                + (layout.texels() * 4) + " bytes a frame)");

        // 1. same scene, both ways
        int c0 = calls;
        uni.setScene(scene);
        int uniformSceneCalls = calls - c0;
        c0 = calls;
        par.setScene(scene);
        int textureSceneCalls = calls - c0;
        float[] a = trace(glimb, uni, pkg);
        float[] b = trace(glimb, par, pkg);
        double d = maxDiff(a, b);
        check("parameter texture: the trace is bit-identical to the uniform path (max diff " + d + ")", d == 0);

        // 2. through a PNG and back
        byte[] png = GlimbPng.encode(layout.toImage(), null);
        GlimbParams back = new GlimbParams(rt, java.util.Set.of("uN", "uFrame", "uMoving", "uPrev", "uResolution"));
        back.addFrames(GlimbPng.decode(png));
        GlimbPreviz fromPng = make(glimb, pkg, true);
        fromPng.setParameterFrames(back);
        float[] c = trace(glimb, fromPng, pkg);
        check("scene -> PNG (" + png.length + " bytes) -> scene: still bit-identical (max diff " + maxDiff(a, c) + ")", maxDiff(a, c) == 0);
        Files.createDirectories(outDir);
        Files.write(outDir.resolve("scene_parameters.png"), png);
        byte[] withTrailer = GlimbPng.encode(layout.toImage(), "GLIMB after IEND".getBytes("UTF-8"));
        check("bytes after IEND survive and do not disturb the pixels",
                new String(GlimbPng.trailer(withTrailer), "UTF-8").equals("GLIMB after IEND")
                        && java.util.Arrays.equals(GlimbPng.decode(withTrailer).rgba, layout.toImage().rgba));

        // 3. a two-frame clip: frame 1 moves the camera; row 1 must render what uniforms at frame 1 render
        Map<String, double[]> moved = new LinkedHashMap<>(scene);
        double[] eye = scene.get("uEye").clone();
        eye[0] += 0.35;
        eye[1] += 0.12;
        moved.put("uEye", eye);
        GlimbParams clip = new GlimbParams(rt, java.util.Set.of("uN", "uFrame", "uMoving", "uPrev", "uResolution"));
        clip.addFrame(scene);
        clip.addFrame(moved);
        GlimbPreviz anim = make(glimb, pkg, true);
        anim.setParameterFrames(clip);
        glimb.begin();                                   // as in a viewer frame
        c0 = calls;
        anim.selectFrame(0);
        int firstSelect = calls - c0;                    // includes making the trace program current
        c0 = calls;
        anim.selectFrame(1);
        int selectCalls = calls - c0;                    // the program is current now: just the row
        glimb.end();
        float[] row1 = trace(glimb, anim, pkg);
        GlimbPreviz uniMoved = make(glimb, pkg, false);
        uniMoved.setScene(moved);
        float[] ref1 = trace(glimb, uniMoved, pkg);
        check("clip: selecting row 1 renders exactly what uniforms set to frame 1 render (max diff " + maxDiff(row1, ref1) + ")",
                maxDiff(row1, ref1) == 0 && maxDiff(row1, a) > 0);

        // 4. the cost of changing the scene
        System.out.println("GL calls to set a scene with uniforms:          " + uniformSceneCalls);
        System.out.println("GL calls to set it as a parameter texture:      " + textureSceneCalls + " (texture created + uploaded once)");
        System.out.println("GL calls to switch frames in a clip:            " + selectCalls + " (" + firstSelect + " the first time in a frame, incl. the program switch)");
        check("switching frames in a clip costs 1 GL call (uniforms: " + uniformSceneCalls + ")", selectCalls == 1);

        for (GlimbPreviz p : new GlimbPreviz[] { uni, par, fromPng, anim, uniMoved }) {
            p.dispose();
        }
        glimb.dispose();
    }

    private static GlimbPreviz make(Glimb glimb, GlimbPackage pkg, boolean params) throws Exception {
        return new GlimbPreviz(glimb, pkg.width, pkg.height, pkg.shader("raytrace.glsl"), pkg.shader("bloom_extract.glsl"),
                pkg.shader("bloom_blur.glsl"), pkg.shader("display.glsl"), params);
    }

    private static float[] trace(Glimb glimb, GlimbPreviz p, GlimbPackage pkg) {
        glimb.begin();
        p.restart();
        for (int i = 0; i < SAMPLES; i++) {
            p.traceSample(i, (pkg.lastFrame + 1 + i) % 1008, i == 0);
        }
        glimb.end();
        FloatBuffer f = p.accumulation().readFloat();
        float[] out = new float[f.remaining()];
        f.get(out);
        return out;
    }

    private static double maxDiff(float[] a, float[] b) {
        double m = 0;
        for (int i = 0; i < a.length; i++) {
            m = Math.max(m, Math.abs(a[i] - b[i]));
        }
        return m;
    }

    private void check(String what, boolean ok) {
        System.out.println((ok ? "[PASS] " : "[FAIL] ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
