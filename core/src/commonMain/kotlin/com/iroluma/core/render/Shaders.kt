package com.iroluma.core.render

/**
 * Shaders GLSL ES 3.00 du moteur argentique. Constantes partagées : elles sont aussi exécutées en
 * WebGL2 par `tools/shader-lab` et servent de référence au portage Metal (voir IOS_SETUP.md).
 *
 * Passes : SOURCE → HIGHLIGHTS → BLUR ×4 (halo serré et halo large) → FINISH.
 */
object Shaders {
    /** Triangle strip plein écran sans tampon de sommets. */
    const val VERTEX = """#version 300 es
uniform mat4 uTex;
uniform vec4 uOrient; // tampon -> scène (a, b, c, d)
out vec2 vUv;   // coordonnée de lecture
out vec2 vScene; // coordonnée dans la scène droite, origine en bas à gauche
void main() {
  vec2 p = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1));
  vec2 c = p - 0.5;
  vScene = vec2(dot(uOrient.xy, c), dot(uOrient.zw, c)) + 0.5;
  vUv = (uTex * vec4(p, 0.0, 1.0)).xy;
  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""

    private const val SOURCE_BODY = """
precision highp float;
in vec2 vUv;
out vec4 o;
void main() { o = vec4(texture(uSrc, vUv).rgb, 1.0); }
"""

    const val SOURCE_2D = "#version 300 es\nuniform sampler2D uSrc;" + SOURCE_BODY
    const val SOURCE_OES = "#version 300 es\n#extension GL_OES_EGL_image_external_essl3 : require\n" +
        "precision highp float;\nuniform samplerExternalOES uSrc;" + SOURCE_BODY

    /** Isole les hautes lumières en linéaire, avec une moyenne 4×4 stable contre le scintillement. */
    const val HIGHLIGHTS = """#version 300 es
precision highp float;
uniform sampler2D uSrc;
uniform vec2 uStep; // un pixel source
in vec2 vUv;
out vec4 o;
void main() {
  vec3 c = texture(uSrc, vUv + uStep * vec2(-1.0, -1.0)).rgb + texture(uSrc, vUv + uStep * vec2(1.0, -1.0)).rgb
         + texture(uSrc, vUv + uStep * vec2(-1.0, 1.0)).rgb + texture(uSrc, vUv + uStep * vec2(1.0, 1.0)).rgb;
  c *= 0.25;
  float m = max(c.r, max(c.g, c.b));
  float k = smoothstep(0.62, 0.98, m);
  // Racine carrée : garde de la précision dans une cible 8 bits.
  // Alpha : luminance globale pour la diffusion.
  vec3 lin = c * c;
  o = vec4(sqrt(lin * k), dot(c, vec3(0.2126, 0.7152, 0.0722)));
}
"""

    /** Flou gaussien 9 prises en 5 lectures bilinéaires, séparable. */
    const val BLUR = """#version 300 es
precision highp float;
uniform sampler2D uSrc;
uniform vec2 uStep;
in vec2 vUv;
out vec4 o;
void main() {
  vec4 c = texture(uSrc, vUv) * 0.2270270270;
  c += (texture(uSrc, vUv + uStep * 1.3846153846) + texture(uSrc, vUv - uStep * 1.3846153846)) * 0.3162162162;
  c += (texture(uSrc, vUv + uStep * 3.2307692308) + texture(uSrc, vUv - uStep * 3.2307692308)) * 0.0702702703;
  o = c;
}
"""

    /** Écrit la date dans l'image avant la bande, pour qu'elle en subisse les défauts comme le reste. Alpha prémultiplié. */
    const val STAMP = """#version 300 es
precision highp float;
uniform sampler2D uStamp;
in vec2 vScene;
out vec4 o;
void main() { o = texture(uStamp, vec2(vScene.x, 1.0 - vScene.y)); }
"""

    /** Géométrie et flou des bords de l'objectif. Demande uSrc, uRes, uLens, vScene et LUMA. */
    private const val LENS_FUNCTIONS = """float hash(vec2 p) {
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
precision highp float;
in vec2 vScene;
out vec4 o;
uniform sampler2D uSrc;
uniform vec2 uRes;
uniform vec4 uLens;
uniform float uSharp; // part de netteté déjà perdue par le signal vidéo
uniform float uMirrors; // côté des miroirs, en part du petit côté ; 0 = absents
const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

""" + LENS_FUNCTIONS + """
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
  o = vec4(c, 1.0);
}
"""

    const val FINISH = """#version 300 es
precision highp float;
in vec2 vScene;
out vec4 o;

uniform sampler2D uSrc;
uniform sampler2D uNear;   // halo serré
uniform sampler2D uFar;    // halo large
uniform sampler2D uGrain;
uniform sampler2D uMark;   // filigrane, alpha prémultiplié
uniform vec4 uMarkRect;    // comme uStampRect
uniform sampler2D uStamp;  // date, alpha prémultiplié
uniform highp sampler2D uLut; // tranches de bleu côte à côte, voir CubeLut.atlas
uniform float uLutSize;
uniform vec2 uRes;         // taille de la scène en pixels
uniform float uUnit;       // petit côté / 1080 : les effets gardent leur taille à toute résolution
uniform float uSeconds;
uniform float uSeed;
uniform vec4 uWeave;       // x, y, rotation, zoom
uniform vec4 uGlow;        // halation, bloom, diffusion, scintillement
uniform vec4 uOptics;      // vignettage, aberration, netteté, fuite
uniform vec4 uGrainA;      // quantité, taille, couleur, inversion
uniform vec2 uGrainB;      // décalage de la tuile
uniform vec4 uLeak;        // côté, position, largeur, teinte
uniform vec4 uDust[6];
uniform vec4 uScratch[4];
uniform vec4 uHair[2];
uniform vec4 uWear;        // saletés, éclats, densité inégale, tirage de l'image
uniform vec4 uAnalogA;     // quantité, lignes, bavure chroma, décalage chroma
uniform vec4 uAnalogB;     // gigue, bruit, commutation de têtes, lignes visibles
uniform vec4 uTape;        // décrochage, sa hauteur, pertes de signal, bords noirs
uniform vec4 uLens;        // recadrage, barillet, flou des bords, flou tournant
uniform vec4 uLensB;       // traînées, contraste, auréoles, fish-eye
uniform float uSkin;       // grain de peau lissé
uniform vec4 uStampRect;   // x, y, largeur, hauteur ; largeur 0 = absent

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

""" + LENS_FUNCTIONS + """
// Interpolation trilinéaire : deux lectures bilinéaires, jamais à cheval sur deux tranches.
vec3 develop(vec3 c) {
  c = clamp(c, 0.0, 1.0) * (uLutSize - 1.0);
  float z = min(floor(c.b), uLutSize - 2.0);
  vec2 p = vec2((c.r + 0.5) / (uLutSize * uLutSize) + z / uLutSize, (c.g + 0.5) / uLutSize);
  return mix(texture(uLut, p).rgb, texture(uLut, p + vec2(1.0 / uLutSize, 0.0)).rgb, c.b - z);
}

// Particules semées au hasard : une au plus par case, donc un coût fixe quel que soit leur nombre.
// Rend l'opacité (x) et un tirage propre à la particule (y).
vec2 seeds(vec2 p, float cells, float density, float small, float large, float soft) {
  p = p * cells + vec2(uWear.w * 173.0, uWear.w * 291.0);
  vec2 cell = floor(p);
  vec2 k = cell * 0.0173 + uWear.w * 3.17 + cells * 0.01;
  if (hash(k) > density) return vec2(0.0);
  float a = hash(k.yx + 1.37), b = hash(k + 5.71), c = hash(k.yx + 9.13);
  vec2 v = (p - cell - 0.25 - 0.5 * vec2(a, b)) / cells;
  v *= mat2(0.8 + 0.5 * a, 0.35 - 0.7 * c, 0.0, 0.8 + 0.5 * b);
  float r = mix(small, large, c * c * c);
  return vec2(1.0 - smoothstep(r * (1.0 - soft), r * (1.0 + soft), length(v)), fract(a * 7.0 + c));
}

""" + SKIN_FUNCTIONS + """// Fish-eye de judas : un petit cercle au bout d'un tube, où toute la scène tient. Position dans le cercle, 1 à son bord.
vec2 peephole(vec2 uv, float ratio) {
  vec2 e = (uv - vec2(0.505, 0.508)) * vec2(ratio, 1.0) / (0.5 * min(ratio, 1.0) * 0.86);
  // Le verre est serti à la main : son bord n'est pas un cercle parfait.
  float a = atan(e.y, e.x);
  return e * (1.0 + 0.010 * sin(a * 2.0 + 0.7) + 0.006 * sin(a * 5.0 + 2.1));
}
// Le centre est un peu grossi, les bords se tassent, et la lecture va jusqu'au bout du grand côté : rien de l'image n'est perdu.
vec2 bulge(vec2 e, float ratio) {
  float r2 = min(dot(e, e), 1.0);
  vec2 unit = 0.5 * min(ratio, 1.0) / vec2(ratio, 1.0);
  return clamp(0.5 + e * unit * mix(0.66, 1.0, r2) * mix(vec2(1.0), 0.5 / unit, r2 * sqrt(r2)), 0.002, 0.998);
}
// Verre bon marché : le bleu et le rouge se séparent et le point se perd vers le bord.
vec3 glass(vec2 e, float ratio) {
  float r2 = min(dot(e, e), 1.2), w = r2 * r2;
  vec2 side = vec2(-e.y, e.x) * 0.020 * w;
  vec3 c = vec3(0.0);
  for (int k = 0; k < 4; k++) {
    float s = float(k) / 3.0 - 0.5;
    vec2 p = e * (1.0 + s * 0.05 * w) + side * (k == 1 || k == 2 ? 1.0 : -1.0);
    c += vec3(src(bulge(p * (1.0 + 0.014 * w), ratio)).r, src(bulge(p, ratio)).g, src(bulge(p * (1.0 - 0.026 * w), ratio)).b);
  }
  return c * 0.25;
}

vec3 toYuv(vec3 c) {
  float y = dot(c, LUMA);
  return vec3(y, (c.b - y) * 0.539, (c.r - y) * 0.635);
}
vec3 toRgb(vec3 y) {
  float r = y.x + y.z / 0.635, b = y.x + y.y / 0.539;
  return vec3(r, (y.x - 0.2126 * r - 0.0722 * b) / 0.7152, b);
}

// Perte de signal : un trait qui commence net et s'éteint vers la droite. Un tirage par ligne et par case.
float streak(float x, float row, float field, float cells, float density) {
  float at = x * cells + hash(vec2(row * 0.37, field * 0.11)) * 7.0;
  vec2 k = vec2(floor(at) * 1.31 + row * 0.73, field * 0.171 + cells);
  if (hash(k) > density) return 0.0;
  float d = fract(at) - hash(k.yx + 3.1) * 0.6, l = 0.04 + 0.36 * pow(hash(k + 7.7), 3.0);
  return d < 0.0 ? 0.0 : (1.0 - smoothstep(l * 0.5, l, d)) * (0.55 + 0.45 * hash(k.yx + 5.3));
}

// Bande magnétique : luminance et chrominance n'ont pas la même définition.
vec3 tape(vec2 uv) {
  float lines = uAnalogA.y;
  float row = floor(uv.y * lines);
  float field = floor(uSeconds * 25.0);
  float line = hash(vec2(row, field));
  float jit = (line - 0.5) * uAnalogB.x * 0.006;
  jit += sin(uv.y * 9.0 + uSeconds * 1.7) * uAnalogB.x * 0.0012;
  // Haut de l'image qui flotte : la synchro se rétablit en quelques lignes.
  jit += smoothstep(0.93, 1.0, uv.y) * sin(uSeconds * 5.3) * uAnalogB.x * 0.012;
  // Décrochage : une bande étroite quand il est léger, toute l'image quand il est franc.
  float slip = uTape.x * (1.0 - smoothstep(0.0, mix(0.10, 1.1, uTape.x * uTape.x), abs(uv.y - uTape.y)));
  float tooth = abs(fract(row / 13.0 + field * 0.31) - 0.5) * 4.0 - 1.0;
  jit += slip * (tooth * 0.016 + (hash(vec2(field, row * 1.3)) - 0.5) * 0.022 + 0.02 * sin(uv.y * 5.0 + field));
  // Commutation des têtes, tout en bas.
  float foot = smoothstep(0.035, 0.026, uv.y) * uAnalogB.z;
  jit += foot * (0.05 + 0.05 * hash(vec2(row, field + 3.0)));
  uv.x += jit;
  uv.y = (row + 0.5 + (fract(uv.y * lines) - 0.5) * 0.75) / lines;
  float px = 0.75 / lines * uRes.y / uRes.x;
  vec3 y = toYuv(src(uv)) * 0.36;
  y += (toYuv(src(uv - vec2(px, 0.0))) + toYuv(src(uv + vec2(px, 0.0)))) * 0.24;
  y += (toYuv(src(uv - vec2(px * 2.2, 0.0))) + toYuv(src(uv + vec2(px * 2.2, 0.0)))) * 0.08;
  // Suraccentuation du magnétoscope, et son écho.
  vec3 here = src(uv);
  y.x += dot(here - src(uv - vec2(px * 2.5, 0.0)), LUMA) * 0.26 - dot(here - src(uv - vec2(px * 6.0, 0.0)), LUMA) * 0.07;
  vec2 cuv = uv + vec2(uAnalogA.w * 0.008, -uAnalogA.w * 1.2 / lines);
  float cs = px * (1.0 + 5.0 * uAnalogA.z);
  vec2 ch = toYuv(src(cuv)).yz + toYuv(src(cuv - vec2(cs, 0.0))).yz + toYuv(src(cuv + vec2(cs, 0.0))).yz
          + toYuv(src(cuv - vec2(cs * 2.0, 0.0))).yz + toYuv(src(cuv - vec2(cs * 3.0, 0.0))).yz;
  y.yz = mix(y.yz, ch * 0.2, step(0.001, uAnalogA.z)) * (1.0 - 0.85 * min(slip * 1.6, 1.0));
  float n = hash(vec2(floor(uv.x * lines * 1.33), row) + field * 0.37) - 0.5;
  float n2 = hash(vec2(floor(uv.x * lines * 0.2), row) + field * 0.71) - 0.5;
  y.x += n * (uAnalogB.y * 0.10 + slip * 0.22);
  y.yz += vec2(n2, -n2) * uAnalogB.y * 0.035;
  y.x += foot * (hash(vec2(floor(uv.x * 90.0), row + field)) - 0.4) * 0.5;
  // Traits parasites : rares partout, groupés par plaques, plus nombreux vers le bas et pendant un décrochage.
  float clump = step(0.90, hash(vec2(floor(uv.y * 11.0) * 1.9, floor(uSeconds * 6.0) * 0.77)));
  float wear = uTape.z * (0.010 + 0.24 * clump + 0.20 * smoothstep(0.16, 0.02, uv.y)) + slip * 0.30;
  float drop = max(streak(uv.x, row, field, 5.0, wear * 0.45), streak(uv.x, row + 311.0, field, 17.0, wear));
  // De loin en loin, une ligne entière se perd.
  drop = max(drop, step(1.0 - 0.0022 * uTape.z, hash(vec2(row * 1.7, field * 0.83))) * step(line, uv.x) * 0.8);
  // Liseré de parasites juste au-dessus de la commutation.
  drop = max(drop, uAnalogB.z * step(abs(uv.y - 0.031), 0.9 / lines) * step(0.45, hash(vec2(floor(uv.x * 70.0), field))));
  y = mix(y, vec3(hash(vec2(row, field * 1.9)) > 0.16 ? 0.94 : 0.05, 0.0, 0.0), drop * 0.9);
  // L'image de bande est un peu plus étroite que le cadre : ses bords suivent les tremblements.
  float m = 0.018 * uTape.w, soft = px * 0.9;
  y *= mix(1.0, smoothstep(m - soft, m + soft, uv.x) * (1.0 - smoothstep(1.0 - m - soft, 1.0 - m + soft, uv.x)), step(0.0001, m));
  return clamp(toRgb(y), 0.0, 1.0);
}

void main() {
  float ratio = uRes.x / uRes.y;
  // Instabilité d'entraînement, dans un repère isotrope.
  vec2 c = (vScene - 0.5) * vec2(ratio, 1.0);
  float cr = cos(uWeave.z), sr = sin(uWeave.z);
  c = mat2(cr, sr, -sr, cr) * c / uWeave.w;
  vec2 uv = c / vec2(ratio, 1.0) + 0.5 + uWeave.xy;
  vec2 d = uv - 0.5;
  float r2 = dot(d * vec2(min(ratio, 1.6), min(1.0 / ratio, 1.6)), d * vec2(min(ratio, 1.6), min(1.0 / ratio, 1.6)));
  vec2 px = uUnit / uRes;
  if (uLens.x != 1.0 || uLens.y != 0.0) uv = lens(uv, ratio);
  float rim = 1.0;
  vec2 hole = vec2(0.0);
  if (uLensB.w > 0.0) {
    hole = peephole(uv, ratio);
    uv = bulge(hole, ratio);
    rim = 1.0 - smoothstep(0.93, 1.04, length(hole));
  }

  // --- Optique
  vec3 col = src(uv);
  if (uAnalogA.x > 0.0) {
    col = mix(col, tape(uv), uAnalogA.x);
  } else if (uOptics.y > 0.0) {
    vec2 ab = d * r2 * uOptics.y * 0.03;
    col.r = src(uv - ab).r;
    col.b = src(uv + ab).b;
  }
  if (uLensB.w > 0.0) col = glass(hole, ratio);
  if (uOptics.z != 0.0) {
    vec2 s = px * (uOptics.z > 0.0 ? 1.2 : 1.8);
    vec3 n = (src(uv + vec2(s.x, 0.0)) + src(uv - vec2(s.x, 0.0)) + src(uv + vec2(0.0, s.y)) + src(uv - vec2(0.0, s.y))) * 0.25;
    col = uOptics.z > 0.0 ? clamp(col + (col - n) * uOptics.z * 1.6, 0.0, 1.0) : mix(col, n, -uOptics.z * 0.85);
  }

  if (uLens.z > 0.0 || uLens.w > 0.0) {
    vec2 i = (uv - 0.5) * vec2(ratio, 1.0);
    float r = length(i) / (0.5 * min(ratio, 1.0) + 0.5 * max(ratio, 1.0) * 0.5);
    // Le signal vidéo est déjà flou : l'objectif n'y compte que pour moitié.
    float k = smoothstep(0.30, 0.55, r) * (1.0 - 0.5 * uAnalogA.x);
    if (k > 0.0) col = mix(col, edges(uv, ratio), k);
  }
  // En dernier : ni la netteté de la pellicule ni le flou des bords ne ramènent le grain de peau. Une bande l'a déjà perdu.
  if (uSkin > 0.0) { vec4 s = smoothen(uv, px); col = mix(col, s.rgb, s.a * uSkin * (1.0 - uAnalogA.x)); }

  // --- Lumière dans l'émulsion, en linéaire approché (gamma 2)
  vec3 lin = col * col;
  vec4 near = texture(uNear, uv);
  vec4 far = texture(uFar, uv);
  if (uLensB.w > 0.0) {
    float r = length(hole);
    // Le tube : noir contre le verre, puis un brun qui prend un peu de la lumière de la scène.
    float lit = 0.35 + 0.9 * texture(uFar, vec2(0.5)).a;
    float side = 0.16 + 0.95 * smoothstep(0.5, -1.7, dot(hole, vec2(0.80, 0.35))) + 0.55 * smoothstep(0.8, 1.9, dot(hole, vec2(0.7, -0.7)));
    vec3 tube = vec3(0.080, 0.050, 0.030) * smoothstep(1.02, 1.62, r) * side * lit;
    // Un liseré bleuté borde le verre.
    lin = lin * (1.0 - 0.55 * smoothstep(0.70, 1.0, r)) + vec3(0.02, 0.07, 0.16) * smoothstep(0.80, 0.95, r) * far.a;
    lin = mix(tube, lin, rim);
    near *= rim; far *= rim;
  }
  if (uGlow.x > 0.0) {
    // La lumière traverse le film, rebondit au dos et réexpose surtout la couche rouge.
    float lit = max(lin.r, max(lin.g, lin.b));
    float hal = dot(near.rgb * near.rgb, vec3(0.5, 0.35, 0.15)) * 0.75 + dot(far.rgb * far.rgb, vec3(0.5, 0.35, 0.15)) * 0.9;
    lin += vec3(1.0, 0.26, 0.05) * hal * uGlow.x * (1.0 - 0.75 * smoothstep(0.35, 1.0, lit));
  }
  vec3 bloom = near.rgb * near.rgb * 0.4 + far.rgb * far.rgb * 0.6;
  lin = 1.0 - (1.0 - min(lin, 1.0)) * (1.0 - min(bloom * uGlow.y * 0.55, 0.9));
  if (uLensB.x > 0.0) {
    // Lentille cylindrique : chaque source vive s'étire en ligne bleutée.
    vec3 s = vec3(0.0);
    float h = hash(vScene * uRes * 0.71);
    for (int k = 0; k < 9; k++) {
      float t = (float(k) + h) / 9.0;
      float x = t * t * 0.45, w = (1.0 - t) * (1.0 - t);
      vec2 p = uv + vec2(x, 0.0), q = uv - vec2(x, 0.0);
      // Le halo large est retranché : une lampe fait une traînée, un ciel entier n'en fait pas.
      s += (max(texture(uNear, p).rgb - texture(uFar, p).rgb * 1.2 - 0.02, 0.0) + max(texture(uNear, q).rgb - texture(uFar, q).rgb * 1.2 - 0.02, 0.0)) * w;
    }
    float f = dot(s, vec3(0.333)) * (1.0 - 0.85 * smoothstep(0.10, 0.35, dot(far.rgb, vec3(0.333))));
    lin = 1.0 - (1.0 - min(lin, 1.0)) * exp(-f * vec3(0.10, 0.26, 0.80) * uLensB.x * 1.5);
  }
  if (uLensB.z > 0.0) {
    vec3 m = near.rgb * (1.0 - near.rgb) * 0.7 + far.rgb * sqrt(far.rgb) * (1.0 - far.rgb) * 2.6;
    lin = 1.0 - (1.0 - min(lin, 1.0)) * exp(-m * uLensB.z * 0.8);
  }
  // Diffusion : voile laiteux proportionnel à la lumière environnante.
  float veil = far.a * far.a;
  lin = mix(lin, lin * 0.92 + veil * 0.2 + bloom * 0.3, uGlow.z * 0.7);
  lin *= uGlow.w;
  lin *= 1.0 - uOptics.x * smoothstep(0.08, 0.62, r2) * 0.85;
  col = sqrt(clamp(lin, 0.0, 1.0));

  if (uLensB.y > 0.0) col = mix(col, col * col * (3.0 - 2.0 * col), uLensB.y);

  // --- Développement
  col = develop(col);

  // --- Grain : densité maximale dans les demi-teintes basses, presque nulle dans les blancs
  float y = dot(col, LUMA);
  if (uGrainA.x > 0.0) {
    vec2 g = vScene * uRes / (256.0 * uUnit * uGrainA.y) + uGrainB;
    // Deux couches tournées d'angles différents : sans cela, l'interpolation dessine une trame de tissu.
    vec4 a = texture(uGrain, mat2(0.891, 0.454, -0.454, 0.891) * vec2(g.x * uGrainA.w, g.y));
    vec4 b = texture(uGrain, mat2(0.454, -0.891, 0.891, 0.454) * g * 0.67 + uGrainB.yx);
    vec3 n = (a.rgb * 0.75 + b.gbr * 0.55 - 0.65) + (b.a - 0.5) * 0.5;
    n = mix(vec3(n.r), n, uGrainA.z);
    float resp = smoothstep(0.0, 0.22, y) * (1.0 - smoothstep(0.45, 1.05, y) * 0.86) + 0.12;
    col += n * uGrainA.x * resp * 0.62;
  }

  // --- Défauts de la copie
  vec2 iso = vScene * uRes / min(uRes.x, uRes.y);
  if (uWear.z > 0.0) {
    // Densité inégale : l'émulsion respire par larges plages.
    float m = texture(uGrain, vScene * 0.011 + uGrainB).a + texture(uGrain, vScene.yx * 0.006 + uGrainB.yx).r - 1.0;
    col *= 1.0 + m * uWear.z * 0.22;
  }
  if (uWear.y > 0.0) {
    // Éclats d'argent : points nets entourés d'un léger halo, surtout visibles hors des blancs.
    vec2 e = seeds(iso, 38.0, uWear.y * 0.085, 0.0009, 0.0030, 0.45);
    vec2 h = seeds(iso, 38.0, uWear.y * 0.085, 0.0030, 0.0075, 0.98);
    col += (e.x * (0.45 + 0.55 * e.y) + h.x * 0.16) * vec3(1.0, 0.97, 0.90);
  }
  if (uWear.x > 0.0) {
    vec2 s = seeds(iso, 17.0, uWear.x * 0.085, 0.0014, 0.0062, 0.3);
    col = mix(col, s.y > 0.42 ? vec3(0.05, 0.045, 0.04) : vec3(0.95, 0.92, 0.86), s.x * 0.85);
  }
  if (uOptics.w > 0.0) {
    float side = uLeak.x > 0.5 ? 1.0 - vScene.x : vScene.x;
    float wob = 0.10 * sin(vScene.y * 5.0 + uSeconds * 1.3) + 0.05 * sin(vScene.y * 11.0 - uSeconds * 0.9);
    float edge = exp(-max(side + wob * uLeak.z, 0.0) / (uLeak.z * 0.55));
    float along = exp(-pow((vScene.y - uLeak.y) / (uLeak.z * 1.4), 2.0));
    float l = edge * along * uOptics.w;
    vec3 hot = mix(vec3(1.0, 0.36, 0.08), vec3(1.0, 0.62, 0.22), uLeak.w);
    vec3 leak = mix(vec3(0.85, 0.10, 0.03), hot, smoothstep(0.1, 0.6, l)) * l * 1.25 + vec3(0.35, 0.28, 0.12) * l * l;
    col = 1.0 - (1.0 - clamp(col, 0.0, 1.0)) * (1.0 - clamp(leak, 0.0, 0.97));
  }
  for (int i = 0; i < 6; i++) {
    vec4 q = uDust[i];
    if (q.w == 0.0) continue;
    vec2 v = (vScene - q.xy) * uRes / min(uRes.x, uRes.y);
    if (dot(v, v) > q.z * q.z * 6.0) continue;
    // Contour déchiqueté par le bruit, allongement au hasard : aucune tache n'a la même forme.
    vec2 e = vec2(cos(q.x * 31.0), sin(q.x * 31.0));
    vec2 w = vec2(dot(v, e) * (0.6 + 0.8 * q.y), dot(v, vec2(-e.y, e.x)) * 1.25);
    float rough = texture(uGrain, v / q.z * 0.0085 + q.xy).a - 0.5;
    float m = (1.0 - smoothstep(0.75, 1.0, length(w) / q.z + rough * 1.5)) * abs(q.w);
    col = mix(col, q.w > 0.0 ? vec3(0.93, 0.90, 0.84) : vec3(0.05, 0.045, 0.04), m);
  }
  for (int i = 0; i < 2; i++) {
    vec4 q = uHair[i];
    float len = abs(q.w);
    if (len == 0.0) continue;
    vec2 v = iso - q.xy * uRes / min(uRes.x, uRes.y);
    if (dot(v, v) > len * len * 2.0) continue;
    v = vec2(cos(q.z) * v.x + sin(q.z) * v.y, cos(q.z) * v.y - sin(q.z) * v.x);
    float t = v.x / len;
    float bend = len * ((0.75 * sin(q.z * 5.0)) * (t * t - 0.35) + 0.16 * sin(t * 5.0 + q.z * 9.0));
    float m = (1.0 - smoothstep(0.0007, 0.0021, abs(v.y - bend))) * (1.0 - smoothstep(0.85, 1.0, abs(t)));
    col = mix(col, q.w > 0.0 ? vec3(0.95, 0.92, 0.86) : vec3(0.05, 0.045, 0.04), m * 0.85);
  }
  for (int i = 0; i < 4; i++) {
    vec4 q = uScratch[i];
    if (q.z <= 0.0) continue;
    float w = abs(q.y);
    float x = abs(vScene.x - q.x - 0.0015 * sin(vScene.y * 6.0 + q.w * 6.28)) * uRes.x / min(uRes.x, uRes.y);
    // La rayure s'éclaircit et s'interrompt sur la hauteur.
    float gap = smoothstep(0.25, 0.55, texture(uGrain, vec2(q.w, vScene.y * 0.045 + uSeconds * 0.13)).a);
    float m = (1.0 - smoothstep(w * 0.4, w * 1.4, x)) * q.z * gap;
    col = mix(col, q.y > 0.0 ? vec3(0.93, 0.94, 0.88) : vec3(0.06, 0.05, 0.05), m);
  }
  if (uAnalogA.x > 0.0 && uAnalogB.w > 0.0) {
    col *= 1.0 - uAnalogA.x * uAnalogB.w * (0.5 - 0.5 * cos(vScene.y * uAnalogA.y * 6.2831853));
  }
  if (uStampRect.z > 0.0) {
    vec2 s = (vScene - uStampRect.xy) / uStampRect.zw;
    if (s.x > 0.0 && s.x < 1.0 && s.y > 0.0 && s.y < 1.0) {
      vec4 t = texture(uStamp, vec2(s.x, 1.0 - s.y));
      col = col * (1.0 - t.a) + t.rgb;
    }
  }
  if (uMarkRect.z > 0.0) {
    vec2 s = (vScene - uMarkRect.xy) / uMarkRect.zw;
    if (s.x > 0.0 && s.x < 1.0 && s.y > 0.0 && s.y < 1.0) {
      // Niveau de réduction explicite : calculé par le GPU, il est faux sur le bord et y trace un liseré.
      float lod = max(log2(float(textureSize(uMark, 0).x) / (uMarkRect.z * uRes.x)), 0.0);
      vec4 t = textureLod(uMark, vec2(s.x, 1.0 - s.y), lod) * 0.88;
      col = clamp(col, 0.0, 1.0) * (1.0 - t.a) + t.rgb;
    }
  }
  // Tramage d'un demi-pas de quantification contre les aplats en escalier.
  col += (hash(vScene * uRes + uSeed) - 0.5) / 255.0;
  o = vec4(clamp(col, 0.0, 1.0), 1.0);
}
"""
}
