/* Dessine le boîtier comme l'application : mêmes textures, mêmes proportions (une unité = un dp). */
(function (root) {
  var BASE = '/assets/boitier/', NAMES = ['leather', 'leather_fine', 'leather_pebble', 'leather_saffiano', 'metal_brushed', 'metal_matte'];
  var W = 360, H = 520, PI = Math.PI, images = {}, mix = Boitier.mix;
  var ICON = {
    gear: 'M12 8.6A3.4 3.4 0 1 0 12 15.4A3.4 3.4 0 1 0 12 8.6ZM10.6 2.8H13.4L13.9 5.3L15.7 6.05L17.8 4.65L19.8 6.65L18.4 8.75L19.1 10.5L21.6 11V13.6L19.1 14.1L18.35 15.9L19.75 18L17.75 20L15.65 18.6L13.9 19.3L13.4 21.8H10.6L10.1 19.3L8.3 18.55L6.2 19.95L4.2 17.95L5.6 15.85L4.9 14.1L2.4 13.6V10.8L4.9 10.3L5.65 8.5L4.25 6.4L6.25 4.4L8.35 5.8L10.1 5.1Z',
    film: 'M3.2 7.2H13.2V20H3.2ZM5.4 7.2V5H11V7.2M7 5V3.4H9.4V5M13.2 9H21V18.2H13.2M16 9V11M18.6 9V11M16 16.2V18.2M18.6 16.2V18.2',
    chevron: 'M9.5 6L15.5 12L9.5 18', turn: 'M4.6 10.2A7.8 7.8 0 0 1 18.4 7.6M19.4 13.8A7.8 7.8 0 0 1 5.6 16.4', arrows: 'M20.3 3.9L20.1 9.6L15.2 7.2ZM3.7 20.1L3.9 14.4L8.8 16.8Z',
    video: 'M3 6.8H14.4V17.2H3ZM14.4 10.6L21 7.2V16.8L14.4 13.4', photo: 'M3.4 7.4H8L9.4 5H14.6L16 7.4H20.6V19H3.4ZM12 9.6A3.5 3.5 0 1 0 12 16.6A3.5 3.5 0 1 0 12 9.6Z'
  };
  var ready = Promise.all(NAMES.map(function (n) {
    return new Promise(function (ok, no) { var i = new Image(); i.onload = function () { images[n] = i; ok(); }; i.onerror = no; i.src = BASE + n + '.webp'; });
  }).concat(document.fonts ? [document.fonts.load('600 16px Barlow')] : []));

  function rgba(h, a) { return 'rgba(' + parseInt(h.substr(1, 2), 16) + ',' + parseInt(h.substr(3, 2), 16) + ',' + parseInt(h.substr(5, 2), 16) + ',' + a + ')'; }
  function stops(g, list) { list.forEach(function (s) { g.addColorStop(s[0], s[1]); }); return g; }
  function vert(c, y0, y1, list) { return stops(c.createLinearGradient(0, y0, 0, y1), list); }
  function round(c, x, y, w, h, r) {
    r = Math.min(r, w / 2, h / 2); c.beginPath(); c.moveTo(x + r, y); c.arcTo(x + w, y, x + w, y + h, r); c.arcTo(x + w, y + h, x, y + h, r); c.arcTo(x, y + h, x, y, r); c.arcTo(x, y, x + w, y, r); c.closePath();
  }
  function disc(c, x, y, r, fill) { c.beginPath(); c.arc(x, y, r, 0, 2 * PI); c.fillStyle = fill; c.fill(); }
  function icon(c, d, x, y, s, color, fill) {
    c.save(); c.translate(x - s / 2, y - s / 2); c.scale(s / 24, s / 24); c.lineWidth = 1.7; c.lineJoin = 'round'; c.lineCap = 'round';
    var p = new Path2D(d); if (fill) { c.fillStyle = color; c.fill(p); } else { c.strokeStyle = color; c.stroke(p); } c.restore();
  }
  function text(c, s, x, y, size, color, align, space) {
    c.font = '600 ' + size + 'px Barlow, system-ui, sans-serif'; c.fillStyle = color; c.textAlign = align || 'left'; c.textBaseline = 'middle';
    if ('letterSpacing' in c) c.letterSpacing = (space || 0) + 'px'; c.fillText(s, x, y); if ('letterSpacing' in c) c.letterSpacing = '0px';
  }
  /** Texture teintée comme dans l'application : la couleur, puis le relief en incrustation. */
  function matter(c, texture, color) {
    var i = images[texture], k = document.createElement('canvas'); k.width = i.width; k.height = i.height;
    var g = k.getContext('2d'); g.fillStyle = color; g.fillRect(0, 0, k.width, k.height); g.globalCompositeOperation = 'overlay'; g.drawImage(i, 0, 0);
    var p = c.createPattern(k, 'repeat'); p.setTransform(new DOMMatrix().scale(1 / 3)); return p;
  }

  function scene(c, w, h) {
    c.fillStyle = vert(c, 0, h * .62, [[0, '#6497c6'], [.55, '#bcd3dd'], [1, '#efdcbd']]); c.fillRect(0, 0, w, h * .62);
    disc(c, w * .72, h * .3, 21, '#fff3d9');
    c.fillStyle = '#5f7d6b'; c.beginPath(); c.moveTo(0, h * .6); c.bezierCurveTo(w * .2, h * .46, w * .34, h * .57, w * .5, h * .52); c.lineTo(w, h * .32); c.lineTo(w, h * .66); c.lineTo(0, h * .66); c.fill();
    c.fillStyle = vert(c, h * .62, h, [[0, '#3f82a8'], [1, '#1c5876']]); c.fillRect(0, h * .62, w, h * .38);
    c.fillStyle = '#fff'; c.beginPath(); c.moveTo(w * .3, h * .6); c.lineTo(w * .345, h * .76); c.lineTo(w * .3, h * .78); c.fill();
  }

  function plate(c, t, x, y, w, h, r) {
    var s = t.metal.sheen;
    round(c, x, y, w, h, r); c.fillStyle = matter(c, t.metal.texture, t.metal.base); c.fill();
    if (t.metal.polished) { c.fillStyle = vert(c, y, y + h, [[0, 'rgba(255,255,255,.55)'], [.22, 'rgba(255,255,255,.12)'], [.455, 'rgba(0,0,0,.13)'], [.47, 'rgba(0,0,0,.24)'], [.5, 'rgba(255,255,255,.42)'], [.72, 'rgba(255,255,255,.06)'], [1, 'rgba(0,0,0,.16)']]); c.fill(); }
    c.fillStyle = stops(c.createLinearGradient(x, y, x + w, y + h * .35), [[0, 'rgba(255,255,255,' + .1 * s + ')'], [.45, 'rgba(255,255,255,0)'], [.74, 'rgba(255,255,255,' + .42 * s + ')'], [1, 'rgba(0,0,0,' + .1 * s + ')']]); c.fill();
    c.fillStyle = vert(c, y, y + h, [[0, 'rgba(255,255,255,' + .14 * s + ')'], [.3, 'rgba(255,255,255,0)'], [1, 'rgba(0,0,0,.14)']]); c.fill();
    round(c, x + .5, y + .5, w - 1, h - 1, r); c.lineWidth = 1; c.strokeStyle = vert(c, y, y + h, [[0, t.metal.edgeLight], [.12, rgba(t.metal.edgeLight, .25)], [.85, rgba(t.metal.edgeDark, .4)], [1, t.metal.edgeDark]]); c.stroke();
  }

  function leather(c, t, y, h, stitch) {
    c.fillStyle = matter(c, t.leather.texture, t.leather.base); c.fillRect(0, y, W, h);
    c.fillStyle = vert(c, y, y + h, [[0, 'rgba(0,0,0,.55)'], [.07, 'rgba(0,0,0,.12)'], [.3, 'rgba(0,0,0,0)'], [1, 'rgba(0,0,0,.28)']]); c.fillRect(0, y, W, h);
    if (!t.leather.stitch) return;
    c.fillStyle = vert(c, stitch - 4, stitch + 4, [[0, 'rgba(0,0,0,0)'], [.5, 'rgba(0,0,0,.38)'], [1, 'rgba(0,0,0,0)']]); c.fillRect(0, stitch - 4, W, 8);
    c.lineCap = 'round';
    for (var x = -3; x < W; x += 11.7) [[1.3, 'rgba(0,0,0,.5)', 1.7, 0], [0, t.leather.stitch, 1.7, 0], [-.5, 'rgba(255,255,255,.35)', .55, .7]].forEach(function (l) {
      c.beginPath(); c.moveTo(x + l[3], stitch + l[0]); c.lineTo(x + 6.5 - l[3], stitch + l[0]); c.strokeStyle = l[1]; c.lineWidth = l[2]; c.stroke();
    });
  }

  /** Molette Fn : mêmes proportions que FnDial dans l'application, rainure orange gravée vers le haut. */
  function fn(c, t, x, y, r) {
    var b = t.button, tall = r * .15, n = 40, k, a, q, face = r * .8, low = mix(b.bottom, '#000000', .55), high = mix(b.bottom, '#000000', .15), u = mix(b.top, b.bottom, .5), v = mix(b.bottom, '#000000', .08);
    var bright = parseInt(b.top.substr(3, 2), 16) > 148; y -= tall / 2;
    function sweep(list) { return stops(c.createConicGradient(0, x, y), list.map(function (h, i) { return [i / 8, h]; })); }
    function rays(from, to, shift, color, width) { c.beginPath(); for (k = 0; k < n; k++) { a = 2 * PI * k / n + shift; c.moveTo(x + r * from * Math.cos(a), y + r * from * Math.sin(a)); c.lineTo(x + r * to * Math.cos(a), y + r * to * Math.sin(a)); } c.strokeStyle = color; c.lineWidth = width; c.stroke(); }
    disc(c, x, y + tall * 1.5, r * 1.16, stops(c.createRadialGradient(x, y + tall * 1.5, 0, x, y + tall * 1.5, r * 1.16), [[.72, 'rgba(0,0,0,.6)'], [1, 'rgba(0,0,0,0)']]));
    var side = stops(c.createLinearGradient(x - r, 0, x + r, 0), [[0, low], [.28, high], [.45, mix(high, '#FFFFFF', .28)], [.66, high], [1, low]]);
    disc(c, x, y + tall, r * .99, side); c.fillRect(x - r * .99, y, r * 1.98, tall); c.lineCap = 'butt';
    for (k = 0; k <= n / 2; k++) { a = 2 * PI * k / n; if (Math.sin(a) <= .05) continue; c.beginPath(); c.moveTo(x + r * .985 * Math.cos(a), y + r * .985 * Math.sin(a)); c.lineTo(x + r * .985 * Math.cos(a), y + r * .985 * Math.sin(a) + tall); c.strokeStyle = 'rgba(0,0,0,.5)'; c.lineWidth = .35 + .6 * Math.sin(a); c.stroke(); }
    c.beginPath(); for (k = 0; k < n * 10; k++) { a = 2 * PI * k / (n * 10); q = r * (1 - Math.max(0, Math.cos(a * n) - .25) * .06); c.lineTo(x + q * Math.cos(a), y + q * Math.sin(a)); } c.closePath();
    c.fillStyle = sweep([u, v, u, b.top, u, v, u, b.top, u]); c.fill(); c.strokeStyle = rgba(b.rim, .8); c.lineWidth = .5; c.stroke();
    c.lineCap = 'round'; rays(.86, .955, 0, 'rgba(0,0,0,.5)', r * .062); rays(.86, .97, .045, 'rgba(255,255,255,' + (bright ? .5 : .22) + ')', .45);
    disc(c, x, y, face * 1.04, vert(c, y - face, y + face, [[0, mix(b.bottom, '#000000', .4)], [1, mix(b.top, '#FFFFFF', .3)]])); disc(c, x, y, face, sweep([u, b.top, u, v, u, b.top, u, v, u]));
    for (k = 1; k < 8; k++) { c.beginPath(); c.arc(x, y, face * k / 8, 0, 2 * PI); c.strokeStyle = 'rgba(0,0,0,.05)'; c.lineWidth = .4; c.stroke(); }
    // Gravure : arête basse éclairée, paroi dans l'ombre, émail au fond.
    var w = r * .135, h = r * .36, gx = x - w / 2, gy = y - face * .9;
    round(c, gx + .2, gy + .75, w, h, w / 2); c.strokeStyle = 'rgba(255,255,255,' + (bright ? .95 : .34) + ')'; c.lineWidth = .7; c.stroke();
    round(c, gx, gy, w, h, w / 2); c.fillStyle = '#2A1206'; c.fill(); c.strokeStyle = 'rgba(0,0,0,' + (bright ? .55 : .8) + ')'; c.lineWidth = .55; c.stroke();
    c.save(); c.clip(); round(c, gx + .15, gy + .75, w, h, w / 2); c.fillStyle = '#B04A06'; c.fill(); round(c, gx + .3, gy + 1.35, w, h, w / 2); c.fillStyle = '#F27A12'; c.fill(); c.restore();
    text(c, 'Fn', x, y + r * .16 + (bright ? .8 : -.8), r * .65, bright ? 'rgba(255,255,255,.85)' : 'rgba(0,0,0,.9)', 'center'); text(c, 'Fn', x, y + r * .16, r * .65, b.ink, 'center');
  }

  function groove(c, t, x, y, x2, y2) {
    var v = x === x2; c.lineWidth = 1; c.lineCap = 'butt';
    c.strokeStyle = rgba(t.metal.edgeDark, .75); c.beginPath(); c.moveTo(x, y); c.lineTo(x2, y2); c.stroke();
    c.strokeStyle = rgba(t.metal.edgeLight, .55); c.beginPath(); c.moveTo(x + (v ? 1 : 0), y + (v ? 0 : 1)); c.lineTo(x2 + (v ? 1 : 0), y2 + (v ? 0 : 1)); c.stroke();
  }

  function shutter(c, t, x, y, r) {
    var s = t.shutter, mid = mix(s.crownLight, s.crownDark, .5), n = s.knurls, i, a, g;
    disc(c, x, y + r * .07, r * 1.13, stops(c.createRadialGradient(x, y + r * .07, 0, x, y + r * .07, r * 1.13), [[.74, 'rgba(0,0,0,.85)'], [1, 'rgba(0,0,0,0)']]));
    disc(c, x, y, r, stops(c.createConicGradient(0, x, y), [[0, mid], [.1, s.crownDark], [.25, mid], [.36, s.crownLight], [.5, mid], [.62, s.crownLight], [.75, s.crownLight], [.84, mid], [.92, s.crownLight], [1, mid]]));
    function rays(from, to, shift, color, width) {
      c.beginPath(); for (i = 0; i < n; i++) { a = 2 * PI * i / n + shift; c.moveTo(x + r * from * Math.cos(a), y + r * from * Math.sin(a)); c.lineTo(x + r * to * Math.cos(a), y + r * to * Math.sin(a)); }
      c.strokeStyle = color; c.lineWidth = 2 * PI * r / n * width; c.lineCap = 'butt'; c.stroke();
    }
    rays(.885, 1, 0, 'rgba(0,0,0,.62)', .42); rays(.89, .985, PI / n * .9, 'rgba(255,255,255,.38)', .26);
    disc(c, x, y, r * .885, vert(c, y - r * .88, y + r * .88, [[0, s.crownDark], [.5, mid], [1, s.crownLight]])); disc(c, x, y, r * .855, vert(c, y - r * .84, y + r * .84, [[0, s.crownLight], [.5, mid], [1, s.crownDark]]));
    disc(c, x, y, r * .81, vert(c, y - r * .8, y + r * .8, [[0, '#000000'], [1, '#1a0a0a']]));
    var b = r * .775; g = c.createRadialGradient(x - b * .12, y - b * .22, 0, x - b * .12, y - b * .22, b * 1.24);
    disc(c, x, y, b, stops(g, [[0, mix(s.lacquer, s.highlight, .16)], [.5, s.lacquer], [.86, mix(s.lacquer, s.lacquerDark, .55)], [1, s.lacquerDark]]));
    // Reflet en croissant.
    c.save(); c.beginPath(); c.arc(x, y, b * .94, 0, 2 * PI); c.clip(); c.beginPath(); c.rect(x - b, y - b, 2 * b, 2 * b); c.arc(x, y + b * .42, b * 1.16, 0, 2 * PI, true);
    c.fillStyle = vert(c, y - b * .94, y - b * .5, [[0, 'rgba(255,255,255,.5)'], [1, 'rgba(255,255,255,.03)']]); c.fill('evenodd'); c.restore();
  }

  function dial(c, t, x, y, r) {
    var b = t.button, tall = r * .2, n = 24, k, a, low = mix(b.bottom, '#000000', .5), high = mix(b.bottom, '#000000', .18), u = mix(b.top, b.bottom, .5), v = mix(b.bottom, '#000000', .08); y -= tall / 2;
    disc(c, x, y + tall * 1.5, r * 1.14, stops(c.createRadialGradient(x, y + tall * 1.5, 0, x, y + tall * 1.5, r * 1.14), [[.74, 'rgba(0,0,0,.75)'], [1, 'rgba(0,0,0,0)']]));
    var side = stops(c.createLinearGradient(x - r, 0, x + r, 0), [[0, low], [.3, high], [.46, mix(high, '#FFFFFF', .22)], [.66, high], [1, low]]);
    disc(c, x, y + tall, r * .992, side); c.fillRect(x - r * .992, y, r * 1.984, tall);
    for (k = 0; k <= n; k++) { a = 2 * PI * k / n; if (Math.sin(a) <= .06) continue; c.beginPath(); c.moveTo(x + r * .985 * Math.cos(a), y + r * .985 * Math.sin(a)); c.lineTo(x + r * .985 * Math.cos(a), y + r * .985 * Math.sin(a) + tall); c.strokeStyle = 'rgba(0,0,0,.38)'; c.lineWidth = .4 + .5 * Math.sin(a); c.stroke(); }
    c.beginPath(); for (k = 0; k < n * 12; k++) { a = 2 * PI * k / (n * 12); var q = r * (1 - Math.pow(Math.max(0, Math.cos(a * n)), 7) * .017); c.lineTo(x + q * Math.cos(a), y + q * Math.sin(a)); } c.closePath();
    c.fillStyle = stops(c.createConicGradient(0, x, y), [u, v, u, b.top, u, v, u, b.top, u].map(function (h, i) { return [i / 8, h]; })); c.fill();
    c.strokeStyle = vert(c, y - r, y + r, [[0, mix(b.top, '#FFFFFF', .4)], [1, b.rim]]); c.lineWidth = .8; c.stroke();
    [[.9, 'rgba(0,0,0,.16)', .9], [.87, 'rgba(255,255,255,.35)', .7]].concat([1, 2, 3, 4, 5, 6].map(function (i) { return [.123 * i, 'rgba(0,0,0,.045)', .7]; })).forEach(function (l) { c.beginPath(); c.arc(x, y, r * l[0], 0, 2 * PI); c.strokeStyle = l[1]; c.lineWidth = l[2]; c.stroke(); });
    icon(c, ICON.turn, x, y, 32, b.ink); icon(c, ICON.arrows, x, y, 32, b.ink, true);
  }

  function modes(c, t, x, y) {
    var b = t.button; round(c, x, y, 68, 28, 14); c.fillStyle = vert(c, y, y + 28, [[0, '#080808'], [1, '#232324']]); c.fill();
    round(c, x + .5, y + .5, 67, 27, 14); c.strokeStyle = vert(c, y, y + 28, [[0, 'rgba(0,0,0,.8)'], [1, 'rgba(255,255,255,.4)']]); c.lineWidth = 1; c.stroke();
    round(c, x + 2, y + 2, 32, 24, 12); c.fillStyle = vert(c, y, y + 28, [[0, mix(b.top, '#FFFFFF', .25)], [.5, b.top], [1, b.bottom]]); c.fill();
    icon(c, ICON.video, x + 18, y + 14, 18, b.ink); icon(c, ICON.photo, x + 50, y + 14, 18, 'rgba(241,239,234,.62)');
  }

  /** Trace le boîtier dans le repère courant, 360 × 520. */
  function paint(c, b) {
    var t = Boitier.theme(b), top = 218, i, x;
    c.save(); round(c, 0, 0, W, H, 26); c.clip();
    scene(c, W, top + 20);
    c.lineWidth = 2.4; c.strokeStyle = '#fff'; c.lineCap = 'butt'; c.beginPath();
    [[-1, -1], [1, -1], [1, 1], [-1, 1]].forEach(function (q) { var cx = 180 + 42 * q[0], cy = 112 + 40 * q[1]; c.moveTo(cx - 14 * q[0], cy); c.lineTo(cx, cy); c.lineTo(cx, cy - 14 * q[1]); }); c.stroke();
    leather(c, t, top + 90, H - top - 90, top + 128);
    plate(c, t, 0, top, W, 116, 14);
    fn(c, t, 36, top + 31, 23); groove(c, t, 73, top + 15, 73, top + 46); groove(c, t, 293, top + 15, 293, top + 46); groove(c, t, 1, top + 62, W - 1, top + 62);
    icon(c, ICON.film, 124, top + 31, 29, t.engraving);
    var name = b.n.toUpperCase(), size = 17; c.font = '600 17px Barlow, system-ui, sans-serif'; while (size > 9 && c.measureText(name).width + name.length > 128) c.font = '600 ' + (--size) + 'px Barlow, system-ui, sans-serif';
    text(c, name, 147, top + 25, size, t.engraving, 'left', .8); text(c, 'CLASSIC 35', 147, top + 41, 11.5, t.engravingMuted, 'left', .8);
    icon(c, ICON.gear, 325, top + 31, 29, t.engraving);
    for (i = -20; i <= 20; i++) { x = 180 + i * 6.55; c.fillStyle = t.engraving; var h = i % 10 === 0 ? 18 : i % 5 === 0 ? 10 : 6; c.fillRect(x - .5, top + 105 - h, i % 10 ? 1 : 1.4, h); if (i % 10 === 0) text(c, (i > 0 ? '+' : i < 0 ? '−' : '') + Math.abs(i / 10), x, top + 76, 14, t.engraving, 'center'); }
    c.beginPath(); c.moveTo(180, top + 101); c.lineTo(186, top + 113); c.lineTo(174, top + 113); c.closePath(); c.fillStyle = t.accent; c.fill(); c.strokeStyle = 'rgba(0,0,0,.35)'; c.lineWidth = .7; c.stroke();
    var y = 434;
    c.save(); round(c, 30, y - 53, 62, 62, 8); c.shadowColor = 'rgba(0,0,0,.6)'; c.shadowBlur = 8; c.fillStyle = vert(c, y - 53, y + 9, [[0, '#ffffff'], [1, mix(t.metal.base, '#FFFFFF', .3)]]); c.fill(); c.restore();
    c.save(); round(c, 32.5, y - 50.5, 57, 57, 6); c.clip(); c.translate(32.5, y - 50.5); c.scale(57 / 220, 57 / 220); scene(c, 220, 220); c.restore();
    modes(c, t, 27, y + 22); shutter(c, t, 180, y, 56); dial(c, t, 298, y, 33);
    c.restore();
  }

  function draw(canvas, b) {
    var k = Math.min(3, Math.max(2, root.devicePixelRatio || 1)); canvas.width = W * k; canvas.height = H * k;
    var c = canvas.getContext('2d'); c.scale(k, k); paint(c, b);
  }
  /** Pastille d'un modèle : métal, cuir, déclencheur. */
  function swatch(canvas, b) {
    canvas.width = 224; canvas.height = 104; var c = canvas.getContext('2d'), t = Boitier.theme(b); c.scale(2, 2);
    plate(c, t, 0, 0, 112, 23, 0); c.save(); c.beginPath(); c.rect(0, 21, 112, 31); c.clip(); leather(c, t, 21, 31, 27); c.restore(); shutter(c, t, 56, 28, 17);
  }
  function link(b) { return SITE + '/b/#' + Boitier.encode(b); }
  function code(b) { var q = qrcode(0, 'M'); q.addData(link(b)); q.make(); return q; }
  /** Marge de quatre modules et pas entier : le code se lit aussi sur un écran. */
  function qr(c, b, x, y, size) {
    var q = code(b), n = q.getModuleCount(), s = Math.floor(size / (n + 8)), o = Math.floor((size - s * n) / 2);
    c.fillStyle = '#fff'; c.fillRect(x, y, size, size); c.fillStyle = '#000';
    for (var i = 0; i < n; i++) for (var j = 0; j < n; j++) if (q.isDark(i, j)) c.fillRect(x + o + j * s, y + o + i * s, s, s);
  }
  /** Image à partager : le boîtier, son nom et son code. */
  function card(b, words) {
    var k = document.createElement('canvas'); k.width = 1080; k.height = 1500; var c = k.getContext('2d');
    c.fillStyle = '#14110e'; c.fillRect(0, 0, 1080, 1500); c.save(); c.translate(225, 70); c.scale(1.75, 1.75); paint(c, b); c.restore();
    qr(c, b, 70, 1050, 380);
    c.font = '600 64px Barlow, system-ui, sans-serif'; var s = 64; while (s > 28 && c.measureText(b.n).width > 530) c.font = '600 ' + (--s) + 'px Barlow, system-ui, sans-serif';
    text(c, b.n, 490, 1130, s, '#f7f2ea'); words.forEach(function (l, i) { text(c, l, 490, 1210 + i * 48, 34, '#cdb8a4'); }); text(c, SITE.replace('https://', ''), 490, 1390, 30, '#e8740c', 'left', 1);
    return k;
  }
  function open(b) { var q = Boitier.encode(b); return /Android/i.test(navigator.userAgent) ? 'intent://body?' + q + '#Intent;scheme=iroluma;end' : 'iroluma://body?' + q; }
  root.Appareil = { ready: ready, draw: draw, swatch: swatch, qr: qr, card: card, link: link, open: open };
})(this);
