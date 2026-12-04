/* raytrace.glsl - GLSL 1.20
 * CAMCORDER - SDF ray tracer, GPU port of camcorder_raytrace11.pde
 *
 * ONE jittered sample per pixel per pass, accumulated into a float buffer:
 *   RGB = running average of the HDR sample colour (each sample clamped to 0..3)
 *   A   = 1.0 always
 * The CPU keeps the sample count (uN) and runs this pass repeatedly.
 *
 * GLSL 1.20 has no recursion, so the CPU tracer's trace() -> shade() -> trace()
 * tree is run as an explicit stack.  The tree is LINEAR in its children
 * (result = local + sum(weight_k * child_k)), so a stack that carries a
 * per-channel weight reproduces it exactly.
 *
 * LOOK 6 "PNGMESH CHROME"  (everything below marked GHOST is gated by uGhost; at uGhost = 0 the picture is
 * bit-identical to the six original looks)
 *   The camcorder's solids stop being opaque.  Each outer surface becomes a thin glass skin shaded with
 *   the pngmesh viewer's maths (Fresnel-driven opacity, dispersion, clearcoat disc, rim glow, the green
 *   sky); the ray then CONTINUES through the wall, across the inside, and out the far wall.  Because the
 *   body is a solid block in the opaque looks, a set of internals (board, chips, battery, head drum,
 *   spools, CCD + flex, LCD module) is switched on inside it, so there is something to see.
 */
#version 120

varying vec2      vTexCoord;
uniform sampler2D uPrev;          // previous accumulation (unit 1)
uniform vec3      uResolution;
uniform float     uN;             // samples already accumulated
uniform float     uAA;            // stratification grid (AA x AA cells)
uniform float     uMoving;        // 1 while the camera moves: use the pixel centre, no random jitter
uniform float     uFrame;         // never-reset frame counter: picks the jitter cell + hash seed

// ---- scene (computed on the CPU) ------------------------------------------
uniform float uSPhi, uCPhi;
uniform vec3  uEye, uFw, uRg, uUp;
uniform vec3  uTan;               // x = tanH, y = tanV
uniform vec3  uL1, uL2;           // directions TO the lights
uniform vec3  uBC;                // bounding sphere centre
uniform float uBR;

// ---- preset colours / materials -------------------------------------------
uniform vec3  uL1C, uL2C;
uniform vec3  uFP0, uFP1, uFM, uFC, uFD;
uniform vec3  uENVL, uENVH;
uniform vec3  uBODYA, uSILA, uSILT, uPANA, uPANT;
uniform vec3  uACC9, uACC6, uGLT, uENGC, uENGF;
uniform float uBodyKS, uBodyShin, uBodyF0, uSilRefl, uIriShift;
uniform int   uPanelFin, uBallMode, uGlowOn, uFillOn;

// ---- GHOST: pngmesh chrome look -------------------------------------------
uniform float uGhost;                         // 0 = opaque camcorder, 1 = pngmesh glass (blends in between)
uniform float uGRough, uGTrans, uGClear, uGDisp, uGEmis;   // pngmesh PRESET_ROUGH / TRANSMISSION / CLEARCOAT / DISPERSION / EMISSIVE
// ---- EFFECT: Freeze / Thaw (effects panel) -------------------------------------
uniform float uFzOn;                           // 1 = the freeze effect is on
uniform float uFzProg;                         // 0 = clear glass .. 1 = frosted everywhere (the front sweeps from the lens end to the rear)
uniform float uFzRag;                          // 0 = a clean front .. 1 = a ragged, ice-like one
// ---- EFFECT: Amber (effects panel) ---------------------------------------------
uniform float uAmOn;                           // 1 = the glass body is filled with resin
uniform float uAmDens;                         // how fast light is tinted as it travels inside
uniform vec3  uAmCol;                          // what one unit of travel does to white light (the resin colour)
uniform float uAmBub;                          // how many bubbles hang in it
// ---- EFFECT: Heat haze (effects panel) -----------------------------------------
uniform float uHzOn;                           // 1 = rays are bent as they leave each glass skin
uniform float uHzAmt;                          // how far they are bent (sideways, as a fraction of the ray direction)
uniform float uHzScale;                        // spatial frequency of the waves
uniform float uHzT;                            // the haze's own clock
// ---- EFFECT: Thermal (effects panel) -------------------------------------------
uniform float uTherOn;                         // 1 = the parts inside are false-coloured by temperature
uniform float uTherGain;                       // contrast of the temperature range
uniform float uTherPal;                        // 0 = ironbow .. 1 = rainbow
uniform float uTherGlass;                      // how thermal-tinted (cool, monochrome) the glass skin is
// ---- EFFECT: Cutaway (effects panel) ---------------------------------------------
uniform float uCutOn;                          // 1 = a plane cuts the camcorder; the side where lx*dir.x + lz*dir.y > c is removed
uniform vec3  uCutDir;                         // (cos, sin) of the plane's angle in the (lx, lz) plane, in .xy
uniform float uCutC;                           // where the plane is
// ---- EFFECT: Opal (effects panel) -------------------------------------------------
uniform float uOpOn;                           // 1 = the skin is opal: milky, with patches of colour that flash as you move
uniform float uOpAmt;                          // strength of the colour flashes
uniform float uOpScale;                        // spatial frequency of the patches
uniform float uOpMilk;                         // 0 = clear glass with iridescence .. 1 = milky
// ---- EFFECT: Etched (effects panel) ---------------------------------------------
uniform float uEtOn;                           // 1 = the skin is etched: clear windows in frost (or, inverted, frost on clear glass)
uniform float uEtWin;                          // size of the band windows round the lens and over the CCD
uniform float uEtMark;                         // 1 = the REC mark on the flip-out screen is etched too
uniform float uEtInv;                          // 0 = clear windows in frost .. 1 = frosted design on clear glass
// ---- EFFECT: Stained glass (effects panel) ---------------------------------------
uniform float uStOn;                           // 1 = the skin is stained glass: jewel-coloured cells between dark lead lines, and coloured floor shadows
uniform float uStScale;                        // cells per unit (bigger = smaller cells)
uniform float uStLead;                         // how thick the lead lines are
uniform float uStSat;                          // how vivid the colours are
// ---- EFFECT: Aerogel (effects panel) -------------------------------------------------
uniform float uAgOn;                           // 1 = the skin is aerogel: frozen smoke that scatters blue wider than red
uniform float uAgDens;                         // how dense: veil, scatter width and warm tint
uniform float uAgGlow;                         // how strongly the blue haze glows
uniform vec3  uAgK;                            // scatter width of red, green, blue relative to each other (display.glsl uses the same numbers)
// ---- EFFECT: Exploded view (effects panel) --------------------------------------
uniform float uExOn;                           // 1 = the parts inside move apart (and out of the glass body)
uniform float uExAmt;                          // 0 = in place .. 1 = fully apart
uniform float uExSt;                           // stagger: 0 = every part leaves at once, 1 = one after another
// ---- EFFECT: Water (effects panel) --------------------------------------------------
uniform float uWtOn;                           // 1 = water inside the glass body
uniform float uWtLevel;                        // height of the surface at rest (local y)
uniform vec3  uWtTilt;                         // (slope along the lens axis, slope across it, wave amplitude): the sketch's slosh simulation
uniform float uWtT;                            // the water's clock
uniform float uWtCaust;                        // strength of the caustics
uniform float uWtRim;                          // how brightly the waterline (the meniscus where the surface meets the glass) glows
uniform float uWtRimW;                         // how thick it is (the variance of its gaussian, in height units squared)
uniform vec3  uWtSp0, uWtSp1, uWtSp2;          // three splash ripples: (lx, lz, age in seconds)
uniform vec3  uWtSa;                           // ... and their amplitudes (0 = none)
// ---- EFFECT: Droplets (effects panel) -----------------------------------------------
uniform float uDpOn;                           // 1 = water beads on the glass, each one a tiny lens
uniform float uDpDens;                         // chance that a lattice cell holds a drop
uniform float uDpScale;                        // lattice cells per unit (bigger = smaller drops)
uniform float uDpLens;                         // how hard a drop bends what is seen through it
// ---- EFFECT: Fogged window (effects panel) ---------------------------------------
uniform float uFgOn;                           // 1 = the glass is fogged; wipe strokes clear it, and it creeps back
uniform float uFgAmt;                          // how thick the fog is
uniform float uFgR;                            // brush radius (local units)
uniform vec3  uFgP[48];                        // wipe points on the glass, in the camcorder's local coordinates (the sketch picks them under the mouse)
uniform float uFgT[48];                        // ... and how far each has faded back to fog: 0 = just wiped, 1 = fog is back (or an unused slot)
// ---- EFFECT: Fog box (effects panel) ---------------------------------------------
uniform float uFbOn;                           // 1 = a box of haze round the camcorder, lit by a beam from the lens
uniform float uFbDens;                         // haze density
uniform float uFbBeam;                         // brightness of the beam
uniform float uFbReach;                        // how far the haze (and so the visible beam) extends in front of the lens: 0 = only the camcorder, 1 = 6 units further
// ---- EFFECT: Rack focus (effects panel) -----------------------------------------
uniform float uDofOn;                          // 1 = a real lens: depth of field (only while the picture is at rest, where samples accumulate)
uniform float uDofAp;                          // aperture radius (world units): 0 = a pinhole (everything sharp)
uniform float uDofFocus;                       // distance from the eye, along the view axis, of the plane that is in focus
uniform float uDofBoke;                        // boost for out-of-focus highlights: punchier bokeh discs
uniform float uLiveFrost;                     // 1 = LIVE FROST: real scatter ALWAYS, even while moving, uFrostSpp samples per pixel per pass (overrides uFrostRest)
uniform float uFrostSpp;                      // (at most 8)
uniform float uFrostRest;                     // 1 = once the picture is at rest the real frost scatter takes over (full frost); 0 = never: the picture keeps the soft-frost look it has in motion
uniform float uFrostVeil;                     // how much of the glass's own veil counts as "sharp" when working out a pixel's frost blur radius
uniform float uFrostMax;                      // largest frost blur radius written (pixels)
uniform float uGMilk;                         // frosted glass: minimum coverage, the pale veil scattered light leaves over what is behind
uniform float uGBlur;                         // frosted glass: how widely a ray scatters leaving a skin (0 = clear)
uniform float uGSpread;                       // how much of the rainbow sweeps round the body (1 = all of it, 0 = a single hue)
uniform float uGHue, uGSat, uGVal;            // pngmesh hue sweep: phase (deg), saturation, value
uniform float uSkyMix;                        // 0 = pink studio, 1 = the pngmesh sky
uniform vec3  uL3, uL3C;                      // pngmesh's third (rim) light

// ---- animation (Camcorder Previz) -----------------------------------------
uniform vec3  uSwC;      // cos, sin of the LCD swing angle (0 = swung out, 1.5708 = folded flat into its recess)
uniform vec3  uRolC;     // cos, sin of the LCD roll about its own long axis
uniform vec3  uTilC;     // cos, sin of (0.9273 - viewfinder tilt): rotates the tilting arm about its pivot
uniform vec3  uA2;       // x = focus-ring spin, y = glow pulse on the trackball etchings

// ---- the six marbles (the trackballs) as free bodies -----------------------
uniform vec3  uMB[6];    // centre, in the camcorder's own frame
uniform vec3  uMQv[6];   // orientation quaternion, xyz
uniform float uMQw[6];   //                         w

const int MAXD = 5;
const int MAXG = 9;                           // GHOST: how many glass layers a ray may cross

// ---- globals the CPU version also used ------------------------------------
int  gMat;
vec2 gPix;                                    // GHOST: pixel + sample seed for the frosted scatter
float gShellD = 1.0;                             // the body shell's own signed distance at the last solidSDF() point, before the parts inside override it (< 0 = inside the body)
float gStepBox = 0.0;                           // 1 only while a camera/bounce ray is MARCHING: the exploded-view box then acts as a step limit; shadows and lighting never see it
float gCutF;                                    // 1 when the last solidSDF() answer is the cutting plane (a cap), not a surface of the model
int  gMatI;                                    // GHOST: material of the nearest internal part

// ---- result of shading one hit (replaces the recursive calls) -------------
vec3 gLocal;
bool gHas0, gHas1;
vec3 gKO0, gKD0, gKW0;
vec3 gKO1, gKD1, gKW1;

// ===========================================================================
//  small helpers
// ===========================================================================
float clamp01(float v) { return clamp(v, 0.0, 1.0); }
float smooth01(float a, float b, float x) {
  float t = clamp01((x - a) / (b - a));
  return t * t * (3.0 - 2.0 * t);
}
float lineW(float x, float w) { return 1.0 - smooth01(0.0, w, abs(x)); }

// float hash of an integer-valued lattice point (replaces the CPU's 32-bit int hash)
float hash3(vec3 p) {
  p = 50.0 * fract(p * 0.3183099 + vec3(0.71, 0.113, 0.419));
  return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}
float vnoise3(float x, float y, float z) {
  float xi = floor(x), yi = floor(y), zi = floor(z);
  float fx = x - xi, fy = y - yi, fz = z - zi;
  fx = fx * fx * (3.0 - 2.0 * fx);
  fy = fy * fy * (3.0 - 2.0 * fy);
  fz = fz * fz * (3.0 - 2.0 * fz);
  float c000 = hash3(vec3(xi,       yi,       zi));
  float c100 = hash3(vec3(xi + 1.0, yi,       zi));
  float c010 = hash3(vec3(xi,       yi + 1.0, zi));
  float c110 = hash3(vec3(xi + 1.0, yi + 1.0, zi));
  float c001 = hash3(vec3(xi,       yi,       zi + 1.0));
  float c101 = hash3(vec3(xi + 1.0, yi,       zi + 1.0));
  float c011 = hash3(vec3(xi,       yi + 1.0, zi + 1.0));
  float c111 = hash3(vec3(xi + 1.0, yi + 1.0, zi + 1.0));
  float x00 = c000 + (c100 - c000) * fx, x10 = c010 + (c110 - c010) * fx;
  float x01 = c001 + (c101 - c001) * fx, x11 = c011 + (c111 - c011) * fx;
  float y0 = x00 + (x10 - x00) * fy, y1 = x01 + (x11 - x01) * fy;
  return y0 + (y1 - y0) * fz;
}
float fbm3(float x, float y, float z) {
  float a = 0.5, sum = 0.0;
  for (int i = 0; i < 4; i++) {
    sum += a * vnoise3(x, y, z);
    x *= 2.03; y *= 2.03; z *= 2.03; a *= 0.5;
  }
  return sum;
}
float sdSeg(float px, float py, float ax, float ay, float bx, float by) {
  float pax = px - ax, pay = py - ay, bax = bx - ax, bay = by - ay;
  float hh = clamp01((pax*bax + pay*bay) / (bax*bax + bay*bay));
  float dx = pax - bax * hh, dy = pay - bay * hh;
  return sqrt(dx*dx + dy*dy);
}

// ---- per-button constant tables (GLSL 1.20: no const arrays) ---------------
float btnZ(int i) { return (mod(float(i), 2.0) < 0.5) ? -0.80 : -0.20; }
float btnY(int i) { return 1.90 - 0.58 * floor(float(i) / 2.0); }
float bAng(int i) {
  if (i == 0) return 0.35;  if (i == 1) return -0.70; if (i == 2) return 0.90;
  if (i == 3) return 2.00;  if (i == 4) return -1.30; return 2.60;
}
float bTY(int i) {
  if (i == 0) return 0.25;  if (i == 1) return -0.30; if (i == 2) return 0.20;
  if (i == 3) return -0.15; if (i == 4) return -0.28; return 0.30;
}
float bTZ(int i) {
  if (i == 0) return -0.20; if (i == 1) return 0.22;  if (i == 2) return 0.28;
  if (i == 3) return -0.30; if (i == 4) return 0.15;  return -0.12;
}
vec3 glowCol(int i) {
  if (i == 0) return vec3(0.20, 0.70, 1.00);
  if (i == 1) return vec3(0.70, 0.85, 1.00);
  if (i == 2) return vec3(1.00, 0.60, 0.15);
  if (i == 3) return vec3(0.90, 0.20, 1.00);
  if (i == 4) return vec3(0.80, 0.80, 0.95);
  return vec3(0.50, 1.00, 0.30);
}

