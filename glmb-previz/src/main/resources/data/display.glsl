/* display.glsl - GLSL 1.20
 * final = clamp01( hdr + bloom * uBloomGain )     (uBloomGain = 2.2 unless the look says otherwise)
 * plus a light edge-aware smoothing (uEdgeAA) used while the camera moves,
 * when only 1 sample per pixel exists. It fades to 0 as the accumulation converges.
 */
#version 120
varying vec2      vTexCoord;
uniform sampler2D uChannel0;     // averaged HDR accumulation
uniform sampler2D uChannel1;     // blurred bloom energy
uniform float     uBloomOn;      // 1.0 / 0.0
uniform float     uBloomGain;    // 2.2 in every look except Neon
uniform float     uEdgeAA;       // 0 = off
uniform float     uFrostMin;     // smallest blur radius (px) inside the frosted area: anti-aliases thin features sitting just behind the glass
uniform vec3      uAgK;          // AEROGEL: blur radius of red, green, blue relative to each other (1 1 1 = the same for all)
uniform float     uFrostK;       // frost blur radius scale (fitted against converged renders)
uniform float     uDenoise;      // 0 = off.  Frosted glass while it has few samples: 1 = the full depth-radius blur
uniform vec3      uTexel;        // 1/rw, 1/rh
// ---- EFFECT: Viewfinder / VHS.  Every stage is gated on uVhsOn, so with it off nothing here runs.
uniform float     uVhsOn;        // 1 = the picture as a camcorder's viewfinder / a worn tape would show it
uniform float     uVhsWear;      // tape damage: noise, scanline strength, tracking bands
uniform float     uVhsBleed;     // colour bleeding sideways and a soft tape
uniform float     uVhsHud;       // how much of the viewfinder overlay (REC, timecode, corners) shows
uniform float     uVhsTime;      // seconds: drives the noise, the tracking bands, the blinking REC and the timecode
// ---- EFFECT: Anamorphic streaks.  Built on the bloom texture: its brightest parts are smeared along a horizontal line into long streaks, as a cinema lens does.
uniform float     uAnOn;         // 1 = streaks
uniform float     uAnStep;       // distance between the 49 taps (in picture widths): sets how long the streaks are
uniform float     uAnGain;       // strength
uniform float     uAnThr;        // only bloom brighter than this streaks (the looks' blooms differ a lot, so this is a slider)
uniform float     uAnCore;       // the same cut-off for the thin bright core, which is taken from the unblurred picture (HDR units)
uniform vec3      uAnTint;       // the streak colour: cinema blue .. white .. gold

