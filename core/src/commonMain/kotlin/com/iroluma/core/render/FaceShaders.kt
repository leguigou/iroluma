package com.iroluma.core.render

/**
 * Retouche d'un visage suivi point par point (objectif Idol 85), avant l'objectif et la pellicule : la même passe dans le viseur,
 * la vidéo et la photo. Aucune forme ne bouge. [MASK] dessine lèvres, yeux, bouche et cils ; [RETOUCH] les embellit.
 */
object FaceShaders {
    /** Petit côté du masque, en pixels. */
    const val MASK_SIDE = 512f
    /** Petit côté de l'image douce qui donne le teint autour d'un point. */
    const val TONE_SIDE = 270f

    const val MASK_VERTEX = """#version 300 es
layout(location = 0) in vec2 aAt;
layout(location = 1) in vec4 aPart;
out vec4 vPart;
void main() { vPart = aPart; gl_Position = vec4(aAt * 2.0 - 1.0, 0.0, 1.0); }
"""
    const val MASK = """#version 300 es
precision mediump float;
in vec4 vPart;
out vec4 o;
void main() { o = vPart; }
"""
    const val RETOUCH = """#version 300 es
precision highp float;
uniform sampler2D uSrc;
uniform sampler2D uMask; // lèvres, yeux, intérieur de la bouche, cils
uniform sampler2D uTint; // image douce
uniform vec2 uRes;
uniform float uForce;
uniform vec4 uFace[2];  // milieu des yeux, axe divisé par la taille
uniform vec4 uTone[2];  // peau, présence
uniform vec4 uCheek[4]; // centre, visibilité
uniform vec4 uBag[4];
in vec2 vUv;
out vec4 o;
const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
vec3 src(vec2 uv) { return texture(uSrc, uv).rgb; }
""" + SKIN_FUNCTIONS + """
float bump(vec2 d, float a, float b) { return exp(-(d.x * d.x / (a * a) + d.y * d.y / (b * b))); }
void main() {
  vec3 c = src(vUv);
  o = vec4(c, 1.0);
  float ratio = uRes.x / uRes.y;
  vec2 at = vUv * vec2(ratio, 1.0);
  // Le visage le plus proche ; u suit les yeux, v descend vers la bouche.
  int f = 0; vec2 p = vec2(9.0);
  for (int k = 0; k < 2; k++) {
    if (uTone[k].a <= 0.0) continue;
    vec2 d = at - uFace[k].xy, a = uFace[k].zw, q = vec2(dot(d, a), dot(d, vec2(a.y, -a.x)));
    if (length(q) < length(p)) { p = q; f = k; }
  }
  float oval = 1.0 - smoothstep(0.70, 1.0, p.x * p.x / 1.35 + (p.y - 0.5) * (p.y - 0.5) / 2.2);
  if (oval <= 0.0) return;
  float force = uForce * uTone[f].a;
  vec3 tone = max(uTone[f].rgb, 0.02);
  float ty = dot(tone, LUMA);
  vec2 axis = uFace[f].zw, side = axis / dot(axis, axis), down = vec2(side.y, -side.x);
  vec2 su = side / vec2(ratio, 1.0), sv = down / vec2(ratio, 1.0), t = 1.0 / vec2(textureSize(uMask, 0));
  vec4 m = texture(uMask, vUv) * 0.4 + (texture(uMask, vUv + t) + texture(uMask, vUv - t) + texture(uMask, vUv + vec2(t.x, -t.y)) + texture(uMask, vUv + vec2(-t.x, t.y))) * 0.15;
  float parts = clamp(m.r + m.g + m.b, 0.0, 1.0);
  vec3 soft = max(texture(uTint, vUv).rgb, 0.01);
  float y = max(dot(c, LUMA), 0.005), sy = dot(soft, LUMA);

  // Teint : les rougeurs et les taches rejoignent la couleur du visage, sans éclaircir ni foncer la peau.
  float flesh = skin(soft) * oval * (1.0 - parts) * force;
  c *= mix(vec3(1.0), clamp(tone * (sy / ty) / soft, 0.8, 1.25), flesh * 0.30);
  // Brillances calmées.
  c *= 1.0 - 0.16 * flesh * smoothstep(1.15, 1.55, sy / ty);
  float under = 0.0, blush = 0.0;
  for (int k = f * 2; k < f * 2 + 2; k++) {
    vec2 d = at - uBag[k].xy, b = vec2(dot(d, axis), dot(d, vec2(axis.y, -axis.x)));
    // La paupière remonte vers les coins : la zone suit sa courbe.
    float low = b.y + 1.1 * b.x * b.x;
    under = max(under, smoothstep(-0.12, -0.03, low) * (1.0 - smoothstep(0.09, 0.27, low)) * (1.0 - smoothstep(0.24, 0.42, abs(b.x))));
    d = at - uCheek[k].xy; vec2 q = vec2(dot(d, axis), dot(d, vec2(axis.y, -axis.x)));
    // Le fard remonte vers la tempe.
    q.y += abs(p.x) * 0.55 - 0.30; blush += bump(q, 0.34, 0.24) * uCheek[k].z;
  }
  // Cernes : l'ombre et le violet rejoignent la joue juste en dessous, éclairée comme eux. Les plis et le grain restent.
  under *= (1.0 - parts) * (1.0 - m.a) * force;
  if (under > 0.0) {
    vec3 own = vec3(0.0); float total = 0.0;
    for (int k = 0; k < 12; k++) {
      float g = float(k) * 2.39996; vec3 s = src(vUv + (su * cos(g) + sv * sin(g)) * 0.055 * sqrt((float(k) + 0.5) / 12.0));
      float w = 0.02 + skin(s) * smoothstep(0.25, 0.5, dot(s, LUMA) / ty); own += s * w; total += w;
    }
    own = max(own / total, 0.02);
    vec3 cheek = mix(texture(uTint, vUv + sv * 0.30).rgb, tone * 0.97, 0.35);
    float gain = max(dot(cheek, LUMA) / dot(own, LUMA), 1.0);
    vec3 hue = clamp(cheek / own / gain, 0.88, 1.14);
    c *= mix(vec3(1.0), min(gain, 1.55) * mix(vec3(1.0), hue, smoothstep(1.0, 1.08, gain)), under * 0.85);
  }
  // Lumière de studio : front, arête du nez et pommettes prennent la lumière, le bas des joues se creuse.
  float glow = bump(p - vec2(0.0, -0.42), 0.34, 0.18) + bump(p - vec2(0.0, 0.34), 0.055, 0.28) + 0.8 * bump(vec2(abs(p.x) - 0.60, p.y - 0.36), 0.20, 0.09) + 0.5 * bump(p - vec2(0.0, 1.52), 0.16, 0.10);
  float shade = bump(vec2(abs(p.x) - 0.80, p.y - 0.98), 0.17, 0.34);
  c *= 1.0 + flesh * (0.11 * glow * (1.0 - smoothstep(0.55, 0.85, sy)) - vec3(0.05, 0.09, 0.11) * shade);
  c *= mix(vec3(1.0), vec3(1.03, 0.87, 0.92), min(blush, 1.0) * flesh * 0.80);

  // Regard : plus net, blanc de l'œil plus blanc, iris éclairé, cils soulignés.
  if (m.g > 0.0) {
    vec3 blur = vec3(0.0);
    for (int k = 0; k < 8; k++) { float g = float(k) * 0.7853982; blur += src(vUv + (su * cos(g) + sv * sin(g)) * 0.035); }
    vec3 e = c + (c - blur * 0.125) * 0.55; float l = max(dot(e, LUMA), 0.01), white = smoothstep(0.45, 0.80, l / ty) * (1.0 - smoothstep(0.35, 0.55, 1.0 - min(c.g, c.b) / max(c.r, 0.02)));
    e = mix(e, vec3(l) * vec3(1.0, 1.0, 1.02), white * 0.65);
    e *= 1.0 + 0.16 * white * (1.0 - smoothstep(0.7, 0.95, l)) + 0.30 * smoothstep(0.08, 0.25, l) * (1.0 - smoothstep(0.35, 0.55, l));
    c = mix(c, max(e, 0.0), m.g * force);
  }
  c *= 1.0 - 0.62 * m.a * m.a * force;

  // Dents : claires et peu colorées, entre les lèvres. La langue et les gencives gardent leur couleur.
  if (m.b > 0.0) {
    float sat = 1.0 - min(c.r, min(c.g, c.b)) / max(max(c.r, max(c.g, c.b)), 0.02), red = (c.r - c.g) / max(c.r + c.g + c.b, 0.03);
    float teeth = m.b * smoothstep(0.35, 0.70, y / ty) * (1.0 - smoothstep(0.34, 0.50, sat)) * (1.0 - smoothstep(0.09, 0.15, red)) * force;
    float l = dot(c, LUMA);
    vec3 w = vec3(l * 1.20) * vec3(1.0, 1.0, 1.015);
    c = mix(c, max(c, w / max(1.0, max(w.b, w.r) / 0.96)), teeth * 0.95);
  }

  // Rouge à lèvres : la couleur change, les plis et les reflets restent.
  if (m.r > 0.0) {
    float l = dot(c, LUMA); const vec3 ROSE = vec3(0.80, 0.16, 0.24);
    vec3 paint = ROSE * (l / dot(ROSE, LUMA)); float top = max(paint.r, 1.0);
    paint = (paint + (top - 1.0) * vec3(0.0, 0.45, 0.45)) / top;
    float shine = smoothstep(1.02, 1.35, l / max(sy, 0.02));
    c = mix(c, mix(paint, c, 0.42 + 0.4 * shine) * (1.0 + 0.22 * shine), m.r * force * 0.70);
  }
  o = vec4(clamp(c, 0.0, 1.0), 1.0);
}
"""
}
