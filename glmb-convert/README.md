# GLIMB native converter (`glimb-convert.jar`)

Runs a Processing 1.5.1 (+ GLGraphics) sketch on GLIMB **without changing the sketch**.

    java -jar glmb-convert\target\glimb-convert.jar C:\path\to\MySketch --run

Needs a JDK (it compiles in-process); output goes to `MySketch\glimb\` (Java source, classes,
`glimb_report.txt`). Without `--run` it converts and reports only.

## Pipeline

| stage | what happens |
|---|---|
| READ | the .pde tabs in Processing's order (the tab named after the folder first, then alphabetical) |
| TRANSLATE | Processing's preprocessor rules: `1.5` -> `1.5f`, `color` -> int, `#FF8800` -> `0xFFFF8800`, `int(x)` -> `parseInt(x)`, top-level methods public, one class extending PSketch; imports: `processing.*` dropped, `codeanticode.glgraphics.*` and `javax.media.opengl.*` mapped to GLIMB's compatible classes. Every sketch line stays on its own line. |
| ANALYSE | every Processing function, variable and constant, GLGraphics class/method and JOGL `gl.*` call is checked against what GLIMB **actually has, by reflection** - add a method to GLIMB and the converter knows at once |
| COMPILE | the JDK's compiler, in-process; errors are reported as `Tab:line` |
| READY | **GREEN** compiled and every API is in GLIMB; **AMBER** compiled but the analyser found APIs GLIMB lacks; **RED** does not compile |

`Converter.convert(folder, out, listener)` reports each stage with a percentage - the hook for a
UI's progress bar and green/amber Render button.

## GLGraphics on GLIMB

`com.glmb.compat.glgraphics`: `GLGraphics` (the renderer behind `g`, with `beginGL`/`endGL`/`gl`),
`GLSLShader` (GLSL 1.20 from data/, translated; cached uniform locations), `GLGraphicsOffScreen`
(a GLIMB render target; `GLConstants.FLOAT` = RGBA16F), `GLTexture` (a PImage on the GPU),
`GLTextureParameters`, `GLConstants`.

`com.glmb.compat.jogl.GL`: the raw calls GLGraphics sketches make. Immediate mode
(`glBegin`/`glTexCoord2f`/`glVertex2f`/`glEnd`) is emulated in the core profile with one streaming
vertex buffer; texture units a sketch binds are released at `endGL`/`endDraw`.

Between `beginGL` and `endGL` GL draws into a sketch-sized screen layer (what `glReadPixels`
reads); to show GL output, draw into a `GLGraphicsOffScreen` and `image()` its texture.

## Proven on real sketches (2026-12-04)

| sketch | lines | result |
|---|---|---|
| YordaTurnLeft | 305 | GREEN, 100% (26 Processing, 13 GLGraphics, 18 JOGL); renders and saves frames - tiles, strips, readback, bloom, grading, PNG |
| CamcorderPreviz (effects, rack focus WIP) | 2180 | GREEN, 100% (79 / 22 / 21); runs the full app: ray-traced camcorder, bloom, UI, timeline |

Both converted unmodified.
