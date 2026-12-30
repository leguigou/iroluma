// Boîtiers témoins calculés par le site, relus par BodyCodeTest : les deux calculs doivent s'accorder.
const B = require('../site/atelier/boitier.js'), fs = require('fs'), path = require('path');
let seed = 7; const r = n => (seed = (seed * 48271) % 2147483647) % n;
const color = () => r(16777216).toString(16).padStart(6, '0');
const names = ['Azur', "L'été à Nice (1978)", '桜の夜', 'Émile & Zoé 100 %', '', 'Un nom vraiment beaucoup trop long pour tenir'];
const out = [];
const add = b => { const code = B.encode(b); out.push({ code, theme: B.theme(B.decode(code)) }); };
for (let i = 0; i < 60; i++) add({ n: names[i % names.length], m: color(), t: r(3), c: color(), g: r(5), s: r(2) ? color() : null, l: color(), a: color(), b: color(), k: 5 + r(46), h: 40 + r(121) });
// Gris moyens et extrêmes : là où la lisibilité est la plus difficile.
for (const g of ['000000', '333333', '6b6b6b', '757575', '777777', '808080', 'a0a0a0', 'ffffff']) add({ n: 'Gris', m: g, t: 0, c: g, g: 0, s: null, l: g, a: g, b: g, k: 17, h: 110 });
fs.writeFileSync(path.join(__dirname, '../core/src/jvmTest/resources/boitiers.json'), JSON.stringify(out, null, 1) + '\n');
