# GLIMB classic (`glimb.jar`)

GLIMB for hosts on old Java: **APDE** on Android (sketches compiled as Java 6, libraries dexed on the
phone by dx 1.16) and, next, **Processing 1.5.1** on the desktop (Java 6, JOGL 1.1.1).

It borrows the host's own GL context, the way GLGraphics borrows Processing's, and brings GLIMB's
techniques to it:

* **shadow state** - no glGet on the hot path, nothing re-bound that is already bound;
  a uniform set is one GL call, a repeated pass is one GL call;
* **host state saved once a frame** - `begin()` / `end()`; objects made in `setup()` save and
  restore automatically, so the host renderer (Processing) never sees a change;
* **one shader source, every dialect** - GLSL 1.20 (GLGraphics style) translated to GLSL ES 3.00,
  ES 1.00 or 3.30;
* **RxGxBxA bloom** (`GlimbBloom`) - `HALF` (RGBA16F reference), `PACKED_FLOAT` (RxGxBxA in RGBA8,
  works on OpenGL ES 2.0 phones that cannot render float), `PACKED_INT` (integer RxGxBxA,
  ES 3.0 / GL 3.3), `AUTO`.

Language level: Java 7 bytecode, no lambdas, no default methods (checked by the self-check).
It talks to the GPU through the small `glimb.GL` interface; `glimb.android.AndroidGL` is the
Android implementation (`android.opengl.GLES20/GLES30`), compiled against signature stubs in
`glmb-android-stubs`, which are not shipped.

## APDE

1. Build: `mvn -B install` -> `glmb-classic/target/glimb.jar`.
2. Put it in APDE's sketchbook as `libraries/glimb/library/glimb.jar` (APDE dexes it on install).
3. Open `examples/GlimbBloomAPDE`, run it in **Preview** mode.

`Glimb.requestES3()` in `settings()` sets Processing for Android's `PGLES.version` to 3, so the
sketch gets an OpenGL ES 3.0 context. If a phone cannot, GLIMB sees ES 2.0 and `AUTO` bloom uses
`PACKED_FLOAT`.

## Tests

`glmb-classic-tests` runs the same core on a real OpenGL ES 3.0 context through LWJGL
(`glimb.lwjgl.LwjglES3GL` stands in for `AndroidGL`): bytecode level, uniform path call counts,
host-state restore, the feedback guard, and every bloom mode against a CPU reference.
It runs in `mvn install` and in the GitHub check.

## GLIMB Mobile: viewing Previz scenes (`GlimbPackage`, `GlimbPreviz`, `GlimbViewer`)

The phone is a viewer, like a browser: a **scene package** (shaders + every uniform; version 1 is
Camcorder Previz's P-key capture zip) is rendered live on the phone's GPU.

* `GlimbPackage` reads a package from any InputStream (Java 7), and `verify()` checks every source
  file against the SHA-256 the package records. Packages are data only: shaders and numbers.
* `GlimbPreviz` is Previz's renderer on GLIMB classic: trace into an RGBA16F running average, bloom
  with the package's shaders, display. `warmStart()` begins from the package's accumulated picture.
* `GlimbViewer` runs it per host frame: a sample budget that adapts to ~30 fps, stops tracing once
  converged, draws letterboxed. `examples/GlimbPrevizViewer` is the APDE sketch (tap: warm <-> cold).

Proven on the phone's code path (OpenGL ES 3.0 through the LWJGL adapter) with the Iris Xe capture
of 2026-12-04, `ClassicPrevizCheck` (12 checks):

| stage | vs Processing 1.5.1 + GLGraphics |
|---|---|
| trace accumulation | 49.9 dB, 98.2% within 1/255 |
| bloom | 84.0 dB, 100% |
| final picture | 50.5 dB, 99.2% within 2 levels |
| warm start + 30 samples | 57.6 dB |

plus: the package reader, the SHA-256 check (a one-bit change in a shader is caught), the viewer
converging and stopping, and the letterbox. (The test GPU is Mesa, not the Iris Xe that made the
capture, so a few silhouette and glint pixels differ.)

    mvn -B -pl glmb-classic-tests -am test -Dglimb.capture=C:\data\glimb_capture_....zip

## The plumbing: scene parameters as pixels (`GlimbParams`, `GlimbPng`)

RxGxBxA used as one exact number: every scene parameter is a float32 whose four bytes are the
R, G, B and A of one RGBA8 texel - **one row per frame**, so a whole animated clip is one image.
`GlimbParams` takes its layout from the shader (float/int/bool/vec uniforms and fixed-size arrays)
and `rewrite()` turns those uniforms into globals read from the texture at the top of `main()`;
the rest of the shader is untouched. `GlimbPreviz(..., true)` uses it; `selectFrame(row)` picks a
frame. `GlimbPng` is an exact, pure-Java PNG codec for such images (no colour management, no alpha
premultiplication), and keeps bytes after IEND.

Previz's trace scene: 132 parameters (arrays included) in 443 texels - **1772 bytes a frame,
577 bytes as a PNG**. `ClassicParamsCheck` (OpenGL ES 3.0):

| | |
|---|---|
| parameter texture vs uniforms | bit-identical (max diff 0.0) |
| scene -> PNG -> scene | bit-identical |
| a two-frame clip, row 1 | bit-identical to uniforms set to frame 1 |
| GL calls to set the scene | 500 with uniforms, 30 as a texture (once) |
| GL calls to switch frames | **1** |
