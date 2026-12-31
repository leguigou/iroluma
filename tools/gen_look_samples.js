#!/usr/bin/env node
/* Calculs du rendu dans le navigateur (site/assets/rendu.js), notés pour que SiteRenderTest les compare à ceux de l'application.
 *   node tools/gen_look_samples.js            écrit le fichier
 *   node tools/gen_look_samples.js --check    échoue s'il n'est plus à jour */
const fs = require('fs'), path = require('path'), at = f => path.join(__dirname, '..', f);
const { lut, uniforms } = require(at('site/assets/rendu.js'));
let seed = 7; const rnd = () => (seed = (seed * 48271) % 2147483647) / 2147483647, r = (a, b) => +(a + (b - a) * rnd()).toFixed(3), many = (n, a, b) => Array.from({ length: n }, () => r(a, b));
// Au hasard dans les limites de l'éditeur, en plus des pellicules livrées : chaque calcul est essayé loin de ses valeurs habituelles.
const any = i => ({
  color: { exposure: r(-1, 1), contrast: r(-1, 1), saturation: r(0, 2), temperature: r(-1, 1), tint: r(-1, 1), shoulder: r(0, 1), blackLift: r(0, .4), whitePoint: r(.6, 1), shadowDesat: r(0, 1), highlightDesat: r(0, 1),
    shadowTint: many(3, -.2, .2), highlightTint: many(3, -.2, .2), hueShift: many(6, -.2, .2), hueSat: many(6, 0, 2), hueLum: many(6, -.5, .5), ...(i % 4 === 1 ? { monoMix: many(3, .1, 1) } : {}), ...(i % 5 === 2 ? { negative: many(3, .2, 1) } : {}) },
  grain: { amount: r(0, 1), size: r(.4, 4), color: r(0, 1) }, ...Object.fromEntries('halation bloom diffusion vignette aberration sharpness dust sparkle scratches lightLeaks weave flicker'.split(' ').map(k => [k, r(0, 1)])), visualFps: i % 3 ? Math.round(r(1, 60)) : 0,
  analog: { ...Object.fromEntries('amount chromaBleed chromaShift lineJitter noise headSwitch scanlines tracking dropouts border'.split(' ').map(k => [k, r(0, 1)])), lines: Math.round(r(0, 1080)) },
});
const looks = [...JSON.parse(fs.readFileSync(at('site/assets/pellicules.json'))).map(p => p.look || {}), ...Array.from({ length: 24 }, (_, i) => any(i))], short = v => +v.toPrecision(7);
const text = '[\n' + looks.map(look => JSON.stringify({ look, lut: [...lut(look)].filter((_, i) => i % 211 === 0), frames: [0, 1300, 3300, 11900, 47123, 3601000].map(ms => ({ ms, u: Object.fromEntries(Object.entries(uniforms(look, ms)).map(([k, v]) => [k, v.map(short)])) })) })).join(',\n') + '\n]\n';
const file = at('core/src/jvmTest/resources/rendu.json');
if (!process.argv.includes('--check')) { fs.writeFileSync(file, text); process.exit(); }
// À un arrondi près : deux versions de Node ne calculent pas toujours la dernière décimale pareil.
const near = (a, b) => typeof a === 'number' ? Math.abs(a - b) <= 1e-5 * Math.max(1, Math.abs(a)) : a === null || typeof a !== 'object' ? a === b : !!b && Object.keys(a).length === Object.keys(b).length && Object.keys(a).every(k => k === 'lut' ? a[k].length === b[k].length && a[k].every((v, i) => [0, 10, 20].every(c => Math.abs((v >>> c & 1023) - (b[k][i] >>> c & 1023)) <= 1)) : near(a[k], b[k]));
if (!near(JSON.parse(text), JSON.parse(fs.readFileSync(file, 'utf8')))) { console.error('rendu.json n\'est plus à jour : node tools/gen_look_samples.js'); process.exit(1); }
