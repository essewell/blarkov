package com.blarkov.game.render

/**
 * All GLSL. World space is tiles, +x east, +y south. The surface pass writes three targets:
 *   0 albedo rgb (stored sRGB, read linear)   1 normal x, normal y, gloss   2 emissive, height / 8 m, value lift
 * They blend together with the albedo's coverage, so every output is premultiplied and carries coverage in alpha.
 */
object Shaders {
    /** Every instanced shader starts with this. uView maps tiles to clip space. */
    private const val QUAD = """
layout(location=0) in vec2 corner;
layout(location=1) in vec4 a0;
layout(location=2) in vec4 a1;
layout(location=3) in vec4 a2;
layout(location=4) in vec4 a3;
layout(location=5) in vec4 a4;
uniform vec4 uView;
vec4 clip(vec2 world) { return vec4(world * uView.xy + uView.zw, 0.0, 1.0); }
vec2 turn(vec2 p, vec2 cs) { return vec2(p.x * cs.x - p.y * cs.y, p.x * cs.y + p.y * cs.x); }
"""

    private const val SURFACE_OUT = """
layout(location=0) out vec4 oAlbedo;
layout(location=1) out vec4 oSurface;
layout(location=2) out vec4 oMisc;
void surface(vec3 albedo, vec2 normal, float gloss, float emissive, float height, float lift, float cover) {
  oAlbedo = vec4(albedo * cover, cover);
  oSurface = vec4((normal * 0.5 + 0.5) * cover, gloss * cover, cover);
  oMisc = vec4(emissive * cover, height * 0.125 * cover, lift * cover, cover);
}
"""

    /** Rings from raindrops on standing water: normal tilt at a point. uNoise.b is white noise. */
    private const val RIPPLES = """
vec2 drops(vec2 p, float t) {
  vec2 sum = vec2(0.0);
  for (int k = 0; k < 2; k++) {
    vec2 q = p * (2.3 + float(k) * 1.1) + float(k) * 7.3;
    vec2 c = floor(q);
    vec4 r = texture(uNoise, (c + 0.5) / 256.0);
    float age = fract(t * (0.9 + r.b * 0.5) + r.a * 5.0);
    vec2 d = q - c - 0.3 - 0.4 * vec2(r.b, fract(r.a * 7.0));
    float l = length(d);
    float ring = sin(clamp((l - age * 0.55) * 34.0, -3.14, 3.14)) * (1.0 - age) * smoothstep(0.5, 0.35, l);
    sum += d / max(l, 0.02) * ring;
  }
  return sum;
}
"""

    /** a0.xy top left, a0.zw size, a1 uv rect, a2.x opacity, a2.y height to add, a2.z 1 for roofs, a3.x parallax. Beyond the map a2.w is 1 for
     *  marsh, 2 and 3 for a path along x or y, and a2.y how far that path runs. */
    const val CHUNK_V = QUAD + """
uniform vec2 uCam;
out vec2 vUv; out vec2 vWorld; out vec2 vCorner; flat out vec4 vP;
void main() {
  vCorner = corner;
  vWorld = a0.xy + a0.zw * corner;
  vUv = mix(a1.xy, a1.zw, corner);
  vP = a2;
  gl_Position = clip(vWorld + (vWorld - uCam) * a3.x);
}
"""