float vhsHash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
// a 5x7 pixel font packed into two floats per glyph (rows 0-3 in x, rows 4-6 in y, MSB = top left); verified by decoding it back
vec2 vhsGlyph(int g) {
  if (g == 0) return vec2(476789.0, 26158.0);   // 0
  if (g == 1) return vec2(143492.0, 4238.0);   // 1
  if (g == 2) return vec2(476194.0, 4383.0);   // 2
  if (g == 3) return vec2(984110.0, 1086.0);   // 3
  if (g == 4) return vec2(72018.0, 31810.0);   // 4
  if (g == 5) return vec2(1033153.0, 1582.0);   // 5
  if (g == 6) return vec2(205342.0, 17966.0);   // 6
  if (g == 7) return vec2(1016900.0, 8456.0);   // 7
  if (g == 8) return vec2(476718.0, 17966.0);   // 8
  if (g == 9) return vec2(476719.0, 1100.0);   // 9
  if (g == 10) return vec2(4096.0, 128.0);   // :
  if (g == 11) return vec2(1001022.0, 21073.0);   // R
  if (g == 12) return vec2(1032734.0, 16927.0);   // E
  if (g == 13) return vec2(476688.0, 16942.0);   // C
  if (g == 14) return vec2(508430.0, 1086.0);   // S
  if (g == 15) return vec2(1001022.0, 16912.0);   // P
  if (g == 16) return vec2(1001022.0, 17982.0);   // B
  if (g == 17) return vec2(476735.0, 17969.0);   // A
  if (g == 18) return vec2(1020036.0, 4228.0);   // T
  return vec2(0.0, 0.0);
}
float vhsBit(float top, float bot, float col, float row) {
  float v  = (row < 3.5) ? top : bot;
  float nb = (row < 3.5) ? (3.0 - row) * 5.0 + (4.0 - col) : (6.0 - row) * 5.0 + (4.0 - col);
  float p2 = 1.0;
  for (int k = 0; k < 20; k++) { if (float(k) >= nb) break; p2 *= 2.0; }   // 2^nb by multiplication: exact, unlike pow / exp2
  return mod(floor(v / p2), 2.0);
}
float vhsChar(int g, vec2 pix, vec2 org, float unit) {                      // 1 where this pixel is inside glyph g drawn with its top-left at org
  vec2 q = floor((pix - org) / unit);
  if (q.x < 0.0 || q.x > 4.0 || q.y < 0.0 || q.y > 6.0) return 0.0;
  vec2 gc = vhsGlyph(g);
  return vhsBit(gc.x, gc.y, q.x, q.y);
}
float vhsTimecode(vec2 pix, vec2 org, float u) {                            // 00:MM:SS:FF, running at 25 fps from 00:02:14:00
  float t = uVhsTime + 134.0;
  float s = floor(t), f = floor(fract(t) * 25.0);
  float mm = mod(floor(s / 60.0), 60.0), ss = mod(s, 60.0);
  float a = 6.0 * u, m = 0.0;
  m = max(m, vhsChar(0, pix, org, u));
  m = max(m, vhsChar(0, pix, org + vec2(1.0 * a, 0.0), u));
  m = max(m, vhsChar(10, pix, org + vec2(2.0 * a, 0.0), u));
  m = max(m, vhsChar(int(floor(mm / 10.0)), pix, org + vec2(3.0 * a, 0.0), u));
  m = max(m, vhsChar(int(mod(mm, 10.0)),    pix, org + vec2(4.0 * a, 0.0), u));
  m = max(m, vhsChar(10, pix, org + vec2(5.0 * a, 0.0), u));
  m = max(m, vhsChar(int(floor(ss / 10.0)), pix, org + vec2(6.0 * a, 0.0), u));
  m = max(m, vhsChar(int(mod(ss, 10.0)),    pix, org + vec2(7.0 * a, 0.0), u));
  m = max(m, vhsChar(10, pix, org + vec2(8.0 * a, 0.0), u));
  m = max(m, vhsChar(int(floor(f / 10.0)),  pix, org + vec2(9.0 * a, 0.0), u));
  m = max(m, vhsChar(int(mod(f, 10.0)),     pix, org + vec2(10.0 * a, 0.0), u));
  return m;
}
float vhsBracket(vec2 p, float W, float H, float u) {                      // the four viewfinder corner marks
  vec2  q = vec2(min(p.x, W - p.x), min(p.y, H - p.y));
  float i = 2.0 * u, a = 12.0 * u;
  float h = step(i, q.x) * step(q.x, i + a) * step(i, q.y) * step(q.y, i + u);
  float v = step(i, q.x) * step(q.x, i + u) * step(i, q.y) * step(q.y, i + a);
  return max(h, v);
}
// the last stage: scanlines, tape noise, vignette, a warm cast, and the viewfinder overlay.  pix = pixels from the top-left, uv = the (shifted) picture coordinate
vec3 vhsPost(vec3 col, vec2 uv, vec2 uv0, float vy) {
  vec2  pix = vec2(uv.x / uTexel.x, vy / uTexel.y);             // where this pixel is on the (shifted) tape picture
  vec2  pix0 = vec2(uv0.x / uTexel.x, vy / uTexel.y);            // where it is on the screen: the overlay is drawn by the camera, not recorded on the tape, so tracking does not move it
  float W = 1.0 / uTexel.x, H = 1.0 / uTexel.y;
  float row = floor(pix.y);
  col *= 1.0 - 0.20 * (0.4 + 0.6 * uVhsWear) * mod(row, 2.0);                // scanlines
  float n = vhsHash(vec2(floor(pix.x * 0.5), row + floor(uVhsTime * 30.0) * 17.0));
  col += (n - 0.5) * (0.02 + 0.12 * uVhsWear);                               // tape noise, new every 1/30 s
  vec2 dd = uv - 0.5;
  col *= clamp(1.0 - 1.45 * dot(dd, dd), 0.25, 1.0);                         // vignette
  col *= vec3(1.03, 1.0, 0.94);                                              // a warm cast
  if (uVhsHud > 0.01) {
    float u   = max(2.0, floor(H / 110.0));                                  // one font pixel, in screen pixels
    float mg  = 4.0 * u;
    float w   = 0.0;
    w = max(w, vhsChar(11, pix0, vec2(mg + 10.0 * u, mg), u));                // REC
    w = max(w, vhsChar(12, pix0, vec2(mg + 16.0 * u, mg), u));
    w = max(w, vhsChar(13, pix0, vec2(mg + 22.0 * u, mg), u));
    w = max(w, vhsTimecode(pix0, vec2(W - mg - 65.0 * u, mg), u));            // the timecode, top right
    w = max(w, vhsChar(14, pix0, vec2(mg, H - mg - 7.0 * u), u));             // SP
    w = max(w, vhsChar(15, pix0, vec2(mg + 6.0 * u, H - mg - 7.0 * u), u));
    w = max(w, vhsChar(16, pix0, vec2(W - mg - 23.0 * u, H - mg - 7.0 * u), u));    // BATT
    w = max(w, vhsChar(17, pix0, vec2(W - mg - 17.0 * u, H - mg - 7.0 * u), u));
    w = max(w, vhsChar(18, pix0, vec2(W - mg - 11.0 * u, H - mg - 7.0 * u), u));
    w = max(w, vhsChar(18, pix0, vec2(W - mg - 5.0 * u, H - mg - 7.0 * u), u));
    w = max(w, vhsBracket(pix0, W, H, u));
    float dot2 = dot(pix0 - vec2(mg + 4.0 * u, mg + 3.5 * u), pix0 - vec2(mg + 4.0 * u, mg + 3.5 * u));
    float rec  = (dot2 < 10.24 * u * u ? 1.0 : 0.0) * step(fract(uVhsTime * 0.9), 0.62);   // the red REC dot blinks
    col = mix(col, vec3(1.0), clamp(w * uVhsHud, 0.0, 1.0));
    col = mix(col, vec3(0.92, 0.12, 0.12), clamp(rec * uVhsHud, 0.0, 1.0));
  }
  return clamp(col, 0.0, 1.0);
}

