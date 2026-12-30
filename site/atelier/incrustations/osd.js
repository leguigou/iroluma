/* Date, témoins, textes libres et bordure, tracés comme dans l'application, et code d'un modèle d'incrustation.
   Même calcul que Overlay.kt, FilmBorder.kt et OverlayCode.kt : OverlayCodeTest compare les deux, trait par trait.
   Après une modification : node tools/gen_overlays.js, puis ./gradlew :core:jvmTest */
(function (root) {
  var STYLE = ['AUTO', 'CINE', 'CAMCORDER', 'MINIDV', 'DIGITAL', 'SURVEILLANCE'], ORDER = ['YMD', 'DMY', 'MDY'], CORNER = ['AUTO', 'BOTTOM_RIGHT', 'BOTTOM_LEFT', 'TOP_RIGHT', 'TOP_LEFT'];
  var DIRECTION = ['AUTO', 'HORIZONTAL', 'VERTICAL'], COLOR = ['AUTO', 'ORANGE', 'WHITE', 'YELLOW', 'GREEN', 'RED', 'CUSTOM'], FONT = ['AUTO', 'VHS', 'DIGITAL', 'FILM'], INDICATORS = ['OFF', 'VIEWFINDER', 'VIDEO'];
  var KIND = ['NONE', 'PERFORATED', 'SUPER8', 'GATE', 'PAPER'], EDGING = ['BLACK', 'AMBER', 'WHITE', 'CREAM'];
  var INK = { ORANGE: 0xFFFF9A3C, WHITE: 0xFFF6F4EE, YELLOW: 0xFFFFC838, GREEN: 0xFF7DF59A, RED: 0xFFFF4A3A }, EDGE_INK = { BLACK: [0xFF0C0B0A, 0xFFEFE9DA], AMBER: [0xFF6E3516, 0xFFF3E3C4], WHITE: [0xFFF7F5EF, 0xFF1B1917], CREAM: [0xFFE9DDC5, 0xFF1F1B16] };
  var M = 50, RED = 0xFFE5231B, SHADE = 0xB8000000, MARK_W = 276, MARK_H = 92, EDGE = 28, SOFT = 5, MAX_CAPTIONS = 3, CAPTION_LENGTH = 24;
  var GLYPHS = { '0': '3E5149453E', '1': '00427F4000', '2': '4261514946', '3': '2141454B31', '4': '1814127F10', '5': '2745454539', '6': '3C4A494930', '7': '0171090503', '8': '3649494936', '9': '064949291E', 'A': '7E1111117E', 'B': '7F49494936', 'C': '3E41414122', 'D': '7F4141221C', 'E': '7F49494941', 'F': '7F09090901', 'G': '3E4149497A', 'J': '2040413F01', 'L': '7F40404040', 'M': '7F020C027F', '.': '0000600000', '-': '0008080800', 'N': '7F0408107F', 'O': '3E4141413E', 'P': '7F09090906', 'R': '7F09192946', 'S': '4649494931', 'T': '01017F0101', 'U': '3F4040403F', 'V': '1F2040201F', 'Y': '0708700807', ':': '0036360000', '%': '2313086462', 'H': '7F0808087F', 'I': '00417F4100', 'K': '7F08142241', 'Q': '3E4151215E', 'W': '3F4038403F', 'X': '6314081463', 'Z': '6151494543', '/': '2010080402', '!': '00005F0000', '?': '0201510906', "'": "0000070000", '+': '08083E0808', ',': '0050300000', '&': '3649552250', '(': '001C224100', ')': '0041221C00', '#': '147F147F14', '=': '1414141414', '"': '0007000700', '>': '7F3E1C0800' };
  var LINES = { '0': '1.5,0 4.5,0 6,1.5 6,8.5 4.5,10 1.5,10 0,8.5 0,1.5 1.5,0', '1': '1.2,1.8 3.2,0 3.2,10', '2': '0,1.7 1.5,0 4.5,0 6,1.5 6,3.6 0,10 6,10', '3': '0,1.2 1.4,0 4.5,0 6,1.4 6,3.5 4.6,4.8 2.5,4.8|4.6,4.8 6,6.2 6,8.6 4.5,10 1.5,10 0,8.6', '4': '4.5,10 4.5,0 0,6.8 6,6.8', '5': '5.6,0 0.6,0 0.3,4.5 1.7,3.8 4.4,3.8 6,5.4 6,8.4 4.4,10 1.5,10 0,8.7', '6': '5.4,1 4.3,0 1.6,0 0,1.6 0,8.4 1.5,10 4.5,10 6,8.4 6,5.8 4.5,4.4 1.5,4.4 0,5.8', '7': '0,0 6,0 2.2,10', '8': '1.6,0 4.4,0 5.7,1.3 5.7,3.4 4.4,4.7 1.6,4.7 0.3,3.4 0.3,1.3 1.6,0|1.6,4.7 0,6.2 0,8.5 1.5,10 4.5,10 6,8.5 6,6.2 4.4,4.7', '9': '0.6,9 1.7,10 4.4,10 6,8.4 6,1.6 4.5,0 1.5,0 0,1.6 0,4.2 1.5,5.6 4.5,5.6 6,4.2', '/': '0.6,10.6 5.4,-0.6', ':': '1,3 1,3.1|1,7.6 1,7.7', 'm': '0,10 0,4|0,5.2 1.5,4 3,5.2 3,10|3,5.2 4.5,4 6,5.2 6,10' };
  var SEGMENTS = [0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F], MONTHS = ['JAN', 'FEB', 'MAR', 'APR', 'MAY', 'JUN', 'JUL', 'AUG', 'SEP', 'OCT', 'NOV', 'DEC'];

  function clamp(v, a, b) { return Math.min(b, Math.max(a, v)); }
  function two(n) { return ('0' + n).slice(-2); }
  function pad(n) { return (' ' + n).slice(-2); }
  function path(data, color, stroke, halo, haloWidth, soft) { return { data: data, color: color >>> 0, stroke: stroke || 0, halo: (halo || 0) >>> 0, haloWidth: haloWidth || 0, soft: !!soft, x: 0, y: 0, angle: 0 }; }
  function rect(x, y, w, h) { return 'M' + x + ' ' + y + 'H' + (x + w) + 'V' + (y + h) + 'H' + x + 'Z'; }

  // ---------------------------------------------------------------- Écritures
  function narrow(c) { return c === ':' || c === ' '; }
  function strokeWidth(t, h) { return Array.from(t).reduce(function (s, c) { return s + (narrow(c) ? 4.5 : 8.4); }, 0) * h / 10 - .24 * h; }
  function strokes(t, x, y, h) {
    var b = '', k = h / 10;
    Array.from(t).forEach(function (c) {
      if (LINES[c]) LINES[c].split('|').forEach(function (l) { l.split(' ').forEach(function (p, i) { var q = p.split(','); b += (i ? 'L' : 'M') + (x + q[0] * k) + ' ' + (y + q[1] * k); }); });
      x += (narrow(c) ? 4.5 : 8.4) * k;
    });
    return b;
  }
  function pen(color, height, out, width, text) {
    var p = { color: color, height: height, width: width, text: function (t, x, y) { out.push(text(t, x, y)); } };
    p.line = function (d, w) { out.push(path(d, color, w, 0x70000000, w + 4)); };
    p.fill = function (d, c) { out.push(path(d, c, 0, SHADE, 4)); };
    p.dot = function (x, y, r) { p.fill('M' + (x - r) + ' ' + y + 'A' + r + ' ' + r + ' 0 1 1 ' + (x + r) + ' ' + y + 'A' + r + ' ' + r + ' 0 1 1 ' + (x - r) + ' ' + y + 'Z', RED); };
    p.small = function (t, x, y, h) { out.push(path(strokes(t, x, y, h), color, h * .13, 0x70000000, h * .13 + 4)); };
    return p;
  }
  /** Sept segments lumineux et leur lueur. */
  function segments(color, h, out) {
    var w = h * .52, gap = h * .24, k = h * .062, g = k * .35;
    function advance(c) { return c === ' ' ? h * .36 : c === ':' || c === "'" ? h * .12 + gap : w + gap; }
    function bar(x, y, l, flat) {
      return flat ? 'M' + (x + g) + ' ' + y + 'L' + (x + g + k) + ' ' + (y - k) + 'H' + (x + l - g - k) + 'L' + (x + l - g) + ' ' + y + 'L' + (x + l - g - k) + ' ' + (y + k) + 'H' + (x + g + k) + 'Z'
        : 'M' + x + ' ' + (y + g) + 'L' + (x + k) + ' ' + (y + g + k) + 'V' + (y + l - g - k) + 'L' + x + ' ' + (y + l - g) + 'L' + (x - k) + ' ' + (y + l - g - k) + 'V' + (y + g + k) + 'Z';
    }
    return pen(color, h, out, function (t) { return Array.from(t).reduce(function (s, c) { return s + advance(c); }, 0) - gap; }, function (t, x, y) {
      var b = '', half = h / 2;
      Array.from(t).forEach(function (c) {
        if (c === ':') b += rect(x, y + h * .27, k * 2, k * 2) + rect(x, y + h * .63, k * 2, k * 2);
        else if (c === "'") b += rect(x, y, k * 2, h * .26);
        else if (c >= '0' && c <= '9') {
          var m = SEGMENTS[+c], at = [[x, y, w, true], [x + w, y, half], [x + w, y + half, half], [x, y + h, w, true], [x, y + half, half], [x, y, half], [x, y + half, w, true]];
          at.forEach(function (s, i) { if (m >> i & 1) b += bar(s[0], s[1], s[2], s[3]); });
        }
        x += advance(c);
      });
      var r = color >>> 16 & 255, warm = r >= (color & 255) && r >= (color >>> 8 & 255), rgb = color & 0xFFFFFF;
      return path(b, color, 0, (rgb & (warm ? 0xFF7FFF : 0xB0B0B0 | rgb)) | 0x2E000000, h * .5, true);
    });
  }
  /** Générateur de caractères vidéo, 5 × 7. */
  function dots(color, px, fine, out) {
    function glyph(g, x, y) {
      var b = '', n = fine ? 2 : 1, d = px / n, cols = [0, 1, 2, 3, 4].map(function (i) { return parseInt(g.substr(i * 2, 2), 16); });
      function on(c, r) { return c >= 0 && c < 5 && r >= 0 && r < 7 && (cols[c] >> r & 1) === 1; }
      for (var r = 0; r < 7 * n; r++) for (var c = 0, start = -1; c <= 5 * n; c++) {
        var lit = false;
        if (c < 5 * n) {
          if (!fine) lit = on(c, r); else {
            var cc = c >> 1, rr = r >> 1, dx = c % 2 ? 1 : -1, dy = r % 2 ? 1 : -1, a = on(cc + dx, rr), v = on(cc, rr + dy);
            lit = a === v && a !== on(cc - dx, rr) && v !== on(cc, rr - dy) ? a : on(cc, rr);
          }
        }
        if (lit && start < 0) start = c;
        if (!lit && start >= 0) { b += rect(x + start * d, y + r * d, (c - start) * d, d); start = -1; }
      }
      return b;
    }
    return pen(color, px * 7, out, function (t) { return (t.length * 6 - 1) * px; }, function (t, x, y) {
      return path(Array.from(t).map(function (c, i) { return GLYPHS[c] ? glyph(GLYPHS[c], x + i * 6 * px, y) : ''; }).join(''), color, 0, SHADE, px * (fine ? 1.1 : 1.5));
    });
  }
  function thin(color, h, out) { return pen(color, h, out, function (t) { return strokeWidth(t, h); }, function (t, x, y) { return path(strokes(t, x, y, h), color, h * .125, 0x90000000, h * .125 + 5); }); }

  /** Teinte pleine lumière. */
  function tint(hue, vivid) {
    var s = clamp(vivid, 0, 100) / 100;
    function ch(n) { var k = (n + ((hue % 360) + 360) % 360 / 60) % 6; return Math.floor((1 - s * Math.max(0, Math.min(k, 4 - k, 1))) * 255 + .5); }
    return (0xFF000000 | ch(5) << 16 | ch(3) << 8 | ch(1)) >>> 0;
  }
  function own(style) { return { CAMCORDER: 'WHITE', MINIDV: 'WHITE', SURVEILLANCE: 'WHITE', DIGITAL: 'YELLOW' }[style] || 'ORANGE'; }
  function ink(o, auto) { return o.color === 'AUTO' ? INK[auto] : o.color === 'CUSTOM' ? tint(o.hue, o.vivid) : INK[o.color]; }
  function penOf(o, style, out) {
    var c = ink(o, own(style));
    return style === 'CAMCORDER' ? dots(c, 6, false, out) : style === 'MINIDV' ? dots(c, 4.4, true, out) : style === 'SURVEILLANCE' ? dots(c, 5, false, out) : style === 'DIGITAL' ? thin(c, 30, out) : segments(c, 40, out);
  }
  function lettering(o) { return { AUTO: o.style, VHS: 'CAMCORDER', DIGITAL: 'DIGITAL', FILM: 'CINE' }[o.font]; }
  function stampPen(o, out) { var l = lettering(o); return l === 'CAMCORDER' ? dots(ink(o, own(l)), 7.4, true, out) : penOf(o, l, out); }

  // ---------------------------------------------------------------- Date et textes
  function daysIn(y, m) { return m === 2 ? (y % 4 === 0 && (y % 100 !== 0 || y % 400 === 0) ? 29 : 28) : [4, 6, 9, 11].indexOf(m) >= 0 ? 30 : 31; }
  function counter(e) { return Math.floor(e / 3600) + ':' + two(Math.floor(e / 60) % 60) + ':' + two(e % 60); }
  function stampLines(o, now, elapsed) {
    var style = lettering(o), y = o.year == null ? now.year : o.year, m = clamp(o.month == null ? now.month : o.month, 1, 12), day = clamp(o.day == null ? now.day : o.day, 1, daysIn(y, m)), d, t;
    function ordered(year, sep, n) { return (o.order === 'YMD' ? [year, n(m), n(day)] : o.order === 'DMY' ? [n(day), n(m), year] : [n(m), n(day), year]).join(sep); }
    if (style === 'CAMCORDER') d = o.order === 'DMY' ? two(day) + '.' + MONTHS[m - 1] + ' ' + y : MONTHS[m - 1] + '.' + two(day) + ' ' + y;
    else d = style === 'MINIDV' ? ordered(y, ' ', pad) : style === 'DIGITAL' ? ordered(y, '/', two) : style === 'SURVEILLANCE' ? ordered(y, '-', two) : ordered("'" + two(y % 100), ' ', pad);
    var half = style === 'CAMCORDER' && o.order !== 'DMY';
    t = (half ? (now.hour < 12 ? 'AM  ' : 'PM  ') : '') + (half ? pad((now.hour + 11) % 12 + 1) : style === 'CAMCORDER' ? pad(now.hour) : two(now.hour)) + ':' + two(now.minute) + (style === 'MINIDV' || style === 'SURVEILLANCE' ? ':' + two(now.second) : '');
    var w = !o.date && !o.time ? [] : style === 'SURVEILLANCE' ? ['CAM 01', [o.date ? d : null, o.time ? t : null].filter(function (s) { return s; }).join('  ')]
      : !o.time ? [d.trim()] : !o.date ? [t.trim()] : style === 'CAMCORDER' ? [t.trim(), d.trim()] : [d.trim() + '  ' + t.trim()];
    return o.counter ? w.concat(counter(elapsed || 0)) : w;
  }
  function place(o, w, h, mark) {
    var s = lettering(o), cine = s === 'CINE' || s === 'AUTO', vertical = o.direction === 'AUTO' ? cine && h > w : o.direction === 'VERTICAL';
    var c = o.corner !== 'AUTO' && !(mark && o.corner === 'BOTTOM_RIGHT') ? o.corner : o.corner === 'AUTO' && s === 'CAMCORDER' ? 'BOTTOM_LEFT' : o.corner === 'AUTO' && s === 'SURVEILLANCE' ? 'TOP_LEFT' : !mark ? 'BOTTOM_RIGHT' : vertical ? 'TOP_RIGHT' : 'BOTTOM_LEFT';
    return { corner: c, vertical: vertical, top: c.indexOf('TOP') === 0, right: c.indexOf('RIGHT') > 0 };
  }
  /** Pose un bloc centré sur « at », entier dans l'image et hors de la signature. */
  function settle(at, bw, bh, w, h, mark) {
    var x = clamp(at.x * w - bw / 2, EDGE, Math.max(EDGE, w - bw - EDGE)), y = clamp(at.y * h - bh / 2, EDGE, Math.max(EDGE, h - bh - EDGE));
    return { x: x, y: mark && x + bw > w - MARK_W && y + bh > h - MARK_H ? Math.max(EDGE, h - MARK_H - bh) : y, w: bw, h: bh };
  }
  function layout(o, s, w, h, mark, p) {
    var lines = stampLines(o, s.clock, s.elapsed), style = lettering(o), at = place(o, w, h, mark), long = Math.max.apply(null, lines.map(p.width)), high = p.height * (1 + 1.45 * (lines.length - 1));
    var framed = o.indicators !== 'OFF', bw = at.vertical ? high : long, bh = at.vertical ? long : high, right = o.spot ? o.spot.x > .5 : at.right, left, top;
    if (o.spot) { var b = settle(o.spot, bw, bh, w, h, mark); left = b.x; top = b.y; } else {
      var m = framed && (o.style === 'CINE' || o.style === 'DIGITAL') ? 74 : style === 'CAMCORDER' ? 84 : M, yTop = framed && o.style !== 'SURVEILLANCE' || at.vertical ? M + 105 : M;
      left = at.right ? w - m - bw : at.vertical && framed && o.style === 'CINE' ? 160 : m; top = at.top ? yTop : h - m - bh;
    }
    var flush = at.vertical ? right !== (o.spot ? o.spot.y < .5 : at.top) : right;
    return { lines: lines, indents: lines.map(function (l) { return flush ? long - p.width(l) : 0; }), x: at.vertical && right ? left + bw : left, y: at.vertical && !right ? top + bh : top, angle: at.vertical ? (right ? 90 : -90) : 0, block: { x: left, y: top, w: bw, h: bh } };
  }
  function stamped(o) { return o.date || o.time || o.counter; }
  function captionPen(o, c, w, out) { var n = c.text.trim().length; return n ? dots(stampPen(o, out).color, Math.min(5 + 11 * clamp(c.size, 0, 1), (w - 2 * EDGE) / (n * 6 - 1)), true, out) : null; }
  function captionBlock(c, p, w, h, mark) { return settle(c.spot, p.width(c.text.trim()), p.height, w, h, mark); }
  var ACCENTS = 'ÀÁÂÃÄÅÇÈÉÊËÌÍÎÏÑÒÓÔÕÖØÙÚÛÜÝŸ', PLAIN = 'AAAAAACEEEEIIIINOOOOOOUUUUYY', SPELLED = { 'Œ': 'OE', 'Æ': 'AE', '’': "'", '▶': '>' };
  /** Ce que le générateur de caractères sait écrire. */
  function writable(text) { return Array.from(text.toUpperCase()).map(function (c) { return c === ' ' || GLYPHS[c] ? c : ACCENTS.indexOf(c) >= 0 ? PLAIN[ACCENTS.indexOf(c)] : SPELLED[c] || ''; }).join('').slice(0, CAPTION_LENGTH); }

  // ---------------------------------------------------------------- Témoins
  function battery(p, x, y, w, h, percent, charging) {
    if (charging) { var u = h / 30, l = x - 26 * u; p.fill('M' + (l + 11 * u) + ' ' + y + 'L' + l + ' ' + (y + 17 * u) + 'H' + (l + 8 * u) + 'L' + (l + 5 * u) + ' ' + (y + 30 * u) + 'L' + (l + 17 * u) + ' ' + (y + 11 * u) + 'H' + (l + 9 * u) + 'Z', p.color); }
    p.line('M' + x + ' ' + y + 'H' + (x + w - 8) + 'V' + (y + h) + 'H' + x + 'ZM' + (x + w) + ' ' + (y + h * .32) + 'V' + (y + h * .68), 4);
    var n = Math.max(1, Math.floor((clamp(percent, 0, 100) + 24) / 25)), cell = (w - 20) / 4, b = '';
    for (var i = 0; i < n; i++) b += rect(x + 7 + i * cell, y + 7, cell - 3, h - 14);
    p.fill(b, percent <= 15 ? RED : p.color);
  }
  function gauges(o, s, w, h, mark, out) {
    var p = penOf(o, o.style, out), e = s.elapsed == null ? 0 : s.elapsed, live = s.elapsed != null, count = !o.counter, t, x, y, i;
    if (o.style === 'CAMCORDER') {
      if (live) { p.dot(M + 17, M + 21, 17); p.text('REC', M + 48, M); } else p.text('STBY', M, M);
      if (count) { t = counter(e); p.text(t, w - M - p.width(t), M); }
      p.text('SP', M, M + 61); if (s.battery != null) battery(p, w - M - 74, M + 63, 74, 32, s.battery, s.charging);
    } else if (o.style === 'MINIDV') {
      if (s.battery != null) { battery(p, M, M, 62, 30, s.battery, s.charging); p.text(s.battery + '%', M + 78, M); }
      t = counter(e); var state = live ? 'REC' : 'STBY', tx = w - M - p.width(t), sx = count ? tx - p.width(state) - 34 : w - M - p.width(state);
      if (count) p.text(t, tx, M);
      p.text(state, sx, M); if (live) p.dot(sx - 24, M + 15, 12); p.text('SP', w - M - p.width('SP'), M + 50);
    } else if (o.style === 'DIGITAL') {
      p.line('M30 92V30H92M' + (w - 92) + ' 30H' + (w - 30) + 'V92M' + (w - 30) + ' ' + (h - 92) + 'V' + (h - 30) + 'H' + (w - 92) + 'M92 ' + (h - 30) + 'H30V' + (h - 92), 3.5);
      if (live) p.dot(76, 77, 12);
      if (count) p.text(two(Math.floor(e / 3600)) + ':' + two(Math.floor(e / 60) % 60) + ':' + two(e % 60), live ? 102 : 64, 62);
      if (s.battery != null) battery(p, w - 126, 62, 62, 30, s.battery, s.charging);
    } else if (o.style === 'SURVEILLANCE') {
      x = w - M - p.width('REC'); if (live) { p.text('REC', x, M); p.dot(x - 26, M + 18, 13); } else if (s.battery != null) battery(p, w - M - 62, M, 62, 30, s.battery, s.charging);
    } else {
      var a = 34, q = 60, r = w - 34, b = h - 34;
      p.line(mark ? 'M' + (w - 276) + ' ' + b + 'H' + q + 'Q' + a + ' ' + b + ' ' + a + ' ' + (b - 26) + 'V' + q + 'Q' + a + ' ' + a + ' ' + q + ' ' + a + 'H' + (r - 26) + 'Q' + r + ' ' + a + ' ' + r + ' ' + q + 'V' + (h - 90)
        : 'M' + q + ' ' + a + 'H' + (r - 26) + 'Q' + r + ' ' + a + ' ' + r + ' ' + q + 'V' + (b - 26) + 'Q' + r + ' ' + b + ' ' + (r - 26) + ' ' + b + 'H' + q + 'Q' + a + ' ' + b + ' ' + a + ' ' + (b - 26) + 'V' + q + 'Q' + a + ' ' + a + ' ' + q + ' ' + a + 'Z', 3);
      var top = h * .3, span = h * .4, ticks = '';
      for (i = 0; i < 16; i++) ticks += 'M74 ' + (top + span * i / 15) + 'H' + (i % 5 ? 88 : 100);
      p.line(ticks, 3); for (i = 0; i < 4; i++) p.small('' + (15 - i * 5), 112, top + span * i / 3 - 10, 20);
      p.small('m', 114, top - 58, 20); y = top + span * (e % 200) / 200;
      p.fill('M68 ' + y + 'L48 ' + (y - 11) + 'V' + (y + 11) + 'Z', RED); if (live) p.dot(w - 78, 78, 13);
    }
  }

  // ---------------------------------------------------------------- Bordure
  function insets(b, w, h) {
    var t = 22 + 68 * clamp(b.width, 0, 1), r = function (l, u, d, e) { return { left: l, top: u, right: d, bottom: e }; };
    return b.kind === 'PERFORATED' ? (w > h ? r(t * .3, t * 1.5, t * .3, t * 1.5) : r(t * 1.5, t * .3, t * 1.5, t * .3)) : b.kind === 'SUPER8' ? r(t * 1.6, t * .7, t * .7, t * .7) : b.kind === 'NONE' ? r(0, 0, 0, 0) : r(t, t, t, t);
  }
  function border(b, w, h) {
    if (b.kind === 'NONE') return [];
    var i = insets(b, w, h), ink = EDGE_INK[b.color], q = { PERFORATED: 16, SUPER8: 64, GATE: 38 }[b.kind] || 0, out = [path('M0 0H' + w + 'V' + h + 'H0Z' + opening(i.left, i.top, w - i.right, h - i.bottom, q, b.kind === 'GATE'), ink[0])], holes = '', k;
    if (b.kind === 'PERFORATED') {
      var across = w > h, band = across ? i.top : i.left, length = across ? w : h, n = Math.max(1, Math.round(length / (band * .66))), pitch = length / n;
      for (k = 0; k < n; k++) [band * .5, (across ? h : w) - band * .5].forEach(function (side) { var c = pitch * (k + .5); holes += across ? hole(c, side, pitch * .56, band * .5) : hole(side, c, band * .5, pitch * .56); });
    } else if (b.kind === 'SUPER8') holes = hole(i.left * .47, h / 2, i.left * .5, i.left * .72);
    if (holes) out.push(path(holes, ink[1]));
    return out;
  }
  function hole(x, y, w, h) {
    var r = Math.min(w, h) * .24, l = x - w / 2, t = y - h / 2, e = l + w, d = t + h;
    return 'M' + (l + r) + ' ' + t + 'H' + (e - r) + 'Q' + e + ' ' + t + ' ' + e + ' ' + (t + r) + 'V' + (d - r) + 'Q' + e + ' ' + d + ' ' + (e - r) + ' ' + d + 'H' + (l + r) + 'Q' + l + ' ' + d + ' ' + l + ' ' + (d - r) + 'V' + (t + r) + 'Q' + l + ' ' + t + ' ' + (l + r) + ' ' + t + 'Z';
  }
  function opening(l, t, r, b, q, rough) {
    var s = 'M' + (l + q) + ' ' + t;
    function side(x0, y0, x1, y1, seed) {
      if (rough) for (var n = Math.max(2, Math.round((Math.abs(x1 - x0) + Math.abs(y1 - y0)) / 26)), k = 1; k < n; k++) { var f = k / n, d = 2.4 * Math.sin(k * .53 + seed) + 1.5 * Math.sin(k * 1.71 + seed * 3), x = x0 + (x1 - x0) * f, y = y0 + (y1 - y0) * f; s += x0 === x1 ? 'L' + (x + d) + ' ' + y : 'L' + x + ' ' + (y + d); }
      s += 'L' + x1 + ' ' + y1;
    }
    s += 'Q' + l + ' ' + t + ' ' + l + ' ' + (t + q); side(l, t + q, l, b - q, 1);
    s += 'Q' + l + ' ' + b + ' ' + (l + q) + ' ' + b; side(l + q, b, r - q, b, 2);
    s += 'Q' + r + ' ' + b + ' ' + r + ' ' + (b - q); side(r, b - q, r, t + q, 3);
    s += 'Q' + r + ' ' + t + ' ' + (r - q) + ' ' + t; side(r - q, t, l + q, t, 4);
    return s + 'Z';
  }

  // ---------------------------------------------------------------- Ensemble
  /** Le petit côté de l'image vaut 1000. Rend les tracés de la date, des témoins et des textes, à l'intérieur de la bordure. */
  function draw(o, s, w, h, date, indicators, mark) {
    var out = [], i = insets(o.border, w, h), iw = w - i.left - i.right, ih = h - i.top - i.bottom;
    if (indicators && o.indicators !== 'OFF') gauges(o, s, iw, ih, mark, out);
    if (date && stamped(o)) {
      var p = stampPen(o, out), l = layout(o, s, iw, ih, mark, p), first = out.length;
      l.lines.forEach(function (t, k) { p.text(t, l.indents[k], p.height * 1.45 * k); });
      for (; first < out.length; first++) { out[first].x = l.x; out[first].y = l.y; out[first].angle = l.angle; }
    }
    if (date) o.captions.forEach(function (c) { var p = captionPen(o, c, iw, out); if (p) { var b = captionBlock(c, p, iw, ih, mark); p.text(c.text.trim(), b.x, b.y); } });
    if (o.border.kind !== 'NONE') out.forEach(function (e) { e.x += i.left; e.y += i.top; });
    return out;
  }
  /** Rectangles qu'on peut déplacer : la date (k = -1), puis chaque texte. */
  function blocks(o, s, w, h, mark) {
    var i = insets(o.border, w, h), iw = w - i.left - i.right, ih = h - i.top - i.bottom, all = [];
    function add(k, b) { all.push({ k: k, x: b.x + i.left, y: b.y + i.top, w: b.w, h: b.h, spot: { x: (b.x + b.w / 2) / iw, y: (b.y + b.h / 2) / ih } }); }
    if (stamped(o)) add(-1, layout(o, s, iw, ih, mark, stampPen(o, [])).block);
    o.captions.forEach(function (c, k) { var p = captionPen(o, c, iw, []); if (p) add(k, captionBlock(c, p, iw, ih, mark)); });
    return all;
  }
  function css(c) { return 'rgba(' + (c >>> 16 & 255) + ',' + (c >>> 8 & 255) + ',' + (c & 255) + ',' + (c >>> 24) / 255 + ')'; }
  /** Pose des tracés sur un canvas dont l'unité vaut un millième du petit côté. */
  function put(c, list) {
    list.forEach(function (p) {
      var d = new Path2D(p.data); c.save(); c.translate(p.x, p.y); c.rotate(p.angle * Math.PI / 180); c.lineCap = c.lineJoin = 'round';
      if (p.halo) { c.strokeStyle = css(p.halo); for (var n = p.soft ? SOFT : 1, i = 1; i <= n; i++) { c.lineWidth = p.haloWidth * i / n; c.stroke(d); } }
      if (p.stroke) { c.strokeStyle = css(p.color); c.lineWidth = p.stroke; c.stroke(d); } else { c.fillStyle = css(p.color); c.fill(d); }
      c.restore();
    });
  }

  // ---------------------------------------------------------------- Code
  function clean(s) { s = s.replace(/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/g, ' ').trim(); return s.length <= 32 ? s : s.slice(0, 32).replace(/[\ud800-\udbff]$/, ''); }
  function escape(s) { return encodeURIComponent(s).replace(/[!'()*]/g, function (c) { return '%' + c.charCodeAt(0).toString(16).toUpperCase(); }); }
  function encode(o) {
    var chosen = o.year != null, step = function (v) { return Math.round(clamp(v, 0, 1) * 200); }, hundred = function (v) { return Math.round(clamp(v, 0, 1) * 100); };
    var x = [STYLE.indexOf(o.style) | (o.date ? 8 : 0) | (o.time ? 16 : 0) | (o.counter ? 32 : 0) | ORDER.indexOf(o.order) << 6, CORNER.indexOf(o.corner) | DIRECTION.indexOf(o.direction) << 3 | INDICATORS.indexOf(o.indicators) << 5 | (o.spot ? 128 : 0),
      COLOR.indexOf(o.color) | FONT.indexOf(o.font) << 3 | (chosen ? 32 : 0) | (o.tape ? 64 : 0), Math.floor(((o.hue % 360) + 360) % 360 / 5), clamp(o.vivid, 0, 100), Math.max(15, hundred(o.opacity)), KIND.indexOf(o.border.kind) | EDGING.indexOf(o.border.color) << 3, hundred(o.border.width),
      o.spot ? step(o.spot.x) : 0, o.spot ? step(o.spot.y) : 0, chosen ? clamp(o.year, 1930, 2035) - 1900 : 0, chosen ? o.month : 0, chosen ? clamp(o.day, 1, daysIn(o.year, o.month)) : 0];
    o.captions.map(function (c) { return { t: writable(c.text).trim(), c: c }; }).filter(function (c) { return c.t; }).slice(0, MAX_CAPTIONS).forEach(function (c) {
      x.push(step(c.c.spot.x), step(c.c.spot.y), hundred(c.c.size), c.t.length); for (var i = 0; i < c.t.length; i++) x.push(c.t.charCodeAt(i));
    });
    return '1' + btoa(String.fromCharCode.apply(null, x)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '') + '.' + escape(clean(o.name || '') || 'IROLUMA');
  }
  function decode(text) {
    if (text.length > 600 || text[0] !== '1') return null;
    var i = text.indexOf('.'), x, name = '';
    try { x = atob(text.slice(1, i < 0 ? undefined : i).replace(/-/g, '+').replace(/_/g, '/')); if (i > 0) name = decodeURIComponent(text.slice(i + 1)); } catch (e) { if (!x) return null; }
    if (x.length < 13) return null;
    function b(k) { return x.charCodeAt(k); } function pick(l, k) { return l[k] || l[0]; } function share(v) { return Math.min(v, 200) / 200; } function percent(v) { return Math.min(v, 100) / 100; }
    var captions = [], n, t, y = clamp(1900 + b(10), 1930, 2035), m = clamp(b(11), 1, 12), chosen = !!(b(2) & 32);
    for (i = 13; captions.length < MAX_CAPTIONS && i + 4 <= x.length; i += 4 + n) { n = b(i + 3); if (i + 4 + n > x.length) break; t = writable(x.substr(i + 4, n)).trim(); if (t) captions.push({ text: t, spot: { x: share(b(i)), y: share(b(i + 1)) }, size: percent(b(i + 2)) }); }
    return { name: clean(name) || 'IROLUMA', style: pick(STYLE, b(0) & 7), date: !!(b(0) & 8), time: !!(b(0) & 16), counter: !!(b(0) & 32), order: pick(ORDER, b(0) >> 6), corner: pick(CORNER, b(1) & 7), direction: pick(DIRECTION, b(1) >> 3 & 3), indicators: pick(INDICATORS, b(1) >> 5 & 3),
      spot: b(1) & 128 ? { x: share(b(8)), y: share(b(9)) } : null, color: pick(COLOR, b(2) & 7), font: pick(FONT, b(2) >> 3 & 3), tape: !!(b(2) & 64), hue: b(3) * 5 % 360, vivid: Math.min(100, b(4)), opacity: Math.max(.15, percent(b(5))),
      border: { kind: pick(KIND, b(6) & 7), color: pick(EDGING, b(6) >> 3 & 3), width: percent(b(7)) }, year: chosen ? y : null, month: chosen ? m : null, day: chosen ? clamp(b(12), 1, daysIn(y, m)) : null, captions: captions };
  }

  var api = { draw: draw, border: border, blocks: blocks, insets: insets, put: put, css: css, ink: ink, own: own, lettering: lettering, stampLines: stampLines, daysIn: daysIn, writable: writable, encode: encode, decode: decode, MAX_CAPTIONS: MAX_CAPTIONS, CAPTION_LENGTH: CAPTION_LENGTH,
    link: function (o) { return SITE + '/o/#' + encode(o); },
    open: function (o) { var q = encode(o); return /Android/i.test(navigator.userAgent) ? 'intent://overlay?' + q + '#Intent;scheme=iroluma;end' : 'iroluma://overlay?' + q; } };
  if (typeof module !== 'undefined') module.exports = api; else root.Osd = api;
})(this);
