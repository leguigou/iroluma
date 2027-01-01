"""QR Code en image PNG, sans bibliothèque d'images."""
import zlib

from qrcodegen import qr_matrix


def qr_png(text, scale=12, border=4):
    """QR Code en PNG noir et blanc, avec sa marge réglementaire."""
    modules = qr_matrix(text)
    side = (len(modules) + 2 * border) * scale
    margin, blank = "1" * (border * scale), "1" * side
    rows = bytearray()
    for line in [blank] * border + [margin + "".join(("0" if dark else "1") * scale for dark in row) + margin for row in modules] + [blank] * border:
        line += "0" * (-side % 8)
        rows += (b"\0" + int(line, 2).to_bytes(len(line) // 8, "big")) * scale

    def chunk(kind, data):
        return len(data).to_bytes(4, "big") + kind + data + zlib.crc32(kind + data).to_bytes(4, "big")
    header = side.to_bytes(4, "big") * 2 + bytes((1, 0, 0, 0, 0))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(bytes(rows), 9)) + chunk(b"IEND", b"")
