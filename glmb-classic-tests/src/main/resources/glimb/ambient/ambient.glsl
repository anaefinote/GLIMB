#version 120
/* ambient.glsl - GLSL 1.20
 * GLIMB hybrid-animation test scene: a still camera, a bird flying a loop with flapping wings,
 * grass swaying in the wind, clouds drifting, a low sun with soft shadows, two bounces of light.
 * The same contract as Camcorder Previz's raytrace.glsl: the CPU keeps the sample count (uN),
 * uFrame seeds the randomness, the pass keeps a running average in uPrev.
 * The clip is a loop: uTime runs 0..1 and every motion is periodic in it.
 *
 * Hit ids (gId): 0 ground and rocks, 1 bird, 2 grass, 3 sky.
 *
 * Layers (uLayer), for layered (cel-style) animation composited by GLIMB:
 *   0 the whole lit world (one physically lit scene)
 *   1 the background: everything but the bird (a held painting)
 *   2 the bird alone: premultiplied colour, alpha = coverage
 *   3 the bird's shadow on the background: alpha = how much sun the bird blocks
 */
varying vec2 vTexCoord;

uniform sampler2D uPrev;
uniform vec3  uResolution;
uniform float uN;
uniform float uAA;
uniform float uMoving;
uniform float uFrame;

uniform vec3  uEye, uFw, uRg, uUp;
uniform vec3  uTan;
uniform vec3  uSun;               // direction TO the sun

uniform float uTime;              // clip time, 0..1, loops
uniform vec3  uBirdP;             // bird position
uniform float uBirdA;             // bird yaw: world = rotY(uBirdA) * local + uBirdP, local +x = beak
uniform float uFlap;              // wing angle (radians)
uniform float uLayer;             // 0 whole world, 1 background, 2 bird, 3 bird's shadow

float gTHit;
int   gId;
vec2  gPix;
float gSeed;

float hash12(vec2 p, float s) {
  vec3 p3 = fract(vec3(p.xyx) * 0.1031 + vec3(s * 0.1137, s * 0.0713, s * 0.1379));
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}
float rnd() { gSeed += 1.0; return hash12(gPix + vec2(gSeed * 3.1, gSeed * 1.7), gSeed); }

float vnoise(vec2 p) {
  vec2 i = floor(p), f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  float a = hash12(i, 0.5), b = hash12(i + vec2(1.0, 0.0), 0.5), c = hash12(i + vec2(0.0, 1.0), 0.5), d = hash12(i + vec2(1.0, 1.0), 0.5);
  return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}
float fbm(vec2 p) {
  float s = 0.0, a = 0.5;
  for (int i = 0; i < 4; i++) { s += a * vnoise(p); p = p * 2.03 + vec2(1.7, 9.2); a *= 0.5; }
  return s;
}

float sdEll(vec3 p, vec3 r) { float k0 = length(p / r); float k1 = length(p / (r * r)); return k0 * (k0 - 1.0) / k1; }
float sdBox(vec3 p, vec3 b) { vec3 q = abs(p) - b; return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0); }
float sdCap(vec3 p, vec3 a, vec3 b, float r) {
  vec3 pa = p - a, ba = b - a;
  float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
  return length(pa - ba * h) - r * (1.0 - 0.6 * h);
}

vec3 toBird(vec3 w) {                                 // world -> bird local
  vec3 v = w - uBirdP;
  float c = cos(uBirdA), s = sin(uBirdA);
  return vec3(c * v.x - s * v.z, v.y, s * v.x + c * v.z);
}

float bird(vec3 w) {
  float bound = length(w - uBirdP) - 0.34;
  if (bound > 0.05) return bound;
  vec3 q = toBird(w);
  float d = sdEll(q, vec3(0.16, 0.06, 0.06));
  d = min(d, length(q - vec3(0.15, 0.035, 0.0)) - 0.045);
  d = min(d, sdBox(q - vec3(-0.17, 0.0, 0.0), vec3(0.05, 0.006, 0.035)));          // tail
  vec3 wq = vec3(q.x + 0.01, q.y - 0.02, abs(q.z));                                  // the two wings mirror
  float c = cos(uFlap), s = sin(uFlap);
  vec3 r = vec3(wq.x, c * wq.y - s * wq.z, s * wq.y + c * wq.z);
  d = min(d, sdBox(r - vec3(0.0, 0.0, 0.14), vec3(0.06 - 0.02 * clamp(r.z / 0.28, 0.0, 1.0), 0.005, 0.14)));
  return d;
}

