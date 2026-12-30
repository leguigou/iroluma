/* Atelier d'incrustations. Tout se passe dans le navigateur : le modèle est écrit dans le lien, après le #, que le serveur ne reçoit jamais. */
(function () {
  var ICI = {
    fr: { titre: 'Atelier d\'incrustations', intro: 'Composez la date, les textes et la bordure de vos images, puis visez le QR Code avec IROLUMA : le modèle s\'installe.', boitiers: 'Aller à l\'atelier de boîtiers', glisser: 'Faites glisser la date ou un texte. Au clavier : les flèches.', debout: 'Debout', couche: 'Couché', depart: 'Point de départ', nom: 'Nom', installer: 'Installer ce modèle', mode: 'Ouvrez IROLUMA, visez ce QR Code avec le viseur, puis touchez « Ouvrir ». Il faut la version {v} ou plus récente.', ouvrir: 'Ouvrir dans IROLUMA', image: 'Enregistrer l\'image', lien: 'Copier le lien', vie: 'Rien n\'est envoyé ni enregistré sur le site : le modèle tient entièrement dans le QR Code et dans le lien. La signature IROLUMA de l\'aperçu suit le réglage de votre application.', copie: 'Lien copié.', acopier: 'Copiez ce lien :', mien: 'Mon incrustation', texte: 'Texte', retirer: 'Retirer', autre: 'Autre couleur', vue: 'Aperçu de l\'incrustation', qr: 'QR Code du modèle', carte: ['Visez ce QR Code', 'avec IROLUMA', 'pour installer ce modèle'] },
    en: { titre: 'Overlay workshop', intro: 'Compose the date, the texts and the border of your pictures, then point IROLUMA at the QR Code to install the template.', boitiers: 'Go to the body workshop', glisser: 'Drag the date or a text. On a keyboard: use the arrows.', debout: 'Portrait', couche: 'Landscape', depart: 'Starting point', nom: 'Name', installer: 'Install this template', mode: 'Open IROLUMA, point the viewfinder at this QR Code, then tap “Open”. Version {v} or later is required.', ouvrir: 'Open in IROLUMA', image: 'Save the image', lien: 'Copy the link', vie: 'Nothing is sent to or stored on the site: the template is entirely contained in the QR Code and the link. The IROLUMA signature in the preview follows your app\'s setting.', copie: 'Link copied.', acopier: 'Copy this link:', mien: 'My overlay', texte: 'Text', retirer: 'Remove', autre: 'Other color', vue: 'Overlay preview', qr: 'QR Code of the template', carte: ['Scan this QR Code', 'with IROLUMA', 'to install this template'] },
    es: { titre: 'Taller de sobreimpresiones', intro: 'Compón la fecha, los textos y el borde de tus imágenes y apunta al código QR con IROLUMA: el modelo se instala.', boitiers: 'Ir al taller de cuerpos', glisser: 'Arrastra la fecha o un texto. Con el teclado: las flechas.', debout: 'Vertical', couche: 'Horizontal', depart: 'Punto de partida', nom: 'Nombre', installer: 'Instalar este modelo', mode: 'Abre IROLUMA, apunta a este código QR con el visor y toca «Abrir». Se necesita la versión {v} o posterior.', ouvrir: 'Abrir en IROLUMA', image: 'Guardar la imagen', lien: 'Copiar el enlace', vie: 'No se envía ni se guarda nada en el sitio: el modelo cabe entero en el código QR y en el enlace. La firma IROLUMA de la vista previa sigue el ajuste de tu aplicación.', copie: 'Enlace copiado.', acopier: 'Copia este enlace:', mien: 'Mi sobreimpresión', texte: 'Texto', retirer: 'Quitar', autre: 'Otro color', vue: 'Vista previa de la sobreimpresión', qr: 'Código QR del modelo', carte: ['Escanea este código QR', 'con IROLUMA', 'para instalar este modelo'] },
    it: { titre: 'Laboratorio di sovrimpressioni', intro: 'Componi la data, i testi e il bordo delle tue immagini, poi inquadra il codice QR con IROLUMA: il modello si installa.', boitiers: 'Vai al laboratorio dei corpi macchina', glisser: 'Trascina la data o un testo. Da tastiera: le frecce.', debout: 'Verticale', couche: 'Orizzontale', depart: 'Punto di partenza', nom: 'Nome', installer: 'Installa questo modello', mode: 'Apri IROLUMA, inquadra questo codice QR con il mirino, poi tocca «Apri». Serve la versione {v} o successiva.', ouvrir: 'Apri in IROLUMA', image: 'Salva l\'immagine', lien: 'Copia il link', vie: 'Nulla viene inviato o salvato sul sito: il modello è tutto nel codice QR e nel link. La firma IROLUMA dell\'anteprima segue l\'impostazione della tua app.', copie: 'Link copiato.', acopier: 'Copia questo link:', mien: 'La mia sovrimpressione', texte: 'Testo', retirer: 'Rimuovi', autre: 'Altro colore', vue: 'Anteprima della sovrimpressione', qr: 'Codice QR del modello', carte: ['Inquadra questo codice QR', 'con IROLUMA', 'per installare questo modello'] },
    de: { titre: 'Werkstatt für Einblendungen', intro: 'Gestalte Datum, Texte und Rand deiner Bilder und richte IROLUMA auf den QR-Code: Die Vorlage wird installiert.', boitiers: 'Zur Gehäuse-Werkstatt', glisser: 'Ziehe das Datum oder einen Text. Mit der Tastatur: Pfeiltasten.', debout: 'Hochformat', couche: 'Querformat', depart: 'Ausgangspunkt', nom: 'Name', installer: 'Diese Vorlage installieren', mode: 'Öffne IROLUMA, richte den Sucher auf diesen QR-Code und tippe auf „Öffnen“. Dafür ist Version {v} oder neuer nötig.', ouvrir: 'In IROLUMA öffnen', image: 'Bild speichern', lien: 'Link kopieren', vie: 'Es wird nichts an die Website gesendet oder dort gespeichert: Die Vorlage steckt vollständig im QR-Code und im Link. Die IROLUMA-Signatur der Vorschau folgt der Einstellung deiner App.', copie: 'Link kopiert.', acopier: 'Kopiere diesen Link:', mien: 'Meine Einblendung', texte: 'Text', retirer: 'Entfernen', autre: 'Andere Farbe', vue: 'Vorschau der Einblendung', qr: 'QR-Code der Vorlage', carte: ['Scanne diesen QR-Code', 'mit IROLUMA,', 'um die Vorlage zu installieren'] },
    ja: { titre: '焼き込みのアトリエ', intro: '日付、文字、縁を組み合わせ、IROLUMAでQRコードを読み取るとテンプレートが入ります。', boitiers: 'ボディのアトリエへ', glisser: '日付や文字をドラッグしてください。キーボードでは矢印キーで動かせます。', debout: '縦', couche: '横', depart: 'はじめの形', nom: '名前', installer: 'このテンプレートを入れる', mode: 'IROLUMAを開き、ファインダーでこのQRコードを写して「開く」をタップします。バージョン{v}以降が必要です。', ouvrir: 'IROLUMAで開く', image: '画像を保存', lien: 'リンクをコピー', vie: 'サイトには何も送信、保存されません。テンプレートはQRコードとリンクの中にすべて入っています。プレビューのIROLUMAの署名は、アプリの設定に従います。', copie: 'リンクをコピーしました。', acopier: 'このリンクをコピーしてください：', mien: '自分の焼き込み', texte: '文字', retirer: '削除', autre: '別の色', vue: '焼き込みのプレビュー', qr: 'テンプレートのQRコード', carte: ['IROLUMAで', 'このQRコードを読み取ると', 'テンプレートが入ります'] }
  };
  Object.keys(ICI).forEach(function (l) { ICI[l].mode = ICI[l].mode.replace('{v}', '55'); Object.assign(ICI[l], MOTS[l]); });
  var t = Langue.choisir(ICI), $ = function (id) { return document.getElementById(id); };
  document.title = t.titre + ' — IROLUMA'; $('boitiers').href += Langue.suite();

  function modele(name, v) { return Object.assign({ name: name, style: 'AUTO', date: false, time: false, counter: false, order: 'YMD', corner: 'AUTO', direction: 'AUTO', indicators: 'OFF', spot: null, color: 'AUTO', font: 'AUTO', tape: false, hue: 30, vivid: 80, opacity: 1, year: null, month: null, day: null, captions: [] }, v, { border: Object.assign({ kind: 'NONE', color: 'BLACK', width: .4 }, v.border) }); }
  function texte(s, x, y, taille) { return { text: s, spot: { x: x, y: y }, size: taille }; }
  var MODELES = [
    modele('Date back', { date: true, font: 'FILM' }),
    modele('Camcorder 88', { style: 'CAMCORDER', date: true, time: true, font: 'VHS', order: 'MDY', year: 1988, month: 5, day: 1, indicators: 'VIDEO' }),
    modele('Summer 87', { date: true, font: 'DIGITAL', year: 1987, month: 8, day: 15, order: 'DMY', spot: { x: .26, y: .93 }, captions: [texte('SUMMER 87', .5, .12, .75)] }),
    modele('Super 8', { captions: [texte('REEL 1', .2, .1, .3)], border: { kind: 'SUPER8', color: 'BLACK', width: .45 } }),
    modele('35 mm', { date: true, font: 'FILM', color: 'RED', border: { kind: 'PERFORATED', color: 'AMBER', width: .4 } }),
    modele('The End', { captions: [texte('THE END', .5, .5, 1)], border: { kind: 'GATE', color: 'BLACK', width: .5 } })
  ];
  function copie(o) { return JSON.parse(JSON.stringify(o)); }
  var o = Osd.decode(location.hash.slice(1)) || Object.assign(copie(MODELES[2]), { name: t.mien }), couche = false, tenu = -1, maj = [];

  // ---------------------------------------------------------------- Réglages
  function bouton(parent, cls, nom, act, on) { var e = document.createElement('button'); e.type = 'button'; e.className = cls; if (nom) { e.title = nom; e.setAttribute('aria-label', nom); } e.onclick = function () { act(); rendre(); }; maj.push(function () { e.setAttribute('aria-pressed', on()); }); parent.append(e); return e; }
  function titre(id, s) { if (!s) return; var e = document.createElement('span'); e.textContent = s; $(id).append(e); }
  function choix(id, nom, liste, lire, ecrire) { titre(id, nom); liste.forEach(function (c) { bouton($(id), 'choix', '', function () { ecrire(c[0]); }, function () { return lire() === c[0]; }).textContent = c[1]; }); }
  function champ(k) { return [function () { return o[k]; }, function (v) { o[k] = v; }]; }
  function liste(id, nom, k, l) { var f = champ(k); choix(id, nom, l, f[0], f[1]); }
  function bascule(k, nom) { bouton($('montrer'), 'choix', '', function () { o[k] = !o[k]; if (o[k]) tenu = -1; }, function () { return o[k]; }).textContent = nom; }
  function curseur(id, lire, ecrire) { $(id).oninput = function () { ecrire(+this.value / 100); rendre(); }; maj.push(function () { $(id).value = Math.round(lire() * 100); $(id).setAttribute('aria-valuetext', $(id).value + ' %'); }); }
  function teintes(id, nom, l, couleur, lire, ecrire) { titre(id, nom); l.forEach(function (c) { bouton($(id), 'teinte', c[1], function () { ecrire(c[0]); }, function () { return lire() === c[0]; }).style.background = couleur(c[0]); }); }

  choix('sens', '', [[false, t.debout], [true, t.couche]], function () { return couche; }, function (v) { couche = v; });
  bascule('date', t.d_date); bascule('time', t.d_time); bascule('counter', t.d_counter);
  choix('quand', t.d_when, [[false, t.d_when_auto], [true, t.d_when_custom]], function () { return o.year != null; }, function (v) { var n = Vue.now(); if (!v) o.year = o.month = o.day = null; else if (o.year == null) { o.year = n.year; o.month = n.month; o.day = n.day; } });
  maj.push(function () { $('jour').hidden = o.year == null; if (o.year != null && document.activeElement !== $('date')) $('date').value = o.year + '-' + ('0' + o.month).slice(-2) + '-' + ('0' + o.day).slice(-2); });
  $('date').onchange = $('date').oninput = function () { var p = this.value.split('-').map(Number); if (p.length === 3 && p[0] >= 1930 && p[0] <= 2035) { o.year = p[0]; o.month = p[1]; o.day = p[2]; rendre(); } };
  // Le caméscope VHS n'a que deux écritures : « MAY.01 1988 » ou « 01.MAY 1988 ».
  titre('ordre', t.d_order); ['YMD', 'DMY', 'MDY'].forEach(function (c) {
    var e = bouton($('ordre'), 'choix', '', function () { o.order = c; }, function () { return o.order === c || c === 'MDY' && o.order === 'YMD' && Osd.lettering(o) === 'CAMCORDER'; });
    maj.push(function () { e.hidden = c === 'YMD' && Osd.lettering(o) === 'CAMCORDER'; e.textContent = Osd.stampLines(Object.assign({}, o, { date: true, time: false, counter: false, order: c }), Vue.now()).pop(); });
  });
  liste('font', t.d_font, 'font', [['AUTO', t.d_by_camera], ['VHS', t.d_font_vhs], ['DIGITAL', t.d_font_digital], ['FILM', t.d_font_film]]);
  teintes('color', t.d_color, [['AUTO', t.d_color_auto], ['WHITE', t.d_white], ['ORANGE', t.d_orange], ['RED', t.d_red], ['YELLOW', t.d_yellow], ['GREEN', t.d_green]], function (c) { return c === 'AUTO' ? 'linear-gradient(135deg, #ff9a3c 50%, #f6f4ee 50%)' : Osd.css(Osd.ink(Object.assign({}, o, { color: c }), 'ORANGE')); }, champ('color')[0], champ('color')[1]);
  (function () {
    var l = document.createElement('label'), i = document.createElement('input'); l.className = 'libre'; i.type = 'color'; l.append(i, t.autre); $('color').append(l);
    // L'application garde une teinte et une saturation, en pleine lumière : la couleur choisie est ramenée à la plus proche.
    i.oninput = function () { var r = parseInt(i.value.substr(1, 2), 16), g = parseInt(i.value.substr(3, 2), 16), b = parseInt(i.value.substr(5, 2), 16), h = Math.max(r, g, b), d = h - Math.min(r, g, b); o.color = 'CUSTOM'; o.vivid = h ? Math.round(100 * d / h) : 0; if (d) o.hue = (Math.round(60 * (h === r ? (g - b) / d + 6 : h === g ? (b - r) / d + 2 : (r - g) / d + 4) / 5) * 5) % 360; rendre(); };
    maj.push(function () { l.classList.toggle('pris', o.color === 'CUSTOM'); if (document.activeElement !== i) i.value = '#' + (Osd.ink(Object.assign({}, o, { color: o.color === 'AUTO' ? 'ORANGE' : o.color }), 'ORANGE') & 0xFFFFFF).toString(16).padStart(6, '0'); });
  })();
  curseur('opacity', champ('opacity')[0], champ('opacity')[1]);
  // Le coin en bas à droite n'est pas proposé : il est à la signature tant qu'elle est là.
  choix('corner', t.d_corner, [['AUTO', t.d_by_camera], ['BOTTOM_LEFT', t.d_bl], ['TOP_RIGHT', t.d_tr], ['TOP_LEFT', t.d_tl]], function () { return o.spot ? '' : o.corner; }, function (v) { o.corner = v; o.spot = null; });
  liste('direction', t.d_direction, 'direction', [['AUTO', t.d_by_camera], ['HORIZONTAL', t.d_horizontal], ['VERTICAL', t.d_vertical]]);
  choix('kind', '', [['NONE', t.d_none], ['PERFORATED', t.d_border_perf], ['SUPER8', t.d_border_s8], ['GATE', t.d_border_gate], ['PAPER', t.d_border_paper]], function () { return o.border.kind; }, function (v) { o.border.kind = v; });
  teintes('bcolor', t.d_color, [['BLACK', t.d_black], ['AMBER', t.d_amber], ['WHITE', t.d_white], ['CREAM', t.d_cream]], function (c) { return Osd.css(Osd.border({ kind: 'PAPER', color: c, width: 1 }, 1000, 1000)[0].color); }, function () { return o.border.color; }, function (v) { o.border.color = v; });
  curseur('bwidth', function () { return o.border.width; }, function (v) { o.border.width = v; }); maj.push(function () { $('bord').hidden = o.border.kind === 'NONE'; });
  liste('indicators', '', 'indicators', [['OFF', t.d_none], ['VIEWFINDER', t.d_viewfinder], ['VIDEO', t.d_video]]);
  liste('style', t.d_style, 'style', [['AUTO', t.d_style_auto], ['CINE', t.d_style_cine], ['CAMCORDER', t.d_style_camcorder], ['MINIDV', t.d_style_minidv], ['DIGITAL', t.d_style_digital], ['SURVEILLANCE', t.d_style_surveillance]]);

  function textes() {
    $('textes').textContent = '';
    o.captions.forEach(function (c, k) {
      var r = document.createElement('div'), i = document.createElement('input'), s = document.createElement('input'), x = document.createElement('button'); r.className = 'rang texte';
      i.type = 'text'; i.maxLength = Osd.CAPTION_LENGTH; i.value = c.text; i.autocomplete = 'off'; i.setAttribute('aria-label', t.texte + ' ' + (k + 1)); i.onfocus = function () { tenu = k; rendre(); };
      i.oninput = function () { var v = Osd.writable(i.value); if (v !== i.value) { var p = i.selectionStart; i.value = v; i.setSelectionRange(p, p); } c.text = v; rendre(); };
      s.type = 'range'; s.min = 0; s.max = 100; s.step = 5; s.value = c.size * 100; s.setAttribute('aria-label', t.d_size); s.oninput = function () { tenu = k; c.size = s.value / 100; rendre(); };
      x.type = 'button'; x.className = 'choix'; x.textContent = t.retirer; x.onclick = function () { o.captions.splice(k, 1); tenu = -1; textes(); rendre(); };
      r.append(i, s, x); $('textes').append(r);
    });
    $('ajouter').hidden = o.captions.length >= Osd.MAX_CAPTIONS;
  }
  $('ajouter').onclick = function () { o.captions.push(texte('', .5, .12 + .1 * o.captions.length, .4)); textes(); $('textes').lastChild.firstChild.focus(); };
  function prendre(n) { o = n; tenu = -1; textes(); $('nom').value = o.name; rendre(); }
  $('nom').value = o.name; $('nom').oninput = function () { o.name = this.value; rendre(); };

  // ---------------------------------------------------------------- Au doigt, à la souris, aux flèches
  var vue = $('vue'), prise = null;
  function ou(e) { var r = vue.getBoundingClientRect(), z = Vue.size(couche); return { x: (e.clientX - r.left) * z.w / r.width, y: (e.clientY - r.top) * z.h / r.height }; }
  function blocs() { var z = Vue.size(couche); return Osd.blocks(o, Vue.state(), z.w, z.h, true); }
  function dedans() { var z = Vue.size(couche), i = Osd.insets(o.border, z.w, z.h); return { w: z.w - i.left - i.right, h: z.h - i.top - i.bottom }; }
  function poser(k, p) { p = { x: Math.min(1, Math.max(0, p.x)), y: Math.min(1, Math.max(0, p.y)) }; if (k < 0) o.spot = p; else o.captions[k].spot = p; rendre(); }
  vue.onpointerdown = function (e) {
    var p = ou(e), pres = null, d = Infinity; if (e.button) return;
    blocs().forEach(function (b) { var dx = Math.max(b.x - p.x, 0, p.x - b.x - b.w), dy = Math.max(b.y - p.y, 0, p.y - b.y - b.h), v = dx * dx + dy * dy; if (v < d) { d = v; pres = b; } });
    if (!pres) return; e.preventDefault(); vue.focus({ preventScroll: true }); vue.setPointerCapture(e.pointerId); tenu = pres.k; prise = { p: p, spot: pres.spot }; rendre();
  };
  vue.onpointermove = function (e) {
    if (!prise) return; var p = ou(e), z = dedans(), x = prise.spot.x + (p.x - prise.p.x) / z.w, y = prise.spot.y + (p.y - prise.p.y) / z.h;
    // Un cran au milieu, pour centrer sans viser.
    poser(tenu, { x: Math.abs(x - .5) < .02 ? .5 : x, y: Math.abs(y - .5) < .02 ? .5 : y });
  };
  vue.onpointerup = vue.onpointercancel = function () { if (!prise) return; prise = null; var b = blocs().find(function (b) { return b.k === tenu; }); if (b) poser(tenu, b.spot); };
  vue.onkeydown = function (e) {
    var d = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key], b = blocs(), c = b.find(function (x) { return x.k === tenu; }) || b[0]; if (!d || !c) return;
    e.preventDefault(); tenu = c.k; var n = e.shiftKey ? .05 : .01; poser(tenu, { x: c.spot.x + d[0] * n, y: c.spot.y + d[1] * n });
  };

  // ---------------------------------------------------------------- Aperçu et remise
  /** Le code écrit, relu : ce qui est montré est exactement ce qui sera installé. */
  function propre() { return Osd.decode(Osd.encode(o)); }
  function dire(s) { $('etat').textContent = s; }
  var prevu = 0;
  function rendre() { if (!prevu) prevu = requestAnimationFrame(function () {
    prevu = 0; var p = propre(); maj.forEach(function (f) { f(); }); dire('');
    Vue.draw(vue, p, couche, tenu, true); vue.classList.toggle('couche', couche);
    var c = $('qr').getContext('2d'); c.fillStyle = '#fff'; c.fillRect(0, 0, 600, 600); Vue.qr(c, p, 0, 0, 600); $('qr').setAttribute('aria-label', t.qr + ' ' + p.name); vue.setAttribute('aria-label', t.vue + ' ' + p.name);
    $('ouvrir').href = Osd.open(p); if (!prise) history.replaceState(null, '', '#' + Osd.encode(p));
  }); }
  $('lien').onclick = function () { var l = Osd.link(propre()); (navigator.clipboard ? navigator.clipboard.writeText(l) : Promise.reject()).then(function () { dire(t.copie); }, function () { dire(t.acopier + ' ' + l); }); };
  $('image').onclick = function () { var p = propre(); Vue.card(p, couche, t.carte).toBlob(function (f) { var a = document.createElement('a'); a.href = URL.createObjectURL(f); a.download = 'IROLUMA ' + p.name.replace(/[\\/:*?"<>|]/g, '-') + '.png'; document.body.append(a); a.click(); a.remove(); setTimeout(function () { URL.revokeObjectURL(a.href); }, 9000); }, 'image/png'); };
  addEventListener('hashchange', function () { var n = Osd.decode(location.hash.slice(1)); if (n) prendre(n); });
  // L'heure affichée avance avec la vraie.
  setInterval(function () { if (!document.hidden && (o.time || o.date) && !prise) rendre(); }, 30000);
  Vue.ready.then(function () {
    MODELES.forEach(function (m) {
      var e = bouton($('modeles'), '', '', function () { prendre(Object.assign(copie(m), { name: o.name })); }, function () { return Osd.encode(Object.assign({}, m, { name: 'x' })) === Osd.encode(Object.assign({}, o, { name: 'x' })); });
      var c = document.createElement('canvas'), s = document.createElement('span'); s.textContent = m.name; e.append(c, s); Vue.draw(c, m, false, null, false, 300);
    });
    textes(); $('etabli').hidden = false; rendre();
  });
})();
