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

    mvn -B -pl glmb-classic-tests -am test "-Dglimb.capture=C:\data\glimb_capture_....zip"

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

## Hybrid animation: clips that get cleaner (`GlimbMerge`, `GlimbLoop`, `GlimbReproject`)

Three ways an animated clip collects samples beyond the frame being shown. Each is proven on
OpenGL ES 3.0 against the Camcorder Previz tracer (`ClassicHybridCheck`).

**1. Merge (the hive).** Several phones or servers trace the same frame with different sample
ranges, and `GlimbMerge` combines their running averages weighted by sample count.
- With RGBA32F accumulation the merged picture equals one long run: 99.3 dB for 2 devices, 96.8 dB for 3, and the order does not matter.
- With RGBA16F it does not. Half floats round every running-average step, so two sample orders drift apart by about 50 dB.
- **Contributions must therefore travel at full precision (RGBA32F).**

**2. Loop refinement.** `GlimbLoop` keeps every clip frame's accumulation between visits, so each
play adds samples. It has two storage modes:
- `EXACT` (RGBA32F, 16 bytes a pixel): 3 visits of 4 samples equal 12 straight samples bit for bit.
- `PACKED` (RxGxBxA colour in RGBA8UI plus the frost radius in R16F, 6 bytes a pixel): 63.7 dB against straight.

**3. Reprojection.** `GlimbReproject.depthSource(raytrace, on)` adds a hook to the tracer that is
switched off inside `#ifdef GLIMB_DEPTH`. Your sketch's file is never touched.
- With the hook off, the colour is bit-identical. With it on, the tracer stops at the first hit and writes the distance.
- Every pixel then finds its surface in the earlier frame (the cameras are known), checks the depth, and continues there.

| Turntable, 16 frames × 1 sample, 1° a frame | vs a 64-sample reference |
|---|---|
| one sample | 31.82 dB |
| running reprojection, history cap 32 | 32.96 dB |
| running reprojection, **history cap 3** (live) | **36.87 dB** |
| gather all 16 frames | 33.57 dB |
| gather the **last 4 frames** (baking / hive) | **37.37 dB** |
| 16 samples, still camera (the ceiling) | 48.34 dB |

Long histories lose because the camcorder is glossy: reflections slide across the surface as the
camera moves, but reprojection follows the surface. Short windows win: use cap 3–4 live and gather
about 4 neighbouring frames when baking. Read the history with Catmull-Rom (the default):
bilinear softens the picture a little more every frame.

If you would rather put the hook in `raytrace.glsl` yourself, it is these lines:

```glsl
// before radiance():
#ifdef GLIMB_DEPTH
float glimbPrimaryT = 40.0;
#endif
// in radiance(), right after  traceRay(o, d, dep);
#ifdef GLIMB_DEPTH
    if (it == 0) { glimbPrimaryT = gTHit; return vec3(0.0); }
#endif
// in main(), in place of  gl_FragColor = result;
#ifdef GLIMB_DEPTH
  float glimbHi = floor(glimbPrimaryT * 16.0) / 16.0;
  gl_FragColor = vec4(glimbPrimaryT, glimbHi, glimbPrimaryT - glimbHi, 1.0);
#else
  gl_FragColor = result;
#endif
```

### The ambient test scene: still camera, a bird, grass in the wind

`glimb/ambient/ambient.glsl` (in glmb-classic-tests) is a small path tracer written to the Previz
tracer contract. It shows a still camera, a bird flying a loop with flapping wings, swaying grass,
drifting clouds and a low sun with soft shadows. `ClassicAmbientCheck` runs it as a 48-frame loop,
one sample a frame, and scores the last frame against a 64-sample reference:

| last frame, PSNR dB | all | ground | bird | grass | sky |
|---|---|---|---|---|---|
| 1 sample | 18.6 | 15.7 | 13.8 | 17.5 | 37.9 |
| live reprojection (bird's own motion, grass and sky keep 4) | 21.7 | 19.8 | 14.1 | 19.4 | 36.4 |
| gather the 4 nearest frames | 21.8 | 19.9 | 14.6 | 19.6 | 37.8 |
| **loop refinement, after 2 plays** | 20.8 | 18.5 | 18.2 | 18.9 | 44.5 |
| **loop refinement, after 4 plays** | **26.4** | **23.4** | **21.6** | **25.3** | **48.5** |
| control: wind and bird stopped, reprojected | 32.9 | 29.6 | 30.3 | 32.4 | 58.0 |

What it shows:
- **Reprojection works.** In the control, nothing moves and every region gains 14–20 dB.
- **In a living scene the light moves too.** Swaying grass throws moving shadows over the still
  ground, and the bird turns against the sun. Two neighbouring frames, both rendered to
  convergence, differ by about 18 dB, so history from even one frame back is partly wrong.
  Reprojection can only follow surfaces, not changing light, so live it gains 1–3 dB here.
- **Loop refinement does not care.** Frame 37 is always frame 37, so every play adds clean
  samples to every region, bird included (+8 dB over the plays). For an ambient loop this is
  the engine; reprojection only helps the first play.
- The bird's own motion (`GlimbReproject.object`) and a short sky history (`shortHistory`)
  each help a little. The wings bend, so they fail the depth check and start again, which is safe.

### Layered animation (cel style, like Ghost in the Shell): the way to make it clean

Anime is built in layers: a painted background held for the whole shot, characters drawn on
their own layer and animated on twos (each drawing held for 2 frames), and shadows and effects
as separate layers, all composited per frame. `ClassicLayeredCheck` builds the same ambient scene
that way. `ambient.glsl` takes `uLayer`: 1 is the background, 2 the bird (premultiplied, alpha =
coverage), 3 the bird's shadow. A GLIMB pass composites them.

Each frame of the 48-frame loop traces **one sample of every layer**:
- the background gets one more sample (it is held, so it converges across the whole shot);
- the bird's drawing gets one more (a `GlimbLoop` over 24 drawings);
- its shadow gets one more (another `GlimbLoop`).

| last frame vs every layer converged, PSNR dB | all | background | bird | shadow |
|---|---|---|---|---|
| 1 sample of every layer | 19.1 | 19.1 | 15.2 | 18.6 |
| **first play** (background 48 samples, drawing 2) | **36.0** | **36.2** | 23.1 | 27.0 |
| play 2 | 37.5 | 37.7 | 23.9 | 29.7 |
| play 4 (background 192 samples, drawing 8) | **38.7** | **38.8** | **28.2** | **31.8** |

Compare one physically lit world, where the whole frame reaches 21.7 dB live and 26.4 after 4
plays. Layering gives **+17 dB on the first play**, because a moving bird no longer changes the
background's light: its shadow is a layer of its own. The extra layers are cheap. One pass costs
about 111 ms for the background, 9 ms for the bird and 39 ms for the shadow (software GPU, 480x270),
and the background pass is the one that becomes optional once the shot's painting has converged.

`GlimbLoop.seed` walks Previz's 4 x 4 jitter grid in Bayer order. With consecutive seeds, a
drawing with few samples was sampled only in the top of each pixel and settled a third of a pixel
off, so the small bird got *worse* after its second play. Now every 4 samples cover the pixel's 4
quadrants.
