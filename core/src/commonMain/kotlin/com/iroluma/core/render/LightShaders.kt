package com.iroluma.core.render

import kotlin.math.*

/**
 * Objectifs qui jouent avec les lumières et la netteté : Star 6, Bokeh 75, Nocturne 50, Prism et Miniature.
 * Les passes SHRINK, SOFT, PICK et RAY travaillent sur de petites images de taille fixe ([SOFT_SIDE], [STAR_SIDE]) :
 * le même effet dans le viseur, la vidéo et une photo de 12 Mpx. Elles ne tournent que si l'objectif les demande.
 */
object LightShaders {
    /** Petit côté de l'image floue, en pixels. */
    const val SOFT_SIDE = 270f
    /** Petit côté de l'image des étoiles, en pixels. */
    const val STAR_SIDE = 360f
    /** Chaque passe d'une branche lit six points ; à la suivante, le pas est six fois plus grand. */
    val STAR_STEPS = floatArrayOf(1f, 6f, 36f)
    /** Inclinaison de l'étoile, en radians : un filtre n'est jamais vissé parfaitement droit. */
    const val STAR_TILT = 0.17f

    private const val STAR_FADE = 0.034f
    fun fade(step: Float) = exp(-STAR_FADE * step)
    private fun angle(k: Int, points: Int) = (PI / 2).toFloat() + STAR_TILT + k * (2 * PI).toFloat() / points
    fun rayX(k: Int, points: Int) = cos(angle(k, points))
    fun rayY(k: Int, points: Int) = sin(angle(k, points))

    /** Rayon du flou à cet endroit, de 0 à 1. Demande uBlur. */
    internal const val HAZE = """uniform vec4 uBlur; // bokeh, miniature
float haze(vec2 uv, float ratio) {
  // Un peu plus de place dans le grand côté : un visage y tient entier.
  float r = length((uv - 0.5) * vec2(ratio, 1.0) * (ratio > 1.0 ? vec2(0.8, 1.0) : vec2(1.0, 0.8))) / (0.5 * min(ratio, 1.0) + 0.25 * max(ratio, 1.0));
  return max(uBlur.x * smoothstep(0.38, 0.84, r), uBlur.y * 0.62 * smoothstep(0.09, 0.36, abs(uv.y - 0.5)));
}
"""

    /** Ce que FINISH et LENS ajoutent à l'image nette. Demande uSrc, uRes, src et LUMA. */
    internal const val FUNCTIONS = HAZE + """uniform sampler2D uSoft; // image floue
uniform vec4 uAir;        // étoile, prisme, nuit
// Le flou remplace l'image nette dès qu'il est plus large que la définition de la petite image.
vec3 soften(vec2 uv, float ratio, vec3 col, float part) {
  if (uBlur.x + uBlur.y <= 0.0) return col;
  float k = smoothstep(0.02, 0.20, haze(uv, ratio)) * part;
  if (k <= 0.0) return col;
  vec2 t = 0.5 / vec2(textureSize(uSoft, 0));
  vec3 s = texture(uSoft, uv + t).rgb + texture(uSoft, uv - t).rgb + texture(uSoft, uv + vec2(t.x, -t.y)).rgb + texture(uSoft, uv + vec2(-t.x, t.y)).rgb;
  return mix(col, s * 0.25, k);
}
// Une facette de verre : au-delà de son arête, le centre de l'image revient une seconde fois, les couleurs séparées.
vec3 facet(vec2 uv, float ratio, vec3 col, vec2 n, float edge, float shift) {
  vec2 unit = vec2(ratio, 1.0) / min(ratio, 1.0);
  float d = dot((uv - 0.5) * unit, n) - edge;
  float k = smoothstep(0.0, 0.16, d) * uAir.y;
  if (d < -0.05) return col;
  vec2 v = n / unit;
  vec3 g = vec3(0.0);
  for (int i = 0; i < 3; i++) {
    float s = shift + (float(i) - 1.0) * 0.006;
    g += vec3(src(clamp(uv - v * (s - 0.011), 0.0, 1.0)).r, src(clamp(uv - v * s, 0.0, 1.0)).g, src(clamp(uv - v * (s + 0.011), 0.0, 1.0)).b);
  }
  g /= 3.0;
  // Un reflet s'ajoute à la lumière plus qu'il ne cache l'image.
  col = mix(col, 1.0 - (1.0 - col * 0.72) * (1.0 - g * 0.72), k * 0.85);
  // L'arête décompose la lumière qui la traverse : rouge dehors, bleu dedans.
  float x = d / 0.24 + 0.1;
  vec3 rainbow = clamp(1.0 - abs(vec3(x - 0.72, x - 0.5, x - 0.28) * 2.4), 0.0, 1.0);
  rainbow = rainbow * rainbow * (3.0 - 2.0 * rainbow);
  float lit = 0.05 + 0.40 * dot(g, LUMA);
  return 1.0 - (1.0 - col) * (1.0 - rainbow * lit * uAir.y * 0.75);
}
vec3 prism(vec2 uv, float ratio, vec3 col) {
  col = facet(uv, ratio, col, vec2(-0.940, -0.342), 0.20, 0.34);
  return facet(uv, ratio, col, vec2(0.819, 0.574), 0.27, 0.40);
}
"""