// ===========================================================================
//  SDF primitives
// ===========================================================================
float sdRBox(float x, float y, float z, float bx, float by, float bz, float r) {
  float qx = abs(x) - bx + r, qy = abs(y) - by + r, qz = abs(z) - bz + r;
  float mx = max(qx, 0.0), my = max(qy, 0.0), mz = max(qz, 0.0);
  return sqrt(mx*mx + my*my + mz*mz) + min(max(qx, max(qy, qz)), 0.0) - r;
}
float sdCylR(float a, float rho, float h, float R, float r) {
  float dx = abs(a) - h + r, dr = rho - R + r;
  float mx = max(dx, 0.0), mr = max(dr, 0.0);
  return sqrt(mx*mx + mr*mr) + min(max(dx, dr), 0.0) - r;
}
float sdAnn(float a, float rho, float h, float rin, float rout, float r) {
  float dx = abs(a) - h + r;
  float dr = abs(rho - (rin + rout) * 0.5) - (rout - rin) * 0.5 + r;
  float mx = max(dx, 0.0), mr = max(dr, 0.0);
  return sqrt(mx*mx + mr*mr) + min(max(dx, dr), 0.0) - r;
}
float lensSD(float a, float rho, float a0, float R, float sag, float ap) {
  float off = R - sag;
  float fa = a - (a0 - off), ba = a - (a0 + off);
  float d1 = sqrt(fa*fa + rho*rho) - R;
  float d2 = sqrt(ba*ba + rho*rho) - R;
  float dc = rho - ap;
  return max(max(d1, d2), dc);
}

// ===========================================================================
//  the camcorder (solid parts) - returns distance, sets gMat
// ===========================================================================
// the LCD panel (and the focus wheel on its edge) live in their own frame: swing about the hinge, then roll about the long axis.
// panelDir applies the rotation only (for directions); panelFrame also removes the hinge offset.  In the open pose both are the identity.
vec3 panelDir(vec3 v) {
  float pl = v.x * uSwC.x + v.z * uSwC.y;
  float pz = -v.x * uSwC.y + v.z * uSwC.x;
  return vec3(pl * uRolC.x - v.y * uRolC.y, pl * uRolC.y + v.y * uRolC.x, pz);
}
vec3 panelDirInv(vec3 w) {
  float pl = w.x * uRolC.x + w.y * uRolC.y;
  float y0 = -w.x * uRolC.y + w.y * uRolC.x;
  return vec3(pl * uSwC.x - w.z * uSwC.y, y0, pl * uSwC.y + w.z * uSwC.x);
}
vec3 panelFrame(float lx, float ly, float lz) { return panelDir(vec3(lx - 3.55, ly - 2.3, lz - 1.66)); }
vec2 evfRot(float rx, float ry) { return vec2(rx * uTilC.x - ry * uTilC.y, rx * uTilC.y + ry * uTilC.x); }

// GHOST: the parts that live INSIDE the body.  All sit well inside the outer skin (>= 0.1), so for any point
// outside the camcorder the distance to them is never the nearest one and they are only evaluated when d < 0.
float amHash(vec3 q) { return fract(sin(dot(q, vec3(12.9898, 78.233, 37.719))) * 43758.5453); }
// ---- STAINED GLASS: 3-D Voronoi cells fixed on the model.  rgb = the cell's jewel colour, a = how much of the lead line (the dark seam between cells) this point is.
vec4 stCell(vec3 p) {
  float lx = -uSPhi * p.x + uCPhi * p.z;
  float lz =  uCPhi * p.x + uSPhi * p.z;
  vec3  q  = vec3(lx, p.y, lz) * uStScale;
  vec3  ip = floor(q), fp = fract(q);
  float f1 = 8.0, f2 = 8.0;
  vec3  id1 = vec3(0.0);
  for (int k = -1; k <= 1; k++) {
    for (int j = -1; j <= 1; j++) {
      for (int i = -1; i <= 1; i++) {
        vec3  g  = vec3(float(i), float(j), float(k));
        vec3  o  = vec3(amHash(ip + g + 3.1), amHash(ip + g + 7.7), amHash(ip + g + 11.3));
        vec3  r  = g + o - fp;
        float dd = dot(r, r);
        if (dd < f1)      { f2 = f1; f1 = dd; id1 = ip + g; }
        else if (dd < f2) { f2 = dd; }
      }
    }
  }
  float edge = sqrt(f2) - sqrt(f1);                                             // 0 on the seam between two cells
  float hue  = amHash(id1 + 19.19);
  vec3  hk   = clamp(abs(fract(hue + vec3(1.0, 0.6666667, 0.3333333)) * 6.0 - 3.0) - 1.0, 0.0, 1.0);   // hue -> rgb
  vec3  col  = 0.95 * mix(vec3(1.0), hk, 0.45 + 0.50 * uStSat);                 // bright jewel tones: glass glows, it does not sit dark
  float w = 0.02 + 0.16 * uStLead;
  return vec4(col, 1.0 - smoothstep(w, w + 0.05, edge));
}

// EXPLODED VIEW: how far part group g (0 board, 1 battery, 2 head drum, 3 CCD, 4 flex ribbon, 5 LCD module) has moved: staggered, eased, 0 when the effect is off
float exA(float g) {
  if (uExOn < 0.5) return 0.0;
  float a = clamp(uExAmt * (1.0 + uExSt) - uExSt * g / 5.0, 0.0, 1.0);
  return a * a * (3.0 - 2.0 * a);
}
float internalsLocal(float lx, float ly, float lz) {
  float d, t, cx, rr;
  int m;
  vec3 P  = vec3(lx, ly, lz);
  vec3 q0 = P - vec3( 0.0, 0.0, -3.6) * exA(0.0);     // board, chips, connector, capacitors: out the back
  vec3 q1 = P - vec3(-3.6, 0.0,  0.0) * exA(1.0);     // battery: out the rear
  vec3 q2 = P - vec3( 1.5, 0.0, -2.4) * exA(2.0);     // head drum and spools: out the back, forward of the board
  vec3 q3 = P - vec3(-4.4, 0.0,  0.0) * exA(3.0);     // CCD: slides out behind the lens
  vec3 q4 = P - vec3(-2.2, 0.0,  0.0) * exA(4.0);     // flex ribbon: follows it, partway
  // main board + chips + connector
  d = sdRBox(q0.x - 0.10, q0.y - 0.95, q0.z, 2.00, 0.035, 1.05, 0.02);                m = 22;
  t = sdRBox(q0.x - 0.60, q0.y - 1.10, q0.z + 0.10, 0.36, 0.10, 0.36, 0.02);  if (t < d) { d = t; m = 23; }
  t = sdRBox(q0.x - 1.55, q0.y - 1.06, q0.z + 0.55, 0.25, 0.07, 0.20, 0.02);  if (t < d) { d = t; m = 23; }
  t = sdRBox(q0.x + 1.10, q0.y - 1.06, q0.z - 0.60, 0.30, 0.07, 0.25, 0.02);  if (t < d) { d = t; m = 23; }
  t = sdRBox(q0.x - 0.95, q0.y - 1.05, q0.z - 0.65, 0.18, 0.06, 0.18, 0.02);  if (t < d) { d = t; m = 23; }
  t = sdRBox(q0.x - 1.90, q0.y - 1.07, q0.z,        0.12, 0.09, 0.55, 0.02);  if (t < d) { d = t; m = 28; }
  for (int i = 0; i < 5; i++) {                                                        // row of capacitors
    cx = -1.40 + 0.40 * float(i);
    rr = sqrt((q0.x - cx) * (q0.x - cx) + (q0.z + 0.85) * (q0.z + 0.85));
    t = sdCylR(q0.y - 1.08, rr, 0.09, 0.12, 0.01);                      if (t < d) { d = t; m = 28; }
  }
  // battery pack (rear)
  t = sdRBox(q1.x + 1.30, q1.y - 1.90, q1.z + 0.15, 0.70, 0.62, 0.85, 0.08);  if (t < d) { d = t; m = 24; }
  // tape head drum + two spools
  rr = sqrt((q2.x - 0.75) * (q2.x - 0.75) + (q2.z - 0.10) * (q2.z - 0.10));
  t = sdCylR(q2.y - 1.75, rr, 0.30, 0.62, 0.03);                        if (t < d) { d = t; m = 25; }
  t = sdCylR(q2.y - 2.12, rr, 0.06, 0.42, 0.02);                        if (t < d) { d = t; m = 25; }
  rr = sqrt((q2.x - 2.05) * (q2.x - 2.05) + (q2.z - 0.55) * (q2.z - 0.55));
  t = sdCylR(q2.y - 1.45, rr, 0.22, 0.30, 0.02);                        if (t < d) { d = t; m = 25; }
  rr = sqrt((q2.x - 2.05) * (q2.x - 2.05) + (q2.z + 0.50) * (q2.z + 0.50));
  t = sdCylR(q2.y - 1.45, rr, 0.22, 0.30, 0.02);                        if (t < d) { d = t; m = 25; }
  // CCD block behind the lens + the flex ribbon that runs down to the board
  t = sdRBox(q3.x - 0.35, q3.y - 4.20, q3.z, 0.45, 0.75, 0.75, 0.05);   if (t < d) { d = t; m = 23; }
  t = sdRBox(q4.x + 0.15, q4.y - 2.60, q4.z, 0.02, 1.60, 0.45, 0.01);   if (t < d) { d = t; m = 26; }
  // LCD module inside the flip-out panel (follows the swing and the roll); exploded, it lifts off the screen along the panel's normal
  vec3 pf = panelFrame(lx, ly, lz);
  pf.x -= 1.8 * exA(5.0);
  t = sdRBox(pf.x, pf.y, pf.z - 2.5, 0.045, 1.52, 2.30, 0.02);          if (t < d) { d = t; m = 27; }
  if (uAmOn > 0.5 && uAmBub > 0.001) {                                                    // AMBER: bubbles hanging in the resin (one per lattice cell at most)
    vec3  q  = vec3(lx, ly, lz) / 0.9;
    vec3  id = floor(q);
    t = 0.15;
    if (amHash(id) < uAmBub * 0.55) {
      vec3 jit = vec3(amHash(id + 1.7), amHash(id + 5.3), amHash(id + 9.1)) - 0.5;
      vec3 c   = (id + 0.5 + jit * 0.4) * 0.9;
      t = min(length(vec3(lx, ly, lz) - c) - (0.05 + 0.04 * amHash(id + 3.3)), 0.15);
    }
    if (t < d) { d = t; m = 29; }
  }
  gMatI = m;
  return d;
}

float solidLocal(float lx, float ly, float lz) {
  float d, t;
  int m;
  float a = lx;
  float b = ly - 4.2;
  float rho = sqrt(b*b + lz*lz);

  // lean main body (dark plastic)
  d = sdRBox(lx - 0.5, ly - 2.275, lz - 0.16, 2.9, 2.175, 1.66, 0.4);  m = 1;
  // LCD cavity
  t = sdRBox(lx - 0.95, ly - 2.3, lz - 1.87, 2.55, 1.8, 0.35, 0.10);
  {
    float py = ly - 1.9, pz = lz - 1.66;
    float pr = sqrt(py*py + pz*pz);
    float tp = sdCylR(lx + 1.75, pr, 0.27, 0.48, 0.0);
    if (tp < t) t = tp;
  }
  if (-t > d) { d = -t; m = 10; }

  // six trackball buttons
  if (lx > 2.0 && ly < 3.2 && lz < 1.0) {
    for (int i = 0; i < 6; i++) {
      float cy2 = ly - btnY(i), cz2 = lz - btnZ(i);
      float rr2 = sqrt(cy2*cy2 + cz2*cz2);
      float hole = sdCylR(lx - 3.36, rr2, 0.06, 0.262, 0.0);
      if (-hole > d) d = -hole;
    }
    for (int i = 0; i < 6; i++) {
      float cy2 = ly - btnY(i), cz2 = lz - btnZ(i);
      float rr2 = sqrt(cy2*cy2 + cz2*cz2);
      float br = sdAnn(lx - 3.415, rr2, 0.032, 0.262, 0.288, 0.010);
      if (br < d) { d = br; m = 13; }
    }
  }

  // lens barrel
  t = sdCylR(a - 0.6, rho, 3.1, 1.5, 0.12);
  {
    float g = sdRBox(lx - 1.05, ly - 6.3, lz, 1.65, 0.78, 0.66, 0.15);
    if (-g > t) t = -g;
  }
  if (t < d) { d = t; m = 2; }
  t = sdCylR(a - 3.85, rho, 0.30, 1.64, 0.14);  if (t < d) { d = t; m = 2; }
  float bore = sdCylR(a - 2.8, rho, 1.5, 1.17, 0.0);
  t = sdCylR(a - 4.2, rho, 0.25, 1.32, 0.0);    if (t < bore) bore = t;
  if (-bore > d) { d = -bore; m = 5; }

  // lens interior
  t = sdAnn(a - 3.08, rho, 0.07, 0.95, 1.2, 0.02);   if (t < d) { d = t; m = 5; }
  t = sdAnn(a - 1.95, rho, 0.06, 0.62, 1.2, 0.02);   if (t < d) { d = t; m = 6; }
  t = sdAnn(a - 2.40, rho, 0.10, 0.86, 1.2, 0.02);   if (t < d) { d = t; m = 5; }
  t = sdAnn(a - 1.36, rho, 0.04, 0.40, 0.58, 0.01);  if (t < d) { d = t; m = 6; }
  t = sdCylR(a - 1.35, rho, 0.03, 0.30, 0.01);       if (t < d) { d = t; m = 8; }
  t = sdAnn(a - 2.75, rho, 0.03, 1.00, 1.2, 0.01);   if (t < d) { d = t; m = 9; }
  t = sdAnn(a - 3.55, rho, 0.025, 1.05, 1.2, 0.01);  if (t < d) { d = t; m = 9; }
  t = sdAnn(a - 2.15, rho, 0.04, 0.78, 1.2, 0.01);   if (t < d) { d = t; m = 6; }
  t = sdAnn(a - 1.72, rho, 0.05, 0.52, 1.2, 0.01);   if (t < d) { d = t; m = 5; }
  t = sdAnn(a - 1.60, rho, 0.02, 0.62, 0.72, 0.005); if (t < d) { d = t; m = 9; }
  t = sdAnn(a - 1.34, rho, 0.03, 0.64, 0.78, 0.01);  if (t < d) { d = t; m = 9; }
  t = sdAnn(a - 1.33, rho, 0.03, 0.88, 1.0, 0.01);   if (t < d) { d = t; m = 6; }
  t = sdAnn(a - 4.16, rho, 0.02, 1.44, 1.52, 0.008); if (t < d) { d = t; m = 9; }

  // rear cap
  // GHOST: the cap used to just touch the barrel (faces coincident at a = -2.5), which is invisible when the body is opaque
  // but reads as a phantom skin once rays travel inside.  Same outer face, thicker, so it overlaps the barrel.
  if (uGhost > 0.001) t = sdCylR(a + 2.58, rho, 0.16, 1.4, 0.08);
  else                t = sdCylR(a + 2.62, rho, 0.12, 1.4, 0.08);
  if (t < d) { d = t; m = 3; }

  // flip-out LCD panel
  {
    vec3 pf = panelFrame(lx, ly, lz);
    t = sdRBox(pf.x, pf.y, pf.z - 2.5, 0.13, 1.7, 2.5, 0.10);
    if (t < d) { d = t; m = 14; }
  }
  // hinge barrel
  {
    float hx = lx - 3.55, hz = lz - 1.66;
    float hr = sqrt(hx*hx + hz*hz) - 0.2;
    float hy = abs(ly - 2.3) - 1.65;
    float mr = max(hr, 0.0), my = max(hy, 0.0);
    t = min(max(hr, hy), 0.0) + sqrt(mr*mr + my*my);
    if (t < d) { d = t; m = 2; }
  }
  // focus wheel
  {
    vec3 pk = panelFrame(lx, ly, lz);
    float kx = pk.x, ky = pk.y + 0.4, lzk = pk.z + 1.66;
    float kr = sqrt(kx*kx + ky*ky);
    float kang = atan(ky, kx) + uA2.x;
    float rid = 0.024 * (0.5 + 0.5 * cos(36.0 * kang));
    float c1 = kr - 0.31 + rid, c2 = abs(lzk - 6.88) - 0.22;
    float m1 = max(c1, 0.0), m2 = max(c2, 0.0);
    t = (min(max(c1, c2), 0.0) + sqrt(m1*m1 + m2*m2) - 0.02) * 0.9;
    if (t < d) { d = t; m = 3; }
    c1 = kr - 0.43;  c2 = abs(lzk - 6.73) - 0.07;
    m1 = max(c1, 0.0); m2 = max(c2, 0.0);
    t = min(max(c1, c2), 0.0) + sqrt(m1*m1 + m2*m2) - 0.01;
    if (t < d) { d = t; m = 11; }
  }
  // two little buttons above the cavity
  {
    float by = ly - 4.28;
    float q1 = sqrt((lx + 1.3)*(lx + 1.3) + by*by) - 0.17;
    float q2 = sqrt((lx + 1.95)*(lx + 1.95) + by*by) - 0.17;
    float qq = min(q1, q2);
    float qz = abs(lz - 1.9) - 0.08;
    float m1 = max(qq, 0.0), m2 = max(qz, 0.0);
    t = min(max(qq, qz), 0.0) + sqrt(m1*m1 + m2*m2) - 0.02;
    if (t < d) { d = t; m = 3; }
  }
  // strap loop + lug + hanging tab
  {
    float qx = sqrt((lx - 2.6)*(lx - 2.6) + (ly - 1.5)*(ly - 1.5)) - 0.5;
    t = sqrt(qx*qx + (lz + 1.72)*(lz + 1.72)) - 0.12;
    if (t < d) { d = t; m = 3; }
    t = sdRBox(lx - 2.6, ly - 2.0, lz + 1.62, 0.3, 0.25, 0.15, 0.07);
    if (t < d) { d = t; m = 3; }
    t = sdRBox(lx - 2.6, ly - 0.95, lz + 1.72, 0.24, 0.55, 0.05, 0.03);
    if (t < d) { d = t; m = 3; }
  }

  // viewfinder
  {
    t = sdRBox(lx + 0.4, ly - 5.68, lz, 0.8, 0.32, 0.58, 0.2);
    if (t < d) { d = t; m = 4; }
    float rx = lx + 0.4, ry = ly - 5.98, v2 = lz;
    float kr = sqrt(rx*rx + ry*ry) - 0.52;
    float kz = abs(v2) - 0.66;
    float k1 = max(kr, 0.0), k2 = max(kz, 0.0);
    t = min(max(kr, kz), 0.0) + sqrt(k1*k1 + k2*k2) - 0.03;
    if (t < d) { d = t; m = 2; }
    vec2 er = evfRot(rx, ry);
    float v1 = -0.8 * er.x + 0.6 * er.y;
    float v3 =  0.6 * er.x + 0.8 * er.y;
    float rv = sqrt(v2*v2 + v3*v3);
    t = sdCylR(v1 - 0.7, rv, 0.3, 0.24, 0.02);
    if (t < d) { d = t; m = 3; }
    float vb = sdRBox(v1 - 1.9, v2, v3, 0.95, 0.52, 0.54, 0.22);
    float hole = sdCylR(v1 - 2.35, rv, 0.35, 0.34, 0.0);
    int vm = 15;
    if (-hole > vb) { vb = -hole; vm = 5; }
    if (vb < d) { d = vb; m = vm; }
    t = sdAnn(v1 - 2.6, rv, 0.17, 0.32, 0.54, 0.05);
    if (t < d) { d = t; m = 3; }
  }
  // the six marbles: free spheres (radius 0.27); material 16+i
  for (int i = 0; i < 6; i++) {
    vec3 mq = vec3(lx, ly, lz) - uMB[i];
    float dd = sqrt(dot(mq, mq)) - 0.27;
    if (dd < d) { d = dd; m = 16 + i; }
  }
  // GHOST: inside the skin, whichever is nearer wins: a wall of the shell, or an internal part
  gShellD = d;
  if (uGhost > 0.001) {
    if (uExOn > 0.5) {
      // EXPLODED: the parts can be anywhere in this box, inside the body or out.  Outside it the distance to the box is a safe lower bound on the distance to any part.
      vec3  bq = abs(vec3(lx + 1.2, ly - 2.6, lz + 0.4)) - vec3(5.0, 3.0, 4.9);
      float db = length(max(bq, 0.0)) + min(max(bq.x, max(bq.y, bq.z)), 0.0);
      if (db > 0.0) {
        if (gStepBox > 0.5) d = min(d, db + 0.05);   // +0.05: a step limit, never zero, so the box itself can never be 'hit' (every part is at least 0.4 inside it)
      } else {
        float di = internalsLocal(lx, ly, lz);
        if (abs(di) < abs(d)) { d = di; m = gMatI; }
      }
    } else if (d < 0.0) {
      float di = internalsLocal(lx, ly, lz);
      if (abs(di) < abs(d)) { d = di; m = gMatI; }
    }
  }
  // CUTAWAY: remove everything on the far side of the plane; where the plane is what is nearest it is a cap
  gCutF = 0.0;
  if (uCutOn > 0.5) {
    float pd = lx * uCutDir.x + lz * uCutDir.y - uCutC;
    if (pd > d) { d = pd; gCutF = 1.0; }
  }
  gMat = m;
  return d;
}

