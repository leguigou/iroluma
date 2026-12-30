// Modèles d'incrustation témoins tracés par le site, relus par OverlayCodeTest : les deux dessins doivent s'accorder.
const O = require('../site/atelier/incrustations/osd.js'), fs = require('fs'), path = require('path');
let seed = 11; const r = n => (seed = (seed * 48271) % 2147483647) % n, one = l => l[r(l.length)];
const names = ['Vacances', "L'été à Nice (1978)", '桜の夜', 'Émile & Zoé 100 %', '', 'Un nom vraiment beaucoup trop long pour tenir'];
const words = ['VACANCES 87', "Joyeux Noël, l'été !", 'À bientôt… œuf', 'PLAY >', '&#()="+?/', 'WXYZ HIJK Q', 'Un texte beaucoup trop long pour tenir', '桜'];
const clocks = [{ year: 2026, month: 12, day: 30, hour: 23, minute: 5, second: 9 }, { year: 1999, month: 2, day: 28, hour: 0, minute: 0, second: 0 }, { year: 2024, month: 10, day: 3, hour: 9, minute: 41, second: 33 }];
const sizes = [[1000, 1000], [1000, 1333], [1000, 1778], [1778, 1000]], out = [];
// Un tracé tient en quelques nombres : combien de points, leur somme, et leurs extrêmes.
const digest = p => { const v = p.data.match(/-?\d+(\.\d+)?(e-?\d+)?/g).map(Number); return [p.color, p.stroke, p.halo, p.haloWidth, p.soft ? 1 : 0, p.x, p.y, p.angle, v.length, v.reduce((a, b) => a + b, 0), Math.min(...v), Math.max(...v)].map(n => +n.toFixed(3)); };
for (let i = 0; i < 160; i++) {
  const chosen = r(2), o = { name: names[i % names.length], style: ['AUTO', 'CINE', 'CAMCORDER', 'MINIDV', 'DIGITAL', 'SURVEILLANCE'][i % 6], date: !!r(3), time: !!r(2), counter: !!r(2), order: one(['YMD', 'DMY', 'MDY']), corner: one(['AUTO', 'BOTTOM_RIGHT', 'BOTTOM_LEFT', 'TOP_RIGHT', 'TOP_LEFT']),
    direction: one(['AUTO', 'HORIZONTAL', 'VERTICAL']), indicators: one(['OFF', 'VIEWFINDER', 'VIDEO']), spot: r(2) ? { x: r(201) / 200, y: r(201) / 200 } : null, color: one(['AUTO', 'ORANGE', 'WHITE', 'YELLOW', 'GREEN', 'RED', 'CUSTOM']), font: one(['AUTO', 'VHS', 'DIGITAL', 'FILM']), tape: !!r(2),
    hue: r(72) * 5, vivid: r(101), opacity: (15 + r(86)) / 100, border: { kind: one(['NONE', 'PERFORATED', 'SUPER8', 'GATE', 'PAPER']), color: one(['BLACK', 'AMBER', 'WHITE', 'CREAM']), width: r(101) / 100 }, year: chosen ? 1930 + r(106) : null, month: chosen ? 1 + r(12) : null, day: chosen ? 1 + r(31) : null,
    captions: Array.from({ length: r(4) }, () => ({ text: one(words), spot: { x: r(201) / 200, y: r(201) / 200 }, size: r(101) / 100 })) };
  const code = O.encode(o), d = O.decode(code), [w, h] = one(sizes), s = { clock: one(clocks), elapsed: r(3) ? r(9000) : null, battery: r(4) ? 1 + r(100) : null, charging: !!r(2) }, mark = !!r(2);
  if (O.encode(d) !== code) throw new Error(code);
  out.push({ code, w, h, state: s, mark, border: O.border(d.border, w, h).map(digest), paths: O.draw(d, s, w, h, true, true, mark).map(digest), blocks: O.blocks(d, s, w, h, mark).map(b => [b.x, b.y, b.w, b.h].map(n => +n.toFixed(3))) });
}
fs.writeFileSync(path.join(__dirname, '../core/src/jvmTest/resources/incrustations.json'), '[\n' + out.map(x => JSON.stringify(x)).join(',\n') + '\n]\n');
