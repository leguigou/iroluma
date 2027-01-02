package com.iroluma.core.render

/** Objectifs beauté : reconnaître une couleur de peau et la lisser. Réuni à [Shaders.FINISH], dont il emploie `src` et `LUMA`. */
internal const val SKIN_FUNCTIONS = """// Part de peau d'une couleur, du plus clair au plus foncé des teints : la teinte et la saturation comptent, jamais la clarté.
float skin(vec3 c) {
  float top = max(c.r, max(c.g, c.b)), low = min(c.g, c.b), range = c.r - low;
  if (c.r < top || range <= 0.0) return 0.0;
  float hue = (c.g - c.b) / range, sat = range / max(c.r, 0.001);
  return smoothstep(-0.22, 0.02, hue) * (1.0 - smoothstep(0.70, 0.92, hue)) * smoothstep(0.03, 0.12, sat) * (1.0 - smoothstep(0.70, 0.88, sat)) * smoothstep(0.05, 0.14, c.r);
}
// Objectif à portrait : les petits écarts de la peau s'effacent, les contours francs (cils, lèvres, cheveux) restent.
// Rend la couleur lissée, et la part de peau.
vec4 smoothen(vec2 uv, vec2 px) {
  vec3 c = src(uv), sum = c; float total = 1.0;
  float y = dot(c, LUMA), spread = 0.045 + 0.06 * y;
  for (int k = 0; k < 24; k++) {
    float g = float(k) * 2.39996, r = 13.0 * sqrt((float(k) + 0.5) / 24.0);
    vec3 s = src(uv + vec2(cos(g), sin(g)) * r * px), d = (s - c) / spread;
    float w = exp(-dot(d, d) * 0.5);
    sum += s * w; total += w;
  }
  vec3 m = sum / total;
  return vec4(m, skin(m));
}

"""
