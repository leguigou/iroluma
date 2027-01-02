/* Le rendu des pellicules, dans le navigateur. Les shaders sont ceux de l'application (moteur.json, écrit par SiteRenderTest) ;
   les trois calculs ci-dessous sont la copie de LutBaker, FrameDynamics et FilmUniforms, comparée à l'original par ce même essai. */
(root => {
  "use strict";
  const SIZE = 33, clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v));
  const COLOR = { exposure: 0, temperature: 0, tint: 0, contrast: 0, blackLift: 0, whitePoint: 1, shoulder: 0, saturation: 1, shadowDesat: 0, highlightDesat: 0,
    shadowTint: [0, 0, 0], highlightTint: [0, 0, 0], hueShift: [0, 0, 0, 0, 0, 0], hueSat: [1, 1, 1, 1, 1, 1], hueLum: [0, 0, 0, 0, 0, 0], monoMix: null, negative: null };
  const ANALOG = { amount: 0, lines: 0, chromaBleed: 0, chromaShift: 0, lineJitter: 0, noise: 0, headSwitch: 0, scanlines: 0, tracking: 0, dropouts: 0, border: 0 };
  const LOOK = { halation: 0, bloom: 0, diffusion: 0, vignette: 0, aberration: 0, sharpness: 0, dust: 0, sparkle: 0, scratches: 0, lightLeaks: 0, weave: 0, flicker: 0, visualFps: 0, fisheye: 0, mirrors: 0 };
  const whole = l => ({ ...LOOK, ...l, color: { ...COLOR, ...l.color }, grain: { amount: 0, size: 1, color: 0, ...l.grain }, analog: { ...ANALOG, ...l.analog } });

  // --- Couleur : LutBaker
  const luma = c => .2126 * c[0] + .7152 * c[1] + .0722 * c[2];
  const smooth = (a, b, x) => { const t = clamp((x - a) / (b - a)); return t * t * (3 - 2 * t); };
  const channel = (v, k) => {
    const x = Math.pow(clamp(v), 2.2) * k; let y = x;
    if (k > 1 && x > .8) { const t = (x - .8) / (k - .8), s = (k - 1) * 5; y = .8 + .2 * (1 + s) * t / (1 + s * t); }
    return Math.pow(y, 1 / 2.2);
  };
  const sCurve = (v, k) => {
    if (k === 0) return v;
    const p = .42, g = k > 0 ? 1 + 1.4 * k : 1 / (1 - .8 * k);
    return v < p ? p * Math.pow(v / p, g) : 1 - (1 - p) * Math.pow((1 - v) / (1 - p), g);
  };
  const shoulder = (v, k) => { const a = 1 + 1.6 * k, s = v * a / (1 + v * (a - 1)); return v + (s - v) * smooth(.35, .95, v) * .6; };
  const saturate = (c, s) => { const y = luma(c); for (let i = 0; i < 3; i++) c[i] = y + (c[i] - y) * s; };
  const selective = (l, c) => {
    const mx = Math.max(...c), mn = Math.min(...c), d = mx - mn;
    if (d < 1e-4) return;
    let h = mx === c[0] ? (c[1] - c[2]) / d : mx === c[1] ? 2 + (c[2] - c[0]) / d : 4 + (c[0] - c[1]) / d;
    if (h < 0) h += 6;
    const whole = Math.trunc(h), i0 = whole % 6, i1 = (i0 + 1) % 6, f = .5 - .5 * Math.cos((h - whole) * Math.PI), mix = a => a[i0] * (1 - f) + a[i1] * f;
    const sat = mix(l.hueSat), shift = mix(l.hueShift), lum = mix(l.hueLum) * d;
    if (shift !== 0) {
      h = (h + shift * 6 + 6) % 6;
      const x = d * (1 - Math.abs(h % 2 - 1)), t = [[d, x, 0], [x, d, 0], [0, d, x], [0, x, d], [x, 0, d]][Math.trunc(h)] || [d, 0, x], before = luma(c);
      for (let i = 0; i < 3; i++) c[i] = t[i] + mn;
      const dy = before - luma(c);
      for (let i = 0; i < 3; i++) c[i] += dy;
    }
    saturate(c, sat);
    for (let i = 0; i < 3; i++) c[i] = clamp(c[i] + lum);
  };
  const film = (l, c) => {
    if (l.exposure || l.temperature || l.tint) {
      const g = Math.pow(2, l.exposure);
      c[0] = channel(c[0], g * (1 + .28 * l.temperature + .06 * l.tint)); c[1] = channel(c[1], g * (1 + .02 * l.temperature - .12 * l.tint)); c[2] = channel(c[2], g * (1 - .32 * l.temperature + .06 * l.tint));
    }
    const w = l.monoMix;
    if (w) c[0] = c[1] = c[2] = (c[0] * w[0] + c[1] * w[1] + c[2] * w[2]) / (w[0] + w[1] + w[2]); else selective(l, c);
    for (let i = 0; i < 3; i++) { let v = sCurve(clamp(c[i]), l.contrast); if (l.shoulder > 0) v = shoulder(v, l.shoulder); c[i] = l.blackLift + v * (l.whitePoint - l.blackLift); }
    if (!w) { const y = luma(c); saturate(c, l.saturation * (1 - l.shadowDesat * (1 - smooth(0, .45, y))) * (1 - l.highlightDesat * smooth(.6, 1, y))); }
    const y = clamp(luma(c)), sh = (1 - y) * (1 - y) * smooth(0, .12, y + .04), hi = y * y * (1 - .5 * smooth(.9, 1, y));
    for (let i = 0; i < 3; i++) c[i] = clamp(c[i] + l.shadowTint[i] * sh + l.highlightTint[i] * hi);
    if (l.negative) for (let i = 0; i < 3; i++) c[i] = l.negative[i] * (.07 + .93 * Math.pow(1 - c[i], 1.2));
  };
  /** Tranches de bleu côte à côte, un entier RGB10_A2 par point : même disposition que CubeLut.atlas. */
  const lut = look => {
    const l = whole(look).color, n = SIZE, out = new Uint32Array(n * n * n), c = [0, 0, 0], q = v => Math.floor(clamp(v) * 1023 + .5);
    for (let b = 0; b < n; b++) for (let g = 0; g < n; g++) for (let r = 0; r < n; r++) {
      c[0] = r / (n - 1); c[1] = g / (n - 1); c[2] = b / (n - 1); film(l, c);
      out[g * n * n + b * n + r] = (q(c[0]) | q(c[1]) << 10 | q(c[2]) << 20 | 3 << 30) >>> 0;
    }
    return out;
  };

  // --- Mouvement : FrameDynamics, puis FilmUniforms sans objectif virtuel
  const U = v => BigInt.asUintN(64, v), K1 = -7046029254386353131n, K2 = 6364136223846793005n, K3 = 1442695040888963407n, M1 = -4658895280553007687n, M2 = -7723592293110705685n;
  const rnd = (n, ch) => {
    let x = U(BigInt(n) * K1 + BigInt(ch) * K2 + K3);
    x = U((x ^ (x >> 30n)) * M1); x = U((x ^ (x >> 27n)) * M2); x ^= x >> 31n;
    return Number((x >> 40n) & 0xFFFFFFn) / 16777216;
  };
  const wave = (t, hz, phase) => Math.sin(2 * Math.PI * ((t * hz) % 1) + phase), AMP = [.0045, .0085, .0028];
  const uniforms = (look, ms) => {
    const l = whole(look), fps = l.visualFps > 0 ? l.visualFps : 24, s = Math.floor(ms * fps / 1000), t = s / fps, int = Math.trunc, R = ch => rnd(s, ch);
    const w = l.weave; let weave = [0, 0, 0, 1];
    if (w > 0) {
      const hop = R(7) > .975 ? (R(8) - .5) * 1.4 : 0;
      weave = [w * AMP[0] * clamp(.55 * (R(5) * 2 - 1) + .45 * wave(t, .9, 0), -1, 1), w * AMP[1] * clamp(.5 * (R(6) * 2 - 1) + .35 * wave(t, 1.7, 2.1) + hop, -1, 1), w * AMP[2] * wave(t, .6, 4), 1 + 2 * w * (AMP[1] + AMP[2] * 1.25)];
    }
    const flicker = 1 + l.flicker * (.1 * (R(9) - .5) + .045 * wave(t, 7.3, 1) + .03 * wave(t, 2.1, .3));
    const win = int(t / 5); let leak = [0, 0, 0, 0], light = 0;
    if (l.lightLeaks > 0 && rnd(win, 20) < .18 + .55 * l.lightLeaks) {
      const u = (t / 5 - win - (.1 + .35 * rnd(win, 21))) / (.22 + .3 * rnd(win, 22));
      if (u >= 0 && u <= 1) {
        const env = Math.sin(u * Math.PI); light = l.lightLeaks * env * env * (.85 + .15 * R(23));
        leak = [rnd(win, 24) > .5 ? 1 : 0, .15 + .7 * rnd(win, 25) + .18 * (u - .5), .22 + .28 * rnd(win, 26), rnd(win, 27)];
      }
    }
    const a = l.analog; let slip = 0, slipPos = 0, drops = 0;
    if (a.tracking > 0 || a.dropouts > 0) {
      const n = int(t / 3.4), u = (t / 3.4 - n - .1 - .4 * rnd(n, 201)) / (.16 + .3 * rnd(n, 202));
      if (rnd(n, 200) < .3 + .5 * a.tracking && u >= 0 && u <= 1) slip = a.tracking * Math.sin(u * Math.PI) * (rnd(n, 203) > .62 ? 1 : .34) * (.8 + .2 * R(204));
      slipPos = rnd(n, 205) + .4 * (clamp(u) - .5); drops = a.dropouts * (rnd(int(t * 3), 206) < .22 ? 2.2 : .6 + .6 * R(207));
    }
    const burst = int(t * 2.2), gust = rnd(burst, 30) < .2 ? 1.6 + rnd(burst, 31) : .55 + .7 * R(32), dust = [], scratch = [];
    for (let i = 0; i < 6; i++) {
      const on = R(40 + i) < l.dust * (i < 3 ? .5 : .2) * gust, big = R(70 + i);
      dust.push(R(50 + i), R(60 + i), .0028 + .012 * big * big * big, on ? (R(80 + i) > .45 ? -1 : 1) * (.55 + .4 * R(90 + i)) : 0);
    }
    const gate = int(t / 3.7);
    const hair = [R(151), R(152), R(153) * 6.2832, R(150) < l.dust * .3 ? (.018 + .05 * R(154)) * (R(155) > .5 ? 1 : -1) : 0,
      .1 + .8 * rnd(gate, 161), (rnd(gate, 162) > .5 ? .975 : .025) + .003 * (R(163) - .5), .5 + 2.1 * rnd(gate, 164) + .12 * (R(165) - .5), rnd(gate, 160) < l.dust * .45 ? -(.03 + .04 * rnd(gate, 166)) : 0];
    for (let i = 0; i < 4; i++) {
      const life = int(t / (1.3 + i * .6) + i * .5), on = rnd(life, 100 + i) < l.scratches * .7 && R(170 + i) > .18, width = .0008 + .0013 * rnd(life, 120 + i);
      scratch.push(.04 + .92 * rnd(life, 110 + i) + .005 * wave(t, 1.3, i * 2) + .0012 * (R(180 + i) - .5), rnd(life, 190 + i) > .7 ? -width : width,
        on ? (.35 + .45 * R(130 + i)) * Math.min(1, .4 + .6 * l.scratches) : 0, rnd(life, 140 + i));
    }
    return {
      uSeconds: [t % 3600], uSeed: [R(1)], uWeave: weave, uGlow: [l.halation, l.bloom, l.diffusion, flicker], uOptics: [l.vignette, l.aberration, l.sharpness, light],
      uGrainA: [l.grain.amount, l.grain.size, l.grain.color, R(4) > .5 ? 1 : -1], uGrainB: [R(2), R(3)], uLeak: [leak[0], leak[1], Math.max(leak[2], .05), leak[3]],
      uAnalogA: [a.amount, a.lines > 0 ? a.lines : 480, a.chromaBleed, a.chromaShift], uAnalogB: [a.lineJitter, a.noise, a.headSwitch, a.scanlines], uTape: [slip, slipPos, drops, a.border],
      uDust: dust, uScratch: scratch, uWear: [l.dust * gust, l.sparkle, l.dust, R(33)], uHair: hair, uSkin: [0], uBlur: [0, 0, 0, 0], uAir: [0, 0, 0, 0], uLens: [1, 0, 0, 0], uLensB: [0, 0, 0, l.fisheye], uMirrors: [l.mirrors],
    };
  };

  /** Moteur WebGL2 : les mêmes passes que FilmRenderer, sans date ni signature. [engine] : moteur.json. */
  const create = engine => {
    const canvas = document.createElement("canvas"), gl = canvas.getContext("webgl2", { preserveDrawingBuffer: true });
    if (!gl) throw Error("WebGL2 absent");
    const shader = (type, text) => { const s = gl.createShader(type); gl.shaderSource(s, text); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw Error(gl.getShaderInfoLog(s)); return s; };
    const P = {};
    for (const n of ["source", "highlights", "blur", "finish", "lens"]) {
      const p = P[n] = gl.createProgram(); gl.attachShader(p, shader(gl.VERTEX_SHADER, engine.vertex)); gl.attachShader(p, shader(gl.FRAGMENT_SHADER, engine[n])); gl.linkProgram(p);
      if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw Error(gl.getProgramInfoLog(p));
    }
    const texture = (w, h, data, wrap = gl.CLAMP_TO_EDGE) => {
      const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, w, h, 0, gl.RGBA, gl.UNSIGNED_BYTE, data);
      for (const [k, v] of [["MIN_FILTER", gl.LINEAR], ["MAG_FILTER", gl.LINEAR], ["WRAP_S", wrap], ["WRAP_T", wrap]]) gl.texParameteri(gl.TEXTURE_2D, gl[`TEXTURE_${k}`], v);
      return t;
    };
    const grain = texture(256, 256, Uint8Array.from(atob(engine.grain), c => c.charCodeAt(0)), gl.REPEAT), none = texture(1, 1, new Uint8Array(4)), src = texture(1, 1, null), table = texture(1, 1, null);
    let B = null, seen = null, baked = "", W = 0, H = 0;
    const buffers = (w, h) => {
      if (B && w === W && h === H) return;
      if (B) for (const b of Object.values(B)) { gl.deleteTexture(b.t); gl.deleteFramebuffer(b.f); }
      W = canvas.width = w; H = canvas.height = h;
      const make = (w, h) => { const t = texture(w, h, null), f = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, f); gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t, 0); return { t, f, w, h }; };
      const k = 270 / Math.min(w, h), nw = Math.round(w * k), nh = Math.round(h * k), fw = Math.trunc(nw / 3), fh = Math.trunc(nh / 3);
      B = { s: make(w, h), bare: make(w, h), n1: make(nw, nh), n2: make(nw, nh), f1: make(fw, fh), f2: make(fw, fh) };
    };
    const same = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1];
    const pass = (p, to, textures, values = {}) => {
      gl.useProgram(p); gl.bindFramebuffer(gl.FRAMEBUFFER, to ? to.f : null); gl.viewport(0, 0, to ? to.w : W, to ? to.h : H);
      gl.uniformMatrix4fv(gl.getUniformLocation(p, "uTex"), false, same); gl.uniform4f(gl.getUniformLocation(p, "uOrient"), 1, 0, 0, 1);
      textures.forEach(([n, t], i) => { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, t); gl.uniform1i(gl.getUniformLocation(p, n), i); });
      for (const [n, v] of Object.entries(values)) { const at = gl.getUniformLocation(p, n); if (at) v.length > 4 ? gl.uniform4fv(at, v) : gl[`uniform${v.length}fv`](at, v); }
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
    };
    /** [picture] : un canvas, à la taille voulue. Le même objet n'est envoyé qu'une fois. Rend le canvas du moteur. */
    const draw = (picture, look, ms) => {
      buffers(picture.width, picture.height); gl.activeTexture(gl.TEXTURE0);
      if (seen !== picture) { gl.bindTexture(gl.TEXTURE_2D, src); gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, picture); gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false); seen = picture; }
      const key = JSON.stringify(look.color || {});
      if (key !== baked) { gl.bindTexture(gl.TEXTURE_2D, table); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB10_A2, SIZE * SIZE, SIZE, 0, gl.RGBA, gl.UNSIGNED_INT_2_10_10_10_REV, lut(look)); baked = key; }
      const u = uniforms(look, ms), { s, bare, n1, n2, f1, f2 } = B, folded = u.uMirrors[0] > 0;
      pass(P.source, folded ? bare : s, [["uSrc", src]]);
      if (folded) pass(P.lens, s, [["uSrc", bare.t]], { uRes: [W, H], uMirrors: u.uMirrors, uLens: [1, 0, 0, 0], uSharp: [u.uAnalogA[0]] });
      pass(P.highlights, n1, [["uSrc", s.t]], { uStep: [.25 / n1.w, .25 / n1.h] });
      pass(P.blur, n2, [["uSrc", n1.t]], { uStep: [1 / n1.w, 0] }); pass(P.blur, n1, [["uSrc", n2.t]], { uStep: [0, 1 / n1.h] });
      pass(P.blur, f1, [["uSrc", n1.t]], { uStep: [1.6 / f1.w, 0] }); pass(P.blur, f2, [["uSrc", f1.t]], { uStep: [0, 1.6 / f1.h] });
      pass(P.finish, null, [["uSrc", s.t], ["uNear", n1.t], ["uFar", f2.t], ["uGrain", grain], ["uStamp", none], ["uLut", table], ["uMark", none]],
        { ...u, uLutSize: [SIZE], uRes: [W, H], uUnit: [Math.min(W, H) / 1080], uStampRect: [0, 0, 0, 0], uMarkRect: [0, 0, 0, 0] });
      return canvas;
    };
    return { draw, lost: () => gl.isContextLost() };
  };
  const api = { lut, uniforms, create, SIZE };
  if (typeof module !== "undefined") module.exports = api; else root.Rendu = api;
})(globalThis);
