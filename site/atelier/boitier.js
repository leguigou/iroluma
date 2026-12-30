/* Code et couleurs d'un boîtier. Même calcul que BodyCode.kt dans l'application : BodyCodeTest compare les deux.
   Après une modification : node tools/gen_bodies.js, puis ./gradlew :core:jvmTest */
(function (root) {
  var WHITE = [255, 255, 255], BLACK = [0, 0, 0], NIGHT = [14, 13, 12], PAPER = [247, 242, 234], SOOT = [23, 18, 14];
  var LEATHERS = ['leather', 'leather_fine', 'leather_pebble', 'leather_saffiano', 'metal_matte'];
  function rgb(h) { return [0, 2, 4].map(function (i) { return parseInt(h.substr(i, 2), 16); }); }
  function hex(c) { return '#' + c.map(function (v) { return ('0' + v.toString(16)).slice(-2); }).join('').toUpperCase(); }
  function mix(a, b, t) { return a.map(function (v, i) { return Math.round(v + (b[i] - v) * t); }); }
  function lum(c) {
    var f = c.map(function (v) { v /= 255; return v <= .03928 ? v / 12.92 : Math.pow((v + .055) / 1.055, 2.4); });
    return .2126 * f[0] + .7152 * f[1] + .0722 * f[2];
  }
  function contrast(a, b) { var x = lum(a), y = lum(b); return (Math.max(x, y) + .05) / (Math.min(x, y) + .05); }
  function ink(on) {
    var dark = contrast(BLACK, on) >= contrast(WHITE, on), soft = dark ? SOOT : PAPER;
    return contrast(soft, on) >= 6 ? soft : dark ? BLACK : WHITE;
  }
  function fade(c, on, t, min) { while (t > 0 && contrast(mix(c, on, t), on) < min) t -= .0625; return mix(c, on, Math.max(t, 0)); }
  function lift(c, on) { var t = 0; while (t < 1 && contrast(mix(c, WHITE, t), on) < 4.5) t += .0625; return mix(c, WHITE, t); }

  /** b : { n, m, t, c, g, s, l, a, b, k, h }, couleurs en six chiffres sans dièse. */
  function theme(b) {
    var m = rgb(b.m), c = rgb(b.c), l = rgb(b.l), key = rgb(b.b), a = rgb(b.a);
    var shine = Math.min(1, lum(m) * 2), i = ink(m), ki = ink(key), s = 1;
    while (s > 0 && Math.min(contrast(ki, mix(key, WHITE, .55 * s)), contrast(ki, mix(key, BLACK, .2 * s))) < 4.5) s -= .125;
    var cell = mix(c, NIGHT, .74);
    return {
      metal: { texture: b.t === 0 ? 'metal_brushed' : 'metal_matte', base: hex(m), edgeLight: hex(mix(m, WHITE, .25 + .65 * shine)), edgeDark: hex(mix(m, BLACK, .5)), sheen: [.55, .3, .7][b.t], polished: b.t === 2 },
      leather: { texture: LEATHERS[b.g], base: hex(c), stitch: b.s ? hex(rgb(b.s)) : null },
      engraving: hex(i), engravingMuted: hex(fade(i, m, .3, 3)), accent: hex(a),
      button: { top: hex(mix(key, WHITE, .55 * s)), bottom: hex(mix(key, BLACK, .2 * s)), rim: hex(mix(key, BLACK, .45)), brushed: b.t === 0, ink: hex(ki), corner: b.k / 100 },
      shutter: { lacquer: hex(l), lacquerDark: hex(mix(l, BLACK, .5)), highlight: hex(mix(l, WHITE, .5)), crownLight: hex(mix(m, WHITE, .35 + .4 * shine)), crownDark: hex(mix(m, BLACK, .6)), knurls: b.h },
      panel: { background: hex(mix(c, NIGHT, .86)), cell: hex(cell), cellEdge: hex(mix(c, NIGHT, .55)), text: hex(PAPER), textMuted: hex(fade(PAPER, cell, .3, 4.5)), active: hex(lift(a, cell)) }
    };
  }

  function clean(s) {
    s = s.replace(/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/g, ' ').trim();
    return s.length <= 32 ? s : s.slice(0, 32).replace(/[\ud800-\udbff]$/, '');
  }
  function escape(s) { return encodeURIComponent(s).replace(/[!'()*]/g, function (c) { return '%' + c.charCodeAt(0).toString(16).toUpperCase(); }); }
  function encode(b) {
    var x = [b.m, b.c, b.l, b.a, b.b, b.s || '000000'].reduce(function (l, h) { return l.concat(rgb(h)); }, []).concat(b.t | b.g << 2 | (b.s ? 32 : 0), b.k, b.h);
    return '2' + btoa(String.fromCharCode.apply(null, x)).replace(/\+/g, '-').replace(/\//g, '_') + '.' + escape(clean(b.n) || 'IROLUMA');
  }
  /** Écriture courte : 21 octets en base 64, puis le nom. Le QR Code reste assez gros pour être visé de loin. */
  function short(text) {
    var i = text.indexOf('.'), x, n = '';
    try { x = atob(text.slice(1, i < 0 ? undefined : i).replace(/-/g, '+').replace(/_/g, '/')); if (i > 0) n = decodeURIComponent(text.slice(i + 1)); } catch (e) { if (!x) return null; }
    if (x.length !== 21) return null;
    function at(k) { return x.charCodeAt(k); }
    function color(k) { return [0, 1, 2].map(function (o) { return ('0' + at(k * 3 + o).toString(16)).slice(-2); }).join(''); }
    var f = at(18);
    return { n: clean(n) || 'IROLUMA', m: color(0), t: Math.min(2, f & 3), c: color(1), g: Math.min(4, f >> 2 & 7), s: f & 32 ? color(5) : null, l: color(2), a: color(3), b: color(4), k: Math.min(50, Math.max(5, at(19))), h: Math.min(160, Math.max(40, at(20))) };
  }
  /** Lit aussi la première écriture, v=1&n=…&m=… */
  function decode(text) {
    if (text.length > 600) return null;
    if (text[0] === '2') return short(text);
    var p; try { p = new URLSearchParams(text); } catch (e) { return null; }
    function color(k, d) { var v = (p.get(k) || '').toLowerCase(); return /^[0-9a-f]{6}$/.test(v) ? v : d; }
    function num(k, a, b, d) { var v = p.get(k); return /^-?\d{1,9}$/.test(v || '') ? Math.min(b, Math.max(a, +v)) : d; }
    var m = color('m'), c = color('c');
    if (!(+p.get('v') >= 1) || !m || !c) return null;
    return { n: clean(p.get('n') || '') || 'IROLUMA', m: m, t: num('t', 0, 2, 0), c: c, g: num('g', 0, 4, 0), s: color('s', null), l: color('l', 'c80a0e'), a: color('a', 'e8740c'), b: color('b', m), k: num('k', 5, 50, 17), h: num('h', 40, 160, 110) };
  }
  var api = { theme: theme, encode: encode, decode: decode, contrast: function (a, b) { return contrast(rgb(a.slice(1)), rgb(b.slice(1))); }, mix: function (a, b, t) { return hex(mix(rgb(a.slice(1)), rgb(b.slice(1)), t)); } };
  if (typeof module !== 'undefined') module.exports = api; else root.Boitier = api;
})(this);
