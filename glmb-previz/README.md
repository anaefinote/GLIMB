# Camcorder Previz on GLMB

The Camcorder Previz sketch (Processing 1.5.1 + GLGraphics) running on GLMB: the same page, the
same controls, the same ray tracer.

## Run it

    cd C:\GLMB
    mvn -B clean install
    java -jar glmb-previz\target\camcorder-previz.jar

Add `-Dglmb.api=gles` before `-jar` to run it on OpenGL ES 3.0 instead of desktop OpenGL.
The sidecar zip is saved to the folder you run it from (or `-Dglimb.sketchDir=C:\some\folder`).

Keys and mouse are the sketch's own: drag the stage to orbit, wheel to zoom (over the stage) or
scroll (over the page), O C S M L clips, Space pause, 1-9 and 0 colourways, F G frost, B bloom,
W wipe mode, arrows scrub. Esc quits, as in Processing.

## How it was made

`CamcorderPreviz.java` is the sketch's `.pde`, converted by two scripts:

* `tools/port_previz.py` swaps the GLGraphics plumbing for GLMB's `PrevizRenderCore`
  (the same trace -> RGBA16F accumulation -> bloom -> display passes, proven against the sketch
  by `PrevizAcceptanceTest`). `uploadScene()` and every display uniform line are unchanged.
* `glmb-processing/tools/pde2java.py` then does what Processing's preprocessor does
  (float literals, public methods, the wrapping class).

Everything else in the file is the sketch as written. To bring in a newer version of the sketch:

    python glmb-previz\tools\port_previz.py path\to\CamcorderPreviz.pde glmb-previz\src\main\java\com\glmb\previz\CamcorderPreviz.java

and copy its `data\*.glsl` into `src\main\resources\data\`.

The drawing and input functions the sketch calls (fill, rect, beginShape, text, pushMatrix,
mouseX, keyPressed, ...) come from `glmb-processing`'s `PSketch`, drawn with GLMB 2D.
Text uses GLMB's SDF fonts made from the sketch's TTFs, so it is close to, not identical to,
Processing's text.

## Fonts

`src/main/resources/data` carries the sketch's fonts: IBM Plex Sans / Plex Mono
(https://github.com/IBM/plex) and Chakra Petch (https://github.com/cadsondemak/Chakra-Petch),
both under the SIL Open Font License 1.1 (https://openfontlicense.org).
