# Effects catalogue (ongoing)

Effects live in the **Effects** card (right column, under Colourways). Each is a switch plus up to three sliders. Effects that share a **slot**
cannot run together (turning one on turns the other off); effects in different slots mix freely. Effects stack on top of whichever look is selected.

| # | Effect | Slot | Status |
|---|---|---|---|
| 1 | Freeze / Thaw | Time | **done** |
| 2 | Fogged window (wipe it with the mouse) | Skin | planned (needs a mouse-tool mode: dragging wipes instead of orbiting) |
| 3 | Amber (internals suspended in resin) | Interior | **done** |
| 4 | Heat haze / water ripple | Distortion | **done** |
| 5 | Opal (play of colour) | Skin | **done** |
| 6 | Aerogel (blue scatters wider than red) | Skin | **done** |
| 7 | Stained glass (tinted cells, coloured floor shadows) | Skin | **done** |
| 8 | Cutaway (a plane sweeps through, cut face coloured) | Geometry | **done** |
| 9 | Exploded view (internals drift apart and back) | Assembly | **done** |
| 10 | Thermal (false-colour internals) | Interior | **done** |
| 11 | Etched (clear windows etched into frost) | Skin | **done** |
| 12 | Fog box (haze inside, the lens throws a beam) | Interior | planned, heaviest |

