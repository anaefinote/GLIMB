# GLIMB on Android through APDE - findings

Date: 2026-12-04. Sources read: Calsign/APDE (master, last commit 2026-06-13, "update readme")
and processing/processing-android at tag android-412 (the core APDE downloads for sketches).

## Summary

GLIMB can run inside APDE's **preview mode** with no APK: a GLIMB library installed in APDE is
dexed on the phone and loaded into the Sketch Previewer next to the sketch, and it can borrow the
sketch's own OpenGL ES context - the same way GLGraphics borrows Processing 1.5.1's JOGL context.
Processing for Android lets a sketch ask for an **ES 3.0** context through a public field, which
is what GLIMB's integer RxGxBxA needs.

## What APDE does

| Question | Answer | Where |
|---|---|---|
| Maintained? | Last commit June 2026; targets Android SDK 35, min SDK 19 | `APDE/build.gradle` |
| Processing core used by sketches | Processing for Android **4.1.2** (Android Mode release `android-412`); preprocessor from Processing 3.5.4 | `gradle/assets.gradle` |
| Sketch compiler | Eclipse ECJ on the phone, **`-1.6 -target 1.6`**: sketch code is Java 6, like Processing 1.5.1 | `build/Build.java:859`, `build/dag/CompileBuildTask.java:31` |
| Dexer | Bundled **dx 1.16**, run on the phone, no `--min-sdk-version` | `libs/dx.jar`, `build/dag/DxDexBuildTask.java` |
| Contributed libraries | Library jars are dexed on the phone when installed (`ContributionManager.dexJar`) | `contrib/ContributionManager.java:339` |
| Preview mode | Sketch dex + every dexed library jar go into one `PathClassLoader` (parent: PApplet's loader); the sketch runs in a `PFragment` inside the previewer app | `sketch-preview/.../PreviewUtil.java` |

## The GPU tunnel

* Processing for Android creates the GL surface in `PSurfaceGLES` with
  `setEGLContextClientVersion(PGLES.version)` and `EGL_CONTEXT_CLIENT_VERSION = PGLES.version`.
* `PGLES.version` is `static public int version = 2;` - public and not final
  (`processing-core/.../opengl/PGLES.java:64`).
* So a GLIMB call in the sketch's `settings()`, before the surface exists, can set
  `PGLES.version = 3` and Processing itself asks the phone for an ES 3.0 context. Processing's own
  ES 2.0 shaders still compile in an ES 3.0 context.
* During `draw()` that context is current on the GL thread, so GLIMB calls `android.opengl.GLES30`
  directly - no second context, no window, no APK.
* Fallback: if a phone cannot give ES 3.0, GLIMB reads `GL_VERSION` once and uses the float
  RxGxBxA path (ES 2.0-safe) instead of the integer one.

## Constraints this puts on the GLIMB-Android library

1. **Bytecode Java 7 or lower, no lambdas, no default or static interface methods** - dx 1.16
   without `--min-sdk-version` rejects them. Build with `javac --release 7`.
2. **Its public API is used from Java 6 sketch code** (ECJ `-1.6`): no generics-dependent
   tricks the sketch must write, plain classes and methods.
3. **Compiled against** Android's `android.jar` (API 18+ for `GLES30`) and Processing for Android
   4.1.2's core jar, neither bundled.
4. Same language level as a Processing 1.5.1 library. So one Java 7 "GLIMB classic" core with a
   thin GL adapter can serve **both**: JOGL (Processing 1.5.1 on the desktop) and
   `android.opengl.GLES30` (APDE), plus an LWJGL ES adapter so the GitHub check can test the core.

## Still to verify on the phone

* Android version and APDE version installed (Settings -> About; APDE -> About).
* That `PGLES.version = 3` in `settings()` gives a 3.x context on that phone (log `GL_VERSION`).
* That APDE's dx 1.16 dexes the GLIMB jar (not run here: running a tool taken from a downloaded
  repository is not allowed in this workspace; Google's official build tools in the GitHub check,
  or the phone itself, will do it).
