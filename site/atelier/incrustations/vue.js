/* Aperçu d'une incrustation sur la scène de démonstration, QR Code et image à partager. Commun à l'atelier et à la page /o/. */
(function (root) {
  function image(src) { return new Promise(function (ok, no) { var i = new Image(); i.onload = function () { ok(i); }; i.onerror = no; i.src = src; }); }
  var scene, marque, ready = Promise.all([image('/assets/films/soleil-200.webp'), image('/assets/logo-nu.svg'), document.fonts ? document.fonts.load('600 40px Barlow') : 0]).then(function (r) { scene = r[0]; marque = r[1]; });
  function now() { var d = new Date(); return { year: d.getFullYear(), month: d.getMonth() + 1, day: d.getDate(), hour: d.getHours(), minute: d.getMinutes(), second: d.getSeconds() }; }
  /** Mêmes valeurs que l'aperçu de l'application : 1 min 12 s de prise, batterie à 80 %. */
  function state() { return { clock: now(), elapsed: 72, battery: 80, charging: false }; }
  function size(couche) { return couche ? { w: 4000 / 3, h: 1000 } : { w: 1000, h: 4000 / 3 }; }

  /** Trace l'image dans le repère courant ; [tenu] est le texte entouré, « tous » les entoure tous. */
  function paint(c, o, couche, tenu, equerres) {
    var z = size(couche), w = z.w, h = z.h, s = state(), k = Math.max(w / scene.naturalWidth, h / scene.naturalHeight), iw = scene.naturalWidth * k, ih = scene.naturalHeight * k;
    c.save(); c.beginPath(); c.rect(0, 0, w, h); c.clip();
    c.drawImage(scene, (w - iw) / 2, (h - ih) * .72, iw, ih);
    // Les textes se fondent ensemble, comme dans l'application ; la bordure reste pleine.
    var m = c.getTransform(), t = document.createElement('canvas'), x = t.getContext('2d'); t.width = c.canvas.width; t.height = c.canvas.height; x.setTransform(m);
    Osd.put(x, Osd.draw(o, s, w, h, true, true, true)); c.save(); c.setTransform(1, 0, 0, 1, 0, 0); c.globalAlpha = o.opacity; c.drawImage(t, 0, 0); c.restore();
    Osd.put(c, Osd.border(o.border, w, h));
    var i = Osd.insets(o.border, w, h), lw = 215, lh = lw * 214 / 1560; c.shadowColor = 'rgba(0,0,0,.6)'; c.shadowBlur = 6; c.drawImage(marque, w - 37 - i.right - lw, h - 37 - i.bottom - lh, lw, lh); c.shadowColor = 'transparent';
    if (equerres) Osd.blocks(o, s, w, h, true).forEach(function (b) {
      var g = 14, l = 26; c.strokeStyle = b.k === tenu ? '#f59a2c' : 'rgba(255,255,255,.8)'; c.lineWidth = b.k === tenu ? 5 : 3; c.beginPath();
      [[b.x - g, b.y - g, 1, 1], [b.x + b.w + g, b.y - g, -1, 1], [b.x - g, b.y + b.h + g, 1, -1], [b.x + b.w + g, b.y + b.h + g, -1, -1]].forEach(function (p) { c.moveTo(p[0] + l * p[2], p[1]); c.lineTo(p[0], p[1]); c.lineTo(p[0], p[1] + l * p[3]); }); c.stroke();
    });
    c.restore();
  }
  function draw(canvas, o, couche, tenu, equerres, large) {
    var z = size(couche), k = (large || 760) / z.w; canvas.width = Math.round(z.w * k); canvas.height = Math.round(z.h * k);
    var c = canvas.getContext('2d'); c.setTransform(k, 0, 0, k, 0, 0); paint(c, o, couche, tenu, equerres);
  }
  function qr(c, o, x, y, cote) {
    var q = qrcode(0, 'M'); q.addData(Osd.link(o)); q.make(); var n = q.getModuleCount(), s = Math.floor(cote / (n + 8)), m = Math.floor((cote - s * n) / 2);
    c.fillStyle = '#fff'; c.fillRect(x, y, cote, cote); c.fillStyle = '#000';
    for (var i = 0; i < n; i++) for (var j = 0; j < n; j++) if (q.isDark(i, j)) c.fillRect(x + m + j * s, y + m + i * s, s, s);
  }
  /** Image à partager : l'aperçu, son nom et son code. */
  function card(o, couche, words) {
    var k = document.createElement('canvas'), z = size(couche), e = couche ? .72 : .69; k.width = 1080; var haut = Math.round(z.h * e); k.height = haut + 620; var c = k.getContext('2d');
    c.fillStyle = '#14110e'; c.fillRect(0, 0, k.width, k.height); c.setTransform(e, 0, 0, e, (1080 - z.w * e) / 2, 60); paint(c, o, couche); c.setTransform(1, 0, 0, 1, 0, 0);
    var y = haut + 120; qr(c, o, 60, y, 440); c.textBaseline = 'middle';
    function ecrire(t, dy, taille, encre) { do c.font = '600 ' + taille + 'px Barlow, system-ui, sans-serif'; while (c.measureText(t).width > 480 && --taille > 20); c.fillStyle = encre; c.fillText(t, 545, y + dy); }
    ecrire(o.name, 60, 62, '#f7f2ea'); words.forEach(function (l, i) { ecrire(l, 150 + i * 48, 34, '#cdb8a4'); }); ecrire(SITE.replace('https://', ''), 390, 30, '#e8740c');
    return k;
  }
  root.Vue = { ready: ready, now: now, state: state, size: size, draw: draw, qr: qr, card: card };
})(this);
