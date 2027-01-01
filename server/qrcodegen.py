# 
# QR Code generator library (Python)
# 
# Copyright (c) Project Nayuki. (MIT License)
# https://www.nayuki.io/page/qr-code-generator-library
# 
# Permission is hereby granted, free of charge, to any person obtaining a copy of
# this software and associated documentation files (the "Software"), to deal in
# the Software without restriction, including without limitation the rights to
# use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
# the Software, and to permit persons to whom the Software is furnished to do so,
# subject to the following conditions:
# - The above copyright notice and this permission notice shall be included in
#   all copies or substantial portions of the Software.
# - The Software is provided "as is", without warranty of any kind, express or
#   implied, including but not limited to the warranties of merchantability,
#   fitness for a particular purpose and noninfringement. In no event shall the
#   authors or copyright holders be liable for any claim, damages or other
#   liability, whether in an action of contract, tort or otherwise, arising from,
#   out of or in connection with the Software or the use or other dealings in the
#   Software.
#
#
# Version réduite pour IROLUMA : du texte en octets, correction moyenne ou meilleure si la place le permet.
# Retirés : modes numérique, alphanumérique et kanji, tailles et masques imposés. Les images produites sont les mêmes.

from collections import deque

LEVELS = {  # Rang dans les tables, bits de format
    "MEDIUM": (0, 0), "QUARTILE": (1, 3), "HIGH": (2, 2),
}
# Par taille, de 1 à 40 ; la case 0 ne sert pas.
ECC_PER_BLOCK = (
    (-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28),
    (-1, 13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30, 24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
    (-1, 17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24, 30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
)
BLOCKS = (
    (-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49),
    (-1, 1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18, 21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51, 53, 56, 59, 62, 65, 68),
    (-1, 1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19, 21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57, 60, 63, 66, 70, 74, 77, 81),
)
MASKS = (
    lambda x, y: (x + y) % 2,
    lambda x, y: y % 2,
    lambda x, y: x % 3,
    lambda x, y: (x + y) % 3,
    lambda x, y: (x // 3 + y // 2) % 2,
    lambda x, y: x * y % 2 + x * y % 3,
    lambda x, y: (x * y % 2 + x * y % 3) % 2,
    lambda x, y: ((x + y) % 2 + x * y % 3) % 2,
)


def qr_matrix(text):
    """QR Code d'un texte : lignes de cases, vraies si elles sont noires."""
    data = text.encode()
    version = next((v for v in range(1, 41) if _length(data, v) <= _capacity(v, "MEDIUM")), None)
    if version is None:
        raise ValueError("Texte trop long pour un QR Code")
    level = [name for name in LEVELS if _length(data, version) <= _capacity(version, name)][-1]
    return _Symbol(version, level, _codewords(data, version, _capacity(version, level))).modules


def _count_bits(version):
    return 8 if version < 10 else 16


def _length(data, version):
    """Nombre de bits du texte et de son en-tête."""
    return 4 + _count_bits(version) + 8 * len(data)


def _raw_modules(version):
    """Cases disponibles pour les données et la correction."""
    result = (16 * version + 128) * version + 64
    if version >= 2:
        aligned = version // 7 + 2
        result -= (25 * aligned - 10) * aligned - 55
        if version >= 7:
            result -= 36
    return result


def _capacity(version, level):
    """Nombre de bits de données."""
    rank = LEVELS[level][0]
    return (_raw_modules(version) // 8 - ECC_PER_BLOCK[rank][version] * BLOCKS[rank][version]) * 8


def _codewords(data, version, capacity):
    bits = f"0100{len(data):0{_count_bits(version)}b}" + "".join(f"{b:08b}" for b in data)
    bits += "0" * min(4, capacity - len(bits))
    bits += "0" * (-len(bits) % 8)
    words = bytearray(int(bits, 2).to_bytes(len(bits) // 8, "big"))
    words += (b"\xEC\x11" * (capacity // 8))[:capacity // 8 - len(words)]
    return words


# --- Correction d'erreurs de Reed-Solomon
def _multiply(x, y):
    """Produit dans GF(2^8/0x11D)."""
    z = 0
    for i in reversed(range(8)):
        z = (z << 1) ^ ((z >> 7) * 0x11D)
        z ^= ((y >> i) & 1) * x
    return z


def _divisor(degree):
    result = bytearray(degree - 1) + b"\1"
    root = 1
    for _ in range(degree):
        for j in range(degree):
            result[j] = _multiply(result[j], root)
            if j + 1 < degree:
                result[j] ^= result[j + 1]
        root = _multiply(root, 2)
    return result


def _remainder(data, divisor):
    result = bytearray(len(divisor))
    for b in data:
        factor = b ^ result.pop(0)
        result.append(0)
        for i, coefficient in enumerate(divisor):
            result[i] ^= _multiply(coefficient, factor)
    return result


class _Symbol:
    """Le dessin : repères, données, puis le masque le plus lisible."""

    def __init__(self, version, level, data):
        self.version, self.level, self.size = version, level, version * 4 + 17
        self.modules = [[False] * self.size for _ in range(self.size)]
        self.fixed = [[False] * self.size for _ in range(self.size)]
        self._draw_marks()
        self._draw_data(self._interleave(data))
        scores = []
        for mask in range(8):
            self._apply_mask(mask)
            self._draw_format(mask)
            scores.append(self._penalty())
            self._apply_mask(mask)  # Une seconde fois : le masque s'annule.
        best = scores.index(min(scores))
        self._apply_mask(best)
        self._draw_format(best)

    def _mark(self, x, y, dark):
        self.modules[y][x], self.fixed[y][x] = dark, True

    # --- Repères
    def _draw_marks(self):
        for i in range(self.size):
            self._mark(6, i, i % 2 == 0)
            self._mark(i, 6, i % 2 == 0)
        for x, y in ((3, 3), (self.size - 4, 3), (3, self.size - 4)):
            self._draw_square(x, y, 4, (2, 4))
        places = self._alignment()
        corners = ((0, 0), (0, len(places) - 1), (len(places) - 1, 0))
        for i, x in enumerate(places):
            for j, y in enumerate(places):
                if (i, j) not in corners:
                    self._draw_square(x, y, 2, (1,))
        self._draw_format(0)  # Réserve la place ; le vrai masque vient ensuite.
        self._draw_version()

    def _draw_square(self, x, y, radius, light):
        """Carrés emboîtés autour de (x, y) ; [light] : distances au centre laissées blanches."""
        for dy in range(-radius, radius + 1):
            for dx in range(-radius, radius + 1):
                if 0 <= x + dx < self.size and 0 <= y + dy < self.size:
                    self._mark(x + dx, y + dy, max(abs(dx), abs(dy)) not in light)

    def _alignment(self):
        if self.version == 1:
            return []
        count = self.version // 7 + 2
        step = 26 if self.version == 32 else (self.version * 4 + count * 2 + 1) // (count * 2 - 2) * 2
        return [6] + [self.size - 7 - i * step for i in reversed(range(count - 1))]

    def _draw_format(self, mask):
        data = rest = LEVELS[self.level][1] << 3 | mask
        for _ in range(10):
            rest = (rest << 1) ^ ((rest >> 9) * 0x537)
        bits = (data << 10 | rest) ^ 0x5412
        first = [(8, i) for i in range(6)] + [(8, 7), (8, 8), (7, 8)] + [(14 - i, 8) for i in range(9, 15)]
        second = [(self.size - 1 - i, 8) for i in range(8)] + [(8, self.size - 15 + i) for i in range(8, 15)]
        for copy in (first, second):
            for i, (x, y) in enumerate(copy):
                self._mark(x, y, bool(bits >> i & 1))
        self._mark(8, self.size - 8, True)

    def _draw_version(self):
        if self.version < 7:
            return
        rest = self.version
        for _ in range(12):
            rest = (rest << 1) ^ ((rest >> 11) * 0x1F25)
        bits = self.version << 12 | rest
        for i in range(18):
            a, b = self.size - 11 + i % 3, i // 3
            self._mark(a, b, bool(bits >> i & 1))
            self._mark(b, a, bool(bits >> i & 1))

    # --- Données
    def _interleave(self, data):
        """Ajoute sa correction à chaque bloc, puis mêle les blocs."""
        rank = LEVELS[self.level][0]
        count, ecc = BLOCKS[rank][self.version], ECC_PER_BLOCK[rank][self.version]
        raw = _raw_modules(self.version) // 8
        short, size = count - raw % count, raw // count - ecc  # Les premiers blocs ont un octet de moins.
        divisor, blocks, start = _divisor(ecc), [], 0
        for i in range(count):
            block = data[start:start + size + (i >= short)]
            start += len(block)
            blocks.append((block, _remainder(block, divisor)))
        result = bytearray(block[i] for i in range(size + 1) for block, _ in blocks if i < len(block))
        return result + bytearray(rest[i] for i in range(ecc) for _, rest in blocks)

    def _draw_data(self, data):
        """Pose les bits en zigzag, par colonnes de deux, en partant d'en bas à droite."""
        bits = (b >> i & 1 == 1 for b in data for i in reversed(range(8)))
        for right in range(self.size - 1, 0, -2):
            if right <= 6:
                right -= 1
            upward = (right + 1) & 2 == 0
            for y in reversed(range(self.size)) if upward else range(self.size):
                for x in (right, right - 1):
                    if not self.fixed[y][x]:
                        self.modules[y][x] = next(bits, False)

    def _apply_mask(self, mask):
        for y, (row, fixed) in enumerate(zip(self.modules, self.fixed)):
            for x in range(self.size):
                row[x] ^= not fixed[x] and MASKS[mask](x, y) == 0

    # --- Lisibilité : plus le total est bas, mieux le code se lit.
    def _penalty(self):
        size, modules = self.size, self.modules
        result = sum(self._line_penalty(line) for line in (*modules, *zip(*modules)))
        for a, b in zip(modules, modules[1:]):
            result += 3 * sum(a[x] == a[x + 1] == b[x] == b[x + 1] for x in range(size - 1))
        dark, total = sum(map(sum, modules)), size ** 2
        return result + 10 * ((abs(dark * 20 - total * 10) + total - 1) // total - 1)

    def _line_penalty(self, line):
        """Longues suites d'une même couleur, et suites qui ressemblent à un repère d'angle."""
        result, color, run, history = 0, False, 0, deque([0] * 7, 7)

        def close(length):
            # Le bord blanc prolonge la première suite.
            history.appendleft(length + (size if history[0] == 0 else 0))

        def finders():
            n = history[1]
            core = n > 0 and history[2] == history[4] == history[5] == n and history[3] == n * 3
            return 40 * ((core and history[0] >= n * 4 and history[6] >= n) + (core and history[6] >= n * 4 and history[0] >= n))

        size = self.size
        for cell in line:
            if cell == color:
                run += 1
                result += 3 if run == 5 else run > 5
            else:
                close(run)
                if not color:
                    result += finders()
                color, run = cell, 1
        if color:
            close(run)
            run = 0
        close(run + size)
        return result + finders()
