/* Accueil : textes dans les six langues, choix d'une pellicule, comparaison avec l'original, versions à télécharger. */
(function () {
  var $ = function (id) { return document.getElementById(id); };
  var T = {
    fr: { nav1: 'Pellicules', nav2: 'L\'appareil', titre: 'IROLUMA — caméra argentique pour Android', devise: 'La couleur des souvenirs', intro: 'IROLUMA transforme votre téléphone Android en caméra argentique. Vous choisissez une pellicule, vous cadrez, et la vidéo ou la photo garde exactement ce que montre le viseur.', telecharger: 'Télécharger pour Android', essayer: 'Voir les pellicules',
      p_titre: 'Une scène, 27 pellicules', p_texte: 'Touchez une cartouche, puis glissez sur l\'image pour la comparer à l\'original. Ce sont les vrais effets de l\'application.', p_comparer: 'Comparer avec l\'original', gratuit: 'Gratuite', scene: 'La même scène avec la pellicule {n}', 
      a_titre: 'Ce que vous voyez est ce que vous gardez', a_texte: 'Le même moteur dessine le viseur, la photo, la vidéo et l\'export : grain, halos, poussières, défauts de bande. Vous pouvez aussi garder l\'original et choisir la pellicule plus tard.',
      b_titre: 'Huit boîtiers, et le vôtre', b_texte: 'Cuir orange, vert ou bleu nuit, métal brossé, laiton. Composez aussi votre propre boîtier ici, puis filmez son QR Code pour l\'installer.', b_lien: 'Créer mon boîtier',
      c_titre: 'Une date, un mot, une bordure', c_texte: 'Placez au doigt la date, l\'heure, un compteur ou vos propres textes. Bordure perforée, Super 8 ou papier. Préparez un modèle ici et partagez-le par QR Code.', c_lien: 'Créer une incrustation',
      d_titre: 'Vos recettes se partagent', d_texte: 'Réglez le grain, la lumière et l\'objectif, donnez un nom au résultat. Un QR Code suffit pour que vos amis filment avec la même image.',
      n1: 'pellicules', n2: 'objectifs', n3: 'boîtiers', n4: 'langues', prive: 'Ni compte, ni publicité, ni télémétrie. Vos images restent sur votre téléphone.',
      u_titre: 'Ouvrir Premium en invitant des amis', u_texte: 'Toutes les pellicules, tous les boîtiers et tous les objectifs, et une signature que vous pouvez désactiver. Le parrainage ouvre Premium par paliers, et vos amis reçoivent aussi un cadeau.', u_lien: 'Voir comment ça marche',
      v_titre: 'Installer IROLUMA', attente: 'Chargement…', cle: 'Versions de test, à installer l\'une par-dessus l\'autre. Les quatre dernières sont conservées.', aucun: 'Aucune version pour le moment.', prendre: 'Télécharger', panne: 'Liste indisponible pour le moment.', toutes: 'Toutes les versions', source: 'Code source', note: 'Écrans de l\'application, avec une scène de démonstration dans le viseur.' },
    en: { nav1: 'Films', nav2: 'The camera', titre: 'IROLUMA — film camera app for Android', devise: 'The Color of Memory', intro: 'IROLUMA turns your Android phone into a film camera. Pick a film, frame your shot, and the video or photo keeps exactly what the viewfinder shows.', telecharger: 'Download for Android', essayer: 'See the films',
      p_titre: 'One scene, 27 films', p_texte: 'Tap a cartridge, then slide across the picture to compare it with the original. These are the app\'s real effects.', p_comparer: 'Compare with the original', gratuit: 'Free', scene: 'The same scene on {n}',
      a_titre: 'What you see is what you keep', a_texte: 'The same engine draws the viewfinder, the photo, the video and the export: grain, halos, dust, tape flaws. You can also keep the original and choose the film later.',
      b_titre: 'Eight bodies, plus your own', b_texte: 'Orange, green or midnight blue leather, brushed metal, brass. You can also design your own body here, then scan its QR Code to install it.', b_lien: 'Create my body',
      c_titre: 'A date, a word, a border', c_texte: 'Place the date, the time, a counter or your own words with a finger. Perforated, Super 8 or paper border. Prepare a template here and share it by QR Code.', c_lien: 'Create an overlay',
      d_titre: 'Recipes made to be shared', d_texte: 'Set the grain, the light and the lens, then name the result. One QR Code is all your friends need to film with the same look.',
      n1: 'films', n2: 'lenses', n3: 'bodies', n4: 'languages', prive: 'No account, no ads, no telemetry. Your pictures stay on your phone.',
      u_titre: 'Open Premium by inviting friends', u_texte: 'Every film, every body and every lens, and a signature you can turn off. Referrals open Premium milestone by milestone, and your friends get a gift too.', u_lien: 'See how it works',
      v_titre: 'Install IROLUMA', attente: 'Loading…', cle: 'Test versions: each one installs over the previous one. The last four are kept.', aucun: 'No version at the moment.', prendre: 'Download', panne: 'The list is not available at the moment.', toutes: 'All versions', source: 'Source code', note: 'Screens from the app, with a demonstration scene in the viewfinder.' },
    es: { nav1: 'Películas', nav2: 'La cámara', titre: 'IROLUMA — cámara analógica para Android', devise: 'El color de los recuerdos', intro: 'IROLUMA convierte tu teléfono Android en una cámara analógica. Eliges una película, encuadras, y el vídeo o la foto conserva exactamente lo que muestra el visor.', telecharger: 'Descargar para Android', essayer: 'Ver las películas',
      p_titre: 'Una escena, 27 películas', p_texte: 'Toca un cartucho y desliza sobre la imagen para compararla con el original. Son los efectos reales de la aplicación.', p_comparer: 'Comparar con el original', gratuit: 'Gratis', scene: 'La misma escena con {n}',
      a_titre: 'Lo que ves es lo que guardas', a_texte: 'El mismo motor dibuja el visor, la foto, el vídeo y la exportación: grano, halos, polvo, defectos de cinta. También puedes guardar el original y elegir la película más tarde.',
      b_titre: 'Ocho cuerpos, y el tuyo', b_texte: 'Cuero naranja, verde o azul noche, metal cepillado, latón. Diseña también tu propio cuerpo aquí y escanea su código QR para instalarlo.', b_lien: 'Crear mi cuerpo',
      c_titre: 'Una fecha, una palabra, un borde', c_texte: 'Coloca con el dedo la fecha, la hora, un contador o tus propios textos. Borde perforado, Super 8 o papel. Prepara un modelo aquí y compártelo con un código QR.', c_lien: 'Crear una sobreimpresión',
      d_titre: 'Recetas para compartir', d_texte: 'Ajusta el grano, la luz y el objetivo, y ponle nombre al resultado. Un código QR basta para que tus amigos graben con la misma imagen.',
      n1: 'películas', n2: 'objetivos', n3: 'cuerpos', n4: 'idiomas', prive: 'Sin cuenta, sin publicidad, sin telemetría. Tus imágenes se quedan en tu teléfono.',
      u_titre: 'Abre Premium invitando a tus amigos', u_texte: 'Todas las películas, los cuerpos y los objetivos, y una firma que puedes desactivar. Las invitaciones abren Premium por niveles, y tus amigos también reciben un regalo.', u_lien: 'Ver cómo funciona',
      v_titre: 'Instalar IROLUMA', attente: 'Cargando…', cle: 'Versiones de prueba: cada una se instala sobre la anterior. Se conservan las cuatro últimas.', aucun: 'No hay ninguna versión por ahora.', prendre: 'Descargar', panne: 'La lista no está disponible por ahora.', toutes: 'Todas las versiones', source: 'Código fuente', note: 'Pantallas de la aplicación, con una escena de demostración en el visor.' },
    it: { nav1: 'Pellicole', nav2: 'L\'apparecchio', titre: 'IROLUMA — fotocamera a pellicola per Android', devise: 'Il colore dei ricordi', intro: 'IROLUMA trasforma il tuo telefono Android in una fotocamera a pellicola. Scegli una pellicola, inquadri, e il video o la foto conserva esattamente ciò che mostra il mirino.', telecharger: 'Scarica per Android', essayer: 'Vedi le pellicole',
      p_titre: 'Una scena, 27 pellicole', p_texte: 'Tocca un rullino, poi scorri sull\'immagine per confrontarla con l\'originale. Sono i veri effetti dell\'app.', p_comparer: 'Confronta con l\'originale', gratuit: 'Gratis', scene: 'La stessa scena con {n}',
      a_titre: 'Quello che vedi è quello che conservi', a_texte: 'Lo stesso motore disegna il mirino, la foto, il video e l\'esportazione: grana, aloni, polvere, difetti del nastro. Puoi anche conservare l\'originale e scegliere la pellicola più tardi.',
      b_titre: 'Otto corpi macchina, più il tuo', b_texte: 'Pelle arancione, verde o blu notte, metallo spazzolato, ottone. Crea qui anche il tuo corpo macchina, poi inquadra il suo codice QR per installarlo.', b_lien: 'Crea il mio corpo macchina',
      c_titre: 'Una data, una parola, un bordo', c_texte: 'Posiziona con il dito la data, l\'ora, un contatore o i tuoi testi. Bordo perforato, Super 8 o carta. Prepara un modello qui e condividilo con un codice QR.', c_lien: 'Crea una sovrimpressione',
      d_titre: 'Ricette da condividere', d_texte: 'Regola la grana, la luce e l\'obiettivo, poi dai un nome al risultato. Basta un codice QR perché i tuoi amici riprendano con la stessa immagine.',
      n1: 'pellicole', n2: 'obiettivi', n3: 'corpi macchina', n4: 'lingue', prive: 'Nessun account, nessuna pubblicità, nessuna telemetria. Le tue immagini restano sul telefono.',
      u_titre: 'Apri Premium invitando gli amici', u_texte: 'Tutte le pellicole, i corpi macchina e gli obiettivi, e una firma che puoi disattivare. Gli inviti aprono Premium un traguardo alla volta, e anche i tuoi amici ricevono un regalo.', u_lien: 'Scopri come funziona',
      v_titre: 'Installa IROLUMA', attente: 'Caricamento…', cle: 'Versioni di prova: ognuna si installa sopra la precedente. Sono conservate le ultime quattro.', aucun: 'Nessuna versione al momento.', prendre: 'Scarica', panne: 'L\'elenco non è disponibile al momento.', toutes: 'Tutte le versioni', source: 'Codice sorgente', note: 'Schermate dell\'app, con una scena dimostrativa nel mirino.' },
    de: { nav1: 'Filme', nav2: 'Die Kamera', titre: 'IROLUMA — Filmkamera-App für Android', devise: 'Die Farbe der Erinnerung', intro: 'IROLUMA macht dein Android-Telefon zur Filmkamera. Du wählst einen Film, wählst den Ausschnitt, und Video oder Foto behalten genau das, was der Sucher zeigt.', telecharger: 'Für Android herunterladen', essayer: 'Filme ansehen',
      p_titre: 'Eine Szene, 27 Filme', p_texte: 'Tippe auf eine Patrone und wische über das Bild, um es mit dem Original zu vergleichen. Das sind die echten Effekte der App.', p_comparer: 'Mit dem Original vergleichen', gratuit: 'Kostenlos', scene: 'Dieselbe Szene auf {n}',
      a_titre: 'Was du siehst, behältst du', a_texte: 'Dieselbe Technik zeichnet Sucher, Foto, Video und Export: Korn, Lichthöfe, Staub, Bandfehler. Du kannst auch das Original behalten und den Film später wählen.',
      b_titre: 'Acht Gehäuse und dein eigenes', b_texte: 'Leder in Orange, Grün oder Nachtblau, gebürstetes Metall, Messing. Gestalte hier auch dein eigenes Gehäuse und scanne den QR-Code, um es zu installieren.', b_lien: 'Mein Gehäuse gestalten',
      c_titre: 'Ein Datum, ein Wort, ein Rand', c_texte: 'Platziere Datum, Uhrzeit, Zähler oder eigene Texte mit dem Finger. Perforierter Rand, Super 8 oder Papier. Bereite hier eine Vorlage vor und teile sie per QR-Code.', c_lien: 'Einblendung gestalten',
      d_titre: 'Rezepte zum Teilen', d_texte: 'Stelle Korn, Licht und Objektiv ein und gib dem Ergebnis einen Namen. Ein QR-Code genügt, damit deine Freunde mit demselben Look filmen.',
      n1: 'Filme', n2: 'Objektive', n3: 'Gehäuse', n4: 'Sprachen', prive: 'Kein Konto, keine Werbung, keine Telemetrie. Deine Bilder bleiben auf deinem Telefon.',
      u_titre: 'Premium öffnen, indem du Freunde einlädst', u_texte: 'Alle Filme, alle Gehäuse und alle Objektive, und eine Signatur, die du ausschalten kannst. Einladungen öffnen Premium Stufe für Stufe, und auch deine Freunde bekommen ein Geschenk.', u_lien: 'So funktioniert es',
      v_titre: 'IROLUMA installieren', attente: 'Wird geladen…', cle: 'Testversionen: Jede wird über die vorherige installiert. Die letzten vier bleiben erhalten.', aucun: 'Zurzeit keine Version vorhanden.', prendre: 'Herunterladen', panne: 'Die Liste ist zurzeit nicht verfügbar.', toutes: 'Alle Versionen', source: 'Quellcode', note: 'Bildschirme der App, mit einer Beispielszene im Sucher.' },
    ja: { nav1: 'フィルム', nav2: 'カメラ', titre: 'IROLUMA — Android用フィルムカメラアプリ', devise: '記憶の色', intro: 'IROLUMAは、お使いのAndroid端末をフィルムカメラに変えます。フィルムを選んで構図を決めれば、ファインダーに映るものがそのまま動画や写真に残ります。', telecharger: 'Android版をダウンロード', essayer: 'フィルムを見る',
      p_titre: 'ひとつの風景、27のフィルム', p_texte: 'カートリッジをタップし、画像の上をスライドすると元の画像と比べられます。アプリの実際の効果です。', p_comparer: '元の画像と比べる', gratuit: '無料', scene: '{n}で写した同じ風景',
      a_titre: '見たままが、残る', a_texte: 'ファインダー、写真、動画、書き出しを同じエンジンが描きます。粒子、ハレーション、ほこり、テープの乱れまで。元の映像を残して、後からフィルムを選ぶこともできます。',
      b_titre: '8つのボディ、そして自分だけの1台', b_texte: 'オレンジ、グリーン、ミッドナイトブルーの革、ヘアライン仕上げの金属、真鍮。ここで自分のボディを作り、QRコードを読み取って取り込めます。', b_lien: 'ボディを作る',
      c_titre: '日付、ことば、縁', c_texte: '日付、時刻、カウンター、好きな文字を指で配置できます。縁はパーフォレーション、スーパー8、紙から。ここでテンプレートを作り、QRコードで共有できます。', c_lien: '焼き込みを作る',
      d_titre: 'レシピを分け合う', d_texte: '粒子、光、レンズを調整して名前を付けましょう。QRコードひとつで、友だちも同じ画で撮影できます。',
      n1: 'フィルム', n2: 'レンズ', n3: 'ボディ', n4: '言語', prive: 'アカウントも広告もテレメトリもありません。画像は端末の中に残ります。',
      u_titre: '友だちを招待してプレミアムを使う', u_texte: 'すべてのフィルム、ボディ、レンズが使え、署名もオフにできます。招待の人数に応じて段階的にプレミアムが使え、友だちにもプレゼントがあります。', u_lien: 'しくみを見る',
      v_titre: 'IROLUMAをインストール', attente: '読み込み中…', cle: 'テスト版です。新しいものを上書きしてインストールできます。最新の4つを保存しています。', aucun: '現在公開中のバージョンはありません。', prendre: 'ダウンロード', panne: '現在、一覧を表示できません。', toutes: 'すべてのバージョン', source: 'ソースコード', note: 'アプリの画面です。ファインダーにはデモ用の風景を表示しています。' }
  };
  // « Original » n'est pas une pellicule : il sert ici de comparaison.
  FILMS = FILMS.filter(function (f) { return f.id !== 'original'; });
  var t = Langue.choisir(T); document.title = t.titre;
  document.querySelectorAll('[data-suite]').forEach(function (a) { a.href += Langue.suite(); });

  // ------------------------------------------------------------ Pellicules
  var vues = $('vues'), curseur = $('compare'), boutons = [], garde = {};
  function comparer(v) { curseur.value = v; vues.style.setProperty('--c', curseur.value + '%'); }
  function choisir(i) {
    var f = FILMS[i], src = '/assets/films/' + f.id + '.webp';
    boutons.forEach(function (b, k) { b.setAttribute('aria-pressed', k === i); });
    $('nom').textContent = f.n; $('acces').textContent = f.p ? 'Premium' : t.gratuit; $('desc').textContent = f.d[t.code] || f.d.en;
    // L'ancienne vue reste jusqu'à l'arrivée de la nouvelle : pas de trou noir.
    var im = garde[src] || (garde[src] = Object.assign(new Image(), { src: src }));
    choisir.derniere = src; (im.decode ? im.decode() : Promise.resolve()).catch(function () {}).then(function () { if (choisir.derniere === src) { $('vue').src = src; $('vue').alt = t.scene.replace('{n}', f.n); } });
  }
  FILMS.forEach(function (f, i) {
    var li = document.createElement('li'), b = document.createElement('button'), im = document.createElement('img');
    b.type = 'button'; b.title = f.n; b.setAttribute('aria-label', f.n); im.src = '/assets/cartouches/' + f.id + '.webp'; im.alt = ''; im.width = 176; im.height = 256; im.loading = 'lazy';
    b.onclick = function () { choisir(i); b.scrollIntoView({ block: 'nearest', inline: 'center', behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' }); }; b.append(im); li.append(b); $('rail').append(li); boutons.push(b);
  });
  choisir(0); comparer(38);
  curseur.oninput = function () { comparer(curseur.value); };
  function glisser(e) { var r = vues.getBoundingClientRect(); comparer(100 * (e.clientX - r.left) / r.width); }
  vues.onpointerdown = function (e) { if (e.button) return; e.preventDefault(); vues.setPointerCapture(e.pointerId); vues.onpointermove = glisser; glisser(e); };
  vues.onpointerup = vues.onpointercancel = function () { vues.onpointermove = null; };

  ['soleil-200', 'epoca-1930', 'jade-400', 'epoca-1960', 'mono-1600', 'epoca-1980', 'family-1975', 'sakura-100', 'epoca-1950', 'night-800', 'super-8', 'epoca-2000', 'photobooth', 'chrome-64'].forEach(function (id) { var im = document.createElement('img'); im.src = '/assets/films/' + id + '.webp'; im.alt = ''; im.width = 600; im.height = 450; im.loading = 'lazy'; $('film').append(im); });

  // ------------------------------------------------------------ Versions
  var liste = $('liste');
  function ligne(texte, lien, mot) { var li = document.createElement('li'), s = document.createElement('span'); s.textContent = texte; li.append(s); if (lien) { var a = document.createElement('a'); a.href = lien; a.textContent = mot; li.append(a); } return li; }
  fetch('/apk/index.json', { cache: 'no-store' }).then(function (r) { if (!r.ok) throw r.status; return r.json(); }).then(function (d) {
    var l = (d && d.items) || []; liste.textContent = ''; if (!l.length) liste.append(ligne(t.aucun));
    l.forEach(function (v) {
      var q = new Date(v.uploadedAt), li = ligne([v.size ? new Intl.NumberFormat(t.code, { style: 'unit', unit: 'megabyte', maximumFractionDigits: 1 }).format(v.size / 1048576) : '', isNaN(q) ? '' : q.toLocaleString(t.code, { dateStyle: 'long', timeStyle: 'short' })].filter(Boolean).join(' · '), '/apk/' + encodeURIComponent(v.file || ''), t.prendre), b = document.createElement('b');
      b.textContent = 'IROLUMA ' + (v.version || v.file || ''); li.firstChild.prepend(b); liste.append(li);
    });
  }).catch(function () { liste.textContent = ''; liste.append(ligne(t.panne, '/apk/', t.toutes)); });
})();