## 1. Freeze / Thaw
A frost front sweeps from the lens end to the rear cap. Where it has arrived the glass takes pngmesh Frosted's values (roughness, transmission, clearcoat,
the milky veil, the scatter, a pale tint); where it has not, it is clear. The edge is torn by 3-D noise so it grows like ice, with glittering crystals along it.
Works on every glass look: a look that is not frosted is frosted by the effect; Frosted itself is clear underneath, so 0% shows it thawed.
* **Frost**: 0-100 %, how far the front has got. (Driven by Cycle while Cycle runs.)
* **Ragged**: 0 = a clean front, 100 % = a torn, icy one.
* **Cycle**: 0 = off (use the Frost slider); otherwise an endless freeze, hold, thaw loop of that many seconds (40 % freezing, 20 % held, 40 % thawing).
Shader: `fzCover()` in raytrace.glsl, `uFzOn / uFzProg / uFzRag`. Sketch: the EFFECTS block near the top of the .pde, `bodyEffects()`.
Works with the F / G frost keys (the effect's frost scatters the same way). Not saved in the sidecar. Cycle runs on its own clock, not the clip timeline (yet).

## 3. Amber
The glass body is filled with resin. A ray that has crossed into the glass carries an "inside" flag (set on an entering wall, cleared on a leaving one); the tracer
tints whatever it sees, and its reflected/refracted branches, by `pow(colour, density * distance travelled inside)`, so the tint deepens with depth: the lens end of the body is
pale honey, the rear is deep amber. Tiny pearls of trapped air hang in it (a lattice of at most one bubble per cell, only inside the glass). Works on every glass look.
* **Density**: how fast the tint builds with distance.
* **Tint**: honey (20 deg) .. green-gold (75 deg).
* **Bubbles**: how many.
Shader: `uAmOn / uAmDens / uAmCol / uAmBub`, the `stIn` flag in `radiance()`, bubbles in `internalsLocal()` (material 29). Sketch: `amberCol()`. Mixes with Freeze / Thaw (different slot; checked).
Not saved in the sidecar. The flag is only right for rays that come from outside through a wall, which is every ray here; an effect that put a camera inside the glass would need more.

## 4. Heat haze
Rays are bent as they leave each glass skin by a smooth 3-D field that drifts upward like rising hot air, so the internals shimmer and swim. Unlike frost (random scatter) the bend is
a deterministic function of position and time, so it is a clean ripple, not grain, and costs nothing extra to converge.
* **Strength**: how far rays are bent.
* **Size**: the size of the waves (small and busy .. large and lazy).
* **Speed**: how fast the haze rises; 0 holds the ripple still.
Shader: `uHzOn / uHzAmt / uHzScale / uHzT`, `hzField()` (built on the noise Freeze uses), applied in `ghostApply()`. Sketch: `hzClock` advances only while it is on and Speed > 0.
While it animates the picture is "moving" every frame (the fast soft frost, if the look is frosted), like Freeze's Cycle. Mixes with Freeze and Amber (three different slots; checked).
It bends rays that leave a glass skin, so it shows on the glass looks and not on the opaque ones; it does not warp the floor or the camera's whole view.

## 10. Thermal
A thermal camera. The glass goes cool and colourless; the parts inside are replaced by false colour by temperature (no shading, as a thermal camera sees heat): chips and the CCD
hottest, then the sensor, LCD, head drum, board and battery (with gradients), the flex ribbon cool to warm, the lens rings and marbles cold. Each part's temperature is a number in
`shadeSolid()`; add more detail by editing that table.
* **Contrast**: stretches or squeezes the temperature range (high saturates to white and black).
* **Palette**: 0 = ironbow (black, violet, red, orange, yellow, white), 100 % = rainbow (blue to red).
* **Glass tint**: how thermal-tinted the glass skin is.
Shader: `uTherOn / uTherGain / uTherPal / uTherGlass`, `therRamp()`, the override in `shadeSolid()`, the skin tint in `ghostShell()`.
**Shares the Interior slot with Amber**: `fxToggle()` turns Amber off when Thermal goes on and the other way round (the first time the one-per-slot rule has two effects to act on;
checked by reading the code, not by running it). Mixes with Freeze and Heat haze, and with a frosted look (the frost blurs the heat).

## 8. Cutaway
A cutting plane slices through the camcorder and removes the half on one side. The solid and the glass lenses are clipped by the plane (`max(d, planeDistance)`); where the plane
is the nearest surface it is a cap, shaded flat in section colours and hatched like an engineering drawing. The cap tests the internals on their own, so the cut shows the board
(green), battery (blue), flex ribbon (orange), chips (grey), head drum (steel) and so on as separate sections. Along the lens axis it opens up the barrel and shows the lens rings.
Works on every look, including the opaque ones.
* **Position**: 0 = nothing cut .. 100 % = everything cut. (Driven by Cycle while Cycle runs.)
* **Angle**: 0 = across the lens axis (slices the lens end off first), 90 deg = along the body.
* **Cycle**: 0 = off; otherwise the plane sweeps back and forth over that many seconds.
Shader: `uCutOn / uCutDir / uCutC`, the clip at the end of `solidLocal()` and in `glassSDF()`, the cap block in `shadeSolid()`. Sketch: `cutPos()`, `cutClock`.
New slot, **Geometry** (changes the shape rather than the material). Mixes with the others; the cap is flat colour, so Thermal / Amber / Freeze show on the uncut side only.
Known limit: the glass wall in the cap is thinner than the real wall and its thickness varies (it is where the shell's distance and the internals' distance cross), so it reads as a casing in section, not a measured one.

## 5. Opal
The skin becomes opal: pale, milky glass with patches of colour that flash and change as you move, the way a real opal does. The patches are fixed on the glass (a smooth 3-D noise field,
thresholded so colour lives in islands, not everywhere); each patch's colour comes from a cosine palette whose phase depends on the patch **and on the viewing direction**
(the angle to the surface, and the view direction itself), so the same patch shows a different colour as you orbit, which is the play of colour.
* **Colour**: strength of the flashes.
* **Patch size**: small and busy .. large and lazy.
* **Milk**: 0 = clear glass with iridescence, 100 % = milky (raises the skin's coverage and pales its colour). With the Obsidian look and Milk 0 it is a black opal.
Shader: `uOpOn / uOpAmt / uOpScale / uOpMilk`, in `ghostShell()` (pale tint before the base colour, the flash after it, added to the body). Sketch: row 6 of the tables.
Slot **Skin** (the first effect in it; the next skin effects, Aerogel / Stained glass / Etched, will be exclusive with it). Mixes with the others; it sits on the skin, so Amber / Thermal show through it.
Not tested: Opal together with Freeze (both change the skin's milk; Opal applies after Freeze so it keeps its floor).

## 11. Etched
Frosted glass with clear windows etched into it: a band round the lens end, a band over the CCD, and a pixel-font **REC** on the flip-out screen (a 5x7 font, each letter packed
into two exactly-representable floats because GLSL 1.20 has no bit operations; bits are read by dividing by a power of two built by multiplication, since `pow`/`exp2` are not exact).
Sharp inside the etching (it is a hard-edged mask), soft outside (the frost scatter). Etched glass is milkier than Freeze's frost (0.45 against 0.22), because blur alone shows nothing
over a smooth background: the first version's REC was invisible over the screen's gradient.
* **Windows**: size of the two band windows.
* **Mark**: the REC on/off.
* **Invert**: 0 = clear windows in frost .. 100 % = a frosted design on clear glass.
Shader: `uEtOn / uEtWin / uEtMark / uEtInv`, `etchWindows()`, `etRec()`, `etBit()`, and `frostCover()`, which now decides how frosted the skin is from Freeze's front (if on) times the etched design (if on).
So **Freeze + Etched** = the frost grows across the design. Slot **Skin**, so it is exclusive with Opal.
Freeze on its own goes through the same function now and differs from before by about 0.00016 (compiler rounding, not visible).
Ideas for later: more marks (a text option), a window that follows the lens focus, the mouse wiping windows in (Fogged window).

## 7. Stained glass
Jewel-coloured cells (3-D Voronoi, fixed on the model) separated by dark, opaque lead lines. The glass tints what you see through it (the ray that enters a cell is multiplied by the
cell's colour), and **the floor shadow takes on the glass colours**: from each shaded floor point the shader marches toward the light, finds where the ray first meets the body, looks up
that cell's colour (a lead line is dark: it blocks the light) and lights the floor with it, brighter than the shade it replaces. Light through a church window. This is the first effect that
changes the floor's lighting, and it works on every glass look.
* **Cell size**: small and busy .. large and lazy.
* **Lead**: how thick the seams are (thick hides the interior; thin shows it through the colour).
* **Colour**: how vivid the jewel tones are.
Shader: `stCell()` (placed beside `amHash`), `stShadowTint()` (before `shadeFloor`), the skin colour/lead/tint in `ghostShell()` (`gTint` scales the transmitted ray in `ghostApply()`), the floor tint in `shadeFloor()`.
Slot **Skin**: exclusive with Opal and Etched. Cost: every skin hit evaluates 27 cells, and each shaded floor pixel marches up to 72 steps per light, so this is heavier than the other effects.
Known: the floor light uses the cell where the ray *enters* the body, not where it leaves; the first version was far too dark (a palette raised to a power) and was rebuilt with bright HSV colours.
Not tested: Stained glass together with Freeze or Amber.

## The Effects card itself
Each effect is a header row (the toggle, its slot tag, and a square arrow button on the right) with its description and sliders underneath. The arrow collapses an effect to just its
header row, so the whole list stacks into a short column and you do not have to scroll past it. Down arrow = collapsed (click to open), up arrow = open. They start collapsed; switching an
effect ON opens it so its sliders are within reach; collapsing an effect does not switch it off (the toggle still shows ON). Open/closed is not saved with the scene.
Code: `fxOpen[]`, the header row in `bodyEffects()`, `H_FXA0` (hit ids 100+) handled in `mousePressed()`. Not run in Processing (checked by reading, same as the rest of the card).

## 9. Exploded view
The parts inside come apart and drift out of the glass body: the board (with chips, connector and capacitors) and the head drum (with its spools) out the back, the battery and the CCD
out the rear, the flex ribbon following the CCD part-way, and the LCD module lifting off the screen along its normal. Every part group has its own direction; **Stagger** sends them off one after another.
* **Spread**: 0 = in place .. 100 % = fully apart. (Driven by Cycle while Cycle runs.)
* **Stagger**: 0 = all at once .. 100 % = one after another (eased).
* **Cycle**: 0 = off; otherwise the parts breathe apart and back together over that many seconds (40 % out, 20 % held, 40 % in).
Why this one was structural: the internals used to be evaluated only where the body's distance field is negative, so no part could ever leave the glass. Exploded, they are evaluated in a box around everything
(`internalsLocal()` takes per-group shifted coordinates, exactly zero when the effect is off, so the geometry is bit-identical). Outside the box the distance to the box (+0.05) is used as a step limit, so
a ray cannot jump over a part; that limit only exists while a ray is marching (`gStepBox`), never for shadows or lighting.
Two bugs worth remembering: the box's own surface was being "hit" (a big faint rectangle round the scene; fixed by the +0.05), and the box leaked into the soft shadows as a faint outline on the floor (fixed by `gStepBox`).
Slot **Assembly** (new): it mixes with everything, so Exploded + Thermal is the thermal view of the exploded parts, and Exploded + Cutaway cuts through floating parts.
Limits: the glass body does not explode with the parts (only the contents do); floating parts cast soft, glass-lightened floor shadows like the rest of the glass looks; parts only exist inside the glass looks (the opaque looks have none).
Not tested: Cycle and Stagger in the running app, Exploded together with Amber (Amber's bubbles live in the same function), a very large Spread with the Cutaway plane.

## 13. Water (added on request: "water splashing around inside as we move it")
Water inside the glass body, answering how you move the camcorder.
* **The volume**: the inside of the body, up to a surface height. Rays that go through the glass walls can now hit a new thing, the water surface (hit type 3 in `traceRay()`, only inside the body, found by marching the surface height `wtH()`).
* **Refraction + reflection**: `shadeWater()`: Fresnel (index 1.33), a reflected ray and a refracted ray, total internal reflection from below, foam where the waves steepen, a glint of the key light.
  A ray remembers whether it is in water (`stWt` in `radiance()`); a ray that enters the body below the waterline starts in water.
* **Absorption + glow**: light under water is absorbed by distance (red first), and the water scatters teal light toward you along the way, so deep water goes blue-green.
* **Waterline**: a bright meniscus where the surface meets the glass (`ghostShell()`); it follows the tilt and waves, so it is the clearest sign of the water's motion.
* **Caustics**: `wtCaustic()`: follow the light from a point up to the surface and read how curved the surface is there (the thin-lens 1 / (1 - depth * k * curvature)). Used on the parts under water and, through the water's
  footprint, on the floor under the camcorder, where a splash shows as ring-shaped caustics.
* **Surface**: a tilted plane (the slosh) + three travelling waves (amplitude from the agitation) + up to three ring ripples that start at a wall (`wtRipple()`).
* **The slosh simulation (sketch)**: `waterTick()`. The orbit is treated as shaking the camcorder: its speed pushes the surface tilt through an UNDER-DAMPED spring (about one swing a second, so after a jolt it swings back and forth),
  raises an agitation that decays (sets the wave height), and a jolt spawns a ring ripple from the wall it pushed toward (with a cooldown). Switching Water on gives it a slosh to start with.
  `wtsim_reference.py` is the same maths in Python: for a 0.5 s drag the tilt peaks at -0.32, swings back (+0.16), and settles within ~4 s (8 zero crossings); it was used to drive the test renders.
Sliders: **Fill** (how full), **Slosh** (how hard it answers), **Caustics** (strength), **Rim glow** (how brightly the waterline glows; 0 = no meniscus line) and **Rim width** (how thick it is: a thin hot line .. a wide halo).
The rim is the waterline in `ghostShell()`: `uWtRim * exp(-dy^2 / uWtRimW)` where dy is the height above the surface; Rim width maps to `uWtRimW = 0.002 * 30^width`. Slot **Fluid**. Not saved. It animates continuously, so the picture is "moving" every frame while it is on.
Limits and not tested: the physics has only been run in Python, not in the running sketch; the camera views the water through the glass, so from the front the open LCD panel hides most of it (the rear and side views show it best);
no refraction at the glass/water boundary; the panel's swing and the marbles do not move the water (only the orbit does); the water is cut by neither Cutaway nor Exploded (untested together); the floor caustic only covers the body's footprint.

## 14. Droplets (moved up the queue on request)
Beads of water on the glass, each one a tiny lens.
* **The pattern**: a jittered lattice of beads with random radii, taken in the plane of the two axes the surface faces least (triplanar), so flat faces and the cylinder both work (`dropletAt()`).
* **Each bead is a spherical cap**: its normal tilts away from the centre by asin(0.9 r/R). Shaded with that normal, the skin catches highlights and bends reflections.
* **A tiny lens**: rays leaving the skin inside a bead bend toward its axis (`gKD1 -= gDpRad * lens`), so you see a small upside-down view of what is behind it.
* **The edge**: a dark rim (light totally reflected inside the bead) and a thin bright line where the water edge catches the light.
Sliders: **Density**, **Size** (small mist .. big drops), **Lens** (how hard a bead bends what is behind it). Slot **Surface** (new): it sits on top of any skin, so droplets mix with Frost, Stained glass, Opal, Aerogel and the rest; checked on Stained glass, and with Water + Aerogel.
Limits: static (no running drips yet); the same lattice is used on every surface, so there are beads inside the lens bore too (condensation inside the lens); the triplanar projection has seams where a curved surface turns through 45 degrees; the highlights take the look's reflections (Chrome's are green-teal).
Slider ids: 12 effects used 230..289 (moved on later: see Fog box).

## 2. Fogged window
The glass fogs up and you wipe it clear with the mouse; the fog slowly creeps back where you wiped.
* **Wiping**: hold **Shift** and drag over the glass, or press **W** for a wipe mode that stays on (the badge shows "FOG (WIPE)"); an ordinary drag still orbits. Switching the effect off and on fogs everything up again.
* **How it works**: the fog is the frost machinery with a mask (`fogCover()` in the shader, multiplied into `frostCover()`, so it also mixes with Freeze and Etched: frost that is only where the fog is). Each mouse position is turned into a camera ray
  (`wipePick()`), traced against a CPU copy of the body and the lens barrel (`wipeD()`: the body with its LCD recess, and the barrel), and the point it meets is stored in the camcorder's own coordinates with a time stamp
  (`fgAdd()`, a ring of 48). The shader clears the fog near every point (a soft-edged disc) and fades the fog back as the point ages (`uFgT`). `wipeStroke()` puts a point every half brush-width along the drag.
* **Sliders**: **Fog** (how thick), **Brush** (finger size), **Regrow** (3 to 60 seconds until a wipe has fogged over; each wipe fades on its own clock). Slot **Film** (new): it mixes with Droplets, so wiping the fog on a window with droplets is possible.
* While any wipe is still fading the picture changes every frame (the change signature includes the clock); once everything has fogged back it is static again.
Tested: `wipe_pick_reference.py` is the pick in Python (same shapes as the sketch's `bodyD`); a scripted drag of 14 mouse positions landed 14 of 14 on the glass, and the measured clearing around each fell steadily with the age of its wipe (0.89 fresh to 0.02 old).
The freshest points on the barrel's top measured a little lower (0.58-0.66): probably the measuring disc covering more glass at that grazing angle than the brush does, not checked.
Limits and not tested: the mouse handling, Shift detection and the W key have not been run in Processing; the CPU shape does not include the viewfinder, the flip-out screen or the marbles, so they cannot be wiped; wipe points are in the camcorder's own
coordinates, so a wipe stays on the glass when you orbit (intended) but is not saved with the scene; at most 48 points at once (a long fast drag overwrites its own oldest points); only the glass looks have anything to fog.

## 3. Fog box
A box of haze round the camcorder, with a beam of light thrown from the lens down its axis.
* **The haze**: every ray that crosses the box (`fogSegment()`, called for each ray segment in `radiance()`) is stepped through 12 times; at each step the haze scatters light toward you (an ambient glow plus the key light), and it thins what lies behind
  (`gFbL` is added, the rest is multiplied by `gFbTr`). The box has soft edges and wisps (noise in the density), a per-pixel jittered start so the stepping bands average out over the accumulated samples, and it covers the camcorder from the floor up.
* **The beam**: a cone from the sensor (local x 1.35, on the lens axis) forward. Inside it the haze is much brighter, warm white, with soft radial shafts (noise on the angle) and a falloff with distance; it shines down the barrel and out of the lens into the haze in front.
* **Sliders**: **Density**, **Beam** (brightness), **Reach** (how far the haze, and so the visible beam, extends in front of the lens: 0 = only the camcorder, 100 % = 6 units further). Slot **Volume** (new): mixes with everything.
* It works on every look, because it is volumetric and does not depend on the glass.
History: the first version blew the beam out to a flat white cone and the box showed as a hard rectangle; the beam was cut to a fifth of its brightness, given shafts, and the box edges softened (1.8 units) and the wisps strengthened.
Limits and not tested: the haze is not lit by the beam on the parts of the camcorder (only the haze glows); the beam does not cast light on the floor; no shadowing inside the haze (a part does not shadow the beam behind it); the box is fixed in size (only the reach in front changes);
Fog box together with Water or Fogged window is untested; the cost is real (12 steps for every ray segment that crosses the box), and it is static, so it settles with the other effects.
Slider ids: 14 effects use 230..299; effect arrows now start at 340 and card arrows at 370 (room for 22 effects).

## 15. Viewfinder / VHS
The picture as a camcorder's viewfinder and a worn tape would show it. It lives entirely in the display pass (`display.glsl`), so it works on every look, costs almost nothing, and animates by itself without re-tracing.
* **Tape**: scanlines; tape noise (new every 1/30 s); tracking bands that drift down the picture and shove the rows sideways; a slight wobble; a vignette and a warm cast; and **colour bleed** (a soft tape, red bleeding one way and blue the other, from a few extra taps).
* **Overlay**: a blinking REC dot (0.9 Hz), "REC", a running timecode (00:MM:SS:FF at 25 fps, starting at 00:02:14:00), SP, BATT and the four corner marks. It is drawn from the UNshifted coordinates, because a camera draws its overlay itself:
  the tape's tracking errors move the picture and not the overlay (the first version scrambled the HUD whenever a band passed over it).
* **Sliders**: **Wear** (noise, scanline strength, tracking), **Bleed** (softness and colour bleed), **Overlay** (how much of the HUD shows; 0 = just the tape). Slot **Screen** (new).
* Code: `vhsPost()`, `vhsGlyph()` and friends in display.glsl; the five `uVhs*` uniforms are set every frame in `runDisplay()` (`uVhsTime` is `millis() / 1000.0`). Because it does not change the trace, switching it on or moving its sliders does NOT restart the accumulation.
* The pixel font is packed into two floats per glyph (see `vhs_font_reference.py`; 19 glyphs, verified by decoding them back). With the effect off the display shader is within 1.7e-5 of the previous one (rounding, invisible).
Limits and not tested: not run in Processing (the row, the uniforms, the no-restart behaviour); the HUD sizes scale with the render height (a font pixel is max(2, height / 110) screen pixels), so it grows with the stage; the timecode is fake (it runs from a fixed start, it is not the animation's time);
the viewfinder overlay is fixed (no text option yet); it is applied before Processing's own scaling to the stage, so scanlines follow the render resolution (coarser at low quality).

## 16. Anamorphic streaks
The brightest highlights smear sideways into long horizontal streaks, as a cinema anamorphic lens does. A display-pass effect (`display.glsl`), so it works on every look, costs almost nothing, and does not restart the accumulation.
* **Two parts**: a long soft TAIL (49 taps along the row through the bloom texture, exponential falloff, `uAnStep` apart) and a thin bright CORE (41 dense taps, 0.0035 of the width apart, taken from the unblurred picture).
  The first version used the bloom alone, which is already blurred ~14 px each way, so every streak was a thick band; the core is what gives the thin bright centre line that makes it read as anamorphic.
* **Sliders**: **Length** (the tap spacing: 0.006 .. 0.014 of the picture width), **Strength** (gain 2 .. 16), **Tint** (cinema blue .. white .. gold), **Threshold** (how bright something must be to streak).
  Threshold is a slider because the looks' blooms differ a great deal: Neon's bloom texture reaches 0.72 with 20 % of the picture active, Chrome's only 0.31 with 2 %, so Neon wants a high threshold and Chrome a low one.
  It sets both the bloom cut-off (`0.3 * threshold`) and the core cut-off (`0.55 + 1.2 * threshold`, in HDR units).
* Slot **Lens** (new). Stacks with Viewfinder / VHS (the streaks are added first, the tape effects go on top); checked with both on. With it off the display shader is identical to the previous one (difference 0).
Limits and not tested: not run in Processing; the streaks come from what the bloom texture contains, so a look with almost no bloom needs its Threshold turned down to show any; streak length is a fraction of the picture width, so it scales with the stage size;
very thin highlights are sampled at ~2 px spacing in the core, so the finest glints can look slightly dotted; the streaks are horizontal only.

## Queue (agreed order, after Anamorphic streaks)  [X-ray is parked until you decide]
1. Rack focus: real depth of field, sharp in front and melting to bokeh behind (at rest only).

## Bloom (not an effect: a post-process)
A row at the top of the Effects card: a **Bloom** switch (POST tag) and an amount slider (0-200 %), plus the **B** key. Bloom is the glow that spreads from bright areas; every look uses it, with its own threshold
and gain (`bloomThresh` / `bloomGain` in `applyPresetK`), and the slider scales that gain. Instant: only the display pass changes, nothing is re-traced, so the picture does not restart.
It matters most on looks with a low threshold: on Neon (threshold 0.33) it is the difference between a glowing rim and a crisp one; on Chrome (0.92) it only touches the brightest specks, so the switch looks subtle there.
Not saved with the scene.

## Slots, sliders and ids
An effect can have up to `FX_NP` (5) sliders; the tables (`FX_PN`, `FX_PMIN`, `FX_PMAX`, `FX_PSTEP`, `fxP`) are jagged and the card draws `FX_PN[i].length` of them. Hit ids are far apart on purpose: bloom 190/191,
effect toggles 200.., sliders 230.. (`FX_NP` per effect), effect arrows 300.., card arrows 330... History: the toggles were once 60.. and the sliders 70..; with eleven effects the Water toggle got id 70, which was
the first slider of Freeze / Thaw (a click on Freeze's Frost slider would have switched Water). Fixed.

## The other cards
**Colourway (starts open), Fold feel, Checks, Fold sidecar and View** have the same arrow, in the top-right corner of the card, and start folded down to their title bars (46 px tall) so the page is short.
The arrow opens and folds them (down = folded, up = open). The transport (the playback buttons) and the Effects card are not collapsible (the Effects card folds per effect instead).
Code: `card()` handles it for all of them (`cardOpen[]`, `cardCollapsible()`, `cardTitle()`, `CARD_HEAD`, hit ids `H_CARD0` + card id). To have a card start open, set its entry in `cardOpen` to `true`;
to make another card collapsible, add its id to `cardCollapsible()` and give it a title in `cardTitle()`. Open/folded is not saved with the scene. Not run in Processing.

## 6. Aerogel
Frozen smoke. Real aerogel scatters blue light far more than red, so it glows blue against the dark and passes warm light. Four parts:
* **Chromatic scatter**: at rest, each sample scatters ONE colour channel (red, green, blue in turn) through a cone that is wider for blue than for red, with 3x the weight for that channel so the average is unchanged.
  The channel cycles R, G, B from a per-pixel starting point so every three samples are exactly balanced (a random pick left strong colour noise). It is skipped when Spread is 0.
* **Moving / settling**: the display blur takes each colour channel from its own radius (red narrow, blue wide), the same idea on the fast path (`uAgK` in display.glsl).
* **Warm transmission**: what you see through a wall is multiplied by (1, 1 - 0.14 d, 1 - 0.38 d): it has lost its blue.
* **Blue haze**: the light it scatters back is added directly to the skin (not through its coverage), reflections are tinted blue whatever the look's sky is, and the skin is rough and pale.
Sliders: **Density** (veil, scatter width, warm tint), **Spread** (how much wider blue scatters than red), **Glow** (the blue haze).
Measured: the body's blue-to-red ratio is 1.8 to 2.1 at the default / maxed settings (it was 1.25 before the haze was made additive).
History worth knowing: the first version had heavy rainbow dither at rest (random channel pick), and the blue was invisible because it went through the skin's coverage and the tone mapping; both were rebuilt.
Not tested: the warm transmission against a real light behind the camera (my first "back-lit" test frame did not set that up and proved nothing). Aerogel with Freeze / Amber. Slot **Skin**: exclusive with Opal, Etched, Stained glass.
At 24 samples there is still some fine colour grain; at 60 it is smooth, and the app settles at 90.

## Adding the next effect (checklist)
1. Tables at the top of the .pde: bump `NFX`, add a row to `FX_NAME / FX_SLOT / FX_DESC / FX_PN / FX_PMIN / FX_PMAX / FX_PSTEP / fxP`, and a case in `fxValueText()`.
2. `uploadScene()`: its uniforms. `draw()`'s change signature: whatever changes the picture (so the picture restarts).
3. `raytrace.glsl`: its code, gated by its own `uXxOn` so everything is bit-identical when it is off.
4. Test: regression against the previous build with the effect OFF (must be exactly 0.0), then renders with it on across a few looks.
5. Add its row/section here.

## Not tested here
The Effects card, its sliders and the key/hit handling run in Processing, which I could not run. They are copied from the patterns already in the sketch
(`bodyFeel`, `btn`, `rangeBox`, the slider drag handlers) and checked by reading; the shader side is tested by rendering.
