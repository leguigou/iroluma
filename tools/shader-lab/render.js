#!/usr/bin/env node
/* Atelier de shaders : exécute les vrais shaders GLSL ES 3.00 et les vraies LUT du moteur en WebGL2 (Chromium headless).
 *   ./gradlew -Piroluma.coreOnly=true :core:jvmTest --tests '*exportShaderLab*' -PshaderLabOut=$PWD/tools/shader-lab/out
 *   node tools/shader-lab/render.js photo.png sortie.png [profil,profil…] [image 0-4, puis 5-76 : suite à 18 i/s] [largeur]                                   */
const fs = require('fs'), path = require('path');
const { chromium } = require('playwright');
const [,, input, output, ids, frame = '1', width = '540'] = process.argv;
const out = path.join(__dirname, 'out');
(async () => {
  const lab = JSON.parse(fs.readFileSync(path.join(out, 'lab.json')));
  const looks = lab.looks.filter(l => !ids || ids === 'all' || ids.split(',').some(i => i.endsWith('*') ? l.id.startsWith(i.slice(0, -1)) : i === l.id));
  const b64 = f => fs.readFileSync(f).toString('base64');
  const data = { ...lab, looks: looks.map(l => ({ ...l, u: l.frames[+frame], bytes: b64(path.join(out, l.id + '.lut')) })),
    grain: b64(path.join(out, 'grain.bin')), image: 'data:image/png;base64,' + b64(input), width: +width };
  const browser = await chromium.launch({ args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'] });
  const page = await browser.newPage();
  page.on('console', m => console.log(m.text()));
  const url = await page.evaluate(async d => {
    const bytes = s => Uint8Array.from(atob(s), c => c.charCodeAt(0));
    const img = new Image(); img.src = d.image; await img.decode();
    const W = d.width, H = Math.round(W * img.height / img.width);
    const cv = document.createElement('canvas'); cv.width = W; cv.height = H;
    const gl = cv.getContext('webgl2', { preserveDrawingBuffer: true });
    const sh = (t, s) => { const x = gl.createShader(t); gl.shaderSource(x, s); gl.compileShader(x);
      if (!gl.getShaderParameter(x, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(x)); return x; };
    const prog = f => { const p = gl.createProgram(); gl.attachShader(p, sh(gl.VERTEX_SHADER, d.vertex)); gl.attachShader(p, sh(gl.FRAGMENT_SHADER, f));
      gl.linkProgram(p); if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p)); return p; };
    const P = { source: prog(d.source), high: prog(d.highlights), blur: prog(d.blur), finish: prog(d.finish), lens: prog(d.lens), stamp: prog(d.stamp), shrink: prog(d.shrink), soft: prog(d.soft), pick: prog(d.pick), ray: prog(d.ray) };
    const tex = (w, h, data, wrap = gl.CLAMP_TO_EDGE) => { const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, w, h, 0, gl.RGBA, gl.UNSIGNED_BYTE, data);
      for (const [k, v] of [['MIN_FILTER', gl.LINEAR], ['MAG_FILTER', gl.LINEAR], ['WRAP_S', wrap], ['WRAP_T', wrap]]) gl.texParameteri(gl.TEXTURE_2D, gl['TEXTURE_' + k], v); return t; };
    const fbo = (w, h) => { const t = tex(w, h, null), f = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, f);
      gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t, 0); return { t, f, w, h }; };
    gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true);
    const src = tex(1, 1, null); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, img);
    gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false);
    const grain = tex(256, 256, bytes(d.grain), gl.REPEAT), stamp = tex(1, 1, null);
    const mc = document.createElement('canvas'); mc.width = 640; mc.height = 120; const m2 = mc.getContext('2d'); // même dessin que FilmRenderer.watermark
    m2.translate(20, 20); m2.scale(600 / 1560, 600 / 1560); m2.shadowColor = 'rgba(0,0,0,.6)'; m2.shadowBlur = 20;
    m2.fillStyle = '#FBF8F1'; m2.fill(new Path2D(d.logo[0]), 'evenodd'); m2.fillStyle = '#E02A1C'; m2.fill(new Path2D(d.logo[1]));
    const mark = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, mark); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, mc); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false); gl.generateMipmap(gl.TEXTURE_2D);
    for (const k of ['WRAP_S', 'WRAP_T']) gl.texParameteri(gl.TEXTURE_2D, gl['TEXTURE_' + k], gl.CLAMP_TO_EDGE);
    const I = [1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1];
    const run = (p, target, texs, u) => { gl.useProgram(p); gl.bindFramebuffer(gl.FRAMEBUFFER, target ? target.f : null); gl.viewport(0, 0, target ? target.w : W, target ? target.h : H);
      const loc = n => gl.getUniformLocation(p, n); gl.uniformMatrix4fv(loc('uTex'), false, I); gl.uniform4f(loc('uOrient'), 1, 0, 0, 1);
      texs.forEach(([n, t, k], i) => { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(k || gl.TEXTURE_2D, t); gl.uniform1i(loc(n), i); });
      for (const [k, v] of Object.entries(u || {})) { const l = loc(k); if (l) (v.length > 4 ? gl.uniform4fv(l, v) : gl[`uniform${v.length}fv`](l, v)); }
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4); };
    const N = Math.min(W, H), D = N / 270; // halos calculés sur une image de 270 px, comme FilmRenderer.GLOW_SIDE
    const s = fbo(W, H), bare = fbo(W, H), n1 = fbo(Math.round(W/D), Math.round(H/D)), n2 = fbo(n1.w, n1.h), f1 = fbo(n1.w/3|0, n1.h/3|0), f2 = fbo(f1.w, f1.h);
    const sm = side => fbo(Math.round(W * side / N), Math.round(H * side / N)), b1 = sm(270), b2 = sm(270), [r1, r2, seed, star] = [360, 360, 360, 360].map(sm); // LightShaders.SOFT_SIDE et STAR_SIDE
    const glow = from => { run(P.high, n1, [['uSrc', from.t]], { uStep: [.25/n1.w, .25/n1.h] });
      run(P.blur, n2, [['uSrc', n1.t]], { uStep: [1/n1.w, 0] }); run(P.blur, n1, [['uSrc', n2.t]], { uStep: [0, 1/n1.h] });
      run(P.blur, f1, [['uSrc', n1.t]], { uStep: [1.6/f1.w, 0] }); run(P.blur, f2, [['uSrc', f1.t]], { uStep: [0, 1.6/f1.h] }); };
    const shrink = (from, to) => run(P.shrink, to, [['uSrc', from.t], ['uNear', n1.t], ['uFar', f2.t]], { uStep: [.25/to.w, .25/to.h] });
    const soften = (from, u) => { shrink(from, b1); run(P.soft, b2, [['uSrc', b1.t]], { uRes: [W, H], uBlur: u.uBlur }); };
    const stars = (from, rays) => { shrink(from, r1); run(P.pick, seed, [['uSrc', r1.t], ['uNear', n1.t]]);
      gl.bindFramebuffer(gl.FRAMEBUFFER, star.f); gl.clearColor(0, 0, 0, 1); gl.clear(gl.COLOR_BUFFER_BIT);
      for (const [x, y] of rays) [1, 6, 36].forEach((step, n) => {
        if (n == 2) { gl.enable(gl.BLEND); gl.blendEquation(gl.MAX); gl.blendFunc(gl.ONE, gl.ONE); }
        run(P.ray, [r1, r2, star][n], [['uSrc', [seed, r1, r2][n].t]], { uStep: [x * step / r1.w, y * step / r1.h], uFade: [Math.exp(-.034 * step)] });
        if (n == 2) { gl.blendEquation(gl.FUNC_ADD); gl.disable(gl.BLEND); } }); };
    const cols = Math.min(5, d.looks.length), rows = Math.ceil(d.looks.length / cols);
    const sheet = document.createElement('canvas'); sheet.width = W * cols; sheet.height = (H + 26) * rows; const c = sheet.getContext('2d'); c.font = '18px sans-serif'; c.fillStyle = '#fff';
    d.looks.forEach((l, i) => {
      const lut = tex(1, 1, null); const raw = bytes(l.bytes);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB10_A2, d.lut * d.lut, d.lut, 0, gl.RGBA, gl.UNSIGNED_INT_2_10_10_10_REV, new Uint32Array(raw.buffer));
      const pic = document.createElement('canvas'); pic.width = W; pic.height = H; const pc = pic.getContext('2d'); pc.drawImage(img, 0, 0, W, H);
      const rgba = n => `rgba(${n >>> 16 & 255},${n >>> 8 & 255},${n & 255},${(n >>> 24) / 255})`;
      // La date, dessinée à part comme FilmRenderer.overlay ; l'image doit être en 3:4.
      const oc = document.createElement('canvas'); oc.width = W; oc.height = H; const od = oc.getContext('2d');
      od.scale(N / 1000, N / 1000); od.lineCap = od.lineJoin = 'round';
      for (const o of l.osd || []) { const p = new Path2D(o.d); od.save(); od.translate(o.x, o.y); od.rotate(o.a * Math.PI / 180);
        if (o.h) for (let n = 1; n <= o.n; n++) { od.strokeStyle = rgba(o.h); od.lineWidth = o.hw * n / o.n; od.stroke(p); }
        if (o.s) { od.strokeStyle = rgba(o.c); od.lineWidth = o.s; od.stroke(p); } else { od.fillStyle = rgba(o.c); od.fill(p); } od.restore(); }
      const date = tex(1, 1, null); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, oc); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false);
      const dated = !!(l.osd || []).length, taped = dated && l.taped, L = l.u.uLens, bent = taped && (L[0] != 1 || L[1] != 0 || L[2] > 0 || L[3] > 0 || l.u.uBlur[0] > 0 || l.u.uBlur[1] > 0 || l.u.uAir[1] > 0), blurred = l.u.uBlur[0] > 0 || l.u.uBlur[1] > 0, none = [0, 0, 0, 0], folded = l.u.uMirrors[0] > 0;
      gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true); gl.bindTexture(gl.TEXTURE_2D, src); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, pic); gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false);
      run(P.source, bent || folded ? bare : s, [['uSrc', src]]);
      if (bent && blurred) { glow(bare); soften(bare, l.u); }
      if (bent || folded) run(P.lens, s, [['uSrc', bare.t], ['uSoft', b2.t]], { uBlur: bent ? l.u.uBlur : none, uAir: bent ? l.u.uAir : none, uRes: [W, H], uMirrors: l.u.uMirrors, uLens: bent ? L : [1, 0, 0, 0], uSharp: [l.u.uAnalogA[0]] });
      if (l.u.uAir[0] > 0) { glow(s); stars(s, l.rays); }
      if (taped) { gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA); run(P.stamp, s, [['uStamp', date]]); gl.disable(gl.BLEND); }
      glow(s); if (blurred && !bent) soften(s, l.u);
      run(P.finish, null, [['uSrc', s.t], ['uNear', n1.t], ['uFar', f2.t], ['uGrain', grain], ['uStamp', dated && !taped ? date : stamp], ['uLut', lut], ['uMark', mark], ['uSoft', b2.t], ['uRays', star.t]],
        { ...l.u, ...(bent ? { uLens: [1, 0, 0, 0], uBlur: none, uAir: [l.u.uAir[0], 0, l.u.uAir[2], 0] } : {}), uLutSize: [d.lut], uRes: [W, H], uUnit: [N/1080], uStampRect: dated && !taped ? [0, 0, 1, 1] : [0, 0, 0, 0],
          uMarkRect: l.mark ? [1 - (.26 + l.edge[0] / 1000) * N / W, (.03 + l.edge[1] / 1000) * N / H, .23 * N / W, .23 * N * 120 / 640 / H] : [0, 0, 0, 0] });
      const e = gl.getError(); if (e) throw new Error('GL ' + e);
      const x = (i % cols) * W, y = (i / cols | 0) * (H + 26); c.drawImage(cv, x, y + 26); c.fillText(l.id, x + 6, y + 19);
    });
    return sheet.toDataURL('image/png');
  }, data);
  fs.writeFileSync(output, Buffer.from(url.split(',')[1], 'base64'));
  await browser.close();
})().catch(e => { console.error(e.message); process.exit(1); });
