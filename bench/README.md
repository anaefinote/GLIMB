# GLIMB vs Processing 1.5.1 + GLGraphics benchmark

Two programs run the same work and each can load the other's results to compare.

* `suite.txt` - the demos and their settings (both programs read it)
* `previz_scene.txt` - the Camcorder Previz scene, every trace and display uniform with its type
* `shaders/` - every shader, in GLSL 1.20; GLIMB translates them, GLGraphics uses them as they are
* `processing/GlimbBenchP15/` - the Processing 1.5.1 + GLGraphics program

| demo | what it pushes | measured |
|---|---|---|
| trace | the Camcorder Previz ray tracer, 90 samples at 624x390, the whole scene uploaded every sample | samples/s |
| bloom4k | an HDR test card at 3840x2160, then 10 x (extract + 3 x horizontal/vertical blur), RGBA16F | bloom chains/s |
| uniforms | 2000 tiny passes, each setting 256 float uniforms by name | uniforms/s |
| draws | 10,000 small quads, one draw call each, two uniforms per draw | draws/s |
| bloom4k_r11f | GLIMB + Karl: bloom4k with the chain in the GPU's packed `R11F_G11F_B10F` (4 bytes a texel) | bloom chains/s |
| bloom4k_karl | GLIMB + Karl: bloom4k with the chain packed **RxGxBxA** into RGBA8 (4 bytes a texel) | bloom chains/s |
| bloom4k_tight | control: bloom4k with the blur loop running exactly -r..r, RGBA16F | bloom chains/s |
| bloom4k_karlint | GLIMB + Karl: RxGxBxA in RGBA8UI, unpacked with integer shifts and masks, tight loop | bloom chains/s |

Rules: each run is timed from `glFinish()` to `glFinish()` (GPU work included, no window, no vsync);
one warm-up run, then the median of the timed runs. Each demo saves its picture; a speed comparison
only counts when both programs drew the same picture.

## GLIMB

    cd C:\GLMB
    mvn -B clean install
    java -jar glmb-bench\target\glimb-bench.jar

Results go to `bench_results\GLIMB_<time>\` (results.txt + one PNG per demo).
Add `-Dglmb.api=gles` before `-jar` for the OpenGL ES backend.

## Processing 1.5.1 + GLGraphics

Open `GlimbBenchP15` in Processing 1.5.1 with GLGraphics installed. Its `data` folder must hold
`suite.txt`, `previz_scene.txt` and everything from `shaders\` (flat, no subfolder). Run it; results go
to `bench_results\Processing_<time>\` inside the sketch folder. When it finishes it asks for a
results.txt to compare with: pick GLIMB's.

## Compare

Either program can compare. From GLIMB:

    java -jar glmb-bench\target\glimb-bench.jar compare <GLIMB results.txt> <Processing results.txt>

Higher is faster; the ratio column shows how many times faster the first program is.

## GLIMB + Karl

Variants of a demo are named `<demo>_<variant>`. Only GLIMB runs them (the Processing sketch skips
names it does not know). `compare` lists them in their own section, each measured against the other
program's plain demo: the same work, and the same picture rule before the speed counts.

**RxGxBxA bloom (`bloom4k_karl`).** Bloom at 4K is limited by memory bandwidth: RGBA16F moves 8 bytes
a texel through every blur pass and the alpha half is wasted. RxGxBxA treats the four bytes of one RGBA8
texel as one 32-bit number: three 9-bit mantissas and one shared 5-bit exponent
(`value = q / 511 * 2^e`, e = -15..16). The shaders (`*_karl.glsl`) pack on write and unpack on
every tap, in plain float maths (GLSL 1.20 has no bit operators; every step stays below 2^24, so it is
exact). The textures are sampled NEAREST, because blending packed bytes would mix bits, not colours;
every blur tap sits on a texel centre, so NEAREST reads exactly what LINEAR did.
Accuracy: within 0.2% of the brightest channel of each texel.

**R11F_G11F_B10F (`bloom4k_r11f`).** The GPU's built-in 4-byte float format, with the plain shaders, as
the yardstick. Its 6-bit mantissas are coarse: on the test card it does not pass the match rule.

First check (Mesa llvmpipe, which runs on the CPU, so the speeds say nothing about bandwidth):

| variant | vs RGBA16F bloom4k |
|---|---|
| bloom4k_r11f | DIFFERENT - 50.0 dB, 95.71% within 2, max 11 |
| bloom4k_karl | match - 67.7 dB, 100.00% within 2, max 2 |

**RxGxBxA, integer (`bloom4k_karlint`).** The same bit layout, stored in an RGBA8UI texture and read
through a `usampler2D`: the four bytes arrive as whole numbers, unpacking is shifts and masks, and 2^e is
built directly from float bits, so there is no exp2/log2. The blur loop runs exactly -r..r. Shaders are
native GLSL 3.30 (`*_karli.glsl`); the bench sends shaders without `#version 120` to GLIMB untranslated.
`bloom4k_tight` is the matching control: the same loop change with plain RGBA16F, so the loop and the
packing can be credited separately.

The Iris Xe simulator (`irissim/`) compiled every variant with Intel's GPU compiler and predicts
`bloom4k_karlint` at about 45 chains/s (1.6x) and the float `bloom4k_karl` slower than plain bloom4k,
because its maths outweighs the bandwidth it saves. See `irissim/README.md`.