    const val CHUNK_F = """
in vec2 vUv; in vec2 vWorld; in vec2 vCorner; flat in vec4 vP;
uniform sampler2D uAlbedo, uSurface, uMap, uNoise, uWater, uSway;
uniform vec2 uMapSize;
uniform vec4 uWind;      // strength, direction x, direction y, gust of this moment
uniform vec4 uHole;      // roof only: where the player is, how far the hole reaches, how far the roof is faded
uniform float uTime, uRain, uMissing;
$SURFACE_OUT
$RIPPLES
vec2 ripple(vec2 q) {
  return texture(uNoise, q * vec2(0.10, 0.075)).rg + texture(uNoise, q * vec2(0.34, 0.27) + 0.2).rg * 0.55 - 0.775;
}
void main() {
  vec4 field = texture(uMap, vWorld / uMapSize);
  // Beyond the map the field would repeat its edge: no walls, no water, and the ground gets darker the further out it is.
  vec2 over = max(max(-vWorld, vWorld - uMapSize), 0.0);
  float beyond = length(over);
  if (beyond > 0.0) field = vec4(0.0);
  bool rim = vP.w > 0.5;      // the ground outside: marsh, or a path that runs on
  float height = vP.z > 0.5 ? vP.y : field.r * 8.0;
  bool fill = uMissing > 1.5;
  if (uMissing > 0.5 && !fill) {
    float c = mod(floor(vWorld.x) + floor(vWorld.y), 2.0);
    surface(mix(vec3(0.6, 0.0, 0.5), vec3(0.05), c), vec2(0.0), 0.0, 0.6, height, 0.0, vP.x);
    return;
  }
  bool roof = vP.z > 0.5;
  // Wind moves what grows on the ground: a gust runs across the reeds and the picture slides a little with it.
  vec2 uv = vUv;
  if (!roof && !fill) {
    float sway = texture(uSway, vWorld / uMapSize).r;
    float edge = min(min(vUv.x, 1.0 - vUv.x), min(vUv.y, 1.0 - vUv.y));
    sway *= smoothstep(0.0, 0.025, edge) * uWind.x;
    if (rim) sway = vP.w < 1.5 ? 0.35 * uWind.x : 0.0;
    if (sway > 0.004) {
      float run = texture(uNoise, vWorld * 0.045 - uWind.yz * uTime * 0.55).a - 0.5;
      float flutter = sin(dot(vWorld, vec2(2.3, 1.7)) * 2.1 + uTime * 3.1 + run * 9.0);
      uv += uWind.yz * (run * 0.16 + flutter * 0.05 * (0.4 + uWind.w)) * sway * 0.125;
    }
  }
  vec4 al = fill ? vec4(mix(vec3(0.13, 0.12, 0.10), vec3(0.10, 0.12, 0.08), texture(uNoise, vWorld * 0.06).a), 1.0) : texture(uAlbedo, uv);
  vec4 s = fill ? vec4(0.5, 0.5, 0.22, 1.0) : texture(uSurface, uv);
  if (rim && vP.w < 1.5) {
    // Two places of the same picture, in turns, so that it never shows that it repeats.
    float turn = smoothstep(0.44, 0.56, texture(uNoise, vWorld * 0.037 + 0.2).a);
    vec2 other = uv + vec2(0.37, 0.61);
    al = mix(al, texture(uAlbedo, other), turn); s = mix(s, texture(uSurface, other), turn);
    if (turn > 0.5) uv = other;
  }
  vec3 albedo = al.rgb * (1.0 - 0.6 * smoothstep(0.0, 14.0, beyond));
  vec2 n = (s.rg * 255.0 - 128.0) / 127.0;
  float gloss = s.b;
  float open = roof ? 1.0 : 1.0 - field.g;
  float water = roof ? 0.0 : field.a;
  if (water > 0.02) {
    vec4 wf = texture(uWater, vWorld / uMapSize);
    vec2 flow = wf.gb * 2.0 - 1.0;
    float depth = wf.a;
    // Two layers of ripples slide downstream and trade places before either has gone far, so the current never smears.
    float ph0 = fract(uTime * 0.38), ph1 = fract(uTime * 0.38 + 0.5);
    float k0 = 1.0 - abs(2.0 * ph0 - 1.0);
    vec2 q0 = vWorld - flow * ph0 * 1.5, q1 = vWorld - flow * ph1 * 1.5 + 0.37;
    // Moving water is rippled in long lines that run with the current; still water keeps round ripples. The river runs nearly
    // south, so the lines are stretched along y in fixed axes: turning the axes with the flow smeared the noise from the map corner.
    float speed = length(flow);
    float run = smoothstep(0.08, 0.45, speed);
    vec2 a0 = mix(ripple(q0), ripple(q0 * vec2(1.0, 0.30)), run);
    vec2 a1 = mix(ripple(q1), ripple(q1 * vec2(1.0, 0.30)), run);
    vec2 w1 = mix(a1, a0, k0);
    vec2 w2 = texture(uNoise, vWorld * vec2(0.093, 0.071) + uTime * vec2(-0.011, 0.021) + 0.37).rg - 0.5;
    float ragged = water + w2.x * 0.35;
    float wet = smoothstep(0.18, 0.42, ragged);
    float deep = smoothstep(0.14, 0.95, depth + w2.y * 0.18) * smoothstep(0.30, 0.60, ragged);
    vec3 river = vec3(0.034, 0.068, 0.060);
    vec3 bed = albedo * mix(1.0, 0.5, wet);
    // Silt hangs in the shallows and the bed shows through; the middle is dark and cold.
    bed = mix(bed, vec3(0.075, 0.085, 0.060), 0.5 * (1.0 - deep) * wet);
    // Standing water (ponds, ditches: the current is slow there) lets the baked weed, leaves and oil film show through the dark.
    float moving = smoothstep(0.12, 0.5, length(flow));
    albedo = mix(bed, river, deep * mix(0.75, 0.92, moving));
    // A dark band under the bank where it overhangs, and the bank's own shade on the water beside it.
    albedo *= 1.0 - 0.45 * wet * (1.0 - smoothstep(0.02, 0.4, depth));
    // Foam: collars and wakes at piles and hard shores, torn into streaks that run with the current. No line round the bank: the
    // baked ground has a dark wet lip there, and a pale outline of even width reads as a drawn edge.
    float fr = texture(uNoise, (vWorld - flow * uTime * 0.45) * vec2(0.65, 0.9) + 0.6).a;
    float fine = texture(uNoise, (vWorld - flow * uTime * 0.7) * 2.3).a;
    float streak = wf.r * (0.55 + 0.9 * fr) + (fine - 0.5) * 0.35 * wf.r;
    float foam = clamp(smoothstep(0.40, 0.72, streak), 0.0, 1.0) * wet;
    albedo = mix(albedo, vec3(0.30, 0.33, 0.31), foam * 0.7);
    n = mix(n, w1 * (0.95 + 0.6 * speed) + w2 * 0.5, wet);
    n += (vec2(fine, fr) - 0.5) * 0.5 * foam;
    // Fine streaks along the current.
    vec2 sq = (vWorld - flow * uTime * 0.9) * vec2(1.0, 0.12);
    n += (texture(uNoise, sq * 1.7 + 0.8).rg - 0.5) * 0.45 * wet * run;
    gloss = mix(gloss, 0.94, wet);
    // The bank side of a ditch or pond is damp, not mirror: from above a pale ditch reads as a path.
    gloss *= 1.0 - 0.35 * wet * (1.0 - smoothstep(0.02, 0.4, depth));
    gloss = mix(gloss, 0.5, foam);
  }
  if (uRain > 0.0 && open > 0.1) {
    float take = uRain * open;
    // Polished stone glints at pixel size: outside puddles the wet ground shines with the mean of a ring a quarter tile across, so no speckle.
    float basin = gloss;
    if (!roof && !fill) {
      basin = gloss;
      for (int k = 0; k < 8; k++) {
        float ka = float(k) * 0.7853982;
        basin += texture(uSurface, uv + vec2(cos(ka), sin(ka)) * 0.03).b;
      }
      basin /= 9.0;
    }
    // Measured over the baked map: mud 0.45 to 0.72, asphalt, gravel and slabs to 0.67, a pothole 0.8, the shore 0.86, a puddle 1. The
    // ring cannot tell them apart (mud 0.6, a small puddle 0.7). Roof sheets have no puddles and shine all over, so they keep their own scale.
    float pool = roof ? smoothstep(0.35, 0.62, gloss) : max(smoothstep(0.72, 0.86, gloss), smoothstep(0.18, 0.42, water));
    gloss = mix(gloss, basin, 0.7 * take * (1.0 - pool));
    albedo *= 1.0 - 0.40 * take * (1.0 - pool);
    // Bare ground only gets damp: the shine goes to the puddles.
    gloss = max(gloss, min(mix(0.80, 0.96, pool), gloss + take * (0.04 + 0.45 * pool)));
    n *= 1.0 - 0.55 * pool * take;
    n += drops(vWorld, uTime) * 0.32 * take * smoothstep(0.66, 0.84, gloss);
  }
  float see = vP.x;
  if (roof) {
    float near = smoothstep(uHole.z * 0.3, uHole.z, distance(vWorld, uHole.xy));
    see *= al.a * mix(1.0, mix(0.0, 0.08, near), uHole.w);
  }
  if (rim) {
    float torn = texture(uNoise, vWorld * 0.31).a;
    if (vP.w < 1.5) {
      // Inside the border it creeps in between the trees, but not over water or anything that stands there.
      vec2 room = min(vWorld, uMapSize - vWorld);
      float inside = max(min(room.x, room.y), 0.0);
      see *= 1.0 - smoothstep(0.0, 0.55, inside * (0.75 + 0.9 * torn));
      if (inside > 0.0) see *= (1.0 - smoothstep(0.3, 0.6, height)) * (1.0 - smoothstep(0.02, 0.2, water));
    } else {
      float side = (vP.w < 2.5 ? min(vCorner.y, 1.0 - vCorner.y) : min(vCorner.x, 1.0 - vCorner.x));
      see *= smoothstep(0.02, 0.10, side + (torn - 0.5) * 0.16) * (1.0 - smoothstep(vP.y * 0.35, vP.y, beyond + (torn - 0.5) * 3.0));
    }
  }
  surface(albedo, n, gloss, 0.0, height, 0.0, see);
}
"""