    /** Ombres de nuit : le bruit coloré s'efface, les noirs se posent et bleuissent, les couleurs éclairées s'enrichissent. */
    internal const val NIGHT = """vec3 nocturne(vec2 uv, vec2 px, vec3 c) {
  float y = dot(c, LUMA), dark = 1.0 - smoothstep(0.12, 0.50, y);
  if (dark > 0.0) {
    vec3 sum = c; float total = 1.0;
    for (int k = 0; k < 16; k++) {
      float g = float(k) * 2.39996, r = 6.5 * sqrt((float(k) + 0.5) / 16.0);
      vec3 s = src(uv + vec2(cos(g), sin(g)) * r * px), d = s - c;
      // La clarté compte plus que la couleur : c'est la couleur qui fourmille dans le noir.
      float l = dot(d, LUMA) / 0.075, w = exp(-l * l - dot(d, d) / 0.045);
      sum += s * w; total += w;
    }
    c = mix(c, sum / total, dark * uAir.z);
    y = dot(c, LUMA);
  }
  vec3 n = c * (0.55 + 0.45 * smoothstep(0.0, 0.24, y)) * (1.0 + 0.28 * smoothstep(0.16, 0.42, y) * (1.0 - smoothstep(0.55, 1.0, y)));
  float l = dot(n, LUMA);
  n = l + (n - l) * (1.0 + 0.55 * smoothstep(0.06, 0.35, y) * (1.0 - 0.5 * smoothstep(0.6, 1.0, y)));
  // Ciel et ombres vers le bleu : les lampes paraissent plus chaudes sans changer de couleur.
  float cold = 1.0 - smoothstep(0.02, 0.34, y);
  n = n * mix(vec3(1.0), vec3(0.74, 0.96, 1.30), cold) + vec3(0.000, 0.008, 0.026) * cold;
  return clamp(mix(c, n, uAir.z), 0.0, 1.0);
}
"""

    /** [Shaders.FINISH] ou [LensShader.LENS] sans la peau ni les lumières : même image tant qu'aucun objectif ne les demande, et bien moins de calcul. */
    fun everyday(full: String) = full.replace("#define OPTICS 1", "#define OPTICS 0")

    /** Ce que la pellicule reçoit de ces objectifs et de ceux de beauté. Demande uSkin et uAnalogA. */
    internal const val FILM = """uniform sampler2D uRays; // étoiles
vec3 optics(vec2 uv, vec2 px, float ratio, vec3 col) {
  // En dernier : ni la netteté de la pellicule ni le flou des bords ne ramènent le grain de peau. Une bande l'a déjà perdu.
  if (uSkin > 0.0) { vec4 s = smoothen(uv, px); col = mix(col, s.rgb, s.a * uSkin * (1.0 - uAnalogA.x)); }
  col = soften(uv, ratio, col, 1.0 - 0.3 * uAnalogA.x);
  if (uAir.y > 0.0) col = prism(uv, ratio, col);
  return uAir.z > 0.0 ? nocturne(uv, px, col) : col;
}
vec3 starlit(vec2 uv, vec3 lin) {
  vec3 s = texture(uRays, uv).rgb;
  return 1.0 - (1.0 - min(lin, 1.0)) * exp(-s * s * uAir.x * 3.2);
}
"""

