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
