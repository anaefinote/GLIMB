package com.glmb.convert;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What GLIMB provides, found by reflection on its own classes - so the converter's idea of
 * "supported" is always exactly what the code has. Add a method to PSketch or a GLGraphics-
 * compatible class and the converter supports it at once.
 */
public final class ApiCatalog {

    /** Where a type name comes from. */
    public enum Library { PROCESSING, GLGRAPHICS, JOGL, JAVA, SKETCH, UNKNOWN }

    static final Set<String> GLGRAPHICS_TYPES = Set.of("GLGraphics", "GLGraphicsOffScreen", "GLSLShader", "GLTexture",
            "GLTextureParameters", "GLConstants", "GLModel", "GLTextureFilter", "GLTextureFilterParams", "GLTexturePingPong",
            "GLTextureGrid", "GLCamera", "GLModelEffect", "GLTextureWindow", "GLFramebufferObject", "GLUtils", "GLTextureFilterChain");
    static final Set<String> JOGL_TYPES = Set.of("GL", "GLU", "GLContext", "GLAutoDrawable", "GLDrawable", "GLException",
            "GLCapabilities", "GLDrawableFactory", "GLEventListener");
    static final Set<String> PROCESSING_TYPES = Set.of("PApplet", "PImage", "PFont", "PGraphics", "PGraphicsOpenGL", "PVector",
            "PShape", "PMatrix3D", "PMatrix2D", "PConstants", "XMLElement", "PGraphics2D", "PGraphics3D", "PGraphicsJava2D");
    /** Processing's built-in variables (bare lowercase names a sketch may use without declaring). */
    static final Set<String> PROCESSING_VARIABLES = Set.of("width", "height", "mouseX", "mouseY", "pmouseX", "pmouseY",
            "mousePressed", "mouseButton", "key", "keyCode", "keyPressed", "frameCount", "frameRate", "g", "pixels",
            "focused", "online", "screen", "args", "displayWidth", "displayHeight", "mouseEvent", "keyEvent");

    private final Class<?> sketchBase;
    private final Map<String, Class<?>> resolved = new HashMap<>();

    public ApiCatalog() {
        this(com.glmb.processing.PSketch.class);
    }

    ApiCatalog(Class<?> sketchBase) {
        this.sketchBase = sketchBase;
    }

    public Class<?> sketchBase() {
        return sketchBase;
    }

    /** Which library a type name belongs to (by name; whether GLIMB has it is {@link #resolve}). */
    public Library libraryOf(String type, Set<String> sketchTypes, List<String> imports) {
        if (sketchTypes.contains(type)) {
            return Library.SKETCH;
        }
        if (GLGRAPHICS_TYPES.contains(type)) {
            return Library.GLGRAPHICS;
        }
        if (JOGL_TYPES.contains(type)) {
            return Library.JOGL;
        }
        if (PROCESSING_TYPES.contains(type)) {
            return Library.PROCESSING;
        }
        if (java(type, imports) != null) {
            return Library.JAVA;
        }
        return Library.UNKNOWN;
    }

    /** GLIMB's class for a library type, or null if GLIMB does not have it (yet). */
    public Class<?> resolve(String type, Library lib, List<String> imports) {
        String key = lib + ":" + type;
        if (resolved.containsKey(key)) {
            return resolved.get(key);
        }
        Class<?> c = switch (lib) {
            case GLGRAPHICS -> load(Translator.GLGRAPHICS_PACKAGE + "." + type);
            case JOGL -> load(Translator.JOGL_PACKAGE + "." + type);
            case PROCESSING -> processingType(type);
            case JAVA -> java(type, imports);
            default -> null;
        };
        resolved.put(key, c);
        return c;
    }

    private Class<?> processingType(String type) {
        if (type.equals("PApplet") || type.equals("PConstants")) {
            return sketchBase;                                  // the sketch base plays PApplet
        }
        for (Class<?> nested : sketchBase.getClasses()) {
            if (nested.getSimpleName().equals(type)) {
                return nested;
            }
        }
        return load("com.glmb.processing." + type);
    }

    private Class<?> java(String type, List<String> imports) {
        Class<?> c = load("java.lang." + type);
        if (c != null) {
            return c;
        }
        for (String imp : imports) {
            String pkg = imp.replace("static ", "");
            if (pkg.endsWith("." + type)) {
                c = load(pkg);
            } else if (pkg.endsWith(".*") && !pkg.startsWith("com.glmb")) {
                c = load(pkg.substring(0, pkg.length() - 1) + type);
            }
            if (c != null) {
                return c;
            }
        }
        return null;
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name, false, ApiCatalog.class.getClassLoader());
        } catch (Throwable notThere) {
            return null;
        }
    }

    /** Does the class (or the sketch base, for bare calls) have an accessible method of this name taking this many arguments? */
    public static boolean hasMethod(Class<?> c, String name, int arity) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (Method m : k.getDeclaredMethods()) {
                if (m.getName().equals(name) && !Modifier.isPrivate(m.getModifiers()) && fits(m.getParameterCount(), m.isVarArgs(), arity)) {
                    return true;
                }
            }
        }
        for (Class<?> i : c.getInterfaces()) {
            if (hasMethod(i, name, arity)) {
                return true;
            }
        }
        return false;
    }

    /** Some arity of the method exists (for "exists but not with N arguments" messages). */
    public static boolean hasMethodName(Class<?> c, String name) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (Method m : k.getDeclaredMethods()) {
                if (m.getName().equals(name) && !Modifier.isPrivate(m.getModifiers())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean hasConstructor(Class<?> c, int arity) {
        for (Constructor<?> k : c.getDeclaredConstructors()) {
            if (!Modifier.isPrivate(k.getModifiers()) && fits(k.getParameterCount(), k.isVarArgs(), arity)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasField(Class<?> c, String name) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (Field f : k.getDeclaredFields()) {
                if (f.getName().equals(name) && !Modifier.isPrivate(f.getModifiers())) {
                    return true;
                }
            }
            for (Class<?> i : k.getInterfaces()) {
                if (hasField(i, name)) {
                    return true;
                }
            }
        }
        for (Class<?> nested : c.getClasses()) {
            if (nested.getSimpleName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean fits(int params, boolean varArgs, int arity) {
        return params == arity || (varArgs && arity >= params - 1);
    }
}