    /** Réduit l'image sans perdre les petites lumières. Alpha : part de la case occupée par une source vive isolée ; ni un ciel, ni une fenêtre, ni un visage éclairé n'en sont. */
    const val SHRINK = """#version 300 es
precision highp float;
uniform sampler2D uSrc;
uniform sampler2D uNear; // halo serré
uniform sampler2D uFar;  // halo large
uniform vec2 uStep; // un quart de pixel d'arrivée
in vec2 vUv;
out vec4 o;
void main() {
  vec3 sum = vec3(0.0); float total = 0.0, lit = 0.0;
  for (int k = 0; k < 16; k++) {
    vec3 c = texture(uSrc, vUv + uStep * (vec2(float(k & 3), float(k >> 2)) - 1.5)).rgb;
    float m = max(c.r, max(c.g, c.b)), w = 0.2 + m * m * m * m;
    sum += c * w; total += w; lit += smoothstep(0.80, 0.97, m);
  }
  float n = 0.0, f = dot(texture(uFar, vUv).rgb, vec3(0.333));
  // Le halo serré d'une lampe dépasse de loin le halo large ; celui d'une surface claire lui ressemble.
  for (int k = 0; k < 9; k++) n = max(n, dot(texture(uNear, vUv + uStep * 8.0 * vec2(float(k % 3) - 1.0, float(k / 3) - 1.0)).rgb, vec3(0.333)));
  o = vec4(sum / total, lit / 16.0 * smoothstep(1.7, 2.9, n / (f + 0.012)) * (1.0 - smoothstep(0.14, 0.34, f)));
}
"""

    /** Flou en disque, d'un rayon propre à chaque endroit. Une source vive isolée devient un rond de lumière. */
    const val SOFT = """#version 300 es
precision highp float;
uniform sampler2D uSrc; // image réduite
uniform vec2 uRes;
in vec2 vUv;
out vec4 o;
""" + HAZE + """void main() {
  float ratio = uRes.x / uRes.y, size = haze(vUv, ratio) * 0.055 * min(ratio, 1.0);
  vec3 near = texture(uSrc, vUv).rgb;
  if (size <= 0.0) { o = vec4(near, 1.0); return; }
  vec3 sum = vec3(0.0), lamps = vec3(0.0); float rim = 0.0;
  for (int k = 0; k < 128; k++) {
    float g = float(k) * 2.39996, q = (float(k) + 0.5) / 128.0, r = sqrt(q);
    vec4 s = texture(uSrc, clamp(vUv + vec2(cos(g), sin(g)) * r * size / vec2(ratio, 1.0), 0.0, 1.0));
    vec3 lin = s.rgb * s.rgb;
    sum += lin;
    // Un peu plus de lumière au bord du rond, comme à travers un verre ancien.
    lamps += lin * s.a * (0.75 + 0.5 * q);
  }
  vec3 disc = 1.0 - exp(-lamps / 128.0 * 30.0 * smoothstep(0.10, 0.45, haze(vUv, ratio)));
  o = vec4(sqrt(1.0 - (1.0 - clamp(sum / 128.0, 0.0, 1.0)) * (1.0 - disc * 0.88)), 1.0);
}
"""

    /** Sources vives isolées, avec la couleur de leur halo : une ampoule surexposée est blanche, sa lueur ne l'est pas. */
    const val PICK = """#version 300 es
precision highp float;
uniform sampler2D uSrc;  // image réduite
uniform sampler2D uNear;
in vec2 vUv;
out vec4 o;
void main() {
  vec4 c = texture(uSrc, vUv);
  vec3 halo = texture(uNear, vUv).rgb;
  float top = max(halo.r, max(halo.g, halo.b));
  vec3 tint = top > 0.004 ? mix(vec3(1.0), halo / top, 0.75) : vec3(1.0);
  // Seul le cœur de la lampe lance ses branches : elles restent fines même si la lampe est large.
  vec2 t = 4.0 / vec2(textureSize(uSrc, 0));
  float here = dot(halo, vec3(0.333)), around = 0.0, lit = c.a;
  for (int k = 0; k < 8; k++) {
    vec2 p = vUv + t * vec2(cos(float(k) * 0.7853982), sin(float(k) * 0.7853982));
    around = max(around, dot(texture(uNear, p).rgb, vec3(0.333))); lit = max(lit, texture(uSrc, p).a);
  }
  float core = smoothstep(0.97, 1.03, here / max(around, 0.001));
  // Plus la lampe est forte, plus l'étoile est grande.
  o = vec4(tint * core * smoothstep(0.02, 0.35, lit) * smoothstep(0.015, 0.30, here), 1.0);
}
"""

    /** Une branche d'étoile : le point le plus vif rencontré en remontant vers la lampe, affaibli par la distance. */
    const val RAY = """#version 300 es
precision highp float;
uniform sampler2D uSrc;
uniform vec2 uStep;   // un pas le long de la branche
uniform float uFade;  // affaiblissement par pas
in vec2 vUv;
out vec4 o;
void main() {
  vec3 m = texture(uSrc, vUv).rgb; float f = 1.0;
  for (int k = 1; k < 6; k++) {
    f *= uFade;
    m = max(m, texture(uSrc, vUv + uStep * float(k)).rgb * f);
  }
  o = vec4(m, 1.0);
}
"""
}
