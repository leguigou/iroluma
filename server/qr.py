"""QR Code en image PNG, sans bibliothèque d'images."""
import zlib

from qrcodegen import QrCode


def qr_png(text, scale=12, border=4):
    """QR Code en PNG noir et blanc, avec sa marge réglementaire."""
    qr = QrCode.encode_text(text, QrCode.Ecc.MEDIUM)
    side = (qr.get_size() + 2 * border) * scale
    rows = bytearray()
    for y in range(-border, qr.get_size() + border):
        line = "".join(("0" if qr.get_module(x, y) else "1") * scale for x in range(-border, qr.get_size() + border))
        line += "0" * (-side % 8)
        rows += (b"\0" + int(line, 2).to_bytes(len(line) // 8, "big")) * scale

    def chunk(kind, data):
        return len(data).to_bytes(4, "big") + kind + data + zlib.crc32(kind + data).to_bytes(4, "big")
    header = side.to_bytes(4, "big") * 2 + bytes((1, 0, 0, 0, 0))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(bytes(rows), 9)) + chunk(b"IEND", b"")