float luma(vec3 c) { return dot(min(c, vec3(1.5)), vec3(0.299, 0.587, 0.114)); }

void main() {
  vec2 uv = vec2(vTexCoord.x, 1.0 - vTexCoord.y);   // flipped: Processing shows this offscreen texture upside down
  vec2 uv0 = uv;                                    // the picture coordinate before VHS moves it
  float vy = vTexCoord.y;                           // 0 at the top of the picture on screen .. 1 at the bottom
  if (uVhsOn > 0.5) {                               // VHS: tracking bands drift down the picture and shove the rows sideways; the whole frame wobbles a little
    float b1 = fract(uVhsTime * 0.08), b2 = fract(uVhsTime * 0.05 + 0.55);
    float band = smoothstep(0.03, 0.0, abs(vy - b1)) + 0.6 * smoothstep(0.02, 0.0, abs(vy - b2));
    float jag  = sin(vy * 220.0 + uVhsTime * 40.0);
    uv.x = clamp(uv.x + band * (0.008 + 0.03 * uVhsWear) * (0.6 + 0.4 * jag) + 0.0012 * uVhsWear * sin(vy * 3.0 + uVhsTime * 7.0), 0.0, 1.0);
  }
  vec4 c4 = texture2D(uChannel0, uv);
  vec3 c = c4.rgb;

  if (uDenoise > 0.001) {
    // FROSTED GLASS while it has few samples.  The trace sent the rays straight through (clean) and put this pixel's frost blur
    // radius, in pixels, in alpha - the cone width times how far behind the frost the visible thing is.  Blur by exactly that:
    // a disc whose density is that of a random point in a sphere seen end-on (what the real scatter gives), using only neighbours
    // of a similar radius, so the near parts stay crisp and the deep ones go soft without bleeding into each other.
    vec2  t0 = uTexel.xy;
    // the radius map is as aliased as the 1-sample image (thin features flip it between depths, and a gap in the glass reads 0),
    // so work from the 3x3 neighbourhood: a pixel counts as frosted if it is SURROUNDED by frosted pixels, whatever its own alpha
    float rs = 0.0, rn = 0.0;
    for (int j = -1; j <= 1; j++) {
      for (int i = -1; i <= 1; i++) {
        float ra = texture2D(uChannel0, uv + vec2(float(i), float(j)) * t0).a;
        float wr = step(0.15, ra);
        rs += ra * wr;  rn += wr;
      }
    }
    if (rn > 3.5) {
      float R   = max(max(rs / rn, 0.0) * uFrostK, uFrostMin);
      float rot = 6.2831853 * fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
      vec3  acc = c;
      float ws  = 1.0;
      for (int i = 0; i < 40; i++) {
        float fi  = float(i) + 0.5;
        float rho = fi / 40.0;
        float ang = fi * 2.39996323 + rot;
        vec4  s   = texture2D(uChannel0, uv + vec2(cos(ang), sin(ang)) * (R * sqrt(rho)) * t0);
        float dr  = s.a * uFrostK - R;
        float wt  = sqrt(max(1.0 - rho, 0.0)) * exp(-dr * dr / (0.5 * R * R + 1.0)) * step(0.15, s.a);
        vec3  sc  = s.rgb;
        if (uAgK.x != uAgK.z) {                                         // AEROGEL: blue is blurred wider than red: take each channel from its own radius
          vec2 o = vec2(cos(ang), sin(ang)) * (R * sqrt(rho)) * t0;
          sc = vec3(texture2D(uChannel0, uv + o * uAgK.x).r, s.g, texture2D(uChannel0, uv + o * uAgK.z).b);
        }
        acc += min(sc, vec3(1.6)) * wt;
        ws  += wt;
      }
      c = mix(c, acc / ws, clamp(uDenoise, 0.0, 1.0));
    }
  }

  if (uEdgeAA > 0.001) {
    vec2 t = uTexel.xy;
    vec3 n = texture2D(uChannel0, uv + vec2(0.0,  t.y)).rgb;
    vec3 s = texture2D(uChannel0, uv - vec2(0.0,  t.y)).rgb;
    vec3 e = texture2D(uChannel0, uv + vec2( t.x, 0.0)).rgb;
    vec3 w = texture2D(uChannel0, uv - vec2( t.x, 0.0)).rgb;
    float lc = luma(c), ln = luma(n), ls = luma(s), le = luma(e), lw = luma(w);
    float lmax = max(lc, max(max(ln, ls), max(le, lw)));
    float lmin = min(lc, min(min(ln, ls), min(le, lw)));
    float range = lmax - lmin;
    float edge = smoothstep(0.04, 0.20, range);            // 0 on flat areas, 1 on strong edges
    // blend toward the neighbours across the edge (gradient direction)
    vec2  g = vec2(le - lw, ln - ls);
    float gl = length(g);
    vec3  across = (gl > 1e-4) ? 0.5 * (texture2D(uChannel0, uv + t * g / gl).rgb
                                      + texture2D(uChannel0, uv - t * g / gl).rgb)
                               : c;
    vec3  cross4 = 0.25 * (n + s + e + w);
    vec3  sm = mix(across, cross4, 0.5);
    c = mix(c, 0.5 * (c + sm), clamp(edge * uEdgeAA, 0.0, 1.0) * 1.6);
  }

  if (uVhsOn > 0.5 && uVhsBleed > 0.001) {         // VHS: a soft tape, and colour that bleeds sideways (red one way, blue the other)
    float dx = uTexel.x * (1.0 + 5.0 * uVhsBleed);
    vec3 l1 = texture2D(uChannel0, uv - vec2(dx, 0.0)).rgb,       r1 = texture2D(uChannel0, uv + vec2(dx, 0.0)).rgb;
    vec3 l2 = texture2D(uChannel0, uv - vec2(2.0 * dx, 0.0)).rgb, r2 = texture2D(uChannel0, uv + vec2(2.0 * dx, 0.0)).rgb;
    vec3 soft = (c * 2.0 + l1 + r1 + 0.5 * (l2 + r2)) / 5.0;
    c = mix(c, soft, 0.7 * uVhsBleed);
    c.r = mix(c.r, r1.r, 0.8 * uVhsBleed);  c.b = mix(c.b, l1.b, 0.8 * uVhsBleed);
  }

  vec3 b = texture2D(uChannel1, uv).rgb;
  vec3 col = clamp(c + b * uBloomGain * uBloomOn, 0.0, 1.0);
  if (uAnOn > 0.5) {                                // ANAMORPHIC: the bloom's brightest parts, smeared sideways with an exponential falloff (49 taps along the row)
    vec3 acc = vec3(0.0);
    for (int k = -24; k <= 24; k++) {
      vec3 sb = texture2D(uChannel1, vec2(uv.x + float(k) * uAnStep, uv.y)).rgb;
      acc += max(sb - uAnThr, 0.0) * exp(-abs(float(k)) / 8.0);
    }
    // the thin bright CORE: dense taps from the unblurred picture, so the streak has a crisp centre line (the bloom alone is already ~14 px thick)
    vec3 core = vec3(0.0);
    for (int k = -20; k <= 20; k++) {
      vec3 sa = texture2D(uChannel0, vec2(uv.x + float(k) * 0.0035, uv.y)).rgb;
      core += max(sa - uAnCore, 0.0) * exp(-abs(float(k)) / 7.0);
    }
    col = clamp(col + acc * uAnTint * (uAnGain / 16.0) + core * uAnTint * (uAnGain / 11.0), 0.0, 1.0);
  }
  if (uVhsOn > 0.5) col = vhsPost(col, uv, uv0, vy);
  gl_FragColor = vec4(col, 1.0);
}