float solidSDF(vec3 p) {
  return solidLocal(-uSPhi * p.x + uCPhi * p.z, p.y, uCPhi * p.x + uSPhi * p.z);
}

// glass elements: front lens, inner lens, viewfinder eyepiece
float glassSDF(vec3 p) {
  float lx = -uSPhi * p.x + uCPhi * p.z;
  float lz =  uCPhi * p.x + uSPhi * p.z;
  float ly = p.y;
  float b = ly - 4.2;
  float rho = sqrt(b*b + lz*lz);
  float g = lensSD(lx, rho, 3.6, 2.4, 0.3215, 1.2);
  float t = lensSD(lx, rho, 2.4, 1.3, 0.362, 0.9);
  if (t < g) g = t;
  t = lensSD(lx, rho, 1.62, 1.0, 0.134, 0.5);
  if (t < g) g = t;
  float rx = lx + 0.4, ry = ly - 5.98;
  vec2 er = evfRot(rx, ry);
  float v1 = -0.8 * er.x + 0.6 * er.y;
  float v3 =  0.6 * er.x + 0.8 * er.y;
  float rv = sqrt(lz*lz + v3*v3);
  t = lensSD(v1, rv, 2.15, 0.9, 0.075, 0.33);
  if (t < g) g = t;
  if (uCutOn > 0.5) g = max(g, lx * uCutDir.x + lz * uCutDir.y - uCutC);          // CUTAWAY: the glass lenses are cut too (no cap)
  return g;
}

vec3 solidNormal(vec3 p) {
  float e = 0.0008;
  float a = solidSDF(p + vec3( e, -e, -e));
  float b = solidSDF(p + vec3(-e, -e,  e));
  float c = solidSDF(p + vec3(-e,  e, -e));
  float d = solidSDF(p + vec3( e,  e,  e));
  vec3 n = vec3(a - b - c + d, -a - b + c + d, -a + b - c + d);
  return n / sqrt(dot(n, n) + 1.0e-12);
}
vec3 glassNormal(vec3 p) {
  float e = 0.0006;
  float a = glassSDF(p + vec3( e, -e, -e));
  float b = glassSDF(p + vec3(-e, -e,  e));
  float c = glassSDF(p + vec3(-e,  e, -e));
  float d = glassSDF(p + vec3( e,  e,  e));
  vec3 n = vec3(a - b - c + d, -a - b + c + d, -a + b - c + d);
  return n / sqrt(dot(n, n) + 1.0e-12);
}

// ===========================================================================
//  lighting helpers
// ===========================================================================
float softShadow(vec3 o, vec3 l) {
  vec3  c  = o - uBC;
  float bq = dot(c, l);
  float cc = dot(c, c) - uBR * uBR;
  float disc = bq*bq - cc;
  if (disc <= 0.0) return 1.0;
  float s = sqrt(disc);
  float t1 = -bq + s;
  if (t1 <= 0.0) return 1.0;
  float t = max(-bq - s, 0.02);
  float res = 1.0;
  for (int i = 0; i < 90; i++) {
    float h = solidSDF(o + l * t);
    if (h < 0.0006) return 0.0;
    float k = 30.0 * h / t;
    if (k < res) res = k;
    float st = h;
    if (st < 0.01) st = 0.01;
    if (st > 0.6)  st = 0.6;
    t += st;
    if (t > t1) break;
  }
  res = clamp01(res);
  return res * res * (3.0 - 2.0 * res);
}

float aoSolid(vec3 p, vec3 n) {
  float occ = 0.0, sc = 1.0;
  for (int i = 1; i <= 5; i++) {
    float h = 0.04 + 0.17 * float(i);
    float d = solidSDF(p + n * h);
    occ += (h - d) * sc;
    sc *= 0.72;
  }
  return clamp01(1.0 - 0.9 * occ);
}

// GHOST: the pngmesh viewer's procedural sky (mesh.frag envSkyBase), y up, sun = the key light
vec3 skyG(vec3 r) {
  float up = r.y;
  float er, eg, eb;
  if (up >= 0.0) {
    float t    = 1.0 - up;
    float band = max(0.0, 1.0 - abs(up) * 3.0) * 0.6;
    er = 0.05 * (1.0 - t) + 0.10 * t + 0.10 * band;
    eg = 0.22 * (1.0 - t) + 0.65 * t + 0.65 * band;
    eb = 0.30 * (1.0 - t) + 0.45 * t + 0.45 * band;
  } else {
    float t = clamp01(-up * 1.5);
    er = 0.04 * (1.0 - t) + 0.02 * t;
    eg = 0.45 * (1.0 - t) + 0.10 * t;
    eb = 0.25 * (1.0 - t) + 0.06 * t;
  }
  float belt = max(0.0, 1.0 - abs(up - 0.45) * 4.0);
  er += 0.22 * belt; eg += 0.06 * belt; eb += 0.28 * belt;
  float sunDot = dot(r, uL1);
  float glow = max(0.0, sunDot);
  float g2 = glow * glow, g4 = g2 * g2, glowTerm = g4 * g4;
  float discTerm = sunDot > 0.9975 ? 1.0 : 0.0;
  er += glowTerm * 0.35 + discTerm * 0.90;
  eg += glowTerm * 0.30 + discTerm * 0.85;
  eb += glowTerm * 0.22 + discTerm * 0.75;
  return clamp(vec3(er, eg, eb), 0.0, 1.0);
}

// environment: pink studio + the two soft boxes   (GHOST: blended toward the pngmesh sky + three boxes)
vec3 env(vec3 d) {
  float up = clamp01(0.5 + 0.5 * d.y);
  vec3  rgb = mix(uENVL, uENVH, up);
  float c1 = max(dot(d, uL1), 0.0);
  float c2 = max(dot(d, uL2), 0.0);
  float m1 = pow(c1, 14.0),  m2 = pow(c2, 14.0);
  float h1 = pow(c1, 160.0), h2 = pow(c2, 160.0);
  float base = 0.30;
  vec3 es = rgb * base + m1 * uL1C * 1.30 + m2 * uL2C * 1.25
       + h1 * (vec3(0.7) + uL1C * 1.3) + h2 * (vec3(0.7) + uL2C * 1.3);
  if (uSkyMix < 0.001) return es;
  float c3 = max(dot(d, uL3), 0.0);
  float m3 = pow(c3, 14.0), h3 = pow(c3, 160.0);
  vec3 eg = skyG(d) + m1 * uL1C * 0.90 + m2 * uL2C * 0.80 + m3 * uL3C * 0.90
          + h1 * (vec3(0.5) + uL1C * 0.9) + h2 * (vec3(0.4) + uL2C * 0.8) + h3 * (vec3(0.3) + uL3C * 0.9);
  return mix(es, eg, uSkyMix);
}

// ---- WATER ------------------------------------------------------------------------------------------------------------------------------
// the surface height at local (lx, lz): the tilted rest level + three travelling waves + up to three ring ripples from splashes
float wtRipple(vec3 sp, float amp, float lx, float lz) {
  if (amp <= 0.0) return 0.0;
  float r = length(vec2(lx - sp.x, lz - sp.y));
  float f = r - 2.4 * sp.z;                                                     // the ring front moves out at 2.4 units / s
  return amp * exp(-1.2 * sp.z) * sin(8.0 * f) * exp(-(f * f) / 0.64) / (1.0 + 1.5 * r);
}
float wtH(float lx, float lz) {
  float h = uWtLevel + uWtTilt.x * (lx - 0.5) + uWtTilt.y * lz;
  float A = uWtTilt.z;
  h += A * (0.55 * sin( 1.9 * lx + 1.3 * lz + 1.7 * uWtT)
          + 0.35 * sin(-1.1 * lx + 2.6 * lz + 2.3 * uWtT + 1.7)
          + 0.20 * sin( 3.7 * lx + 0.9 * lz - 3.1 * uWtT + 4.1));
  h += wtRipple(uWtSp0, uWtSa.x, lx, lz) + wtRipple(uWtSp1, uWtSa.y, lx, lz) + wtRipple(uWtSp2, uWtSa.z, lx, lz);
  return h;
}
// is the world point pw in the water (inside the body's footprint and below the surface)?
float wtAt(vec3 pw) {
  float lx = -uSPhi * pw.x + uCPhi * pw.z;
  float lz =  uCPhi * pw.x + uSPhi * pw.z;
  return (lx > -2.55 && lx < 3.35 && lz > -1.45 && lz < 1.45 && pw.y > 0.1 && pw.y < wtH(lx, lz)) ? 1.0 : 0.0;
}
// CAUSTICS: how much of the light that reaches the point (lx, ly, lz) under the water has been focused (> 1) or spread (< 1) by the surface it came through.
// Follow the light from the point up to the surface; where a wave is curved like a lens the light bunches up (the 1 / (1 - depth * k * curvature) of a thin lens).
float wtCaustic(vec3 l, float lx, float ly, float lz) {
  vec3  L  = vec3(-uSPhi * l.x + uCPhi * l.z, l.y, uCPhi * l.x + uSPhi * l.z);   // the light direction in local coordinates
  float t  = (wtH(lx, lz) - ly) / max(L.y, 0.2);
  float sx = lx + L.x * t, sz = lz + L.z * t;
  t  = (wtH(sx, sz) - ly) / max(L.y, 0.2);                                       // once more, with the height at the first guess
  sx = lx + L.x * t;  sz = lz + L.z * t;
  float depth = max(wtH(sx, sz) - ly, 0.0);
  float e = 0.14;
  float lap = (wtH(sx + e, sz) + wtH(sx - e, sz) + wtH(sx, sz + e) + wtH(sx, sz - e) - 4.0 * wtH(sx, sz)) / (e * e);
  return clamp(1.0 / max(0.3, 1.0 - 0.26 * depth * lap), 0.35, 3.5);
}

// STAINED GLASS: the colour the light has when it gets from the floor point o to the light l through the glass: the cell of the skin where the ray first meets the body
// (a lead line is dark: it blocks the light)
vec3 stShadowTint(vec3 o, vec3 l) {
  float t = 0.05;
  for (int i = 0; i < 72; i++) {
    vec3  p = o + l * t;
    float h = solidSDF(p);
    if (h < 0.004) { vec4 c = stCell(p); return mix(c.rgb, vec3(0.04), c.a); }
    t += max(h, 0.03);
    if (t > 40.0) break;
  }
  return vec3(1.0);
}

vec3 shadeFloor(float px, float pz) {
  float s1 = softShadow(vec3(px, 0.03, pz), uL1);
  float s2 = softShadow(vec3(px, 0.03, pz), uL2);
  float s1r = s1, s2r = s2;                       // before the glass softens them
  if (uGhost > 0.001) {                           // GHOST: glass throws a faint shadow, not a hard one
    float sk = 1.0 - 0.62 * uGhost;
    s1 = 1.0 - (1.0 - s1) * sk;  s2 = 1.0 - (1.0 - s2) * sk;
  }

  float gx = px - 1.5, gz = pz - 3.0;
  float g = clamp01(0.38 + 0.030 * px + 0.036 * pz + 0.22 * exp(-(gx*gx + gz*gz) / 70.0));
  vec3 paper = mix(uFP0, uFP1, g);

  float w11 = s1 * s2, w10 = s1 * (1.0 - s2), w01 = (1.0 - s1) * s2, w00 = (1.0 - s1) * (1.0 - s2);
  vec3 col = paper * w11 + uFM * w10 + uFC * w01 + uFD * w00;
  if (uWtOn > 0.5 && uGhost > 0.001 && uWtCaust > 0.001) {   // WATER: the light reaching the floor under the camcorder has been through the water: dancing caustics
    float lxs = -uSPhi * px + uCPhi * pz;  float lzs = uCPhi * px + uSPhi * pz;               // the floor point in local coordinates
    float tt = uWtLevel / max(uL1.y, 0.2);
    vec3  ps = vec3(px + uL1.x * tt, uWtLevel, pz + uL1.z * tt);                              // where the light from the floor point meets the water's level
    float lxw = -uSPhi * ps.x + uCPhi * ps.z, lzw = uCPhi * ps.x + uSPhi * ps.z;
    float inside = smoothstep(-2.55, -2.2, lxw) * (1.0 - smoothstep(3.0, 3.35, lxw)) * smoothstep(-1.45, -1.1, lzw) * (1.0 - smoothstep(1.1, 1.45, lzw));
    float C = wtCaustic(uL1, lxs, 0.0, lzs);
    col *= mix(vec3(1.0), C * vec3(0.85, 1.0, 1.1), clamp(uWtCaust * inside * uGhost, 0.0, 1.0));
  }
  if (uStOn > 0.5 && uGhost > 0.001) {            // STAINED GLASS: where the camcorder shades the floor, the light that gets through arrives in the colours of the cell it came through
    float shAmt = clamp(max(1.0 - s1r, 0.6 * (1.0 - s2r)), 0.0, 1.0);
    if (shAmt > 0.02) {
      vec3 t1 = (s1r < 0.98) ? stShadowTint(vec3(px, 0.03, pz), uL1) : vec3(1.0);
      vec3 t2 = (s2r < 0.98) ? stShadowTint(vec3(px, 0.03, pz), uL2) : vec3(1.0);
      vec3 T  = t1 * mix(vec3(1.0), t2, 0.35 * (1.0 - s2r));
      col = mix(col, paper * T * 1.6, shAmt * 0.85 * uGhost);                  // coloured LIGHT: brighter than the shade it replaces
    }
  }

  // contact darkening near the camcorder
  float ddx = px - uBC.x, ddz = pz - uBC.z;
  if (ddx*ddx + ddz*ddz < (uBR + 3.0) * (uBR + 3.0)) {
    float ao = aoSolid(vec3(px, 0.0, pz), vec3(0.0, 1.0, 0.0));
    ao = mix(ao, 1.0, 0.65 * uGhost);
    float k = mix(0.50, 1.0, ao);
    col.r *= k; col.g *= k; col.b *= mix(0.62, 1.0, ao);
  }
  return col;
}