    /** a0 pivot xy, cos, sin. a1 local rect (tiles). a2 uv rect. a3 tint rgb, opacity. a4 height, emissive gain, lift, 1 for a missing sprite. */
    const val SPRITE_V = QUAD + """
out vec2 vUv; flat out vec4 vTint; flat out vec4 vP; flat out vec2 vCs; out vec2 vWorld;
void main() {
  vWorld = a0.xy + turn(mix(a1.xy, a1.zw, corner), a0.zw);
  vUv = mix(a2.xy, a2.zw, corner);
  vTint = a3; vP = a4; vCs = a0.zw;
  gl_Position = clip(vWorld);
}
"""

    /** Half precision: only the picture's own coordinates and the map position need more. */
    const val SPRITE_F = """
in highp vec2 vUv; flat in vec4 vTint; flat in vec4 vP; flat in vec2 vCs; in highp vec2 vWorld;
uniform sampler2D uAlbedo, uSurface, uMap;
uniform highp vec2 uMapSize;
uniform float uRain;
$SURFACE_OUT
void main() {
  if (vP.w > 0.5) {
    vec2 c = floor(vUv * 4.0);
    surface(mix(vec3(0.8, 0.0, 0.6), vec3(0.02), mod(c.x + c.y, 2.0)), vec2(0.0), 0.0, 0.8, vP.x, 0.0, vTint.a);
    return;
  }
  vec4 al = texture(uAlbedo, vUv);
  float cover = al.a * vTint.a;
  if (cover < 0.004) discard;
  vec4 s = texture(uSurface, vUv);
  vec2 n = (s.rg * 255.0 - 128.0) / 127.0;
  n = vec2(n.x * vCs.x - n.y * vCs.y, n.x * vCs.y + n.y * vCs.x);
  float wet = uRain * (1.0 - texture(uMap, vWorld / uMapSize).g);
  surface(al.rgb * vTint.rgb * (1.0 - 0.15 * wet), n, min(0.95, s.b + 0.22 * wet), s.a * vP.y, vP.x, vP.z, cover);
}
"""

    /**
     * Marks on the ground, drawn by formula. a0 centre xy, cos, sin. a1.xy half size, a1.z kind, a1.w seed. a2.x strength, a2.y progress. a3 color.
     * Kinds: 0 blood spatter, 1 blood pool, 2 bullet mark, 3 scorch, 4 wet footprint, 5 painted exit zone, 6 spent case or chip (a2.y is its gloss).
     */
    const val DECAL_V = QUAD + """
out vec2 vP2; flat out vec4 vA1; flat out vec4 vA2; flat out vec4 vA3; flat out vec2 vCs; out vec2 vWorld;
void main() {
  vP2 = corner * 2.0 - 1.0;
  vWorld = a0.xy + turn(vP2 * a1.xy, a0.zw);
  vA1 = a1; vA2 = a2; vA3 = a3; vCs = a0.zw;
  gl_Position = clip(vWorld);
}
"""

    const val DECAL_F = """
in vec2 vP2; flat in vec4 vA1; flat in vec4 vA2; flat in vec4 vA3; flat in vec2 vCs; in vec2 vWorld;
uniform sampler2D uNoise;
$SURFACE_OUT
void main() {
  int kind = int(vA1.z + 0.5);
  vec2 local = vP2 * vA1.xy;
  vec4 fine = texture(uNoise, local * 0.55 + vA1.w * vec2(0.37, 0.71));
  vec4 broad = texture(uNoise, local * 0.16 + vA1.w * vec2(0.13, 0.57));
  float r = length(vP2);
  vec3 color = vA3.rgb; vec2 n = vec2(0.0); float gloss = 0.7; float cover = 0.0;
  if (kind == 0) {
    // Thrown along +x: a wet core, then droplets that thin out.
    float along = vP2.x * 0.5 + 0.5;
    float body = 1.0 - length(vec2((along - 0.28) * 2.6, vP2.y * (1.5 + along)));
    vec4 drops = texture(uNoise, local * 2.3 + vA1.w * vec2(0.71, 0.29));
    float core = smoothstep(0.0, 0.07, body * 0.5 + (fine.a - 0.5) * 0.35 + (drops.a - 0.5) * 0.55 - 0.22);
    float fan = smoothstep(0.85, 0.2, abs(vP2.y) / (0.25 + along)) * smoothstep(1.0, 0.55, along);
    float spots = smoothstep(0.70, 0.75, drops.a + fan * 0.16 - along * 0.06) * step(0.05, fan);
    cover = max(core, spots);
    n = (fine.rg - 0.5) * 0.35;
    color *= 0.55 + 0.6 * drops.a;
  } else if (kind == 1) {
    float grow = vA2.y;
    // The ragged edge reaches 1.7 times the radius, so the radius is scaled to leave it inside the quad and not cut straight.
    float edge = r * 1.7 / max(grow, 0.05) + (broad.a - 0.5) * 0.9 + (fine.a - 0.5) * 0.35;
    cover = smoothstep(0.98, 0.90, edge);
    float rim = smoothstep(0.72, 0.95, edge);
    n = vP2 / max(r, 0.01) * rim * 0.12;
    // Wet: a darker body under a bright rim that catches the sky, so it reads as a liquid and not as paint.
    gloss = 0.7;
    color *= mix(0.55, 1.0, rim);
  } else if (kind == 2) {
    float e = r + (fine.a - 0.5) * 0.9;
    float hole = smoothstep(0.34, 0.20, e);
    cover = smoothstep(0.95, 0.45, e);
    color = mix(color, vec3(0.012), hole);
    n = vP2 * 0.8 * smoothstep(0.9, 0.3, e);
    gloss = 0.05;
  } else if (kind == 3) {
    cover = smoothstep(1.0, 0.1, r + (broad.a - 0.5) * 0.8) * 0.8;
    gloss = 0.1;
  } else if (kind == 4) {
    vec2 q = vP2; q.y *= 1.0 + 0.35 * smoothstep(0.2, -0.3, abs(q.x + 0.25) - 0.2);
    float sole = smoothstep(1.0, 0.82, length(vec2(pow(abs(q.x), 1.6), q.y)));
    float gap = smoothstep(0.10, 0.16, abs(q.x + 0.32));
    float tread = 0.55 + 0.45 * step(0.35, fract((q.x + q.y * 0.4) * 5.0));
    cover = sole * gap * tread * (0.5 + 0.8 * fine.a);
    gloss = 0.55;
  } else if (kind == 6) {
    cover = smoothstep(1.0, 0.75, abs(vP2.y)) * smoothstep(1.0, 0.9, abs(vP2.x));
    n = vec2(0.0, vP2.y * 0.85);
    gloss = vA2.y;
  } else {
    // Hazard-striped border painted on the ground, worn by weather.
    vec2 edge = vA1.xy - abs(local);
    float d = min(edge.x, edge.y);
    float band = smoothstep(0.0, 0.03, d) * smoothstep(0.20, 0.17, d);
    float stripe = smoothstep(0.40, 0.46, abs(fract((local.x + local.y) * 1.1) - 0.5) * 2.0);
    float worn = smoothstep(0.34, 0.58, broad.a * 0.6 + fine.a * 0.5);
    cover = band * stripe * worn * 0.85;
    // Closed (a2.y = 1): a chalked bar along the zone's long side, across the way out.
    if (vA2.y > 0.5) {
      bool lx = vA1.x > vA1.y;
      float across = lx ? abs(local.y) : abs(local.x);
      float along = lx ? abs(local.x) : abs(local.y);
      float reach = (lx ? vA1.x : vA1.y) - 0.35;
      float bar = smoothstep(0.20, 0.14, across + (fine.a - 0.5) * 0.08) * smoothstep(reach, reach - 0.3, along);
      cover = max(cover, bar * smoothstep(0.25, 0.5, broad.a * 0.5 + fine.a * 0.6) * 0.45);
    }
    gloss = 0.25;
  }
  cover *= vA2.x;
  if (cover < 0.004) discard;
  surface(color, n * mat2(vCs.x, -vCs.y, vCs.y, vCs.x), gloss, 0.0, 0.0, 0.0, cover);
  oMisc = vec4(0.0); // a mark keeps the height and glow of what it lies on
}
"""

