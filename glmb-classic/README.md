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