// ===========================================================================
//  laser engraving on the LCD panel (stadium / pill outline)
// ===========================================================================
float engrave(float u, float v) {
  float cu = 5.2, cv = 1.3, hl = 0.9, r = 0.4;
  float px = abs(u - cu) - hl;
  float py = v - cv;
  float qx = max(px, 0.0);
  float rr = sqrt(qx*qx + py*py);
  float d = rr - r;
  if (d > 0.03) return 0.0;
  float g = 0.0;
  g = max(g, lineW(d, 0.014));
  g = max(g, lineW(d + 0.050, 0.007));
  if (d < -0.012 && d > -0.040) {
    float tt;
    if (px <= 0.0) tt = u * 30.0;
    else tt = atan(py, px) * r * 30.0 + (u > cu ? 0.0 : 0.5);
    tt = tt - floor(tt);
    g = max(g, lineW(tt - 0.5, 0.16) * 0.9);
  }
  if (d < -0.075 && d > -0.200) {
    float c = d / 0.045;
    c = c - floor(c);
    g = max(g, lineW(c - 0.5, 0.15) * 0.85);
  }
  if (d <= -0.200) {
    if (px <= 0.0) {
      for (int i = 0; i < 5; i++) {
        float fi  = float(i);
        float amp = 0.035 * (fi + 1.0);
        g = max(g, lineW(py - amp * sin(u * 34.0 + fi * 1.25), 0.0085) * 0.9);
        g = max(g, lineW(py + amp * sin(u * 34.0 + fi * 1.25 + 3.14), 0.0085) * 0.9);
      }
      g = max(g, lineW(py, 0.006));
    } else {
      float a2 = atan(py, px);
      if (u < cu) a2 = 3.14159 - a2;
      float sp = a2 * 14.0 / 3.14159;
      sp = sp - floor(sp);
      if (rr > 0.045) g = max(g, lineW(sp - 0.5, 0.12) * 0.8);
      g = max(g, lineW(rr - 0.10, 0.008));
      g = max(g, lineW(rr - 0.17, 0.008));
      if (rr < 0.03) g = 1.0;
    }
  }
  return clamp01(g);
}

// ===========================================================================
//  laser-etched pattern on a button, u,v in -1..1 across the dome
//  returns signed height: +1 = etched (frosted) groove, -1 = raised glossy relief
// ===========================================================================
float btnPattern(int id, float u, float v) {
  float ang = bAng(id);
  float cs = cos(ang), sn = sin(ang);
  float x = cs * u + sn * v, y = -sn * u + cs * v;
  float rr = sqrt(x*x + y*y);
  if (rr > 1.0) return 0.0;
  float hp = 0.0, hn = 0.0;
  hp = max(hp, lineW(rr - 0.93, 0.03) * 0.9);
  if (abs(x) < 0.05 && y > 0.78 && y < 0.89) hp = 1.0;
  float mask = 1.0 - smooth01(0.84, 0.88, rr);
  float ra = atan(x, y);

  if (id == 0) {
    // EARTH
    float X = x / 0.84, Y = y / 0.84;
    float s2 = 1.0 - X*X - Y*Y;
    if (s2 > 0.0) {
      float Z = sqrt(s2);
      float Y2 = Y * 0.92 - Z * 0.39, Z2 = Y * 0.39 + Z * 0.92;
      float Xr = X * 0.76 + Z2 * 0.65, Zr = -X * 0.65 + Z2 * 0.76;
      float n = fbm3(Xr * 1.9 + 3.1, Y2 * 1.9 + 1.3, Zr * 1.9 + 7.7);
      float land = smooth01(0.50, 0.54, n);
      if (abs(Y2) > 0.93) land = 1.0;
      float hor = sqrt(Xr*Xr + Zr*Zr);
      float lat = atan(Y2, hor) * 6.0 / 3.14159;
      float lon = atan(Xr, Zr) * 6.0 / 3.14159;
      float fl = lat - floor(lat);  fl = min(fl, 1.0 - fl);
      float fo = lon - floor(lon);  fo = min(fo, 1.0 - fo);
      float grid = max(lineW(fl, 0.04), lineW(fo * (hor + 0.05), 0.04)) * 0.45;
      hp = max(hp, max(land * 0.95, grid));
      hp = max(hp, lineW(sqrt(X*X + Y*Y) - 1.0, 0.04) * 0.8);
    }
  } else if (id == 1) {
    // 3D CLOCK
    float tm = ra * 60.0 / 6.28318;
    float f60 = tm - floor(tm);  f60 = min(f60, 1.0 - f60) * 6.28318 / 60.0;
    float th = ra * 12.0 / 6.28318;
    float f12 = th - floor(th);  f12 = min(f12, 1.0 - f12) * 6.28318 / 12.0;
    if (rr > 0.72 && rr < 0.82) hp = max(hp, lineW(rr * f60, 0.010) * 0.85);
    if (rr > 0.62 && rr < 0.82) hp = max(hp, lineW(rr * f12, 0.026));
    float dh = sdSeg(x, y, 0.0, 0.0, -0.819 * 0.42, 0.574 * 0.42);
    hn = max(hn, 1.0 - smooth01(0.040, 0.062, dh));
    float dm = sdSeg(x, y, 0.0, 0.0, 0.866 * 0.64, 0.5 * 0.64);
    hn = max(hn, 1.0 - smooth01(0.026, 0.044, dm));
    hn = max(hn, 1.0 - smooth01(0.08, 0.11, rr));
    float dsx = sdSeg(x, y, 0.342 * 0.2, 0.94 * 0.2, -0.342 * 0.7, -0.94 * 0.7);
    hp = max(hp, lineW(dsx, 0.012) * 0.9);
  } else if (id == 2) {
    // BRIGHTNESS SUN DIAL
    float rf = ra * 16.0 / 6.28318;
    float idx = floor(rf + 0.5);
    float da = abs(rf - idx) * 6.28318 / 16.0;
    float len = (mod(idx, 2.0) == 0.0) ? 0.62 : 0.45;
    if (rr > 0.26 && rr < len) {
      float wd = 0.075 * (1.0 - (rr - 0.26) / (len - 0.26));
      hp = max(hp, 1.0 - smooth01(wd * 0.7, wd, rr * da));
    }
    hn = max(hn, 1.0 - smooth01(0.17, 0.21, rr));
    hp = max(hp, lineW(rr - 0.235, 0.012));
    if (abs(ra) < 2.37) {
      float st = (ra + 2.356) / 0.4712;
      float si = floor(st + 0.5);
      float dst = abs(st - si) * 0.4712;
      if (rr > 0.70 && rr < ((mod(si, 5.0) == 0.0) ? 0.85 : 0.78)) hp = max(hp, lineW(rr * dst, 0.014));
      hp = max(hp, lineW(rr - 0.69, 0.010) * 0.8 * mask);
      float dp = abs(ra - 0.6);
      if (rr > 0.50 && rr < 0.66 && rr * dp < 0.05 * (rr - 0.46) / 0.20) hp = max(hp, 1.0);
    }
  } else if (id == 3) {
    // COMPASS / RADAR
    hp = max(hp, lineW(rr - 0.30, 0.011) * 0.8);
    hp = max(hp, lineW(rr - 0.58, 0.011) * 0.8);
    hp = max(hp, lineW(rr - 0.80, 0.012));
    if (rr < 0.80) hp = max(hp, max(lineW(x, 0.010), lineW(y, 0.010)) * 0.7);
    float t10 = ra * 36.0 / 6.28318;
    float ft = t10 - floor(t10);  ft = min(ft, 1.0 - ft) * 6.28318 / 36.0;
    float ti = floor(t10 + 0.5);
    if (rr > 0.82 && rr < ((mod(ti, 9.0) == 0.0) ? 0.90 : 0.87)) hp = max(hp, lineW(rr * ft, 0.010));
    float a = abs(x), b = abs(y);
    float sd = pow(a, 0.6667) + pow(b, 0.6667) - pow(0.62, 0.6667);
    hn = max(hn, 1.0 - smooth01(-0.03, 0.02, sd));
    float xr = (x + y) * 0.7071, yr = (x - y) * 0.7071;
    float sd2 = pow(abs(xr), 0.6667) + pow(abs(yr), 0.6667) - pow(0.40, 0.6667);
    hp = max(hp, (1.0 - smooth01(-0.03, 0.02, sd2)) * 0.8 * (1.0 - hn));
  } else if (id == 4) {
    // MOON
    float n2 = fbm3(x * 1.6 + 5.0, y * 1.6 + 2.0, 0.5);
    hp = max(hp, smooth01(0.50, 0.56, n2) * 0.55 * mask);
    float gx = x * 3.4 + 7.0, gy = y * 3.4 + 3.0;
    float ix = floor(gx), iy = floor(gy);
    for (int j = -1; j <= 1; j++) {
      for (int i = -1; i <= 1; i++) {
        float cxi = ix + float(i), cyj = iy + float(j);
        float cx = cxi + hash3(vec3(cxi, cyj, 11.0)) * 0.7 + 0.15;
        float cy = cyj + hash3(vec3(cxi, cyj, 23.0)) * 0.7 + 0.15;
        float rad = 0.12 + 0.22 * hash3(vec3(cxi, cyj, 37.0));
        float dd = sqrt((gx - cx)*(gx - cx) + (gy - cy)*(gy - cy));
        hn = max(hn, lineW(dd - rad, 0.05) * 0.9 * mask);
        if (dd < rad * 0.9) hp = max(hp, 0.45 * mask);
      }
    }
  } else {
    // TOPOGRAPHIC MAP
    float n3 = fbm3(x * 1.3 + 2.0, y * 1.3 + 9.0, 0.3) * 11.0;
    float f3 = n3 - floor(n3);  f3 = min(f3, 1.0 - f3);
    float k3 = floor(n3);
    float w3 = (mod(k3, 5.0) == 0.0) ? 0.13 : 0.07;
    hp = max(hp, lineW(f3, w3) * mask);
  }
  return max(-1.0, min(1.0, hp - hn));
}

float ballPattern(int id, float bz, float by) {
  float s2 = 1.0 - bz*bz - by*by;
  if (s2 < 0.0) return 0.0;
  float bx = sqrt(s2);
  float ca = cos(bTY(id)), sa = sin(bTY(id));
  float x1 = bx * ca - bz * sa, z1 = bx * sa + bz * ca;
  float cb = cos(bTZ(id)), sb = sin(bTZ(id));
  float x2 = x1 * cb - by * sb, y2 = x1 * sb + by * cb;
  if (x2 < 0.0) return 0.0;
  return btnPattern(id, z1 * 1.1, y2 * 1.1);
}

// ===========================================================================
//  solid material shading  (no recursion: reports a child ray instead)
// ===========================================================================
vec3 qrotv(vec3 qv, float qw, vec3 v) { return v + 2.0 * cross(qv, cross(qv, v) + qw * v); }

// ===========================================================================
//  GHOST: pngmesh "Chrome" glass skin.  A port of mesh.frag's shadePoint() + blend logic.
//  The lookup tables of the CPU viewer are reproduced (n.h snapped to 1/128, roughness to 1/32): the clearcoat
//  lobe is GGX at roughness 0, and the 128-step table turns its pin-point peak into the ~5 degree white disc
//  that IS the pngmesh look.
// ===========================================================================
// ---- FREEZE / THAW: how frosted the glass is at world point p, 0 (clear) .. 1 (frosted).  A front moves from the lens end to the rear cap;
// its edge is torn by 3-D noise so it grows like ice, and uFzProg 0 / 1 are exactly clear / fully frosted whatever the noise says.
float fzHash(vec3 q) { return fract(sin(dot(q, vec3(12.9898, 78.233, 37.719))) * 43758.5453); }
float fzNoise(vec3 p) {
  vec3 i = floor(p), f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  float a = fzHash(i),                    b = fzHash(i + vec3(1.0, 0.0, 0.0));
  float c = fzHash(i + vec3(0.0, 1.0, 0.0)), d = fzHash(i + vec3(1.0, 1.0, 0.0));
  float e = fzHash(i + vec3(0.0, 0.0, 1.0)), g = fzHash(i + vec3(1.0, 0.0, 1.0));
  float h = fzHash(i + vec3(0.0, 1.0, 1.0)), k = fzHash(i + vec3(1.0, 1.0, 1.0));
  return mix(mix(mix(a, b, f.x), mix(c, d, f.x), f.y), mix(mix(e, g, f.x), mix(h, k, f.x), f.y), f.z);
}
float fzCover(vec3 p) {
  float lx = -uSPhi * p.x + uCPhi * p.z;
  float lz =  uCPhi * p.x + uSPhi * p.z;
  vec3  q  = vec3(lx, p.y, lz);
  float s  = clamp((3.9 - lx) / 6.7, 0.0, 1.0);                       // 0 at the lens end .. 1 at the rear cap
  float n  = 0.6 * fzNoise(q * 1.3) + 0.4 * fzNoise(q * 3.1 + 7.0);   // ice
  float field = clamp(0.62 * s + 0.12 * clamp(p.y / 6.0, 0.0, 1.0) + uFzRag * 0.55 * (n - 0.5) + 0.12, 0.0, 1.0);
  float w = 0.10 + 0.25 * uFzRag;
  float c = clamp((uFzProg * (1.0 + w) - field) / w, 0.0, 1.0);
  return c * c * (3.0 - 2.0 * c);
}

// ---- THERMAL: temperature 0 (cold) .. 1 (hot) to colour.  Ironbow (black, violet, red, orange, yellow, white) blended toward a rainbow by pal.
vec3 therRamp(float t, float pal) {
  t = clamp(t, 0.0, 1.0);
  vec3 a = (t < 0.2)  ? mix(vec3(0.0, 0.0, 0.06),  vec3(0.28, 0.0, 0.50), t / 0.2)
         : (t < 0.45) ? mix(vec3(0.28, 0.0, 0.50), vec3(0.80, 0.10, 0.25), (t - 0.2) / 0.25)
         : (t < 0.7)  ? mix(vec3(0.80, 0.10, 0.25), vec3(1.0, 0.55, 0.0),  (t - 0.45) / 0.25)
         : (t < 0.9)  ? mix(vec3(1.0, 0.55, 0.0),   vec3(1.0, 0.95, 0.3),  (t - 0.7) / 0.2)
         :              mix(vec3(1.0, 0.95, 0.3),   vec3(1.0),             (t - 0.9) / 0.1);
  vec3 b = clamp(vec3(1.5 - abs(4.0 * t - 3.0), 1.5 - abs(4.0 * t - 2.0), 1.5 - abs(4.0 * t - 1.0)), 0.0, 1.0);
  return mix(a, b, pal);
}

// ---- HEAT HAZE: a smooth moving bend field, ~[-1, 1] per axis, that drifts upward like rising hot air.  Same place + same time = same bend, so it is a
// clean ripple, not grain.
vec3 hzField(vec3 p) {
  vec3 q = p * uHzScale - vec3(0.0, uHzT, 0.35 * uHzT);
  vec3 n = vec3(fzNoise(q), fzNoise(q + 17.3), fzNoise(q + 41.7)) * 0.65
         + vec3(fzNoise(q * 2.3 + 5.1), fzNoise(q * 2.3 + 23.9), fzNoise(q * 2.3 + 61.3)) * 0.35;
  return n * 2.0 - 1.0;
}