    /**
     * Sun shadows. Each edge is swept away from the sun; the red channel keeps the height below which a point is in shadow.
     * a0 = edge x0 y0 x1 y1, a1.x = height at the edge, a1.y = height where the sweep starts (0 is the ground).
     */
    const val SHADOW_V = QUAD + """
uniform vec2 uSun; // tiles of shadow per metre of height, pointing away from the sun
out float vH;
void main() {
  float h = a1.x * corner.y;
  vH = a1.x - h;
  gl_Position = clip(mix(a0.xy, a0.zw, corner.x) + uSun * h);
}
"""
    const val SHADOW_F = """
in float vH; out vec4 o;
void main() { o = vec4(vH * 0.125, 0.0, 0.0, 0.0); }
"""

    /** Shadows of people and tree crowns. a0 foot xy, height, width. a1.x kind: 0 person, 1 crown (a1.y = crown height, a1.z seed). a1.w opacity of the gun line. */
    const val CASTER_V = QUAD + """
uniform vec2 uSun;
out vec2 vL; flat out vec4 vA; flat out vec4 vB;
void main() {
  vA = a0; vB = a1;
  float len = length(uSun);
  vec2 dir = uSun / max(len, 0.001);
  vec2 side = vec2(-dir.y, dir.x);
  float reach = a0.z * len;
  if (a1.x < 0.5) {
    float pad = a0.w * 0.5;
    vL = vec2(mix(-pad, reach + pad, corner.x), mix(-pad, pad, corner.y) * 1.15);
    gl_Position = clip(a0.xy + dir * vL.x + side * vL.y);
  } else {
    vL = (corner * 2.0 - 1.0) * a0.w;
    gl_Position = clip(a0.xy + uSun * a1.y + vL);
  }
}
"""
    const val CASTER_F = """
in vec2 vL; flat in vec4 vA; flat in vec4 vB;
uniform vec2 uSun;
uniform sampler2D uNoise;
out vec4 o;
void main() {
  if (vB.x < 0.5) {
    float reach = max(vA.z * length(uSun), 0.01);
    float t = clamp(vL.x / reach, 0.0, 1.0);
    // Legs, then coat, then shoulders, then a head.
    float w = mix(0.15, 0.24, smoothstep(0.0, 0.35, t));
    w = mix(w, 0.33, smoothstep(0.35, 0.72, t));
    w = mix(w, 0.14, smoothstep(0.78, 0.86, t));
    w *= vA.w;
    float end = max(max(vL.x - reach, -vL.x), 0.0);
    float d = length(vec2(end, vL.y));
    if (d > w) discard;
    o = vec4(vA.z * (1.0 - t) * 0.125, 0.0, 0.0, 0.0);
  } else {
    vec4 n = texture(uNoise, vL * 0.13 + vB.z);
    vec4 f = texture(uNoise, vL * 0.5 + vB.z);
    float d = length(vL) / vA.w + (n.a - 0.5) * 0.7 + (f.a - 0.5) * 0.5;
    if (d > 0.86) discard;
    o = vec4(vB.y * 0.125 * smoothstep(0.86, 0.70, d) * 0.5, 0.0, 0.0, 0.0);
  }
}
"""

