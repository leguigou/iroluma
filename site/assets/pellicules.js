/* Éditeur des pellicules du moment. Le serveur contrôle tout ce qui est envoyé (server/films.py) ;
   l'application ne reçoit que des images finies : les textes sont peints ici, une fois par langue. */
(() => {
  "use strict";
  const D = JSON.parse(document.getElementById("data").textContent);
  const L = Object.keys(D.languages);
  const FONTS = {
    "Yellowtail": ["Yellowtail", "Pinceau"], "Playfair": ["italic 700 #px 'Playfair Display'", "Élégante"], "Creepster": ["Creepster", "Frissons"],
    "Lilita": ["'Lilita One'", "Ronde"], "Barlow": ["600 #px Barlow", "Simple"],
  };
  const today = new Date(), iso = d => new Date(d - d.getTimezoneOffset() * 6e4).toISOString().slice(0, 10);
  const blank = () => ({
    from: iso(today), until: iso(new Date(+today + 30 * 864e5)), showEnd: true, countdown: 3, badge: true, names: {}, speed: "", descriptions: {}, premium: false, dated: false,
    display: "CINE", sound: "REFLEX", frame: "", look: {}, base: "",
    cartridge: { base: "#8E1B1B", ink: "#F5E6C8", stripes: [], kind: "FILM", label: false, size: { w: 512, h: 512 }, images: {}, art: {}, texts: [] }, cards: [],
  });
  const doc = D.doc || blank();
  let id = D.id, state = D.state, lang = "en", dirty = false;
  const app = document.getElementById("app");

  // --- Petits outils
  const el = (tag, props, ...kids) => {
    const e = document.createElement(tag);
    for (const [k, v] of Object.entries(props || {})) {
      if (k.startsWith("on")) e.addEventListener(k.slice(2), v);
      else if (k in e && k !== "list") e[k] = v; else e.setAttribute(k, v);
    }
    e.append(...kids.filter(k => k != null && k !== false));
    return e;
  };
  const changed = () => { dirty = true; };
  const field = (label, input) => el("label", { className: "f" }, el("span", {}, label), input);
  const text = (label, get, set, more) => field(label, el("input", { className: "text", type: "text", value: get() ?? "", oninput: e => { set(e.target.value); changed(); }, ...more }));
  const pick = (label, options, value, set) => field(label, el("select", { className: "text", onchange: e => { set(e.target.value); changed(); } },
    ...Object.entries(options).map(([k, v]) => el("option", { value: k, selected: k === value }, v))));
  const check = (label, value, set) => el("label", { className: "check" }, el("input", { type: "checkbox", checked: value, onchange: e => { set(e.target.checked); changed(); } }), label);
  const colour = (label, value, set) => field(label, el("input", { type: "color", value: value.toLowerCase(), oninput: e => { set(e.target.value.toUpperCase()); changed(); } }));
  const slide = (label, value, low, high, step, set) => {
    const show = v => String(+(+v).toFixed(3)).replace(".", ","), out = el("output", {}, show(value));
    return el("label", { className: "f s" }, el("span", {}, label, out), el("input", { type: "range", min: low, max: high, step, value, oninput: e => { out.textContent = show(e.target.value); set(+e.target.value); changed(); } }));
  };
  const button = (label, act, kind = "plate") => el("button", { type: "button", className: `key ${kind}`, onclick: act }, label);
  const message = el("p", { className: "msg", role: "alert" });
  const say = (what, good) => { message.textContent = what; message.className = good ? "msg ok" : "msg"; };
  const spoken = (what, target, size, area) => el("div", { className: "row" }, ...L.map(l => field(`${what}, ${D.languages[l].toLowerCase()}${l === "en" ? " (par défaut)" : ""}`,
    el(area ? "textarea" : "input", { className: "text", value: target[l] || "", maxLength: size, placeholder: l === "en" ? "" : "Vide : version anglaise",
      oninput: e => { target[l] = e.target.value; changed(); redraw(); } }))));

  const send = async (action, body, type) => {
    let r;
    try { r = await fetch(`${D.path}/${action}`, { method: "POST", body, headers: { "Content-Type": type } }); } catch { throw Error("Pas de connexion avec le serveur. Réessayez."); }
    const answer = await r.json().catch(() => ({}));
    if (!r.ok) throw Error(answer.error || `Le serveur a refusé (${r.status}).`);
    return answer;
  };
  const pictures = new Map();
  const picture = name => {
    if (!pictures.has(name)) pictures.set(name, new Promise((ok, no) => {
      const i = new Image(); i.onload = () => ok(i); i.onerror = () => { pictures.delete(name); no(Error("Une image ne se charge pas.")); }; i.src = `/apk/films/${name}`;
    }));
    return pictures.get(name);
  };

  // --- Peinture : une image et ses textes, dans une langue
  const fontOf = (name, size) => {
    const f = (FONTS[name] || FONTS.Barlow)[0];
    return (f.includes("#px") ? f.replace("#px", `${size}px`) : `${size}px ${f}`) + ", 'Yusei Magic', sans-serif";
  };
  const words = (t, l) => t.words[l] || t.words.en || "";
  const write = async (g, t, l) => {
    const said = words(t, l);
    if (!said) return;
    await document.fonts.load(fontOf(t.font, 40), said);
    g.save();
    g.translate(t.x, t.y); g.rotate(t.tilt * Math.PI / 180);
    g.fillStyle = t.colour; g.textAlign = "center"; g.textBaseline = "alphabetic";
    let size = t.h, m;
    // La taille s'ajuste seule : une traduction plus longue tient dans la même place.
    for (let i = 0; i < 3; i++) { g.font = fontOf(t.font, size); m = g.measureText(said); size *= Math.min(t.w / Math.max(1, m.width), t.h / Math.max(1, m.actualBoundingBoxAscent + m.actualBoundingBoxDescent)); }
    g.font = fontOf(t.font, size); m = g.measureText(said);
    const base = (m.actualBoundingBoxAscent - m.actualBoundingBoxDescent) / 2;
    if (Math.abs(t.arc) < .02) g.fillText(said, 0, base);
    else {
      const angle = t.arc * 2.2, r = m.width / angle; let at = -m.width / 2;
      for (const c of said) {
        const w = g.measureText(c).width, a = (at + w / 2) / r;
        g.save(); g.translate(Math.sin(a) * r, r - Math.cos(a) * r); g.rotate(a); g.fillText(c, 0, base); g.restore(); at += w;
      }
    }
    g.restore();
  };
  const paint = async (part, l, w, h) => {
    const c = el("canvas", { width: w, height: h }), g = c.getContext("2d");
    const name = part.images[l] || part.images.en;
    if (name) g.drawImage(await picture(name), 0, 0, w, h);
    for (const t of part.texts) await write(g, t, l);
    return c;
  };
  const upload = async canvas => {
    const make = (type, q) => new Promise(ok => canvas.toBlob(ok, type, q));
    let blob = await make("image/webp", .92);
    if (!blob || blob.type !== "image/webp") blob = await make("image/png");  // Safari n'écrit pas le WebP
    return (await send("image", blob, blob.type)).file;
  };
  /** Images finies d'une partie : une par langue qui a la sienne, l'anglaise toujours. */
  const finish = async (part, w, h) => {
    if (!part.images.en && !part.texts.length) { part.art = {}; return; }
    if (!part.images.en) throw Error("Ajoutez d'abord l'image anglaise.");
    if (!part.texts.length) { part.art = { ...part.images }; return; }
    const art = {};
    for (const l of L) if (l === "en" || part.images[l] || part.texts.some(t => t.words[l] && t.words[l] !== t.words.en)) art[l] = await upload(await paint(part, l, w, h));
    part.art = art;
  };

  // --- Emplacements : fenêtres transparentes de l'image
  const windows = img => {
    const k = Math.min(1, 420 / Math.max(img.naturalWidth, img.naturalHeight)), w = Math.round(img.naturalWidth * k), h = Math.round(img.naturalHeight * k);
    const c = el("canvas", { width: w, height: h }), g = c.getContext("2d"); g.drawImage(img, 0, 0, w, h);
    const a = g.getImageData(0, 0, w, h).data, seen = new Uint8Array(w * h), found = [];
    for (let s = 0; s < w * h; s++) {
      if (seen[s] || a[s * 4 + 3] > 60) continue;
      let x0 = w, y0 = h, x1 = 0, y1 = 0, n = 0; const todo = [s]; seen[s] = 1;
      while (todo.length) {
        const p = todo.pop(), x = p % w, y = (p - x) / w; n++;
        if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
        for (const [q, ok] of [[p - 1, x > 0], [p + 1, x < w - 1], [p - w, y > 0], [p + w, y < h - 1]]) if (ok && !seen[q] && a[q * 4 + 3] <= 60) { seen[q] = 1; todo.push(q); }
      }
      const edge = (x0 === 0 && y0 === 0) || (x1 === w - 1 && y1 === h - 1);  // le vide autour d'une carte détourée
      if (n > w * h * .008 && !edge) found.push({ x0, y0, x1, y1 });
    }
    // Un point de marge : le bord de la photo passe sous le dessin.
    const cells = found.map(f => { const x = Math.max(0, (f.x0 - 1) / k), y = Math.max(0, (f.y0 - 1) / k); return { x: Math.round(x), y: Math.round(y), w: Math.round(Math.min(img.naturalWidth - x, (f.x1 - f.x0 + 3) / k)), h: Math.round(Math.min(img.naturalHeight - y, (f.y1 - f.y0 + 3) / k)), r: 0 }; });
    return cells.sort((p, q) => Math.abs(p.y - q.y) < Math.min(p.h, q.h) / 2 ? p.x - q.x : p.y - q.y).slice(0, D.maxCells);
  };
  const RATIO = { R3_4: 3 / 4, R4_3: 4 / 3, R1_1: 1, R9_16: 9 / 16, R16_9: 16 / 9 };
  const nearest = cell => Object.keys(RATIO).sort((a, b) => Math.abs(Math.log(cell.w / cell.h / RATIO[a])) - Math.abs(Math.log(cell.w / cell.h / RATIO[b])))[0];

  // --- Aperçu
  let boards = [];
  let pending = 0;
  const redraw = () => { clearTimeout(pending); pending = setTimeout(() => boards.forEach(b => b.draw().catch(e => say(e.message))), 60); };
  const demo = (g, c, i) => {  // une fausse photo : ciel, soleil, collines
    g.save(); g.beginPath(); g.roundRect(c.x, c.y, c.w, c.h, c.r || 0); g.clip();
    const s = g.createLinearGradient(0, c.y, 0, c.y + c.h); s.addColorStop(0, "#7fa3b5"); s.addColorStop(1, "#e9c79a"); g.fillStyle = s; g.fillRect(c.x, c.y, c.w, c.h);
    g.fillStyle = "#d9482b"; g.beginPath(); g.arc(c.x + c.w * (.3 + .12 * (i % 4)), c.y + c.h * .42, Math.min(c.w, c.h) * .13, 0, 7); g.fill();
    g.fillStyle = "#4e6151"; g.beginPath(); g.ellipse(c.x + c.w * .25, c.y + c.h * 1.12, c.w * .6, c.h * .45, 0, 0, 7); g.fill(); g.fillStyle = "#34473c"; g.beginPath(); g.ellipse(c.x + c.w * .8, c.y + c.h * 1.15, c.w * .55, c.h * .4, 0, 0, 7); g.fill();
    g.restore();
  };
  const board = (part, size, cells, wide) => {
    const canvas = el("canvas", {}), root = el("div", { className: "board" }, canvas); let on = null;
    const lay = () => {
      const { w, h } = size();
      root.style.width = `min(100%, ${Math.round(Math.min(wide, 640 * w / h))}px)`;
      root.style.aspectRatio = `${w} / ${h}`;  // la place est tenue avant que l'image arrive : la page ne saute pas
      root.querySelectorAll(".box").forEach(b => b.remove());
      const add = (o, isText, i) => {
        const place = () => {
          const x = isText ? o.x - o.w / 2 : o.x, y = isText ? o.y - o.h / 2 : o.y;
          Object.assign(b.style, { left: `${x / w * 100}%`, top: `${y / h * 100}%`, width: `${o.w / w * 100}%`, height: `${o.h / h * 100}%`, transform: isText ? `rotate(${o.tilt}deg)` : "" });
        };
        const move = (dx, dy, resize, from) => {
          if (resize) { o.w = Math.min(isText ? w * 1.5 : w - o.x, Math.max(isText ? 16 : 32, from.w + dx * (isText ? 2 : 1))); o.h = Math.min(isText ? h : h - o.y, Math.max(isText ? 12 : 32, from.h + dy * (isText ? 2 : 1))); }
          else { o.x = Math.min(isText ? w : w - o.w, Math.max(0, from.x + dx)); o.y = Math.min(isText ? h : h - o.h, Math.max(0, from.y + dy)); }
          if (!isText) for (const k of "xywh") o[k] = Math.round(o[k]);
          place(); changed(); redraw();
        };
        const grab = e => {
          e.preventDefault(); e.stopPropagation(); on = o; root.querySelectorAll(".box").forEach(q => q.classList.toggle("on", q === b)); b.focus({ preventScroll: true });
          const k = w / canvas.clientWidth, resize = e.target.tagName === "I", x = e.clientX, y = e.clientY, from = { ...o };
          b.setPointerCapture(e.pointerId);
          b.onpointermove = m => move((m.clientX - x) * k, (m.clientY - y) * k, resize, from);
          b.onpointerup = b.onpointercancel = () => { b.onpointermove = null; };
        };
        const b = el("div", { className: `box${isText ? " t" : ""}${on === o ? " on" : ""}`, tabIndex: 0, role: "group", "aria-label": isText ? `Texte ${i + 1}` : `Emplacement ${i + 1}. Flèches pour déplacer, Majuscule et flèches pour agrandir.`, onpointerdown: grab,
          onkeydown: e => { const d = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] }[e.key]; if (d) { e.preventDefault(); const s = w / 300; move(d[0] * s, d[1] * s, e.shiftKey, { ...o }); } } }, el("b", {}, String(i + 1)), el("i", {}));
        place(); root.append(b);
      };
      if (cells) cells().forEach((c, i) => add(c, false, i));
      part.texts.forEach((t, i) => add(t, true, i));
    };
    let turn = 0;
    const draw = async () => {
      const mine = ++turn, { w, h } = size(), top = await paint(part, lang, w, h);
      if (mine !== turn) return;
      canvas.width = w; canvas.height = h; const g = canvas.getContext("2d");
      if (cells) { g.fillStyle = part.paper; g.fillRect(0, 0, w, h); }
      if (cells && part.above) cells().forEach((c, i) => demo(g, c, i));
      g.drawImage(top, 0, 0);
      if (cells && !part.above) cells().forEach((c, i) => demo(g, c, i));
    };
    boards.push({ draw });
    lay();
    return { root, lay };
  };

  // --- Images d'une partie, langue par langue
  const imagePicker = (part, got, again) => el("div", {}, el("div", { className: "btns" },
    el("label", { className: "key plate file" }, part.images[lang] ? "Remplacer l'image" : lang === "en" ? "Choisir l'image" : `Image propre en ${D.languages[lang].toLowerCase()}`,
      el("input", { type: "file", accept: "image/png,image/webp", "aria-label": "Choisir une image", onchange: async e => {
        const file = e.target.files[0]; if (!file) return;
        say("Envoi de l'image…", true);
        try { const it = await send("image", file, file.type || "application/octet-stream"); part.images[lang] = it.file; await got(it, await picture(it.file)); changed(); say(""); again(); } catch (error) { say(error.message); }
      } })),
    lang !== "en" && part.images[lang] ? button("Reprendre l'image anglaise", () => { delete part.images[lang]; changed(); again(); }) : null));

  const textEditor = (part, size, again, relay) => {
    const list = part.texts.map((t, i) => {
      const { w, h } = size(), live = (k, v) => { t[k] = v; relay(); redraw(); };
      return el("div", { className: "lay" }, el("h3", {}, `Texte ${i + 1}`, button("Retirer", () => { part.texts.splice(i, 1); changed(); again(); })), spoken("Texte", t.words, 60),
        el("div", { className: "row" }, pick("Écriture", Object.fromEntries(Object.entries(FONTS).map(([k, v]) => [k, v[1]])), t.font, v => live("font", v)), colour("Couleur", t.colour, v => live("colour", v))),
        el("div", { className: "row" }, slide("Inclinaison", t.tilt, -90, 90, 1, v => live("tilt", v)), slide("Courbe", t.arc, -1, 1, .02, v => live("arc", v))));
    });
    return el("div", {}, ...list, el("div", { className: "btns" }, button("Ajouter un texte traduit", () => {
      const { w, h } = size(); part.texts.push({ words: { en: "Hello" }, font: "Yellowtail", colour: "#F5E6C8", x: w / 2, y: h * .9, w: w * .6, h: Math.min(h * .08, w * .16), tilt: 0, arc: 0 }); changed(); again();
    })));
  };
  const languageTabs = () => el("div", { className: "langs", role: "group", "aria-label": "Version affichée" }, ...L.map(l => el("button", { type: "button", "aria-pressed": String(l === lang), className: "", onclick: () => { lang = l; build(); } }, D.languages[l])));

  // --- Parties de la page
  const open = new Set(["who"]);
  const section = (key, title, sum, ...kids) => {
    const inside = el("div", { className: "in", hidden: !open.has(key) }, ...kids);
    const b = el("button", { type: "button", "aria-expanded": String(open.has(key)), onclick: () => { const o = !open.has(key); o ? open.add(key) : open.delete(key); inside.hidden = !o; b.setAttribute("aria-expanded", String(o)); redraw(); } }, title, el("small", {}, sum));
    return el("section", {}, el("h2", {}, b), inside);
  };

  const cartridge = () => {
    const c = doc.cartridge, size = () => c.size, again = build;
    const has = !!c.images.en, b = has ? board(c, size, null, 300) : null;
    return section("can", "Cartouche", has ? (c.label ? "étiquette dessinée" : "dessin entier") : "couleurs seules",
      el("p", { className: "hint" }, "Une image détourée, sur fond transparent, d'au moins 800 points de haut. Sans image, l'application dessine une cartouche avec vos couleurs."),
      languageTabs(), b && b.root,
      imagePicker(c, (it, img) => { if (lang === "en") { const k = it.width / c.size.w, v = it.height / c.size.h; if (c.texts.length) c.texts.forEach(t => { t.x *= k; t.w *= k; t.y *= v; t.h *= v; }); c.size = { w: it.width, h: it.height }; } }, again),
      has ? check("L'image est seulement l'étiquette : l'application dessine le métal autour", c.label, v => { c.label = v; }) : null,
      has ? textEditor(c, size, again, b.lay) : null,
      el("div", { className: "row" }, colour("Couleur principale", c.base, v => { c.base = v; }), colour("Couleur de l'encre", c.ink, v => { c.ink = v; }), pick("Forme", { FILM: "Pellicule photo", CINE: "Bobine de cinéma", TAPE: "Cassette" }, c.kind, v => { c.kind = v; })),
      el("div", { className: "row" }, ...c.stripes.map((s, i) => colour(`Bande ${i + 1}`, s, v => { c.stripes[i] = v; }))),
      el("div", { className: "btns" }, c.stripes.length < 3 ? button("Ajouter une bande", () => { c.stripes.push("#D98A2B"); changed(); build(); }) : null, c.stripes.length ? button("Retirer une bande", () => { c.stripes.pop(); changed(); build(); }) : null));
  };

  const card = (k, i) => {
    const size = () => ({ w: k.width, h: k.height }), again = build, b = board(k, size, () => k.cells, 420);
    const free = Object.fromEntries(Object.entries(D.shapes).filter(([s]) => s === k.shape || !doc.cards.some(o => o.shape === s)));
    return el("div", { className: "part" }, el("h3", {}, `Carte pour photos ${D.shapes[k.shape]}`, button("Retirer", () => { if (confirm("Retirer cette carte ?")) { doc.cards.splice(i, 1); changed(); build(); } })),
      languageTabs(), b.root,
      imagePicker(k, (it, img) => {
        if (lang !== "en") return;
        const x = it.width / k.width, y = it.height / k.height; k.texts.forEach(t => { t.x *= x; t.w *= x; t.y *= y; t.h *= y; });
        const found = windows(img); k.cells = found.length ? found : k.cells.map(c => ({ x: Math.round(c.x * x), y: Math.round(c.y * y), w: Math.round(c.w * x), h: Math.round(c.h * y), r: Math.round(c.r * x) }));
        k.width = it.width; k.height = it.height; k.shots = k.cells.length; if (found.length) k.above = true;
      }, again),
      el("p", { className: "hint" }, "Glissez un cadre pour déplacer un emplacement, son coin pour l'agrandir. Chaque photo est recadrée pour le remplir."),
      el("div", { className: "btns" },
        button("Retrouver les fenêtres transparentes", async () => { try { const found = windows(await picture(k.images.en)); if (!found.length) { say("Cette image n'a pas de fenêtre transparente. Placez les emplacements à la main."); return; } k.cells = found; k.shots = found.length; changed(); build(); } catch (e) { say(e.message); } }),
        k.cells.length < D.maxCells ? button("Ajouter un emplacement", () => { k.cells.push({ x: Math.round(k.width * .3), y: Math.round(k.height * .3), w: Math.round(k.width * .4), h: Math.round(k.width * .3), r: 0 }); k.shots = k.cells.length; k.above = false; changed(); build(); }) : null,
        k.cells.length > 1 ? button("Retirer le dernier", () => { k.cells.pop(); k.shots = Math.min(k.shots, k.cells.length); changed(); build(); }) : null),
      el("div", { className: "row" }, pick("Format demandé au viseur", free, k.shape, v => { k.shape = v; build(); }),
        pick("Photos à prendre", Object.fromEntries(k.cells.map((_, n) => [n + 1, n ? `${n + 1} photos` : "1 photo"])), String(k.shots), v => { k.shots = +v; }), colour("Fond de la carte", k.paper, v => { k.paper = v; redraw(); })),
      slide("Coins arrondis des photos", k.cells[0] ? k.cells[0].r : 0, 0, Math.floor(Math.min(...k.cells.map(c => Math.min(c.w, c.h))) / 2), 1, v => { k.cells.forEach(c => { c.r = v; }); redraw(); }),
      check("Le dessin passe devant les photos", k.above, v => { k.above = v; redraw(); }),
      textEditor(k, size, again, b.lay));
  };
  const cards = () => section("cards", "Cartes photo", doc.cards.length ? doc.cards.map(c => D.shapes[c.shape]).join(", ") : doc.frame ? D.frames[doc.frame] : "aucune",
    el("p", { className: "hint" }, "Une carte par format de photo : les formats présents ici sont les seuls proposés dans le viseur. Image PNG ou WebP, avec des fenêtres transparentes à la place des photos, idéalement de 1 200 à 2 400 points de large. Une pellicule avec carte ne prend que des photos ; sans carte, elle filme aussi."),
    ...doc.cards.map(card),
    doc.cards.length < Object.keys(D.shapes).length ? el("label", { className: "key plate file" }, doc.cards.length ? "Ajouter une carte pour un autre format" : "Ajouter une carte", el("input", { type: "file", accept: "image/png,image/webp", "aria-label": "Choisir l'image de la carte", onchange: async e => {
      const file = e.target.files[0]; if (!file) return;
      say("Envoi de l'image…", true);
      try {
        const it = await send("image", file, file.type || "application/octet-stream"), found = windows(await picture(it.file)), left = Object.keys(D.shapes).filter(s => !doc.cards.some(c => c.shape === s));
        const cells = found.length ? found : [{ x: Math.round(it.width * .08), y: Math.round(it.width * .08), w: Math.round(it.width * .84), h: Math.round(Math.min(it.width * .84, it.height * .8)), r: 0 }], guess = nearest(cells[0]);
        doc.cards.push({ shape: left.includes(guess) ? guess : left[0], width: it.width, height: it.height, cells, shots: cells.length, above: found.length > 0, paper: "#F5F2EA", images: { en: it.file }, art: {}, texts: [] });
        lang = "en"; changed(); say(found.length ? "" : "Aucune fenêtre transparente dans cette image : placez l'emplacement de la photo à la main.", !found.length); build();
      } catch (error) { say(error.message); }
    } })) : null,
    doc.cards.length ? null : el("div", { className: "row", style: "margin-top:14px" }, pick("Ou un papier déjà connu de l'application", { "": "Aucun", ...D.frames }, doc.frame, v => { doc.frame = v; })));

  const at = path => path.split(".").reduce((o, k) => (o == null ? o : o[k]), doc.look);
  const put = (path, v) => { const names = path.split("."), last = names.pop(); let o = doc.look; for (const n of names) o = o[n] ??= {}; if (v == null) delete o[last]; else o[last] = v; };
  const several = (path, names, low, high, neutral) => el("div", { className: "row" }, ...names.map((n, i) => slide(n, (at(path) || [])[i] ?? neutral, low, high, .01, v => { const a = [...(at(path) || names.map(() => neutral))]; a[i] = v; put(path, a); })));
  const look = () => {
    const groups = [...new Set(D.look.map(l => l[6]))], HUES = ["Rouges", "Jaunes", "Verts", "Cyans", "Bleus", "Magentas"], RVB = ["Rouge", "Vert", "Bleu"];
    const fold = (title, ...kids) => el("details", { className: "g" }, el("summary", {}, title), ...kids);
    return section("look", "Rendu des photos et des vidéos", doc.base ? `d'après ${(D.shipped.find(p => p.id === doc.base) || {}).name || doc.base}` : "réglages libres",
      el("p", { className: "hint" }, "Partez d'une pellicule de l'application, puis ajustez. L'effet exact se voit sur le téléphone : l'aperçu de cette page montre la carte, pas le rendu."),
      el("div", { className: "row" }, pick("Partir de", { "": "Choisir…", ...Object.fromEntries(D.shipped.map(p => [p.id, `${p.name} ${p.speed || ""}`.trim()])) }, doc.base, v => {
        const p = D.shipped.find(q => q.id === v); if (!p) return;
        doc.base = v; doc.look = structuredClone(p.look || {}); if (p.display && p.display in D.displays) doc.display = p.display; if (p.sound && p.sound in D.sounds) doc.sound = p.sound; build();
      }), pick("Déclencheur", D.sounds, doc.sound, v => { doc.sound = v; }), pick("Style de la date", D.displays, doc.display, v => { doc.display = v; })),
      check("Date imprimée sur les photos", doc.dated, v => { doc.dated = v; }),
      check("Noir et blanc", !!at("color.monoMix"), v => put("color.monoMix", v ? [.3, .59, .11] : null)),
      ...groups.map(g => fold(g, el("div", { className: "row" }, ...D.look.filter(l => l[6] === g).map(([path, name, low, high, step, neutral]) => slide(name, at(path) ?? neutral, low, high, step, v => put(path, v)))))),
      fold("Teinte des ombres", several("color.shadowTint", RVB, -.2, .2, 0)), fold("Teinte des lumières", several("color.highlightTint", RVB, -.2, .2, 0)),
      fold("Couleur par couleur : force", several("color.hueSat", HUES, 0, 2, 1)), fold("Couleur par couleur : nuance", several("color.hueShift", HUES, -.2, .2, 0)), fold("Couleur par couleur : clarté", several("color.hueLum", HUES, -.5, .5, 0)));
  };

  const build = () => {
    boards = [];
    const y = scrollY, title = doc.names.fr || doc.names.en || "Nouvelle pellicule", folds = [...app.querySelectorAll("details")].map(d => d.open);
    const day = (label, k) => field(label, el("input", { className: "text", type: "date", value: doc[k], required: true, onchange: e => { doc[k] = e.target.value; changed(); } }));
    const store = to => save(to);
    app.replaceChildren(el("h1", {}, title), el("p", { className: "sub" }, { draft: "Brouillon : aucun téléphone ne la voit.", on: "Active : les changements enregistrés partent vers les téléphones.", off: "Suspendue : aucun téléphone ne la voit." }[state]),
      section("who", "Nom et dates", "",
        el("div", { className: "row" }, day("Premier jour", "from"), day("Dernier jour inclus", "until")),
        check("Afficher la date de fin dans l'application", doc.showEnd, v => { doc.showEnd = v; }),
        el("div", { className: "row" }, field("Compte à rebours, en jours avant la fin (0 : jamais)", el("input", { className: "text", type: "number", min: 0, max: 60, value: doc.countdown, oninput: e => { doc.countdown = +e.target.value; changed(); } })),
          text("Sensibilité écrite (facultatif)", () => doc.speed, v => { doc.speed = v; }, { maxLength: 8, placeholder: "400" })),
        check("Macaron « Nouveau »", doc.badge, v => { doc.badge = v; }), check("Réservée à Premium", doc.premium, v => { doc.premium = v; }),
        spoken("Nom", doc.names, 24), spoken("Description", doc.descriptions, 160, true)),
      cartridge(), cards(), look(),
      el("div", { className: "bar" }, message, el("div", { className: "btns" }, button(state === "on" ? "Enregistrer et mettre à jour" : "Enregistrer et activer", () => store("on"), "red"), button(state === "on" ? "Enregistrer et suspendre" : "Enregistrer", () => store(state === "on" ? "off" : state)))));
    app.querySelectorAll("details").forEach((d, i) => { if (folds[i]) d.open = true; });
    scrollTo(0, y); redraw();
  };

  const save = async to => {
    const all = app.querySelectorAll(".bar button"); all.forEach(b => { b.disabled = true; });
    try {
      say("Peinture des textes et envoi…", true);
      await finish(doc.cartridge, doc.cartridge.size.w, doc.cartridge.size.h);
      for (const k of doc.cards) await finish(k, k.width, k.height);
      const answer = await send("save", JSON.stringify({ id, doc, state: to }), "application/json");
      id = answer.id; state = to; dirty = false; history.replaceState(null, "", `?id=${encodeURIComponent(id)}`);
      build(); say(to === "on" ? "Enregistrée et active. Les téléphones la recevront à leur prochaine ouverture, à l'approche du premier jour." : "Enregistrée.", true);
    } catch (e) { say(e.message); all.forEach(b => { b.disabled = false; }); }
  };
  addEventListener("beforeunload", e => { if (dirty) e.preventDefault(); });
  build();
})();