// ---- ETCHED: where the design is (1) and where it is not (0).  Two bands (round the lens, over the CCD) and a pixel-font REC on the flip-out screen.
float etBit(float top, float bot, float col, float row) {                      // one pixel of a packed 5x7 glyph (rows 0-3 in top, 4-6 in bot, MSB = top left)
  float v  = (row < 3.5) ? top : bot;
  float nb = (row < 3.5) ? (3.0 - row) * 5.0 + (4.0 - col) : (6.0 - row) * 5.0 + (4.0 - col);
  float p2 = 1.0;
  for (int k = 0; k < 20; k++) { if (float(k) >= nb) break; p2 *= 2.0; }       // 2^nb by multiplication: exact, unlike pow/exp2
  return mod(floor(v / p2), 2.0);
}
float etRec(vec2 uv) {                                                          // uv in panel units; "REC" in a 0.13-unit pixel font
  float cell = 0.13;
  float gx = (uv.x - 0.9) / cell;
  float gy = 6.0 - floor((uv.y + 0.455) / cell);
  float letter = floor(gx / 6.0);
  float col = floor(gx) - letter * 6.0;                                         // 0..5; 5 is the gap between letters
  if (gx < 0.0 || letter > 2.5 || col > 4.5 || gy < -0.5 || gy > 6.5) return 0.0;
  if (letter < 0.5) return etBit(1001022.0, 21073.0, col, gy);                  // R
  if (letter < 1.5) return etBit(1032734.0, 16927.0, col, gy);                  // E
  return etBit(476688.0, 16942.0, col, gy);                                     // C
}
float etchWindows(vec3 p) {
  float lx = -uSPhi * p.x + uCPhi * p.z;
  float lz =  uCPhi * p.x + uSPhi * p.z;
  float w  = 0.15 + 0.35 * uEtWin;
  float W  = 1.0 - smoothstep(w, w + 0.03, abs(lx - 3.2));                      // a band round the lens end
  W = max(W, 1.0 - smoothstep(w, w + 0.03, abs(lx - 0.35)));                    // a band over the CCD
  vec3 pf = panelFrame(lx, p.y, lz);                                            // the flip-out screen: its own frame follows the swing
  if (abs(pf.x) < 0.25 && abs(pf.y) < 1.8 && pf.z > -0.15 && pf.z < 5.15)
    W = max(W, etRec(vec2(pf.z, pf.y)) * step(0.5, uEtMark));
  return W;
}
// ---- FOGGED WINDOW: how much fog is left at world point p: the fog amount, cleared near every wipe point, which fades back in as the point ages.
float fogCover(vec3 p) {
  vec3  q = vec3(-uSPhi * p.x + uCPhi * p.z, p.y, uCPhi * p.x + uSPhi * p.z);
  float wipe = 0.0;
  for (int k = 0; k < 48; k++) {
    float a = uFgT[k];
    if (a < 1.0) {
      float dd = length(q - uFgP[k]);
      wipe = max(wipe, (1.0 - smoothstep(uFgR * 0.55, uFgR, dd)) * (1.0 - a));
    }
  }
  return uFgAmt * (1.0 - wipe);
}
// how frosted the skin is at p, from the effects that decide it: Freeze / Thaw's front (if on) times the etched design (if on)
float frostCover(vec3 p) {
  float c = (uFzOn > 0.5) ? fzCover(p) : 1.0;
  if (uEtOn > 0.5) { float W = etchWindows(p); c *= mix(1.0 - W, W, uEtInv); }
  if (uFgOn > 0.5) c *= fogCover(p);
  return c;
}

float gqd(float x) { return floor(clamp01(x) * 128.0 + 0.5) / 128.0; }
float gqr(float r) { return floor(clamp01(r) * 32.0 + 0.5) / 32.0; }
float gf5(float x) { float q = 1.0 - gqd(x); float q2 = q * q; return q2 * q2 * q; }
float gf4(float x) { float q = 1.0 - gqd(x); float q2 = q * q; return q2 * q2; }
float ggxD(float ndoth, float rough) {
  float nh = gqd(ndoth), rq = gqr(rough);
  float al = max(rq * rq, 0.0025);
  float a2 = al * al;
  float den = nh * nh * (a2 - 1.0) + 1.0;
  return a2 / (3.14159265 * den * den + 1.0e-9);
}
float ggxG1(float ndx, float k) { return ndx / (ndx * (1.0 - k) + k + 1.0e-9); }
float gSpecL(vec3 n, vec3 V, vec3 L, float NdotV, float dL, float rough, float k, float G1v) {
  vec3 h = V + L;
  h = h / (length(h) + 1.0e-9);
  float nh = max(0.0, dot(n, h));
  float vh = max(0.0, dot(V, h));
  float F  = 0.04 + 0.96 * gf5(vh);
  return ggxD(nh, rough) * G1v * ggxG1(dL, k) * F / max(4.0 * NdotV * dL, 1.0e-4);
}
float gFinish(float x) {                           // Reinhard (exposure 1.35) then gamma, as the viewer's default
  x = max(x, 0.0) * 1.35;
  x = x / (1.0 + x);
  return pow(clamp01(x), 1.0 / 2.2);
}
vec3 gFinish3(vec3 c) { return vec3(gFinish(c.r), gFinish(c.g), gFinish(c.b)); }
vec3 hsbG(float hDeg, float sat, float val) {
  float hh = mod(mod(hDeg, 360.0) + 360.0, 360.0) / 60.0;
  float fl = floor(hh);
  float f = hh - fl;
  float p = val * (1.0 - sat), q = val * (1.0 - f * sat), t = val * (1.0 - (1.0 - f) * sat);
  if (fl < 0.5) return vec3(val, t, p);
  if (fl < 1.5) return vec3(q, val, p);
  if (fl < 2.5) return vec3(p, val, t);
  if (fl < 3.5) return vec3(p, q, val);
  if (fl < 4.5) return vec3(t, p, val);
  return vec3(val, p, q);
}
vec3 refractG(vec3 dd, vec3 n, float eta) {
  float dotNI = dot(dd, n);
  float k = 1.0 - eta * eta * (1.0 - dotNI * dotNI);
  if (k < 0.0) return reflect(dd, n);
  vec3 r = eta * dd - (eta * dotNI + sqrt(k)) * n;
  return r / (length(r) + 1.0e-9);
}

vec3  gChW1;    // AEROGEL: weight of the colour channel this sample scattered (3 for that channel, 0 for the others; 1 1 1 when not used)
vec3  gDpN, gDpRad;   // DROPLETS: the bead's tilted normal at this hit, and the vector from its centre to the hit (length 0..1 across the bead)
float gDpIn, gDpEdge;   //          1 inside a bead, and how far toward its edge (0 centre .. 1 edge)
vec3  gTint;    // STAINED GLASS: what the skin does to the light passing through it (white = nothing)
vec3  gGC;      // the skin's premultiplied colour
float gGA;      // the skin's coverage (how much of what is behind it it hides)
float gShB, gShS;                               // luminance of the glass skin's own veil / its specular, in this node's gLocal (not blurred by frost)
float gGB, gGS;                                  // the same, per skin, set by ghostShell

// ---- DROPLETS: a jittered lattice of beads, taken in the plane of the two axes the surface faces least (so flat faces and the cylinder both work).  Each bead is a spherical cap:
// its normal tilts away from the centre by asin(0.9 r/R), which is what catches the highlights and bends the reflections.  Sets gDpIn / gDpN / gDpRad / gDpEdge.
void dropletAt(vec3 p, vec3 nOut) {
  gDpIn = 0.0;  gDpN = nOut;  gDpRad = vec3(0.0);  gDpEdge = 1.0;
  float lx = -uSPhi * p.x + uCPhi * p.z, lz = uCPhi * p.x + uSPhi * p.z;
  vec3  nl = vec3(-uSPhi * nOut.x + uCPhi * nOut.z, nOut.y, uCPhi * nOut.x + uSPhi * nOut.z);
  vec3  an = abs(nl);
  vec2  uv; vec3 a1, a2; float axid;
  if (an.x >= an.y && an.x >= an.z) { uv = vec2(p.y, lz); axid = 1.0; a1 = vec3(0.0, 1.0, 0.0); a2 = vec3(0.0, 0.0, 1.0); }
  else if (an.y >= an.z)            { uv = vec2(lx, lz);  axid = 2.0; a1 = vec3(1.0, 0.0, 0.0); a2 = vec3(0.0, 0.0, 1.0); }
  else                              { uv = vec2(lx, p.y); axid = 3.0; a1 = vec3(1.0, 0.0, 0.0); a2 = vec3(0.0, 1.0, 0.0); }
  uv *= uDpScale;
  vec2  ic = floor(uv);
  float bestE = 1.0;  vec2 bestV = vec2(0.0);  float found = 0.0;
  for (int j = -1; j <= 1; j++) {
    for (int i = -1; i <= 1; i++) {
      vec2  c  = ic + vec2(float(i), float(j));
      vec3  hh = vec3(c, axid);
      if (amHash(hh) < uDpDens) {
        vec2  ctr = c + 0.5 + (vec2(amHash(hh + 17.3), amHash(hh + 41.9)) - 0.5) * 0.5;
        float R   = 0.28 + 0.52 * amHash(hh + 7.7);
        vec2  dv  = (uv - ctr) / R;
        float e   = length(dv);
        if (e < bestE) { bestE = e; bestV = dv; found = 1.0; }
      }
    }
  }
  if (found > 0.5) {
    vec3 rl = a1 * bestV.x + a2 * bestV.y;                                      // from the bead's centre, in local axes
    vec3 rw = vec3(-uSPhi * rl.x + uCPhi * rl.z, rl.y, uCPhi * rl.x + uSPhi * rl.z);
    float th = asin(clamp(0.9 * bestE, 0.0, 0.95));
    gDpN    = normalize(nOut * cos(th) + normalize(rw + 1.0e-5) * sin(th));
    gDpRad  = rw;
    gDpEdge = bestE;
    gDpIn   = 1.0;
  }
}

// nOut = outward surface normal.  entering = the ray is crossing the skin from outside (the viewer's
// front-facing pass); otherwise it is leaving (the viewer's faint back-facing "backdrop" pass).
void ghostShell(vec3 p, vec3 d, vec3 nOut, bool entering) {
  vec3  n     = nOut;
  gTint = vec3(1.0);
  gDpIn = 0.0;  gDpRad = vec3(0.0);  gDpEdge = 1.0;
  if (uDpOn > 0.5) { dropletAt(p, nOut); if (gDpIn > 0.5) n = gDpN; }                    // DROPLETS: inside a bead the skin is shaded with the bead's tilted normal
  float rough = uGRough, zTrans = uGTrans, zClear = uGClear, zMilk = uGMilk, zSat = uGSat, zVal = uGVal;
  float fz = 0.0;
  if (uFzOn > 0.5 || uEtOn > 0.5 || uFgOn > 0.5) {
    // the effect takes over the frost: clear glass where it has not arrived, pngmesh Frosted where it has.  (A look that is already
    // frosted is clear underneath, a look that is not keeps its own gloss underneath.)  Colours go pale where it is frosted.
    fz = frostCover(p);
    bool lookFrost = uGBlur > 0.001;
    rough  = mix(lookFrost ? 0.12 : uGRough, 0.55, fz);
    zTrans = mix(lookFrost ? 0.55 : uGTrans, 0.30, fz);
    zClear = mix(lookFrost ? 0.35 : uGClear, 0.10, fz);
    zMilk  = ((uEtOn > 0.5) ? 0.45 : ((uFgOn > 0.5) ? 0.34 : 0.22)) * fz;                      // etched glass reads WHITE against clear glass (blur alone shows nothing over a smooth background)
    zSat   = mix(uGSat, min(uGSat, 0.30), fz);
    zVal   = mix(uGVal, max(uGVal, 0.55), fz);
  }
  float NdotV = clamp01(-dot(n, d));
  float d1 = max(0.0, dot(n, uL1)), d2 = max(0.0, dot(n, uL2)), d3 = max(0.0, dot(n, uL3));

  float lx = -uSPhi * p.x + uCPhi * p.z;
  float lz =  uCPhi * p.x + uSPhi * p.z;
  if (uOpOn > 0.5) {                                                            // OPAL: pale and milky (a floor on coverage, so the flashes always have something to sit in)
    zMilk = max(zMilk, 0.10 + 0.25 * uOpMilk);
    zSat  = mix(zSat, min(zSat, 0.2), uOpMilk);
    zVal  = mix(zVal, max(zVal, 0.6), uOpMilk);
  }
  vec3  base = hsbG(degrees(atan(lz - 0.16, lx - 0.5)) * uGSpread + uGHue, zSat, zVal);   // rainbow sweep round the body
  vec4  stc = vec4(0.0);
  if (uStOn > 0.5) {                                                            // STAINED GLASS: the cell's own jewel colour replaces the sweep; the glass keeps a body so the colour shows
    stc  = stCell(p);
    base = stc.rgb * 0.55 + 0.02;
    zMilk = max(zMilk, 0.18);
  }
  if (uAgOn > 0.5) {                                                            // AEROGEL: a pale blue haze body, rough, with next to no clearcoat
    base  = vec3(0.50, 0.68, 1.0) * (0.45 + 0.9 * uAgGlow);
    zMilk = max(zMilk, 0.16 + 0.34 * uAgDens);
    rough = 0.55;  zClear = min(zClear, 0.10);
  }
  vec3  opal = vec3(0.0);
  if (uOpOn > 0.5) {                                                            // OPAL: play of colour
    vec3  q    = vec3(lx, p.y, lz) * uOpScale;
    float dom  = 0.6 * fzNoise(q) + 0.4 * fzNoise(q * 2.1 + 9.0);              // which patch of the opal this is
    float mask = smoothstep(0.42, 0.62, fzNoise(q * 1.6 + 3.3));               // flashes live in patches, not everywhere
    float ph   = dom * 5.0 + (1.0 - NdotV) * 2.6 + dot(d, vec3(0.7, 0.3, 0.6)) * 3.0;   // the angle terms are what make the colours move as you orbit
    vec3  pal  = 0.5 + 0.5 * cos(6.2831853 * (ph + vec3(0.0, 0.33, 0.67)));
    opal = pal * pal * mask * uOpAmt;
  }

  vec3 envR = env(reflect(d, n));
  vec3 envT = env(refractG(d, n, 1.0 / 1.5));
  if (uAgOn > 0.5) {                                                            // AEROGEL: what it reflects and scatters back is blue, whatever the look's sky is
    envR = mix(envR, vec3(0.55, 0.75, 1.0) * dot(envR, vec3(0.299, 0.587, 0.114)) * 1.25, 0.75);
    envT = mix(envT, vec3(0.55, 0.75, 1.0) * dot(envT, vec3(0.299, 0.587, 0.114)) * 1.25, 0.75);
  }

  vec3  V       = -d;
  float kDirect = (rough + 1.0) * (rough + 1.0) / 8.0;
  float G1v     = ggxG1(NdotV, kDirect);
  float s1 = gSpecL(n, V, uL1, NdotV, d1, rough, kDirect, G1v) * 1.00;
  float s2 = gSpecL(n, V, uL2, NdotV, d2, rough, kDirect, G1v) * 0.35;
  float s3 = gSpecL(n, V, uL3, NdotV, d3, rough, kDirect, G1v) * 0.55;
  vec3  h1 = normalize(V + uL1);
  float s1cc = ggxD(max(0.0, dot(n, h1)), 0.0) * zClear;                       // the clearcoat disc

  float rf  = 1.0 - rough * 0.4;
  float rfp = 1.0 - rough * 0.45;
  vec3 fr  = vec3(0.06 + 0.94 * gf5(NdotV + uGDisp), 0.06 + 0.94 * gf5(NdotV), 0.06 + 0.94 * gf5(NdotV - uGDisp)) * rf;
  vec3 frP = vec3(gf4(NdotV + uGDisp), gf4(NdotV), gf4(NdotV - uGDisp)) * rfp;

  vec3  trans   = (1.0 - fr) * zTrans;
  float ambient = 0.04 + 0.10 * rough;
  vec3  diff = base * (d1 * uL1C * 0.6 + d2 * uL2C * 0.55 + d3 * uL3C * 0.22) + base * ambient;
  vec3  spec = uL1C * (s1 + s1cc) + uL2C * s2 + uL3C * s3;

  vec3 body = diff * (1.0 - frP * 0.6) + envR * frP * 0.6;
  body = body * (1.0 - trans) + clamp(envT * (0.5 + base), 0.0, 1.0) * trans;
  body += base * (uGEmis * (0.55 + 0.45 * NdotV));
  if (uAgOn > 0.5) body += vec3(0.22, 0.45, 1.0) * uAgGlow * 1.1 * (1.0 - 0.4 * NdotV);   // AEROGEL: the blue light it scatters back to you
  body += opal * 2.2;                                                           // (the skin only shows a fraction of its body colour, hence the gain)
  float rim = pow(max(frP.g, 0.0), 1.5) * 0.65;                                 // the glowing edge
  body += (base * 2.2 + 0.15) * rim;

  if (uFzOn > 0.5) {                                                            // ice crystals glittering along the front
    float edge = fz * (1.0 - fz) * 4.0;
    spec += vec3(0.85, 0.93, 1.0) * step(0.985, fzHash(floor(p * 34.0))) * edge * 2.2;
  }
  if (uTherOn > 0.5) {                                                          // THERMAL: the glass is cool and colourless, its highlights lose their colour
    float lb = dot(body, vec3(0.299, 0.587, 0.114));
    body = mix(body, therRamp(0.03 + 0.34 * clamp(lb * 2.0, 0.0, 1.0), uTherPal), uTherGlass);
    float ls = dot(spec, vec3(0.299, 0.587, 0.114));
    spec = mix(spec, vec3(ls), uTherGlass * 0.7);
  }
  body = gFinish3(body);
  spec = gFinish3(spec);

  if (entering) {
    float ga = max(clamp(18.0 + fr.g * 200.0, 14.0, 225.0) / 255.0, zMilk);                 // mostly clear face-on, near-opaque at the edge
    float sb = dot(spec, vec3(0.299, 0.587, 0.114));
    float sa = (sb >= 0.01) ? clamp(sb * 340.0, 0.0, 255.0) / 255.0 : 0.0;
    gGC = body * ga * (1.0 - sa) + spec * sa;
    gGB = dot(body * ga * (1.0 - sa), vec3(0.299, 0.587, 0.114));  gGS = dot(spec * sa, vec3(0.299, 0.587, 0.114));
    gGA = 1.0 - (1.0 - ga) * (1.0 - sa);
  } else {
    float a = max(clamp(14.0 + NdotV * 36.0, 6.0, 55.0) / 255.0, zMilk * 0.5);
    vec3  c = clamp(vec3(body.r * 0.5 + 0.04, body.g * 0.7 + 0.06, body.b * 0.4 + 0.05), 0.0, 1.0);
    gGC = c * a;
    gGA = a;
    gGB = dot(c * a, vec3(0.299, 0.587, 0.114));  gGS = 0.0;
  }
  if (uStOn > 0.5) {                                                            // STAINED GLASS: lead lines are dark and opaque; the cell tints what is seen through it
    gGC = mix(gGC, vec3(0.012), stc.a);
    gGA = mix(gGA, 1.0, stc.a);
    gTint = entering ? mix(vec3(1.0), stc.rgb, 0.65) : vec3(1.0);
  }
  if (gDpIn > 0.5) {                                                            // DROPLETS: the bead's dark edge (light totally reflected inside it) and the thin bright line where the water edge catches the light
    gGC *= 1.0 - 0.45 * smoothstep(0.7, 1.0, gDpEdge);
    gGC += vec3(0.8, 0.9, 1.0) * 0.12 * smoothstep(0.85, 1.0, gDpEdge);
  }
  if (uWtOn > 0.5 && lx > -2.8 && lx < 3.5 && lz > -1.6 && lz < 1.9) {          // WATER: the waterline is a bright meniscus where the surface meets the glass, and the skin below it is wet
    float dyw = p.y - wtH(lx, lz);
    gGC += vec3(0.55, 0.85, 1.0) * uWtRim * exp(-dyw * dyw / uWtRimW) * (0.5 + 0.5 * NdotV);
    if (dyw < 0.0) gGC *= vec3(0.88, 1.0, 1.06);
  }
  if (uAgOn > 0.5) {
    gTint = entering ? vec3(1.0, 1.0 - 0.14 * uAgDens, 1.0 - 0.38 * uAgDens) : vec3(1.0);   // AEROGEL: what gets through has lost its blue: warm
    gGC += vec3(0.05, 0.14, 0.42) * uAgGlow * (0.4 + 0.6 * uAgDens) * (0.6 + 0.4 * (1.0 - NdotV));   // ... and the blue went somewhere: scattered back to you.  Added light, not coverage
  }
}