float grass(vec3 p) {
  float bound = sdBox(p - vec3(0.0, 0.33, 0.4), vec3(3.4, 0.34, 2.1));
  if (bound > 0.04) return bound;
  vec2 c = floor(p.xz / 0.2);
  float h1 = hash12(c, 1.7), h2 = hash12(c, 5.3);
  vec3 base = vec3((c.x + 0.35 + 0.3 * h1) * 0.2, 0.0, (c.y + 0.35 + 0.3 * h2) * 0.2);
  float ht = 0.28 + 0.3 * h1;
  float sway = (0.07 + 0.03 * h2) * sin(6.2831853 * (2.0 * uTime + 0.11 * base.x + 0.05 * base.z));
  vec3 mid = base + vec3(0.35 * sway, 0.55 * ht, 0.1 * sway);
  vec3 tip = base + vec3(sway, ht, 0.3 * sway);
  return min(sdCap(p, base, mid, 0.016), sdCap(p, mid, tip, 0.011));
}

float map(vec3 p, out int id) {
  float d = p.y; id = 0;
  float r = min(length(p - vec3(-1.9, 0.05, 0.9)) - 0.38, length(p - vec3(2.3, -0.05, -0.7)) - 0.55);
  if (r < d) d = r;
  float g = grass(p);
  if (g < d) { d = g; id = 2; }
  if (uLayer < 0.5) {
    float b = bird(p);
    if (b < d) { d = b; id = 1; }
  }
  return d;
}

void traceRay(vec3 o, vec3 d, int dep) {
  float t = 0.002;
  int id = 3;
  gId = 3;
  gTHit = 100.0;
  for (int i = 0; i < 220; i++) {
    int hid;
    float h = map(o + d * t, hid);
    if (h < 0.0004 + 0.0008 * t) { gId = hid; gTHit = t; return; }
    t += h * 0.8;
    if (t > 60.0) return;
  }
}

float shadowRay(vec3 o, vec3 d) {
  float t = 0.01;
  for (int i = 0; i < 90; i++) {
    int hid;
    float h = map(o + d * t, hid);
    if (h < 0.0005) return 0.0;
    t += max(h * 0.9, 0.004);
    if (t > 25.0) return 1.0;
  }
  return 1.0;
}

vec3 normalAt(vec3 p) {
  int hid;
  vec2 e = vec2(0.0007, -0.0007);
  return normalize(e.xyy * map(p + e.xyy, hid) + e.yyx * map(p + e.yyx, hid) + e.yxy * map(p + e.yxy, hid) + e.xxx * map(p + e.xxx, hid));
}

vec3 sky(vec3 d, bool camera) {
  float t = clamp(d.y, 0.0, 1.0);
  vec3 col = mix(vec3(0.82, 0.88, 0.98), vec3(0.22, 0.42, 0.82), pow(t, 0.55));
  vec2 uv = d.xz / max(d.y, 0.06) * 0.55 + vec2(cos(6.2831853 * uTime), sin(6.2831853 * uTime)) * 0.4;
  float cl = smoothstep(0.42, 0.78, fbm(uv));
  col = mix(col, vec3(0.97, 0.96, 0.95), cl * smoothstep(0.0, 0.12, d.y));
  if (camera) col += vec3(4.0, 3.6, 2.8) * pow(max(dot(d, uSun), 0.0), 900.0);
  return col;
}

vec3 albedo(vec3 p, int id) {
  if (id == 1) { vec3 q = toBird(p); return q.y < -0.02 ? vec3(0.75, 0.72, 0.68) : vec3(0.08, 0.08, 0.1); }
  if (id == 2) { vec2 c = floor(p.xz / 0.2); return vec3(0.16, 0.38, 0.08) * (0.7 + 0.6 * hash12(c, 3.3)) * (0.6 + 0.6 * clamp(p.y / 0.5, 0.0, 1.0)); }
  if (p.y > 0.002) return vec3(0.42, 0.41, 0.4) * (0.8 + 0.3 * vnoise(p.xz * 9.0));     // rocks
  return vec3(0.36, 0.29, 0.19) * (0.75 + 0.4 * fbm(p.xz * 2.5));
}

vec3 cosineDir(vec3 n) {
  float u = rnd(), v = rnd();
  float r = sqrt(u), a = 6.2831853 * v;
  vec3 t = normalize(abs(n.y) < 0.9 ? cross(n, vec3(0.0, 1.0, 0.0)) : cross(n, vec3(1.0, 0.0, 0.0)));
  vec3 b = cross(n, t);
  return normalize(t * (r * cos(a)) + b * (r * sin(a)) + n * sqrt(max(0.0, 1.0 - u)));
}