    /** A roofed area (a1.y = 1) is dark to the sun; a sun patch (a1.y = 0) opens it again. a0 rect or, for a patch, x0 y0 x1 y1 of the opening; a1.zw sweep, a2 the room it must stay in. */
    const val ROOFSHADE_V = QUAD + """
out vec2 vC; out vec2 vWorld; flat out vec4 vB; flat out vec4 vR;
void main() {
  vC = corner; vB = a1; vR = a2;
  vec2 p = a1.y > 0.5 ? mix(a0.xy, a0.zw, corner) : mix(a0.xy, a0.zw, corner.x) + a1.zw * corner.y;
  vWorld = p;
  gl_Position = clip(p);
}
"""
    const val ROOFSHADE_F = """
in vec2 vC; in vec2 vWorld; flat in vec4 vB; flat in vec4 vR; out vec4 o;
void main() {
  if (vB.y > 0.5) { o = vec4(vB.x * 0.125, 0.0, 0.0, 0.0); return; }
  if (any(lessThan(vWorld, vR.xy)) || any(greaterThan(vWorld, vR.zw))) discard;
  // One bar down the middle of the window, soft at the far end.
  float bar = smoothstep(0.02, 0.05, abs(vC.x - 0.5));
  float in_ = bar * smoothstep(0.0, 0.05, vC.x) * smoothstep(1.0, 0.95, vC.x) * smoothstep(1.0, 0.7, vC.y) ;
  o = vec4((1.0 - in_) * vB.x * 0.125, 0.0, 0.0, 0.0);
}
"""