float gIGN(vec2 p) { return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715)))); }
float gSub, gNS;                                // live frost: which sub-sample of the pass this is / how many there are (0 / 1 otherwise)
float gTHit;                                     // distance the last traced ray travelled to its hit (floor / sky included)
float gKWat0, gKWat1;                           // WATER: child ray is in water (1) / in air (0) / not decided here (-1)
float gKIn1;                                     // child ray goes INSIDE the glass (1) / out into air (0) / not decided here (-1)
float gKF1;                                      // frost cone (tan of the half-angle) the child ray was sent out through
float gBlurR;                                    // this pixel's frost blur radius in screen pixels (written to alpha; display.glsl blurs by it)
// frosted: leave the skin in a cone round the straight-through direction.  Low-discrepancy (R3) points, rotated per pixel by
// interleaved gradient noise, so the accumulated samples fill the cone evenly instead of clumping.  While the picture moves the
// while the picture moves the scatter is OFF altogether (see ghostApply), so the sample index only matters at rest.
vec3 frost(vec3 d, vec3 p, int depth, float B) {
  float idx = uN * gNS + gSub + float(depth) * 37.0;
  vec3 o = vec3(gIGN(gPix), gIGN(gPix + 17.0), gIGN(gPix + 43.0));
  vec3 u = fract(o + idx * vec3(0.8191725134, 0.6710436067, 0.5497004779));
  float z = u.y * 2.0 - 1.0, ph = 6.2831853 * u.z, rr = pow(u.x, 0.3333333);
  float sz = sqrt(max(0.0, 1.0 - z * z));
  vec3 r = rr * vec3(sz * cos(ph), z, sz * sin(ph));
  return normalize(d + r * B);
}

// adds the skin's colour to gLocal (weighted by gw) and sends the ray on THROUGH the wall
void ghostApply(vec3 p, vec3 d, vec3 nGeo, float gw, int depth) {
  bool entering = dot(d, nGeo) < 0.0;
  ghostShell(p, d, nGeo, entering);
  gLocal += gw * gGC;
  gShB = gw * gGB;  gShS = gw * gGS;
  float wT = gw * (1.0 - gGA);
  if (depth + 1 <= MAXG) {
    gHas1 = true;
    gKO1 = p + nGeo * (entering ? -0.012 : 0.012);
    // Frost is a random scatter, which is grain at 1 sample per pixel.  So: while moving, and for the first sample after stopping,
    // the ray goes straight through (clean) and the cone is only RECORDED (gKF1) - radiance() turns it into a blur radius that
    // display.glsl applies.  From the second sample on, the real scatter accumulates and takes over.
    float B = (uFzOn > 0.5 || uEtOn > 0.5 || uFgOn > 0.5) ? ((uFgOn > 0.5 && uFzOn < 0.5 && uEtOn < 0.5) ? 0.08 : 0.12) * frostCover(p) : uGBlur;                  // the frost cone at this point (the freeze effect moves it)
    if (uAgOn > 0.5) B = max(B, 0.04 + 0.12 * uAgDens);
    gChW1 = vec3(1.0);
    bool scat = (B > 0.001 && (uLiveFrost > 0.5 || (uFrostRest > 0.5 && uMoving < 0.5 && uN > 0.5)));
    float Bc = B;
    if (scat && uAgOn > 0.5 && uAgK.x != uAgK.z) {                          // AEROGEL: this sample scatters ONE colour channel, blue through a wider cone than red
      // the channel CYCLES (R, G, B, R, ...) from a per-pixel starting point, so every three samples are exactly balanced; a random pick leaves colour noise
      float ci = mod(floor(gIGN(gPix + 7.0) * 3.0) + uN * gNS + gSub + float(depth), 3.0);
      vec3  oh = (ci < 0.5) ? vec3(1.0, 0.0, 0.0) : ((ci < 1.5) ? vec3(0.0, 1.0, 0.0) : vec3(0.0, 0.0, 1.0));
      Bc = B * dot(oh, uAgK);
      gChW1 = 3.0 * oh;                                                     // one channel of three carries 3x its weight, so the average is unchanged
    }
    gKD1 = scat ? frost(d, p, depth, Bc) : d;
    if (gDpIn > 0.5) gKD1 = normalize(gKD1 - gDpRad * uDpLens * 0.9);        // DROPLETS: a bead is a tiny convex lens: rays through it bend toward its axis, which turns the view behind it upside down
    if (uHzOn > 0.5) gKD1 = normalize(gKD1 + hzField(p) * uHzAmt);        // HEAT HAZE: bend the ray as it leaves this skin
    gKF1 = B * gw;
    gKWat1 = (uWtOn > 0.5) ? (entering ? wtAt(gKO1) : 0.0) : -1.0;       // WATER: a ray that enters the body below the surface is in the water at once; one that leaves is in air
    gKIn1 = entering ? 1.0 : 0.0;                                          // after an entering wall the ray is inside the glass (amber), after a leaving one it is in air
    if ((B > 0.001 || uHzOn > 0.5) && gw < 0.999) gKD1 = normalize(mix(d, gKD1, gw));
    gKW1 = vec3(wT) * gTint * gChW1;
  } else {
    gLocal += env(d) * wT * gTint;
  }
}

