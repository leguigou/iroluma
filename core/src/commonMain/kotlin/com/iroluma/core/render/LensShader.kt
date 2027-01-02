package com.iroluma.core.render

/** Ce que le verre fait à l'image avant la pellicule : recadrage, courbure, bords, tourbillon ; et la passe qui le fait avant la date d'une bande. */
object LensShader {
    /** Géométrie et flou des bords de l'objectif. Demande uSrc, uRes, uLens, vScene et LUMA. */
    internal const val FUNCTIONS = """float hash(vec2 p) {
  p = fract(p * vec2(123.34, 456.21));
  p += dot(p, p + 45.32);
  return fract(p.x * p.y);
}

vec3 src(vec2 uv) { return texture(uSrc, uv).rgb; }

// Objectif : barillet normalisé au coin, pour que la lecture ne sorte jamais du cadre.
vec2 lens(vec2 uv, float ratio) {
  vec2 d = uv - 0.5, i = d * vec2(ratio, 1.0);
  float r2 = dot(i, i) / (0.25 * (ratio * ratio + 1.0));
  return 0.5 + d * (1.0 + uLens.y * r2) / ((1.0 + uLens.y) * uLens.x);
}

// Bords doux et flou tournant : seize lectures, décalées au hasard d'un pixel à l'autre pour ne pas dessiner de fantômes.
vec3 edges(vec2 uv, float ratio) {
  vec2 i = (uv - 0.5) * vec2(ratio, 1.0);
  float r = length(i) / (0.5 * min(ratio, 1.0) + 0.5 * max(ratio, 1.0) * 0.5);
  float turn = uLens.w * 0.13 * smoothstep(0.30, 1.15, r);
  float soft = uLens.z * 0.013 * min(ratio, 1.0) * smoothstep(0.35, 1.2, r);
  float h = hash(vScene * uRes * 0.37);
  vec3 sum = vec3(0.0); float total = 0.0;
  for (int k = 0; k < 16; k++) {
    float t = (float(k) + h) / 16.0 * 2.0 - 1.0;
    float a = turn * t, g = float(k) * 2.39996 + h * 6.2831853;
    vec2 p = vec2(cos(a) * i.x - sin(a) * i.y, sin(a) * i.x + cos(a) * i.y) + vec2(cos(g), sin(g)) * soft * sqrt((float(k) + 0.5) / 16.0);
    vec3 c = src(clamp(p / vec2(ratio, 1.0) + 0.5, 0.0, 1.0));
    // Les points clairs pèsent plus lourd : ils s'étalent en taches, comme à travers une vraie lentille.
    float w = 0.25 + dot(c, LUMA) * dot(c, LUMA);
    sum += c * w; total += w;
  }
  return sum / total;
}
"""

    /**
     * Ce qui précède la pellicule quand il faut une passe de plus : les miroirs d'un kaléidoscope, ou
     * l'objectif seul, avant d'écrire la date sur une bande : un caméscope la pose sur l'image déjà formée.
     * Sans cette passe, un objectif qui recadre agrandirait la date et la couperait. FINISH reçoit alors un uLens neutre.
     */
    const val LENS = """#version 300 es
#define OPTICS 1
precision highp float;
in vec2 vScene;
out vec4 o;
uniform sampler2D uSrc;
uniform vec2 uRes;
uniform vec4 uLens;
uniform float uSharp; // part de netteté déjà perdue par le signal vidéo
uniform float uMirrors; // côté des miroirs, en part du petit côté ; 0 = absents
const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

""" + FUNCTIONS + "#if OPTICS == 1\n" + LightShaders.FUNCTIONS + """#endif
// Trois miroirs en triangle, l'un des sommets au centre : l'image se replie jusqu'à tomber dans le triangle,
// étiré à la largeur de la scène. Chaque reflet perd un peu de lumière, comme sur un vrai miroir.
vec3 kaleidoscope(vec2 uv, float ratio) {
  vec2 unit = vec2(ratio, 1.0) / min(ratio, 1.0);
  vec2 p = (uv - 0.5) * unit / uMirrors;
  float n = 0.0;
  for (int k = 0; k < 8; k++) {
    float d = dot(p, vec2(0.8660254, 0.5));
    if (d < 0.0) { p -= 2.0 * d * vec2(0.8660254, 0.5); n += 1.0; }
    d = dot(p, vec2(-0.8660254, 0.5));
    if (d < 0.0) { p -= 2.0 * d * vec2(-0.8660254, 0.5); n += 1.0; }
    if (p.y > 0.8660254) { p.y = 1.7320508 - p.y; n += 1.0; }
  }
  return vec3(clamp(0.5 + (p - vec2(0.0, 0.4330127)) / unit, 0.0, 1.0), pow(0.95, n));
}
void main() {
  float ratio = uRes.x / uRes.y;
  vec2 uv = lens(vScene, ratio);
  float lit = 1.0;
  if (uMirrors > 0.0) { vec3 m = kaleidoscope(uv, ratio); uv = m.xy; lit = m.z; }
  vec3 c = src(uv) * lit;
  float r = length((uv - 0.5) * vec2(ratio, 1.0)) / (0.5 * min(ratio, 1.0) + 0.5 * max(ratio, 1.0) * 0.5);
  float k = smoothstep(0.30, 0.55, r) * (1.0 - 0.5 * uSharp);
  if ((uLens.z > 0.0 || uLens.w > 0.0) && k > 0.0) c = mix(c, edges(uv, ratio), k);
#if OPTICS == 1
  c = soften(uv, ratio, c, 1.0 - 0.3 * uSharp);
  if (uAir.y > 0.0) c = prism(uv, ratio, c);
#endif
  o = vec4(c, 1.0);
}
"""
}