    /** Sight, and a soft dark ring under people. Full-screen triangle; green = seen, blue = dimmed by a person standing there. */
    const val FULL_V = """
out vec2 vUv;
void main() {
  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
  vUv = p;
  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""
    const val SIGHT_F = """
in vec2 vUv; out vec4 o;
uniform sampler2D uPolar;
uniform vec4 uFrame;   // world left, top, width, height
uniform vec3 uEye;     // x, y, how far you can see
void main() {
  vec2 p = vec2(uFrame.x + vUv.x * uFrame.z, uFrame.y + (1.0 - vUv.y) * uFrame.w) - uEye.xy;
  float d = length(p);
  float a = atan(p.y, p.x) / 6.2831853;
  float spread = min(0.10 / max(d, 0.4), 0.12) / 6.2831853;
  float seen = 0.0, dim = 0.0;
  for (int i = -3; i <= 3; i++) {
    vec2 r = texture(uPolar, vec2(a + float(i) * spread, 0.5)).rg;
    seen += 1.0 - smoothstep(r.x - 0.05, r.x + 0.32, d);
    dim += smoothstep(r.y, r.y + 0.8, d);
  }
  float far = 1.0 - smoothstep(uEye.z * 0.72, uEye.z, d);
  o = vec4(0.0, seen / 7.0 * (1.0 - 0.30 * dim / 7.0) * far, 0.0, 0.0);
}
"""

    /** a0 centre xy, radius, strength. */
    const val BLOB_V = QUAD + """
out vec2 vL; flat out float vS;
void main() { vL = corner * 2.0 - 1.0; vS = a0.w; gl_Position = clip(a0.xy + vL * a0.z); }
"""
    const val BLOB_F = """
in vec2 vL; flat in float vS; out vec4 o;
void main() { float d = max(0.0, 1.0 - length(vL)); o = vec4(0.0, 0.0, smoothstep(0.0, 0.55, d) * vS, 0.0); }
"""

    /**
     * One lamp. Color goes to target 0; target 1 collects the direction light comes from, weighted, so the compose pass can
     * light full-resolution normals. a0 xy, height, radius. a1 rgb, row in the polar texture. a2 cone cos, sin, cos of half angle (-1 = all round).
     */
    const val LIGHT_V = QUAD + """
out vec2 vL; flat out vec4 vA; flat out vec4 vB; flat out vec4 vC;
void main() {
  vA = a0; vB = a1; vC = a2;
  vL = (corner * 2.0 - 1.0) * a0.w;
  gl_Position = clip(a0.xy + vL);
}
"""
    const val LIGHT_F = """
in vec2 vL; flat in vec4 vA; flat in vec4 vB; flat in vec4 vC;
uniform sampler2D uPolar;
uniform float uScale;
layout(location=0) out vec4 oColor;
layout(location=1) out vec4 oDir;
void main() {
  float d2 = dot(vL, vL);
  float r2 = vA.w * vA.w;
  if (d2 > r2) discard;
  float d = sqrt(d2);
  float turnBy = atan(vL.y, vL.x) / 6.2831853;
  float spread = min(0.05 / max(d, 0.3), 0.08) / 6.2831853;
  float seen = 0.0;
  for (int i = -2; i <= 2; i++) {
    vec2 r = texture(uPolar, vec2(turnBy + float(i) * spread, vB.w)).rg;
    float behind = smoothstep(r.y, r.y + 0.25, d) * exp(-max(d - r.y, 0.0) * 0.55);
    seen += (1.0 - smoothstep(r.x - 0.02, r.x + 0.16, d)) * (1.0 - 0.85 * behind);
  }
  seen *= 0.2;
  float edge = 1.0 - (d2 / r2) * (d2 / r2);
  float fall = edge * edge / (1.0 + d2 + vA.z * vA.z);
  if (vC.z > -0.99) {
    float c = dot(vL / max(d, 0.001), vC.xy);
    fall *= smoothstep(vC.z, mix(vC.z, 1.0, 0.55), c) + 0.06 * smoothstep(1.2, 0.2, d);
  }
  float w = fall * seen;
  vec3 dir = vec3(-vL, vA.z) / sqrt(d2 + vA.z * vA.z);
  float lum = dot(vB.rgb, vec3(0.3, 0.5, 0.2)) * w;
  // Noise of one step hides the rings that ten bits would leave in the dark.
  float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
  oColor = vec4(max(vB.rgb * w * uScale + grain / 1023.0 * step(0.0001, w), 0.0), 0.0);
  oDir = max(vec4(dir * 0.5 + 0.5, 1.0) * lum * uScale + grain / 255.0 * step(0.0001, w), 0.0);
}
"""

    /** Everything meets here: albedo x light, reflections, sight, mist, damage and grade. Writes display values. */
    const val COMPOSE_F = """
in highp vec2 vUv; out vec4 o;
uniform sampler2D uAlbedo, uSurface, uMisc, uLight, uDir, uMask, uMap, uNoise;
uniform highp vec4 uFrame;
uniform highp vec2 uMapSize;
uniform vec3 uSky, uKey, uToSun, uMistColor;
uniform vec4 uMist;      // density near, density far, start, end of the limited view
uniform vec4 uHurt;      // toward the shooter xy, strength, how close to death 0..1
uniform highp vec3 uEye;
uniform highp float uTime;
uniform float uBeat, uCrown, uUnder;
uniform float uInvScale, uSoft, uCold, uFade, uCloud, uGlint;
uniform highp vec2 uWindDir;
uniform highp vec3 uDyn;   // how much of the targets is in use, and the last coordinate inside it on each axis

const float LIFT = 0.24; // a sprite with lift 0.33 is 8% brighter
const float NIGHT_LIFT = 0.10; // and in the dark it also gets this much light of its own, times its albedo

vec3 film(vec3 x) {
  x = max(x, 0.0);
  vec3 hi = 0.6 + 0.4 * (1.0 - exp(-(x - 0.6) / 0.4));
  x = mix(x, hi, step(0.6, x));
  return mix(x * 12.92, 1.055 * pow(max(x, 0.00001), vec3(1.0 / 2.4)) - 0.055, step(0.0031308, x));
}

void main() {
  highp vec2 world = vec2(uFrame.x + vUv.x * uFrame.z, uFrame.y + (1.0 - vUv.y) * uFrame.w);
  highp vec2 tuv = min(vUv * uDyn.x, uDyn.yz);
  vec3 albedo = texture(uAlbedo, tuv).rgb;
  vec4 s = texture(uSurface, tuv);
  vec4 misc = texture(uMisc, tuv);
  vec4 field = texture(uMap, world / uMapSize);
  float height = misc.g * 8.0;
  vec2 nxy = s.rg * 2.0 - 1.0;
  vec3 n = vec3(nxy, sqrt(clamp(1.0 - dot(nxy, nxy), 0.02, 1.0)));
  float g = s.b, rough = max(1.0 - g, 0.12);

  vec4 mask = texture(uMask, tuv);
  // Everything the sun does is multiplied by uKey, so a mood without one (the fret) reads none of this.
  float sun = 0.0;
  if (uKey.r + uKey.g + uKey.b > 0.0) {
    // Sun shadow: five taps around the point, compared with the height of what is there.
    float ang = texture(uNoise, gl_FragCoord.xy / 256.0).b * 6.28;
    vec2 j = vec2(cos(ang), sin(ang)) * uSoft;
    highp vec2 tap = vec2(1.0, -1.0) / uFrame.zw * uDyn.x;
    for (int i = 0; i < 5; i++) {
      vec2 off = i == 0 ? vec2(0.0) : (i == 1 ? j : i == 2 ? -j : i == 3 ? vec2(-j.y, j.x) : vec2(j.y, -j.x));
      float top = texture(uMask, min(tuv + off * tap, uDyn.yz)).r * 8.0;
      sun += 1.0 - smoothstep(height + 0.06, height + 0.30, top);
    }
    sun *= 0.2;
    // Slow patches of cloud drift over the ground on days with a sun.
    if (uCloud > 0.0) {
      float drift = texture(uNoise, world * 0.011 + uWindDir * uTime * 0.0045).a * 0.65 + texture(uNoise, world * 0.027 - uWindDir * uTime * 0.007 + 0.4).a * 0.35;
      sun *= 1.0 - uCloud * smoothstep(0.52, 0.76, drift);
    }
  }

  float under = field.g * (1.0 - smoothstep(2.9, 3.2, height));     // under a roof, unless this is the roof
  float corner = field.b * (1.0 - smoothstep(0.8, 2.2, height));
  float open = 1.0 - 0.42 * corner - 0.55 * mask.b * (1.0 - smoothstep(0.3, 0.9, height));
  vec3 amb = uSky * (0.72 + 0.28 * n.z - 0.22 * n.y) * open * (1.0 - uUnder * under);

  // Sky in wet things: a slow cloud pattern slides over them, so a puddle looks like a puddle. Standing water is rougher on purpose:
  // its ripples break the reflection up and throw sun and lamps back as glitter.
  float wat = smoothstep(0.84, 0.94, g);
  float cloud = texture(uNoise, world * 0.021 + n.xy * (0.10 + 0.08 * wat) + uTime * vec2(0.0021, 0.0013)).a;
  vec3 spec = uSky * g * g * (0.05 + 0.07 * smoothstep(0.35, 0.75, cloud) * g * g + 0.5 * (1.0 - n.z)) * open * (1.0 - 0.6 * under);
  if (wat > 0.0) {
    float broad = texture(uNoise, world * 0.0125 + n.xy * 0.05 + uTime * vec2(0.0016, 0.0011) + 0.3).a;
    spec += uSky * wat * (0.02 + 0.02 * smoothstep(0.35, 0.85, broad) + 0.10 * length(n.xy) * (0.6 + 0.8 * broad)) * open * (1.0 - 0.7 * under);
  }

  float ndl = max(dot(n, uToSun), 0.0);
  float power = min(2.0 / (rough * rough * rough * rough) - 2.0 + 0.001, 600.0);
  // Water throws a lamp back as a narrow broken streak, not a blotch.
  power = mix(power, 140.0, wat);
  float gain = min((power + 8.0) / 60.0, 6.0) * g * 0.35 * mix(1.0, uGlint * 0.7, wat);
  float lampGain = min(mix(min(gain, 0.33), gain, wat), 0.8);
  vec3 hv = normalize(uToSun + vec3(0.0, 0.0, 1.0));
  vec3 lit = amb + uKey * ndl * sun;
  spec += uKey * pow(max(dot(n, hv), 0.0), power) * gain * ndl * sun;

  vec3 lamp = texture(uLight, tuv).rgb * uInvScale;
  vec4 dd = texture(uDir, tuv);
  // Where light is faint eight bits cannot hold its direction, so it fades to straight down.
  vec3 to = normalize(mix(vec3(0.0, 0.0, 1.0), dd.xyz / max(dd.w, 0.004) * 2.0 - 1.0 + vec3(0.0, 0.0, 0.05), smoothstep(0.03, 0.12, dd.w)));
  float reach = 1.0 - smoothstep(2.6, 3.4, height);           // lamps stand below the roofs
  float lndl = max(dot(n, to) * 0.92 + 0.08, 0.0);
  lit += lamp * lndl * reach;
  lit *= 1.0 - 0.35 * mask.b * (1.0 - smoothstep(0.3, 0.9, height));
  spec += uSky * 0.07 * pow(1.0 - n.z, 2.0) * step(0.001, misc.b) * open;   // sky rim: people stay readable against the ground
  // In the dark a lift that multiplies nothing does nothing: whom you can see (and the dead you have found) is also lit a little from within.
  float dark = 1.0 - smoothstep(0.05, 0.20, dot(uSky, vec3(0.30, 0.55, 0.15)));
  lit += vec3(NIGHT_LIFT * dark * misc.b / 0.33);
  vec3 lh = normalize(to + vec3(0.0, 0.0, 1.0));
  // Where light is faint its direction is a guess (straight down), and a flat wet thing would catch all of it: no glint then.
  spec += lamp * pow(max(dot(n, lh), 0.0), power) * lampGain * lndl * reach * smoothstep(0.03, 0.12, dd.w);

  vec3 c = albedo * lit + spec + albedo * misc.r * 4.0;

  // Air: mist thickens with distance and glows round lamps.
  float d = distance(world, uEye.xy);
  float m1 = texture(uNoise, world * 0.012 + uTime * vec2(0.0045, 0.0017)).a;
  float m2 = texture(uNoise, world * 0.037 + uTime * vec2(-0.0032, 0.0061) + 0.31).a;
  float bank = smoothstep(0.25, 0.85, m1 * 0.65 + m2 * 0.45);
  float air = (uMist.x + (uMist.y - uMist.x) * smoothstep(uMist.z, uMist.w, d)) * (0.45 + 0.9 * bank) * (1.0 - 0.8 * under);
  air = clamp(air, 0.0, 0.94);
  c = mix(c, uMistColor * (0.85 + 0.3 * bank) + lamp * reach * 0.10, air);
  c += lamp * reach * 0.012 * (0.5 + bank);

  c = film(c) * (1.0 + LIFT * misc.b);
  // A floor, so a person is never pure black in the dark, and a thin cool rim that outlines him against the ground there.
  c += (0.015 + 0.035 * dark) * misc.b / 0.33;
  c += dark * vec3(0.50, 0.68, 1.0) * 0.05 * pow(1.0 - n.z, 1.5) * step(0.001, misc.b);

  // What you cannot see now: colder, flatter, darker, still readable. Roofs, wall tops and crowns stay in view.
  float seen = max(mask.g, 0.62 * smoothstep(2.4, 3.0, height));
  seen = mix(seen, uCrown, smoothstep(3.1, 3.3, height));             // no sight cones drawn across roofs and crowns
  float grey = dot(c, vec3(0.30, 0.55, 0.15));
  vec3 lost = mix(vec3(grey) * vec3(0.90, 1.0, 1.09), c, 0.15) * mix(0.65, 0.88, air);
  c = mix(lost, c, seen);

  // Grade: cold shadows, lifted black, a small vignette.
  c = mix(c, c * vec3(0.93, 1.0, 1.05), uCold * (1.0 - smoothstep(0.0, 0.45, grey)));
  vec2 v = vUv * 2.0 - 1.0;
  c *= 1.0 - 0.14 * smoothstep(0.45, 1.6, dot(v, v));

  // Hurt: arterial red presses in from the side it came from, and pulses faintly at the rim when badly wounded.
  float rim = smoothstep(0.35, 1.5, dot(v, v));
  vec2 sv = vec2(v.x, -v.y);
  float side = smoothstep(0.1, 1.0, dot(normalize(sv + 0.0001), uHurt.xy)) * smoothstep(0.80, 1.25, length(sv));
  // Badly wounded: the colour drains, the edges close in, and the vignette beats with the heart (a double thump, faster as it gets worse).
  float low = uHurt.w;
  float ph = uBeat;
  float beat = exp(-ph * 14.0) + 0.55 * exp(-abs(ph - 0.28) * 22.0);
  c = mix(c, vec3(dot(c, vec3(0.30, 0.55, 0.15))) * vec3(0.96, 1.0, 1.02), 0.55 * low);
  c *= 1.0 - low * (0.10 + 0.16 * beat) * smoothstep(0.15, 1.4, dot(v, v));
  float red = clamp(uHurt.z * (0.25 * rim + 0.6 * side) + low * (0.07 + 0.22 * beat) * rim, 0.0, 0.5);
  c = mix(c, vec3(0.42, 0.055, 0.06) * (0.35 + 0.9 * grey), red);

  c *= uFade;
  c = max(c, vec3(0.043, 0.059, 0.063));
  c += (texture(uNoise, gl_FragCoord.xy / 256.0 + 0.5).b - 0.5) / 255.0;
  o = vec4(c, 1.0);
}
"""

    /**
     * Drawn over the finished picture. a0 xy, cos, sin. a1.xy half size, a1.z kind, a1.w seed. a2 color, opacity. a3.x progress.
     * Kinds: 0 streak, 1 muzzle flash, 2 soft puff (lit by the scene), 3 reticle arc, 4 bar, 5 spark, 6 water ring, 7 soft glow.
     */
    const val OVER_V = QUAD + """
out vec2 vP; flat out vec4 vA; flat out vec4 vColor; flat out vec4 vX; out vec2 vS;
void main() {
  vP = corner * 2.0 - 1.0;
  vA = a1; vColor = a2; vX = a3;
  gl_Position = clip(a0.xy + turn(vP * a1.xy, a0.zw));
  vS = gl_Position.xy * 0.5 + 0.5;
}
"""
    const val OVER_F = """
in vec2 vP; flat in vec4 vA; flat in vec4 vColor; flat in vec4 vX; in vec2 vS; out vec4 o;
uniform sampler2D uNoise, uLight, uMask;
uniform vec3 uSky, uKey;
uniform float uInvScale, uDyn;
vec3 show(vec3 x) { x = min(x, 1.0); return 1.055 * pow(max(x, 0.0001), vec3(0.4167)) - 0.055; }
void main() {
  int kind = int(vA.z + 0.5);
  float r = length(vP);
  // Output is premultiplied: alpha 0 adds light, alpha 1 covers.
  if (kind == 0) {
    float across = exp(-vP.y * vP.y * 9.0) ;
    float core = exp(-vP.y * vP.y * 90.0);
    float along = smoothstep(-1.0, 0.7, vP.x) * smoothstep(1.0, 0.92, vP.x);
    vec3 c = vColor.rgb * across * 0.55 + vec3(1.0, 0.95, 0.8) * core;
    o = vec4(c * along * vColor.a, 0.0);
  } else if (kind == 1) {
    // A ragged tongue forward and two short side vents, different every shot.
    vec4 nz = texture(uNoise, vP * 0.10 + vA.w * vec2(0.37, 0.83));
    float x = vP.x * 0.5 + 0.5;
    float tongue = (1.0 - x) * 0.55 * (0.45 + nz.a) - abs(vP.y) * 1.6 + 0.06 * (1.0 - x);
    float f = smoothstep(0.0, 0.16, tongue) * smoothstep(0.0, 0.05, x);
    vec2 q = vec2(vP.x + 0.82, abs(vP.y));
    float vent = smoothstep(0.30, 0.0, abs(q.x - q.y * 0.30) * 3.2 + q.y * 0.9);
    float hot = exp(-dot(vP - vec2(-0.85, 0.0), vP - vec2(-0.85, 0.0)) * 14.0);
    float glow = exp(-r * r * 3.0) * 0.28;
    vec3 c = vec3(1.0, 0.56, 0.20) * (f * 0.9 + vent * 0.8 + glow) + vec3(1.0, 0.93, 0.75) * (smoothstep(0.12, 0.35, tongue) + hot);
    o = vec4(c * vColor.a * smoothstep(0.05, 0.4, texture(uMask, vS * uDyn).g), 0.0);
  } else if (kind == 2) {
    vec4 nz = texture(uNoise, vP * 0.11 + vA.w * vec2(0.53, 0.29));
    float a = smoothstep(1.0, 0.15, r + (nz.a - 0.5) * 1.1) * vColor.a;
    vec3 lamp = texture(uLight, vS * uDyn).rgb * uInvScale;
    float seen = texture(uMask, vS * uDyn).g;
    vec3 c = show(vColor.rgb * (uSky + uKey * 0.4 + lamp * 1.2)) * mix(0.55, 1.0, seen);
    o = vec4(c * a, a);
  } else if (kind == 3) {
    float w = fwidth(r) * 1.3;
    float ring = smoothstep(w, 0.0, abs(r - 0.92) - vA.w);
    float gap = smoothstep(0.80, 0.86, max(abs(vP.x), abs(vP.y)) / max(r, 0.01));
    float a = ring * gap * vColor.a;
    o = vec4(vColor.rgb * a, a);
  } else if (kind == 4) {
    vec2 q = smoothstep(vec2(1.0), vec2(0.65), abs(vP));
    float a = q.x * q.y * vColor.a;
    o = vec4(vColor.rgb * a, a);
  } else if (kind == 5) {
    float a = exp(-vP.y * vP.y * 5.0) * smoothstep(-1.0, 0.9, vP.x) * smoothstep(1.0, 0.85, vP.x) * smoothstep(0.05, 0.4, texture(uMask, vS * uDyn).g);
    o = vec4(vColor.rgb * a * vColor.a, 0.0);
  } else if (kind == 6 || kind == 8) {
    float ring = exp(-pow((r - 0.2 - 0.7 * vX.x) * 11.0, 2.0)) * (1.0 - vX.x);
    // Edge pulses (kind 8) are for what you cannot see; a ring on the ground only shows where you can.
    float a = ring * vColor.a * (kind == 8 ? 1.0 : smoothstep(0.05, 0.4, texture(uMask, vS * uDyn).g));
    o = vec4(vColor.rgb * a, a * 0.5);
  } else {
    float a = max(0.0, 1.0 - r); a *= a;
    o = vec4(vColor.rgb * a * vColor.a, 0.0);
  }
}
"""

    /** Rain, worked out from the instance number alone: short slanting streaks, then a splash where each one lands. */
    const val RAIN_V = """
layout(location=0) in vec2 corner;
uniform vec4 uView, uFrame;
uniform float uTime, uAmount;
out vec2 vP; flat out float vKind; flat out float vAge; out vec2 vWorld; out vec2 vS;
float hash(float n) { return fract(sin(n * 127.1) * 43758.5453); }
void main() {
  float id = float(gl_InstanceID);
  float rate = 1.6 + hash(id) * 0.8;
  float t = uTime * rate + hash(id + 0.5) * 40.0;
  float turnNo = floor(t);
  float age = fract(t);
  // Drops are fixed to the world, wrapped round the view, so they do not slide with the camera.
  vec2 span = uFrame.zw + 4.0;
  vec2 spot = vec2(hash(id * 1.7 + turnNo * 3.1), hash(id * 2.3 + turnNo * 5.7)) * span;
  vec2 at = uFrame.xy - 2.0 + mod(spot - uFrame.xy, span);
  vP = corner * 2.0 - 1.0;
  const float FALL = 0.45;
  if (age < FALL) {
    float k = age / FALL;
    vKind = 0.0; vAge = k;
    // High drops spread away from the middle of the view, as they would for a camera overhead.
    vec2 centre = uFrame.xy + uFrame.zw * 0.5;
    float z = (1.0 - k) * 0.11;
    vec2 dir = normalize((at - centre) * 0.11 + vec2(-0.55, -0.9));
    vec2 p = at + (at - centre) * z + vec2(-0.55, -0.9) * (1.0 - k) * 1.3;
    float len = 0.17 + 0.1 * hash(id + 9.0);
    p += dir * vP.x * len + vec2(-dir.y, dir.x) * vP.y * 0.011;
    vWorld = p;
  } else {
    vKind = 1.0; vAge = (age - FALL) / (1.0 - FALL);
    vWorld = at + vP * (0.06 + 0.10 * hash(id + 3.0));
  }
  gl_Position = vec4(vWorld * uView.xy + uView.zw, 0.0, 1.0);
  vS = gl_Position.xy * 0.5 + 0.5;
}
"""
    const val RAIN_F = """
in vec2 vP; flat in float vKind; flat in float vAge; in vec2 vWorld; in vec2 vS; out vec4 o;
uniform sampler2D uMap, uSurface, uMisc;
uniform float uDyn;
uniform vec2 uMapSize;
uniform vec3 uTint;
uniform float uAmount, uInside;
void main() {
  // No rain under a roof you can see through; a closed roof is rained on.
  float dry = texture(uMap, vWorld / uMapSize).g * uInside;
  float a;
  if (vKind < 0.5) a = smoothstep(1.0, 0.3, abs(vP.x)) * smoothstep(1.0, 0.0, abs(vP.y)) * 0.32 * smoothstep(0.0, 0.3, vAge);
  else {
    // Rings only on the ground and on water: leaves, roofs and people are not wet pools.
    if (texture(uMisc, vS * uDyn).g * 8.0 > 0.3) discard;
    float wet = smoothstep(0.80, 0.92, texture(uSurface, vS * uDyn).b);
    float r = length(vP); a = exp(-pow((r - 0.25 - 0.6 * vAge) * 7.0, 2.0)) * (1.0 - vAge) * 0.22 * mix(0.5, 1.0, wet);
  }
  a *= (1.0 - dry) * uAmount;
  o = vec4(uTint * a, a * 0.4);
}
"""
}