void shadeSolid(vec3 p, vec3 d, int depth) {
  solidSDF(p);
  int mat = gMat;
  float cutF = gCutF;
  int part = 0;                                  // 1 = LCD panel, 2 = viewfinder arm (both are paint, material 4)
  int mi = -1;                                   // which marble, if the hit is one
  if (mat == 14) { mat = 4; part = 1; } else if (mat == 15) { mat = 4; part = 2; }
  else if (mat >= 16 && mat < 22) { mi = mat - 16; mat = 12; }
  vec3 n = solidNormal(p);

  // CUTAWAY: this point is ON the cutting plane.  Flat section colour by what the cut passes through (the internals are tested on their own,
  // so the board, battery, ribbon and chips show as separate sections instead of one block), hatched like an engineering section.
  if (cutF > 0.5) {
    float cx = -uSPhi * p.x + uCPhi * p.z, cz = uCPhi * p.x + uSPhi * p.z;
    float di = (uGhost > 0.001) ? internalsLocal(cx, p.y, cz) : 1.0;
    int cm = (di < 0.0) ? gMatI : 1;
    vec3 sc = vec3(0.62, 0.82, 0.92);                                    // the glass body itself
    if      (cm == 22) sc = vec3(0.10, 0.62, 0.36);
    else if (cm == 23) sc = vec3(0.30, 0.30, 0.36);
    else if (cm == 24) sc = vec3(0.20, 0.36, 0.85);
    else if (cm == 25) sc = vec3(0.78, 0.80, 0.88);
    else if (cm == 26) sc = vec3(0.95, 0.60, 0.15);
    else if (cm == 27) sc = vec3(0.92, 0.32, 0.62);
    else if (cm == 28) sc = vec3(0.95, 0.78, 0.30);
    else if (cm == 29) sc = vec3(1.0);
    float hatch = step(0.5, fract((cx + p.y + cz) * 9.0));
    gLocal = sc * (0.80 + 0.20 * hatch) * (0.85 + 0.15 * max(dot(n, uL1), 0.0));
    gHas0 = false;
    return;
  }

  // GHOST: shells turn to glass; the parts inside (and the thin lens rings) stay solid
  vec3  nGeo = n;
  float gm = 0.0;
  if (uGhost > 0.001) {
    float ink = 0.0;
    if (mat >= 22 || mat == 12 || mat == 8) ink = 1.0;
    else if (mat == 5 || mat == 6 || mat == 9 || mat == 13) {
      float nlx = -uSPhi * n.x + uCPhi * n.z;          // flat faces of the rings point down the lens axis; cylinder walls do not
      ink = smooth01(0.45, 0.75, abs(nlx));
    }
    gm = uGhost * (1.0 - ink);
    if (gm > 0.999) {                                  // pure glass skin: none of the opaque shading is needed
      gLocal = vec3(0.0);
      ghostApply(p, d, nGeo, 1.0, depth);
      return;
    }
  }

  float lx = -uSPhi * p.x + uCPhi * p.z;
  float lz =  uCPhi * p.x + uSPhi * p.z;
  float ly = p.y;

  // material table
  vec3  alb = uBODYA;
  float ks = uBodyKS, shin = uBodyShin, refl = 0.15;
  vec3  tn = vec3(1.0);
  vec3  em = vec3(0.0);
  int   ballId = -1;
  if (mat == 2) {          // polished silver
    alb = uSILA; ks = 1.0; shin = 70.0; refl = uSilRefl;
    tn = uSILT;
    if (lz > 0.55 && abs(lx + 0.4) < 0.6 && abs(ly - 5.98) < 0.6) {
      float qx = lx + 0.4, qy = ly - 5.98;
      float rr0 = sqrt(qx*qx + qy*qy);
      float ang = atan(-qx, qy);
      if (ang > -1.66 && ang < 0.99) {
        float grv = 1.0 - smooth01(0.0, 0.040, abs(rr0 - 0.33));
        grv += 1.0 - smooth01(0.0, 0.030, abs(rr0 - 0.43));
        float kk = 1.0 - 0.92 * clamp01(grv);
        alb *= kk;
      }
      float e1 = abs(ang - 0.93), e2 = abs(ang + 1.60);
      if (rr0 > 0.27 && rr0 < 0.48 && (e1 < 0.05 || e2 < 0.05)) alb *= 0.25;
    }
    float a = lx;
    if (lz < 1.7 && lz > -1.7 && ly > 2.5) {
      float gr = 0.0;
      gr += 1.0 - smooth01(0.0, 0.035, abs(a - 0.55));
      gr += 1.0 - smooth01(0.0, 0.035, abs(a - 0.70));
      gr += 1.0 - smooth01(0.0, 0.035, abs(a - 3.45));
      gr += 1.0 - smooth01(0.0, 0.030, abs(a - 3.30));
      float k = 1.0 - 0.45 * clamp01(gr);
      alb *= k;
    }
  } else if (mat == 11) {  // marked ring of the focus wheel
    alb = vec3(0.78, 0.80, 0.92); ks = 1.0; shin = 70.0; refl = 0.45;
    tn = vec3(0.92, 0.95, 1.0);
    vec3 pk = panelFrame(lx, ly, lz);
    float kx = pk.x, ky = pk.y + 0.4;
    float kr2 = sqrt(kx*kx + ky*ky);
    float ka = atan(ky, kx) + uA2.x;  ka = ka - 6.2832 * floor((ka + 3.14159) / 6.2832);
    float tt = ka * 24.0 / 6.2832;
    tt = tt - floor(tt);
    float tick = 1.0 - smooth01(0.0, 0.12, abs(tt - 0.5));
    float tk2 = 0.0;
    if (kr2 > 0.33) tk2 = tick;
    float idx = ka;
    if (abs(idx - 1.5708) < 0.06 && kr2 > 0.31) tk2 = 1.0;
    float kk = 1.0 - 0.85 * clamp01(tk2);
    alb *= kk;
  } else if (mat == 3) {   // black rubber
    alb = vec3(0.03, 0.03, 0.04); ks = 0.18; shin = 12.0; refl = 0.04;
    vec3 pk3 = panelFrame(lx, ly, lz);
    float lzk = pk3.z + 1.66;
    if (lzk > 6.5) {
      float kx = pk3.x, ky = pk3.y + 0.4;
      float ang3 = atan(ky, kx) + uA2.x;  ang3 = ang3 - 6.2832 * floor((ang3 + 3.14159) / 6.2832);
      float r3 = sqrt(kx*kx + ky*ky);
      if (lzk > 7.0 && abs(ang3 - 1.5708) < 0.16 && r3 > 0.06 && r3 < 0.29) { alb = vec3(0.95, 0.95, 1.0); ks = 0.4; refl = 0.2; }
    }
  } else if (mat == 4) {   // blue-silver paint (panel, viewfinder)
    alb = uPANA; ks = 1.0; shin = 90.0; refl = 0.38;
    tn = uPANT;
    vec3 pq = vec3(lx, ly, lz);                  // the point in the part's own frame (= open pose for the panel)
    if (part == 1) { vec3 pf = panelFrame(lx, ly, lz); pq = vec3(3.55 + pf.x, 2.3 + pf.y, 1.66 + pf.z); }
    if (uPanelFin == 1) {          // brushed metal
      float st  = vnoise3(pq.y * 160.0, pq.z * 1.2, 3.3);
      float st2 = vnoise3(pq.y * 55.0,  pq.z * 0.6, 1.1);
      float kbr = 0.78 + 0.34 * st + 0.14 * st2;
      alb *= kbr;
      refl = 0.22; ks = 0.55; shin = 45.0;
      float e2 = 0.004;
      float dn = vnoise3((pq.y + e2) * 160.0, pq.z * 1.2, 3.3) - vnoise3((pq.y - e2) * 160.0, pq.z * 1.2, 3.3);
      n.y += 0.0004 * dn / (2.0 * e2);
      n = n / sqrt(dot(n, n));
    } else if (uPanelFin == 2) {   // pearl
      refl = 0.55;
    }
    // laser-etched stadium emblem (follows the panel through swing and roll)
    if (part == 1 && pq.x > 3.6 && pq.z > 3.5 && pq.z < 6.7 && pq.y > 0.6 && pq.y < 2.0) {
      vec3 nloc = vec3(-uSPhi * n.x + uCPhi * n.z, n.y, uCPhi * n.x + uSPhi * n.z);
      vec3 np = panelDir(nloc);
      if (np.x > 0.9) {
        float g0 = engrave(pq.z, pq.y);
        float e = 0.0035;
        float gu = engrave(pq.z + e, pq.y) - engrave(pq.z - e, pq.y);
        float gv = engrave(pq.z, pq.y + e) - engrave(pq.z, pq.y - e);
        float kb = 0.0075 / (2.0 * e);
        vec3 dl = panelDirInv(vec3(0.0, kb * gv, kb * gu));
        n += dl.x * vec3(-uSPhi, 0.0, uCPhi) + vec3(0.0, dl.y, 0.0) + dl.z * vec3(uCPhi, 0.0, uSPhi);
        n = n / sqrt(dot(n, n));
        vec3 ec = uENGC;
        if (uFillOn == 1) ec = uENGF;
        alb = mix(alb, ec, g0 * 0.85);
        ks = ks * (1.0 + g0); shin = mix(shin, 140.0, g0);
        refl = mix(refl, max(refl, 0.55), g0);
        if (uGlowOn == 1 && uFillOn == 1) em += g0 * ec * 0.25;
      }
    }
  } else if (mat == 5) {   // dark lens interior
    alb = vec3(0.015, 0.015, 0.025); ks = 0.7; shin = 30.0; refl = 0.40;
    tn = vec3(0.55, 0.35, 1.0);
  } else if (mat == 6) {   // violet metal rings
    alb = uACC6; ks = 1.0; shin = 50.0; refl = 0.65;
    tn = vec3(0.75, 0.45, 1.0);
  } else if (mat == 13) {  // dark chrome bezel ring
    alb = vec3(0.07, 0.08, 0.12); ks = 1.3; shin = 140.0; refl = 0.50;
    tn = vec3(0.45, 0.48, 0.62);
  } else if (mat == 12) {  // liquid-black push buttons
    alb = vec3(0.003, 0.003, 0.005); ks = 2.6; shin = 500.0; refl = 0.70;
    tn = vec3(0.20, 0.22, 0.30);
    int bi = 0;
    float bd = 1.0e9;
    for (int i = 0; i < 6; i++) {
      float ez = lz - btnZ(i), ey = ly - btnY(i);
      float ed = ez*ez + ey*ey;
      if (ed < bd) { bd = ed; bi = i; }
    }
    if (mi >= 0) bi = mi;
    ballId = bi;
    if (uBallMode == 1) {
      if (bi == 0)      { alb = vec3(0.01, 0.03, 0.14); refl = 0.72; tn = vec3(0.40, 0.68, 1.00); }
      else if (bi == 1) { alb = vec3(0.02, 0.02, 0.025); refl = 0.96; ks = 2.2; tn = vec3(0.95, 0.97, 1.00); }
      else if (bi == 2) { alb = vec3(0.30, 0.10, 0.03); refl = 0.82; tn = vec3(1.00, 0.58, 0.22); }
      else if (bi == 3) { refl = 0.78; }
      else if (bi == 5) { alb = vec3(0.10, 0.04, 0.22); refl = 0.62; tn = vec3(0.72, 0.50, 1.00); }
    }
    // the point on the marble in the marble's own frame (the identity while it sits in its socket)
    vec3 mc = vec3(0.0), mqv = vec3(0.0); float mqw = 1.0;
    for (int i = 0; i < 6; i++) { if (i == mi) { mc = uMB[i]; mqv = uMQv[i]; mqw = uMQw[i]; } }
    vec3 uo = qrotv(-mqv, mqw, (vec3(lx, ly, lz) - mc) / 0.27);
    float bz0 = uo.z, by0 = uo.y;
    if (uo.x > 0.2236) {
      float h0 = ballPattern(bi, bz0, by0);
      float e = 0.012;
      float gu = ballPattern(bi, bz0 + e, by0) - ballPattern(bi, bz0 - e, by0);
      float gv = ballPattern(bi, bz0, by0 + e) - ballPattern(bi, bz0, by0 - e);
      float kb = 0.011 / (2.0 * e * 0.27);
      vec3 dl = qrotv(mqv, mqw, vec3(0.0, kb * gv, kb * gu));      // the bump direction, back out of the marble's frame
      n += dl.x * vec3(-uSPhi, 0.0, uCPhi) + vec3(0.0, dl.y, 0.0) + dl.z * vec3(uCPhi, 0.0, uSPhi);
      n = n / sqrt(dot(n, n));
      float et = h0 > 0.0 ? h0 : 0.0;
      float ga = max(float(uGlowOn), uA2.y);
      if (ga > 0.002) {
        alb = mix(alb, vec3(0.30, 0.30, 0.35), et * min(ga, 1.0));
        em += et * glowCol(bi) * 0.85 * ga;
      } else {
        alb = mix(alb, vec3(0.85, 0.88, 0.98), et);
      }
      refl = mix(refl, 0.12, et);
      ks = mix(ks, 1.2, et);  shin = mix(shin, 60.0, et);
    }
  } else if (mat == 10) {  // lighter floor of the LCD cavity
    alb = vec3(0.34, 0.35, 0.47); ks = 0.7; shin = 40.0; refl = 0.22;
  } else if (mat == 9) {   // anodised violet-blue rings
    alb = uACC9; ks = 1.2; shin = 100.0; refl = 0.80;
  } else if (mat == 8) {   // coated sensor disc
    alb = vec3(0.06, 0.03, 0.14); ks = 1.0; shin = 80.0; refl = 0.85;
    tn = vec3(0.55, 0.30, 1.0);
  } else if (mat == 22) {  // GHOST internals: circuit board with gold traces
    alb = vec3(0.03, 0.34, 0.17); ks = 0.9; shin = 70.0; refl = 0.22; tn = vec3(0.6, 1.0, 0.8);
    if (n.y > 0.5) {
      float t1 = (1.0 - smooth01(0.0, 0.035, abs(fract(lx * 6.0) - 0.5))) * step(0.55, fract(lz * 2.3 + 0.2));
      float t2 = (1.0 - smooth01(0.0, 0.035, abs(fract(lz * 6.0) - 0.5))) * step(0.55, fract(lx * 1.9 + 0.4));
      alb = mix(alb, vec3(0.80, 0.58, 0.16), 0.65 * max(t1, t2));
    }
  } else if (mat == 23) {  // chips
    alb = vec3(0.015, 0.015, 0.02); ks = 1.6; shin = 120.0; refl = 0.30; tn = vec3(0.8, 0.85, 1.0);
  } else if (mat == 24) {  // battery pack, with a neon seam
    alb = vec3(0.05, 0.08, 0.16); ks = 1.4; shin = 100.0; refl = 0.42; tn = vec3(0.55, 0.70, 1.0);
    em += uL3C * (1.0 - smooth01(0.0, 0.035, abs(ly - 1.90))) * 0.55;
  } else if (mat == 25) {  // head drum and spools: polished steel
    alb = vec3(0.62, 0.64, 0.70); ks = 1.3; shin = 90.0; refl = 0.62; tn = vec3(0.90, 0.93, 1.0);
  } else if (mat == 26) {  // flex ribbon: amber polyimide
    alb = vec3(0.80, 0.42, 0.06); ks = 0.7; shin = 50.0; refl = 0.18; tn = vec3(1.0, 0.75, 0.40);
  } else if (mat == 27) {  // LCD module: dark glass lit from inside by the hue sweep
    alb = vec3(0.01, 0.012, 0.02); ks = 1.0; shin = 80.0; refl = 0.30;
    vec3 pfm = panelFrame(lx, ly, lz);
    em += hsbG(pfm.z * 38.0 + pfm.y * 22.0 + uGHue, 0.75, 0.50) * 0.55;
  } else if (mat == 29) {  // AMBER bubble: a pearl of trapped air
    alb = vec3(1.0, 0.93, 0.78); ks = 2.0; shin = 220.0; refl = 0.55; tn = vec3(1.0, 0.95, 0.85);
    em += uAmCol * 0.10;
  } else if (mat == 28) {  // connector and capacitors: gold
    alb = vec3(0.80, 0.62, 0.18); ks = 1.4; shin = 110.0; refl = 0.70; tn = vec3(1.0, 0.82, 0.45);
  }
  // else: body plastic (defaults)

  // light visibility
  vec3 sp0 = p + n * 0.01;
  float s1 = 1.0, s2 = 1.0, ao = 1.0;
  if (uGhost < 0.999) {                              // GHOST: inside a glass skin nothing is shadowed by the skin
    s1 = softShadow(sp0, uL1);
    s2 = softShadow(sp0, uL2);
    ao = aoSolid(p, n);
    if (uGhost > 0.001) { s1 = mix(s1, 1.0, uGhost); s2 = mix(s2, 1.0, uGhost); ao = mix(ao, 1.0, uGhost); }
  }

  float n1 = max(dot(n, uL1), 0.0);
  float n2 = max(dot(n, uL2), 0.0);

  // ambient: pink studio from above, warm bounce from the floor
  float up = 0.5 + 0.5 * n.y;
  vec3 amb = vec3(mix(0.40, 0.62, up), mix(0.22, 0.38, up), mix(0.36, 0.58, up));

  vec3 dif = alb * (uL1C * (s1 * n1 * 1.45) + uL2C * (s2 * n2 * 1.25) + amb * (0.55 * ao));

  // blinn specular
  vec3 hv = uL1 - d;
  float sp1 = pow(max(dot(n, hv) / sqrt(dot(hv, hv)), 0.0), shin) * ks * s1;
  hv = uL2 - d;
  float sp2 = pow(max(dot(n, hv) / sqrt(dot(hv, hv)), 0.0), shin) * ks * s2;
  vec3 spc = sp1 * uL1C + sp2 * uL2C + vec3((sp1 + sp2) * 0.35);

  // reflection
  float cosv = clamp01(-dot(d, n));
  float fr = pow(1.0 - cosv, 5.0);
  float F = refl + (1.0 - refl) * fr;
  if (mat == 1) F = uBodyF0 + (1.0 - uBodyF0) * fr;
  else if (mat == 3) F = 0.04 + 0.96 * fr;
  vec3 rd = d + 2.0 * cosv * n;

  if (mat == 5 || mat == 6 || mat == 8 || mat == 9) {   // thin-film coating glints
    float ph = cosv * 2.2 + lx * 0.35 + uIriShift;
    tn.r = 0.62 + 0.38 * cos(6.2832 * (ph + 0.00));
    tn.g = 0.40 + 0.60 * cos(6.2832 * (ph + 0.52));
    tn.b = 0.90 + 0.10 * cos(6.2832 * (ph + 0.25));
    if (tn.g < 0.0) tn.g = 0.0;
    if (tn.r < 0.0) tn.r = 0.0;
  } else if (mat == 4 && uPanelFin == 2) {            // pearl sheen
    float ph = cosv * 1.6 + lz * 0.12 + uIriShift * 0.8;
    tn.r = 0.86 + 0.14 * cos(6.2832 * ph);
    tn.g = 0.86 + 0.14 * cos(6.2832 * (ph + 0.33));
    tn.b = 0.90 + 0.10 * cos(6.2832 * (ph + 0.66));
  } else if (mat == 12 && uBallMode == 1 && ballId == 3) {   // oil-slick iridescence
    float ph = cosv * 2.8 + lz * 0.4 + uIriShift;
    tn.r = 0.55 + 0.45 * cos(6.2832 * ph);
    tn.g = 0.55 + 0.45 * cos(6.2832 * (ph + 0.33));
    tn.b = 0.55 + 0.45 * cos(6.2832 * (ph + 0.66));
  }
  float occ = mix(0.35, 1.0, ao);
  vec3 wRefl = tn * (F * occ);               // weight of the reflected colour

  gLocal = dif * (1.0 - F) + spc + em;
  if (depth < 3 && F > 0.06) {
    gHas0 = true;
    gKO0 = p + n * 0.012;  gKD0 = rd;  gKW0 = wRefl;
  } else {
    gLocal += env(rd) * wRefl;
  }

  // WATER: a part under the surface is lit through it: caustics, and a faint blue-green cast
  if (uWtOn > 0.5 && gm < 0.5 && uWtCaust > 0.001 && wtAt(p) > 0.5) {
    float lxw = -uSPhi * p.x + uCPhi * p.z, lzw = uCPhi * p.x + uSPhi * p.z;
    float C = wtCaustic(uL1, lxw, p.y, lzw);
    gLocal *= mix(1.0, C, clamp(uWtCaust, 0.0, 1.0)) * vec3(0.88, 1.0, 1.06);
  }

  // THERMAL: the parts inside are false-coloured by temperature (a thermal camera sees heat, not shading): chips hottest, then the sensor, LCD, drum,
  // board, battery; the flex, rings and marbles stay cool.  Replaces the lit colour and the reflections.
  if (uTherOn > 0.5 && gm < 0.5) {
    float tq = fzNoise(vec3(lx, ly, lz) * 2.2);
    float T = 0.40;
    if      (mat == 23) T = 0.88 + 0.10 * tq;
    else if (mat == 22) T = 0.50 + 0.32 * tq;
    else if (mat == 24) T = 0.50 + 0.20 * clamp((ly - 1.3) / 1.2, 0.0, 1.0);
    else if (mat == 25) T = 0.66 + 0.12 * tq;
    else if (mat == 26) T = 0.28 + 0.28 * clamp((ly - 1.0) / 3.2, 0.0, 1.0);
    else if (mat == 27) T = 0.58 + 0.20 * tq;
    else if (mat == 28) T = 0.45;
    else if (mat == 29) T = 0.05;
    else if (mat == 8)  T = 0.92;
    else if (mat == 12) T = 0.22;
    else if (mat == 5 || mat == 6 || mat == 9 || mat == 13) T = 0.30;
    T = clamp((T - 0.5) * uTherGain + 0.5, 0.0, 1.0);
    gLocal = therRamp(T, uTherPal) * (0.78 + 0.22 * max(dot(n, uL1), 0.0));
    gHas0 = false;
  }

  // GHOST: partly glass (the look is blending in or out): opaque result * (1-gm) + glass skin * gm
  if (gm > 0.001) {
    gLocal *= (1.0 - gm);
    if (gHas0) gKW0 *= (1.0 - gm);
    ghostApply(p, d, nGeo, gm, depth);
  }
}

// ===========================================================================
//  glass: fresnel + reflection + refraction marched through the glass
// ===========================================================================
void shadeGlass(vec3 p, vec3 d, int depth) {
  vec3 n = glassNormal(p);
  float cosi = -dot(d, n);
  if (cosi < 0.0) { n = -n; cosi = -cosi; }
  cosi = clamp01(cosi);
  float F = 0.04 + 0.96 * pow(1.0 - cosi, 5.0);

  // reflection with a thin-film coating tint
  vec3 rd = d + 2.0 * cosi * n;
  float ph = cosi * 2.6 + uIriShift;
  vec3 cc = vec3(0.62 + 0.38 * cos(6.2832 * (ph + 0.05)),
                 0.50 + 0.50 * cos(6.2832 * (ph + 0.55)),
                 0.88 + 0.12 * cos(6.2832 * (ph + 0.30)));
  float refK = F + 0.06;
  vec3 wRefl = cc * refK;

  gLocal = vec3(0.0);
  if (depth < 3) {
    gHas0 = true;
    gKO0 = p + n * 0.004;  gKD0 = rd;  gKW0 = wRefl;
  } else {
    gLocal += env(rd) * wRefl;
  }

  // refraction (ior 1.5)
  float eta = 1.0 / 1.5;
  float k = 1.0 - eta * eta * (1.0 - cosi * cosi);
  vec3 r = eta * d + (eta * cosi - sqrt(max(k, 0.0))) * n;
  r = r / sqrt(dot(r, r));

  vec3 q = p - n * 0.004;
  vec3 tdir = vec3(0.0);
  bool exited = false;
  for (int bounce = 0; bounce < 6; bounce++) {
    if (exited) break;
    float t = 0.0;
    for (int j = 0; j < 400; j++) {
      float g = glassSDF(q + r * t);
      if (g > -0.0005) break;
      t += max(-g, 0.002);
      if (t > 12.0) break;
    }
    q += r * t;
    vec3 o = glassNormal(q);                     // outward normal
    float ci = dot(o, r);
    if (ci < 0.0) { o = -o; ci = -ci; }
    float kk = 1.0 - 2.25 * (1.0 - ci * ci);
    if (kk < 0.0) {                              // total internal reflection
      r -= 2.0 * ci * o;
      q -= o * 0.004;
    } else {
      float sk = sqrt(kk);
      vec3 tv = 1.5 * r - (1.5 * ci - sk) * o;
      tdir = tv / sqrt(dot(tv, tv));
      exited = true;
    }
  }

  float tk = 1.0 - F;
  vec3 wTrans = tk * uGLT;
  if (exited) {
    if (depth + 1 <= MAXD) {
      gHas1 = true;
      gKO1 = q + tdir * 0.004;  gKD1 = tdir;  gKW1 = wTrans;
    } else {
      gLocal += env(tdir) * wTrans;
    }
  } else {
    gLocal += vec3(0.02, 0.02, 0.04) * wTrans;
  }
}