vec3 radiance(vec3 ro, vec3 rd) {
  vec3 total = vec3(0.0), w = vec3(1.0);
  vec3 o = ro, d = rd;
  for (int it = 0; it < 3; it++) {
    int dep = it;
    traceRay(o, d, dep);
    if (gId == 3) { total += w * sky(d, it == 0); break; }
    vec3 p = o + d * gTHit;
    vec3 n = normalAt(p);
    if (dot(n, d) > 0.0) n = -n;                       // thin grass: light the side we see
    vec3 a = albedo(p, gId);
    // the sun: a point on its disc, so shadows are soft
    vec3 sr = normalize(cross(uSun, vec3(0.0, 1.0, 0.0)));
    vec3 su = cross(sr, uSun);
    float u1 = rnd(), u2 = rnd();
    vec3 ls = normalize(uSun + 0.035 * sqrt(u1) * (sr * cos(6.2831853 * u2) + su * sin(6.2831853 * u2)));
    float cs = max(dot(n, ls), 0.0);
    if (cs > 0.0) total += w * a * vec3(2.6, 2.4, 2.0) * cs * shadowRay(p + n * 0.003, ls);
    w *= a;
    o = p + n * 0.003;
    d = cosineDir(n);
  }
  return total;
}

// ---- layers 2 and 3: the bird alone, and its shadow
float marchBird(vec3 o, vec3 d) {
  float t = 0.0;
  for (int i = 0; i < 120; i++) {
    float h = bird(o + d * t);
    if (h < 0.0004) return t;
    t += h;
    if (t > 30.0) break;
  }
  return -1.0;
}

vec3 sunSample() {
  vec3 sr = normalize(cross(uSun, vec3(0.0, 1.0, 0.0)));
  vec3 su = cross(sr, uSun);
  float u1 = rnd(), u2 = rnd();
  return normalize(uSun + 0.035 * sqrt(u1) * (sr * cos(6.2831853 * u2) + su * sin(6.2831853 * u2)));
}

vec4 layerPass(vec3 ro, vec3 rd) {
  if (uLayer < 2.5) {
    float t = marchBird(ro, rd);
    if (t < 0.0) return vec4(0.0);
    vec3 p = ro + rd * t;
    vec2 e = vec2(0.0007, -0.0007);
    vec3 n = normalize(e.xyy * bird(p + e.xyy) + e.yyx * bird(p + e.yyx) + e.yxy * bird(p + e.yxy) + e.xxx * bird(p + e.xxx));
    if (dot(n, rd) > 0.0) n = -n;
    vec3 a = albedo(p, 1);
    vec3 col = a * vec3(2.6, 2.4, 2.0) * max(dot(n, sunSample()), 0.0) + a * sky(cosineDir(n), false);
    return vec4(min(col, vec3(3.0)), 1.0);
  }
  traceRay(ro, rd, 0);
  if (gId == 3) return vec4(0.0);
  vec3 p = ro + rd * gTHit + vec3(0.0, 0.003, 0.0);
  float s = marchBird(p, sunSample()) > 0.0 ? 1.0 : 0.0;
  return vec4(s);
}

void main() {
  vec2  pix  = vTexCoord * uResolution.xy;
  vec2  cell = floor(pix);

  float cellIdx = mod(uFrame, uAA * uAA);
  float ci = mod(cellIdx, uAA);
  float cj = floor(cellIdx / uAA);
  float jx = (ci + hash12(cell, uFrame * 2.0))       / uAA;
  float jy = (cj + hash12(cell, uFrame * 2.0 + 1.0)) / uAA;
  if (uMoving > 0.5) { jx = 0.5; jy = 0.5; }

  float px = cell.x + jx;
  float py = (uResolution.y - 1.0 - cell.y) + jy;
  float sx = (2.0 * px / uResolution.x - 1.0) * uTan.x;
  float sy = (1.0 - 2.0 * py / uResolution.y) * uTan.y;
  vec3  dir = uFw + sx * uRg + sy * uUp;
  dir = dir / sqrt(dot(dir, dir));

  gPix  = cell;
  gSeed = mod(uFrame * 7.0 + uN * 131.0, 4093.0);
  vec4 cur;
  if (uLayer > 1.5) {
    cur = layerPass(uEye, dir);
  } else {
    vec3 c = min(radiance(uEye, dir), vec3(3.0));
    cur = vec4(c, 0.0);
  }

  vec4 result;
  if (uN < 0.5) {
    result = cur;
  } else {
    vec4 prev = texture2D(uPrev, vTexCoord);
    result = prev + (cur - prev) / (uN + 1.0);        // running average
  }
  gl_FragColor = result;
}
