//---------------------------------------------------------------------
//
// QR Code Generator for JavaScript
//
// Copyright (c) 2009 Kazuhiko Arase
//
// URL: http://www.d-project.com/
//
// Licensed under the MIT license:
//  http://www.opensource.org/licenses/mit-license.php
//
// The word 'QR Code' is registered trademark of
// DENSO WAVE INCORPORATED
//  http://www.denso-wave.com/qrcode/faqpatent-e.html
//
//---------------------------------------------------------------------
//
// Version réduite pour IROLUMA : du texte en octets, correction moyenne (M), lecture des cases et image GIF.
// Retirés : autres modes et niveaux, tableaux HTML, SVG, texte, tables Unicode. Les codes produits sont les mêmes.

var qrcode = (function () {
  'use strict';

  // Par taille, de 1 à 40 : [nombre de blocs, octets du bloc, octets de données], deux fois si les blocs diffèrent.
  var BLOCKS = [
    [1,26,16], [1,44,28], [1,70,44], [2,50,32], [2,67,43],
    [4,43,27], [4,49,31], [2,60,38,2,61,39], [3,58,36,2,59,37], [4,69,43,1,70,44],
    [1,80,50,4,81,51], [6,58,36,2,59,37], [8,59,37,1,60,38], [4,64,40,5,65,41], [5,65,41,5,66,42],
    [7,73,45,3,74,46], [10,74,46,1,75,47], [9,69,43,4,70,44], [3,70,44,11,71,45], [3,67,41,13,68,42],
    [17,68,42], [17,74,46], [4,75,47,14,76,48], [6,73,45,14,74,46], [8,75,47,13,76,48],
    [19,74,46,4,75,47], [22,73,45,3,74,46], [3,73,45,23,74,46], [21,73,45,7,74,46], [19,75,47,10,76,48],
    [2,74,46,29,75,47], [10,74,46,23,75,47], [14,74,46,21,75,47], [14,74,46,23,75,47], [12,75,47,26,76,48],
    [6,75,47,34,76,48], [29,74,46,14,75,47], [13,74,46,32,75,47], [40,75,47,7,76,48], [18,75,47,31,76,48]
  ];
  // Par taille, de 1 à 40 : lignes et colonnes des petits repères.
  var ALIGN = [
    [], [6,18], [6,22], [6,26], [6,30],
    [6,34], [6,22,38], [6,24,42], [6,26,46], [6,28,50],
    [6,30,54], [6,32,58], [6,34,62], [6,26,46,66], [6,26,48,70],
    [6,26,50,74], [6,30,54,78], [6,30,56,82], [6,30,58,86], [6,34,62,90],
    [6,28,50,72,94], [6,26,50,74,98], [6,30,54,78,102], [6,28,54,80,106], [6,32,58,84,110],
    [6,30,58,86,114], [6,34,62,90,118], [6,26,50,74,98,122], [6,30,54,78,102,126], [6,26,52,78,104,130],
    [6,30,56,82,108,134], [6,34,60,86,112,138], [6,30,58,86,114,142], [6,34,62,90,118,146], [6,30,54,78,102,126,150],
    [6,24,50,76,102,128,154], [6,28,54,80,106,132,158], [6,32,58,84,110,136,162], [6,26,54,82,110,138,166], [6,30,58,86,114,142,170]
  ];
  var MASKS = [
    function (i, j) { return (i + j) % 2 === 0; },
    function (i) { return i % 2 === 0; },
    function (i, j) { return j % 3 === 0; },
    function (i, j) { return (i + j) % 3 === 0; },
    function (i, j) { return (Math.floor(i / 2) + Math.floor(j / 3)) % 2 === 0; },
    function (i, j) { return (i * j) % 2 + (i * j) % 3 === 0; },
    function (i, j) { return ((i * j) % 2 + (i * j) % 3) % 2 === 0; },
    function (i, j) { return ((i * j) % 3 + (i + j) % 2) % 2 === 0; }
  ];
  var FINDER = [true, false, true, true, true, false, true];

  // --- Correction d'erreurs de Reed-Solomon
  var EXP = [], LOG = [];
  for (var i = 0, x = 1; i < 255; i++) { EXP[i] = x; LOG[x] = i; x = x << 1 ^ (x >> 7) * 0x11D; }

  function multiply(a, b) { return a && b ? EXP[(LOG[a] + LOG[b]) % 255] : 0; }

  function correction(data, count) {
    var divisor = [1], rest = data.slice(), i, j;
    for (i = 0; i < count; i++) {
      divisor.push(0);
      for (j = divisor.length - 1; j > 0; j--) divisor[j] ^= multiply(divisor[j - 1], EXP[i]);
    }
    for (i = 0; i < count; i++) rest.push(0);
    for (i = 0; i < data.length; i++) {
      var factor = rest[i];
      for (j = 0; j <= count; j++) rest[i + j] ^= multiply(divisor[j], factor);
    }
    return rest.slice(data.length);
  }

  // --- Du texte aux octets du code
  function blocksOf(type) {
    var table = BLOCKS[type - 1], list = [];
    for (var i = 0; i < table.length; i += 3) for (var n = 0; n < table[i]; n++) list.push({ total: table[i + 1], data: table[i + 2] });
    return list;
  }

  function capacity(type) { return blocksOf(type).reduce(function (sum, b) { return sum + b.data; }, 0); }

  function countBits(type) { return type < 10 ? 8 : 16; }

  function codewords(bytes, type) {
    var room = capacity(type), bits = [], words = [], i;
    function put(value, length) { while (length--) bits.push(value >>> length & 1); }
    put(4, 4); put(bytes.length, countBits(type));
    bytes.forEach(function (b) { put(b, 8); });
    put(0, Math.min(4, room * 8 - bits.length));
    while (bits.length % 8) bits.push(0);
    for (i = 0; i < bits.length; i += 8) words.push(parseInt(bits.slice(i, i + 8).join(''), 2));
    for (i = 0; words.length < room; i++) words.push(i % 2 ? 0x11 : 0xEC);
    return words;
  }

  /** Ajoute sa correction à chaque bloc, puis mêle les blocs. */
  function interleave(words, type) {
    var start = 0, data = [], rest = [];
    blocksOf(type).forEach(function (b) {
      var block = words.slice(start, start += b.data);
      data.push(block); rest.push(correction(block, b.total - b.data));
    });
    return [data, rest].reduce(function (all, parts) {
      for (var i = 0; i < parts[parts.length - 1].length; i++) parts.forEach(function (p) { if (i < p.length) all.push(p[i]); });
      return all;
    }, []);
  }

  // --- Dessin
  function checked(data, length, divisor) {
    var bits = data << length;
    for (var i = 31; i >= length; i--) if (bits >>> i & 1) bits ^= divisor << (i - length);
    return data << length | bits;
  }

  /** [test] : pour choisir le masque, les cases de format et de taille restent blanches. */
  function draw(type, words, mask, test) {
    var n = type * 4 + 17, cells = [], i, r, c;
    for (i = 0; i < n; i++) cells.push(new Array(n));
    function bit(bits, i) { return !test && (bits >> i & 1) === 1; }

    [[0, 0], [n - 7, 0], [0, n - 7]].forEach(function (corner) {
      for (r = -1; r <= 7; r++) for (c = -1; c <= 7; c++) {
        var row = cells[corner[0] + r], far = Math.max(Math.abs(r - 3), Math.abs(c - 3));
        if (row && corner[1] + c >= 0 && corner[1] + c < n) row[corner[1] + c] = far !== 2 && far !== 4;
      }
    });
    ALIGN[type - 1].forEach(function (row, _, places) {
      places.forEach(function (col) {
        if (cells[row][col] !== undefined) return;
        for (r = -2; r <= 2; r++) for (c = -2; c <= 2; c++) cells[row + r][col + c] = Math.max(Math.abs(r), Math.abs(c)) !== 1;
      });
    });
    for (i = 8; i < n - 8; i++) {
      if (cells[i][6] === undefined) cells[i][6] = i % 2 === 0;
      if (cells[6][i] === undefined) cells[6][i] = i % 2 === 0;
    }
    var format = checked(mask, 10, 0x537) ^ 0x5412;
    for (i = 0; i < 15; i++) {
      cells[i < 6 ? i : i < 8 ? i + 1 : n - 15 + i][8] = bit(format, i);
      cells[8][i < 8 ? n - 1 - i : i < 9 ? 7 : 14 - i] = bit(format, i);
    }
    cells[n - 8][8] = !test;
    if (type >= 7) for (i = 0; i < 18; i++) {
      r = Math.floor(i / 3); c = i % 3 + n - 11;
      cells[r][c] = cells[c][r] = bit(checked(type, 12, 0x1F25), i);
    }

    // Les données montent et descendent en zigzag, par colonnes de deux, en partant d'en bas à droite.
    var index = 0, up = true;
    for (var right = n - 1; right > 0; right -= 2, up = !up) {
      if (right === 6) right--;
      for (i = 0; i < n; i++) for (c = right; c > right - 2; c--) {
        r = up ? n - 1 - i : i;
        if (cells[r][c] !== undefined) continue;
        cells[r][c] = (words[index >> 3] >>> (7 - index % 8) & 1) === 1 !== MASKS[mask](r, c);
        index++;
      }
    }
    return cells;
  }

  /** Plus le total est bas, mieux le code se lit. */
  function penalty(cells) {
    var n = cells.length, points = 0, dark = 0, r, c;
    /** Suite de cases qui ressemble à un repère d'angle, vers la droite ou vers le bas. */
    function finder(r, c, down, right) {
      for (var i = 1; i < 7; i++) if (cells[r + i * down][c + i * right] !== FINDER[i]) return false;
      return true;
    }
    for (r = 0; r < n; r++) for (c = 0; c < n; c++) {
      var on = cells[r][c], same = -1;  // La case se compte elle-même.
      for (var y = r - 1; y <= r + 1; y++) if (cells[y]) for (var x = c - 1; x <= c + 1; x++) if (cells[y][x] === on) same++;
      if (same > 5) points += same - 2;
      if (r < n - 1 && c < n - 1 && on === cells[r + 1][c] && on === cells[r][c + 1] && on === cells[r + 1][c + 1]) points += 3;
      if (on && c < n - 6 && finder(r, c, 0, 1)) points += 40;
      if (on && r < n - 6 && finder(r, c, 1, 0)) points += 40;
      if (on) dark++;
    }
    return points + Math.abs(100 * dark / n / n - 50) / 5 * 10;
  }

  // --- Image GIF, noir et blanc
  function short(value) { return [value & 0xFF, value >>> 8 & 0xFF]; }

  function ascii(text) { return text.split('').map(function (c) { return c.charCodeAt(0); }); }

  /** Compression LZW de points valant 0 ou 1. */
  function compress(pixels) {
    var codes = { 0: 0, 1: 1 }, size = 6, width = 3, out = [], buffer = 0, held = 0, run = '' + pixels[0];
    function write(code) {
      buffer |= code << held;
      for (held += width; held >= 8; held -= 8) { out.push(buffer & 0xFF); buffer >>>= 8; }
    }
    write(4);
    for (var i = 1; i < pixels.length; i++) {
      var next = run + pixels[i];
      if (codes[next] !== undefined) { run = next; continue; }
      write(codes[run]);
      if (size < 0xFFF) {
        if (size === 1 << width) width++;
        codes[next] = size++;
      }
      run = '' + pixels[i];
    }
    write(codes[run]); write(5);
    if (held > 0) out.push(buffer);
    return out;
  }

  function gif(side, pixels) {
    var data = compress(pixels), size = short(side).concat(short(side));
    var bytes = ascii('GIF87a').concat(size, [0x80, 0, 0], [0, 0, 0, 255, 255, 255], ascii(','), [0, 0, 0, 0], size, [0, 2]);
    for (var i = 0; ; i += 255) {
      var part = data.slice(i, i + 255);
      bytes = bytes.concat(part.length, part);
      if (data.length - i <= 255) break;
    }
    return bytes.concat(0, ascii(';'));
  }

  /** [type] : taille de 1 à 40, ou 0 pour la plus petite possible. */
  return function (type, level) {
    if (level !== 'M') throw new Error('Niveau de correction non fourni : ' + level);
    var bytes = [], cells = [];
    return {
      addData: function (text) { bytes = bytes.concat(ascii(text).map(function (c) { return c & 0xFF; })); },
      make: function () {
        if (!type) for (type = 1; type < 40 && 4 + countBits(type) + bytes.length * 8 > capacity(type) * 8;) type++;
        if (4 + countBits(type) + bytes.length * 8 > capacity(type) * 8) throw new Error('Texte trop long pour un QR Code');
        var words = interleave(codewords(bytes, type), type);
        var points = MASKS.map(function (_, mask) { return penalty(draw(type, words, mask, true)); });
        cells = draw(type, words, points.indexOf(Math.min.apply(null, points)), false);
      },
      getModuleCount: function () { return cells.length; },
      isDark: function (row, col) { return cells[row][col]; },
      createDataURL: function (cell, margin) {
        var side = cells.length * cell + margin * 2, pixels = [];
        for (var y = 0; y < side; y++) for (var x = 0; x < side; x++) {
          var row = cells[Math.floor((y - margin) / cell)];
          pixels.push(row && row[Math.floor((x - margin) / cell)] ? 0 : 1);
        }
        return 'data:image/gif;base64,' + btoa(gif(side, pixels).map(function (b) { return String.fromCharCode(b); }).join(''));
      }
    };
  };
})();