// ===========================================================================
//  one ray segment: find the hit and shade it (children go to the stack)
// ===========================================================================
// WATER SURFACE: Fresnel reflection + refraction (index 1.33) with total internal reflection from below, foam on steep crests, a glint of the key light.
// The two child rays carry which medium they are in, so radiance() can absorb light by the distance travelled in water.
void shadeWater(vec3 p, vec3 d, int depth) {
  float lx = -uSPhi * p.x + uCPhi * p.z;
  float lz =  uCPhi * p.x + uSPhi * p.z;
  float e  = 0.05;
  float hx = (wtH(lx + e, lz) - wtH(lx - e, lz)) / (2.0 * e);
  float hz = (wtH(lx, lz + e) - wtH(lx, lz - e)) / (2.0 * e);
  vec3  nl = normalize(vec3(-hx, 1.0, -hz));
  vec3  n  = vec3(-uSPhi * nl.x + uCPhi * nl.z, nl.y, uCPhi * nl.x + uSPhi * nl.z);
  bool  fromAbove = dot(d, n) < 0.0;
  vec3  nf   = fromAbove ? n : -n;
  float eta  = fromAbove ? (1.0 / 1.33) : 1.33;
  float cosi = clamp01(-dot(d, nf));
  float kk   = 1.0 - eta * eta * (1.0 - cosi * cosi);
  float F;
  if (kk < 0.0) F = 1.0;                                                        // total internal reflection
  else { float cx = fromAbove ? cosi : sqrt(kk); F = 0.0201 + 0.9799 * pow(1.0 - cx, 5.0); }
  float foam = smoothstep(0.55, 1.05, sqrt(hx * hx + hz * hz));
  vec3  rr   = reflect(d, nf);
  gLocal  = vec3(0.92, 0.97, 1.0) * foam * 0.45;                                // foam on the steep crests
  gLocal += uL1C * pow(max(dot(rr, uL1), 0.0), 240.0) * 1.6 * (fromAbove ? 1.0 : 0.3);   // the glint of the key light
  float keep = 1.0 - 0.55 * foam;
  if (depth + 1 <= MAXG) {
    gHas0 = true;  gKO0 = p + nf * 0.012;  gKD0 = rr;  gKW0 = vec3(F * keep);
    gKWat0 = fromAbove ? 0.0 : 1.0;                                             // the reflection stays on the side the ray came from
    if (kk >= 0.0) {
      gHas1 = true;  gKO1 = p - nf * 0.012;  gKD1 = refractG(d, nf, eta);  gKW1 = vec3((1.0 - F) * keep);
      gKWat1 = fromAbove ? 1.0 : 0.0;
    }
  } else {
    gLocal += env(rr) * F * keep;
  }
}

// ---- FOG BOX: the haze a ray meets along the part of its path (o, d, up to tEnd) that is inside the box.  Steps through it gathering the light the haze scatters toward you
// (ambient, the key light, and the beam: a cone from the sensor out through the lens) while thinning what lies behind.  Sets gFbL (light to add) and gFbTr (what is left of what is behind).
vec3 gFbL, gFbTr;
void fogSegment(vec3 o, vec3 d, float tEnd) {
  gFbL = vec3(0.0);  gFbTr = vec3(1.0);
  vec3 ol = vec3(-uSPhi * o.x + uCPhi * o.z, o.y, uCPhi * o.x + uSPhi * o.z);
  vec3 dl = vec3(-uSPhi * d.x + uCPhi * d.z, d.y, uCPhi * d.x + uSPhi * d.z);
  vec3 bmin = vec3(-2.8, 0.0, -1.7), bmax = vec3(4.6 + 6.0 * uFbReach, 5.9, 1.7);
  vec3 ds3 = vec3(abs(dl.x) < 1.0e-5 ? 1.0e-5 : dl.x, abs(dl.y) < 1.0e-5 ? 1.0e-5 : dl.y, abs(dl.z) < 1.0e-5 ? 1.0e-5 : dl.z);
  vec3 ta = (bmin - ol) / ds3, tb = (bmax - ol) / ds3;
  vec3 tmn = min(ta, tb), tmx = max(ta, tb);
  float t0 = max(max(tmn.x, max(tmn.y, tmn.z)), 0.0);
  float t1 = min(min(tmx.x, min(tmx.y, tmx.z)), tEnd);
  if (t1 <= t0) return;
  float ds  = (t1 - t0) / 12.0;
  float jit = fract(gIGN(gPix + 5.0) + uN * 0.6180339887);                       // a per-pixel start, shifted every sample: the banding averages away
  vec3  Tr = vec3(1.0), L = vec3(0.0);
  for (int k = 0; k < 12; k++) {
    vec3  pl = ol + dl * (t0 + (float(k) + jit) * ds);
    vec3  e  = min(pl - bmin, bmax - pl);
    float rho = uFbDens * smoothstep(0.0, 1.8, min(e.x, min(e.y, e.z))) * (0.45 + 1.0 * fzNoise(pl * 0.7 + 3.3));   // soft-edged, with wisps
    vec3  S  = vec3(0.30, 0.40, 0.55) * 0.35 + uL1C * 0.10;                      // the haze's own glow: ambient + the key light
    vec3  q  = vec3(pl.x - 1.35, pl.y - 4.2, pl.z);                              // the beam: from the sensor, forward down the lens axis
    if (q.x > 0.0) {
      float rc = 0.25 + q.x * 0.24;
      float ang = atan(q.z, q.y);
      float shaft = 0.65 + 0.7 * fzNoise(vec3(ang * 2.2 + 5.0, q.x * 0.35, 1.7));                                        // soft radial shafts in the beam
      S += vec3(1.0, 0.93, 0.80) * ((1.0 - smoothstep(rc * 0.30, rc, length(q.yz))) * exp(-q.x * 0.12) * shaft * uFbBeam * 0.8);
    }
    float ext = exp(-rho * 0.9 * ds);
    L  += Tr * S * (1.0 - ext);
    Tr *= ext;
  }
  gFbL = L;  gFbTr = Tr;
}

void traceRay(vec3 o, vec3 d, int depth) {
  gLocal = vec3(0.0);
  gHas0 = false;  gHas1 = false;  gKF1 = 0.0;  gKIn1 = -1.0;  gKWat0 = -1.0;  gKWat1 = -1.0;  gShB = 0.0;  gShS = 0.0;

  float tFloor = 1.0e20;
  if (d.y < -1.0e-5) tFloor = -o.y / d.y;

  float tHit = -1.0;
  int hitType = 0;

  vec3  c  = o - uBC;
  float bq = dot(c, d);
  float cc = dot(c, c) - uBR * uBR;
  float disc = bq * bq - cc;
  if (disc > 0.0) {
    float s = sqrt(disc);
    float t0 = -bq - s, t1 = -bq + s;
    if (t1 > 0.0) {
      float t = max(t0, 0.0);
      float tEnd = min(t1, tFloor);
      for (int i = 0; i < 300; i++) {
        if (!(t < tEnd)) break;
        vec3 pp = o + d * t;
        gStepBox = 1.0;
        float ds = solidSDF(pp);
        gStepBox = 0.0;
        if (uGhost > 0.001) ds = abs(ds);              // GHOST: surfaces are skins; find the next one from inside as well
        float dg = glassSDF(pp);
        float dw = 1.0e9;                              // WATER: the surface exists only inside the body (gShellD was just set by solidSDF)
        if (uWtOn > 0.5 && gShellD < 0.0) {
          float wlx = -uSPhi * pp.x + uCPhi * pp.z, wlz = uCPhi * pp.x + uSPhi * pp.z;
          if (wlx > -2.55 && wlx < 3.35 && wlz > -1.45 && wlz < 1.45) dw = abs(pp.y - wtH(wlx, wlz)) * 0.6;
        }
        float dm = min(min(ds, dg), dw);
        if (dm < 0.0003 * (1.0 + t * 0.03)) { hitType = (dw < ds && dw < dg) ? 3 : ((dg < ds) ? 2 : 1); tHit = t; break; }
        t += dm * 0.95;
      }
    }
  }

  gTHit = (hitType != 0) ? tHit : ((tFloor < 1.0e19) ? tFloor : 40.0);
  if (hitType == 1)      shadeSolid(o + d * tHit, d, depth);
  else if (hitType == 2) shadeGlass(o + d * tHit, d, depth);
  else if (hitType == 3) shadeWater(o + d * tHit, d, depth);
  else if (tFloor < 1.0e19) gLocal = shadeFloor(o.x + d.x * tFloor, o.z + d.z * tFloor);
  else                   gLocal = env(d);
}

// ===========================================================================
//  the "recursion" - explicit stack of pending rays with per-channel weights
// ===========================================================================
const int STK      = 12;
const int MAXNODES = 64;

vec3 radiance(vec3 ro, vec3 rd) {
  vec3 total = vec3(0.0);
  vec3 stO[STK];
  vec3 stD[STK];
  vec3 stW[STK];
  int  stN[STK];
  float stIn[STK];                               // amber: 1 while the ray is travelling inside the glass
  float stWt[STK];                               // water: 1 while the ray is travelling in water
  float stV[STK];                                // frost: squared lateral blur (world units) already built up where this ray starts
  float stA[STK];                                //        squared cone angle it is travelling in
  int  sp = 1;
  stO[0] = ro;  stD[0] = rd;  stW[0] = vec3(1.0);  stN[0] = 0;  stV[0] = 0.0;  stA[0] = 0.0;  stIn[0] = 0.0;  stWt[0] = 0.0;
  float blSum = 0.0, lumSum = 0.0;                // frost blur radius, averaged over the CONTENT seen through the frost

  for (int it = 0; it < MAXNODES; it++) {
    if (sp <= 0) break;
    sp -= 1;
    vec3 o = stO[sp];
    vec3 d = stD[sp];
    vec3 w = stW[sp];
    int  dep = stN[sp];
    float nV = stV[sp], nA = stA[sp], nIn = stIn[sp], nWt = stWt[sp];

    traceRay(o, d, dep);
    if (uAmOn > 0.5 && nIn > 0.5) w *= pow(uAmCol, vec3(uAmDens * gTHit));     // AMBER: the resin tints whatever this ray saw, and its branches, by the distance it travelled inside
    if (uWtOn > 0.5 && nWt > 0.5) {                                          // WATER: light is absorbed by the distance it travels in water (red first, so deep water goes blue-green) ...
      vec3 att = exp(-vec3(0.55, 0.20, 0.09) * gTHit);
      total += w * (vec3(1.0) - att) * vec3(0.16, 0.44, 0.56);               // ... and the water scatters some light toward you along the way: a teal glow that grows with depth
      w *= att;
    }
    if (uFbOn > 0.5) { fogSegment(o, d, gTHit); total += w * gFbL; w *= gFbTr; }   // FOG BOX: the haze this ray passed through on its way to what it hit
    total += w * gLocal;
    {
      // split the node's light into: the glass skin's pale veil (smooth, ignored), its specular highlights (stay sharp), and the
      // content seen through the frost (gets blurred by the radius the cone has built up by the time it lands)
      float wl   = dot(w, vec3(0.299, 0.587, 0.114));
      float nl   = dot(w * gLocal, vec3(0.299, 0.587, 0.114));
      float cont = max(nl - wl * (gShB + gShS), 0.0);
      if (nV + nA > 0.0) {
        float rw  = sqrt(nV + nA * gTHit * gTHit);
        float rpx = rw * uResolution.x / (2.0 * uTan.x * max(length(o - uEye) + gTHit, 1.0));
        blSum += cont * rpx;  lumSum += cont;
      } else {
        lumSum += cont;
      }
      lumSum += wl * (gShS + gShB * uFrostVeil);
    }
    float cV = nV + nA * gTHit * gTHit;

    // GHOST: a ray seen through several glass skins carries almost no light - drop branches below 0.4 %
    float pruneW = (uGhost > 0.001) ? 0.004 : -1.0;
    if (gHas0 && sp < STK && max(max(w.r * gKW0.r, w.g * gKW0.g), w.b * gKW0.b) > pruneW) {
      stO[sp] = gKO0;  stD[sp] = gKD0;  stW[sp] = w * gKW0;  stN[sp] = dep + 1;  stV[sp] = cV;  stA[sp] = nA;  stIn[sp] = nIn;  stWt[sp] = (gKWat0 >= 0.0) ? gKWat0 : nWt;
      sp += 1;
    }
    if (gHas1 && sp < STK && max(max(w.r * gKW1.r, w.g * gKW1.g), w.b * gKW1.b) > pruneW) {
      stO[sp] = gKO1;  stD[sp] = gKD1;  stW[sp] = w * gKW1;  stN[sp] = dep + 1;  stV[sp] = cV;  stA[sp] = nA + gKF1 * gKF1;  stIn[sp] = (gKIn1 >= 0.0) ? gKIn1 : nIn;  stWt[sp] = (gKWat1 >= 0.0) ? gKWat1 : nWt;
      sp += 1;
    }
  }
  gBlurR = (lumSum > 1.0e-5) ? blSum / lumSum : 0.0;
  return total;
}

float hash12(vec2 p, float k) {
  return fract(sin(dot(p, vec2(12.9898, 78.233)) + k * 37.719) * 43758.5453);
}

void main() {
  vec2  pix  = vTexCoord * uResolution.xy;       // y is UP in GL texcoords
  vec2  cell = floor(pix);

  // stratified jitter: sample k lands in cell (k mod AA^2) of an AA x AA grid
  float cellIdx = mod(uFrame, uAA * uAA);
  float ci = mod(cellIdx, uAA);
  float cj = floor(cellIdx / uAA);
  float jx = (ci + hash12(cell, uFrame * 2.0))       / uAA;
  float jy = (cj + hash12(cell, uFrame * 2.0 + 1.0)) / uAA;
  if (uMoving > 0.5) { jx = 0.5; jy = 0.5; }       // steady sample while moving: edges stay put instead of crawling

  float px = cell.x + jx;
  float py = (uResolution.y - 1.0 - cell.y) + jy;     // row measured from the TOP, as in the CPU version

  float sx = (2.0 * px / uResolution.x - 1.0) * uTan.x;
  float sy = (1.0 - 2.0 * py / uResolution.y) * uTan.y;
  vec3  dir = uFw + sx * uRg + sy * uUp;
  dir = dir / sqrt(dot(dir, dir));

  // RACK FOCUS: a real lens.  Each sample starts from a point on a disc of radius uDofAp round the eye and aims at where the CENTRE ray crosses the focus plane,
  // so what is on that plane stays sharp and everything else blurs, and the blur happens through the glass too.  The disc points are a low-discrepancy sequence
  // (R2) from a per-pixel start, so it converges smoothly.  Moving frames stay a pinhole: the blur needs many samples.
  vec3 ro = uEye;
  if (uDofOn > 0.5 && uMoving < 0.5) {
    float tf = uDofFocus / max(dot(dir, uFw), 0.2);
    vec3  fp = uEye + dir * tf;
    vec2  u2 = fract(vec2(gIGN(cell + 9.0), gIGN(cell + 31.0)) + uN * vec2(0.7548776662, 0.5698402910));
    float rr = sqrt(u2.x) * uDofAp, th = 6.2831853 * u2.y;
    ro  = uEye + uRg * (rr * cos(th)) + uUp * (rr * sin(th));
    dir = normalize(fp - ro);
  }
  gPix = cell;
  // LIVE FROST: several real scatter samples per pixel per pass, so even a moving frame is the converged look, at a cost in speed.
  // Off, or for any look without frost, this is exactly one radiance() call as before.
  int nS = (uLiveFrost > 0.5 && (uGBlur > 0.001 || uFzOn > 0.5 || uEtOn > 0.5 || uAgOn > 0.5 || uFgOn > 0.5)) ? int(uFrostSpp) : 1;
  gNS = float(nS);
  vec3  c = vec3(0.0);
  float blAcc = 0.0;
  for (int ks = 0; ks < 8; ks++) {
    if (ks >= nS) break;
    gSub = float(ks);
    vec3 sc = radiance(ro, dir);
    if (uDofOn > 0.5 && uMoving < 0.5 && uDofBoke > 0.001) sc *= 1.0 + uDofBoke * 1.5 * smoothstep(0.9, 2.0, dot(sc, vec3(0.299, 0.587, 0.114)));   // out-of-focus highlights become punchier discs
    c += min(sc, vec3(3.0));
    blAcc += gBlurR;
  }
  c /= gNS;
  gBlurR = blAcc / gNS;
  c = min(c, vec3(3.0));

  vec4 result;
  vec4 cur = vec4(c, min(gBlurR, uFrostMax));              // alpha = frost blur radius in pixels (display.glsl blurs by it)
  if (uN < 0.5) {
    result = cur;
  } else {
    vec4 prev = texture2D(uPrev, vTexCoord);
    result = prev + (cur - prev) / (uN + 1.0);        // running average
  }
  gl_FragColor = result;
}
