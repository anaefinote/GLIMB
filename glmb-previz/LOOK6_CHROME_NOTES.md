# Look 6 - pngmesh Chrome

Key 7 / the "Chrome" pill (Frosted, look 7, is key 8; Neon, look 8, is key 9; Obsidian, look 9, is key 0). Looks 0-5 are untouched: with the look off the shader output is identical to
the previous build (checked: 16 poses/cameras/animation states, max difference 2e-7, i.e. float noise).

## Why it is not a material swap
In the opaque looks every solid is a hard surface and the body is a solid block. pngmesh Chrome is a
glass shell: ~11% opaque face-on, ~85% at grazing angles (Fresnel), so you see through it. So look 6 does three things:

1. **Skins instead of solids.** Every outer surface becomes a thin glass skin shaded with the pngmesh maths
   (port of mesh.frag: GGX specular, clearcoat disc, per-channel dispersion, rim glow, hue sweep, the green/teal/magenta
   sky, key/fill/rim lights). The ray then continues THROUGH the wall, across the inside and out the far wall
   (entering wall = the viewer's front pass, leaving wall = its faint back "backdrop" pass).
2. **Internals.** The body is a solid block in the other looks, so look 6 switches on real parts inside it:
   main board + chips + gold traces + connector + capacitors, battery pack with a neon seam, tape head drum + two spools,
   CCD block behind the lens + amber flex ribbon down to the board, and an LCD module inside the flip-out panel
   (rainbow glow, follows swing/roll). The lens rings, sensor disc and the six marbles stay solid, so the lens stack reads inside the glass barrel.
   The glass lens elements keep their existing refraction.
3. **One blend.** Everything hangs off `uGhost` (0..1), so changing looks cross-fades: the skins thin out while internals appear.

## Where things live
* `data/raytrace.glsl`: search for `GHOST`. `ghostShell()` = pngmesh shading, `ghostApply()` = skin + continue the ray,
  `internalsLocal()` = the parts inside, `skyG()` = pngmesh sky.
* `CamcorderPreviz.pde`: `applyPresetK(6)` is the look. The pngmesh numbers (rough .12, transmission .55, clearcoat .35,
  dispersion .015, emissive .22, hue 150, sat .85, val .30) are in `gRough..gVal`, copied from the pngmesh Chrome preset.
  A third light (`L3`, pngmesh's neon-green rim light) was added; it rotates with the light sweep like the other two.
* Floor under the glass: shadows and contact darkening are softened (glass throws a faint shadow).

## Look 7 - pngmesh Frosted Glass (key 8)
Same glass skins and internals, pngmesh's Frosted numbers (rough .55, transmission .30, clearcoat .10, dispersion .008,
emissive .05, sat .15, val .55). Two additions to the shader, both 0 for Chrome so Chrome is unchanged:
* `uGBlur` - a ray leaving each skin scatters in a cone, which averages into a blur over the accumulated samples. It grows with
  the distance travelled, so parts near the wall stay readable and parts deep inside go soft, like real frost.
  (pngmesh itself only has a roughness number; in a raytracer a sharp transmitted ray would look like clear glass.)
* `uGMilk` - a floor on each skin's coverage: the pale veil that scattered light leaves.
Tune both in `applyPresetK(7)` (`gBlur` 0.12, `gMilk` 0.22).

**Frosted while moving / settling.** The frost is a random scatter, which is grain at 1 sample per pixel, and smoothing that grain afterwards
can never give the right picture (it blurs near and far parts alike). So the moving frame is produced a different way, designed to look like the converged one:
* *Trace*: while the picture moves, and for the first sample after it stops, rays go straight through the frost (clean). They also record, per pixel,
  how blurred the frost would make it: the cone width times the distance behind the glass, carried down the ray path (cone angles and lateral blur add in
  quadrature), converted to screen pixels and averaged over the *content seen through* the glass (the glass's own veil is mostly ignored, its highlights count as sharp).
  That radius goes in the alpha channel. `runSample()` switches GL blending off around the trace draw so alpha overwrites rather than blends (restored afterwards).
* *Display*: `display.glsl` blurs each frosted pixel with a 40-tap disc of that radius, density like the real scatter's, using only neighbours of similar radius so
  near parts stay crisp and deep ones go soft. The radius map is smoothed first, and a pixel counts as frosted if it is surrounded by frosted pixels (gaps in the glass read 0).
* *Settling*: from the second sample on the real scatter accumulates and the blur fades out: strength `0.8 * (1 - (N-1)/15)^1.5` (N = samples so far), zero from the 16th.
  That curve, and the four constants `FROST_VEIL / FROST_MAX / FROST_K / FROST_MIN` at the top of the sketch, were fitted against a 160-sample converged render.
  For a softer or crisper moving frame, raise or lower `FROST_MAX` and `FROST_K`. Larger values blur the deep parts (board, battery) more like the converged image but also blur the lens rings.
**Full frost toggle (key F), Frosted look only.** It decides what happens when the picture comes to rest.
* ON (default): at rest the real scatter takes over and it converges to full frost (the look described above).
* OFF: no real scatter ever happens. The picture keeps the soft frost it has in motion, forever, and the blur never fades out. Refinement stops at
  `SOFT_FROST_SAMPLES` (16, the HUD shows 16/16) because there is no scatter noise left to average away (16 vs 64 samples differ by 0.001), so it finishes sooner and idles sooner.
  The badge shows "FROSTED / SOFT FROST". Per-sample cost is about the same as ON; the saving is that it stops early.
Switching restarts the picture. Does nothing on other looks, is not saved with the scene, and with it ON everything is bit-identical to before.
**Live frost toggle (key G), Frosted look only.** Separate from F. ON: every pixel takes `LIVE_FROST_SPP` (6, shader limit 8) real scatter samples per frame, ALWAYS,
including while moving, so a moving frame is the real frost (rings, marbles, depth softness) instead of the soft approximation, at a cost in speed (about 6x the time
per frame on my software test; a GPU will differ, and auto-quality will likely drop resolution). A light small-radius display blur sits on top (0.5 strength, 0.25 x radius,
1.5 px minimum, fitted like the other numbers) to calm the grain. At rest it converges to the same picture as normal full frost. It overrides F (while G is on, F has no effect).
Badge: "FROSTED / LIVE FROST". Default OFF; not saved with the scene; with it OFF everything is bit-identical to before.
Keys summary: F = full frost at rest (ON: converge to real frost; OFF: keep the soft frost forever), G = live frost (real frost even while moving).
Only the Frosted look uses any of this (it keys off `gBlur`). Known limit: at 1 sample per pixel the moving frame is an approximation; deep parts at the lower front stay a little crisper than at rest.

## Look 8 - pngmesh Neon (key 9)
Glass skins with pngmesh's Neon numbers (rough .05, transmission .35, clearcoat .45, dispersion .02, emissive .65, hue 300, sat 1.0, val .55),
a dark violet floor, magenta/blue lens rings and glowing marbles. pngmesh Neon is mostly about glow, and the camcorder's bloom was
hard-wired (threshold 0.92, gain 2.2), so bloom is now a per-look parameter: `bloomThresh` / `bloomGain` in `applyPresetK`,
fed to `bloom_extract.glsl` (`uThresh`) and `display.glsl` (`uBloomGain`). Every other look keeps 0.92 / 2.2, so they are unchanged.
Neon uses 0.33 / 3.4 (pngmesh's own 110 / 1.3 is a different scale, matched by eye). The values blend with the rest of the look on a switch.
Chrome and Frosted still use the camcorder's default bloom, not pngmesh's 150/.85 and 190/.40; set `bloomThresh`/`bloomGain` there if you want that.

## Look 9 - pngmesh Obsidian (key 0)
pngmesh Obsidian numbers (rough .06, transmission .15, clearcoat .55, dispersion .010, emissive .03, hue 250, sat .60, val .08). A faithful
port came out looking like a darker Chrome, so three things make it read as obsidian:
* **Smoke**: `gMilk` .42. Each skin keeps at least that coverage; over a near-black body it dims what is behind it instead of whitening it.
* **No rainbow**: new `gSpread` (how much of the hue sweep runs round the body; 1 = all of it, every other look). Obsidian uses .10, because at val .08 the
  rainbow sweep showed up as olive patches. Single blue-black hue instead.
* **Cold light**: its rim light is violet (Chrome's is pngmesh's neon green, which tinted the smoke olive) and the pngmesh sky is switched off (`skyMix` 0) in favour of an indigo studio.
Pills 1-10; keys 1-9 and 0 (Obsidian).

## Adding another pngmesh
Add `PRESET == 10`, bump `NCW` and the `CW_NAME` / `CW_ACC` arrays, set `ghostAmt = 1` and the pngmesh numbers. For a look that is not a pngmesh colour wash
the levers are: `gBlur` (frost), `gMilk` (veil/smoke), `gSpread` (rainbow vs single hue), `skyMix` + `ENVL/ENVH` + `L1C/L2C/L3C` (what the glass reflects),
`bloomThresh/bloomGain` (glow).


## Effects
See EFFECTS.md (the Effects card, the slots, and the running list of effects).
