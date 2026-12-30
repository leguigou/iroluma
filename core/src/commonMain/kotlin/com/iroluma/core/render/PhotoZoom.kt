package com.iroluma.core.render

/** Agrandissement d'une photo à l'écran. [x] et [y] : décalage de son centre, en points d'écran. */
data class PhotoZoom(val scale: Float = 1f, val x: Float = 0f, val y: Float = 0f) {
    val zoomed get() = scale > 1.01f

    /** Le point de l'image sous les doigts, ([cx], [cy]) depuis le centre de l'écran, y reste. */
    fun by(factor: Float, cx: Float = 0f, cy: Float = 0f, dx: Float = 0f, dy: Float = 0f): PhotoZoom {
        val s = (scale * factor).coerceIn(1f, MAX); val k = s / scale
        return PhotoZoom(s, (x - cx) * k + cx + dx, (y - cy) * k + cy + dy)
    }

    /** L'image ne quitte jamais son bord : pas de vide d'un côté tant qu'elle dépasse de l'autre. [w] et [h] : image à l'échelle 1. */
    fun within(w: Float, h: Float, viewW: Float, viewH: Float): PhotoZoom {
        val mx = ((w * scale - viewW) / 2).coerceAtLeast(0f); val my = ((h * scale - viewH) / 2).coerceAtLeast(0f)
        return copy(x = x.coerceIn(-mx, mx), y = y.coerceIn(-my, my))
    }

    /** Double appui : agrandit là où l'on touche, ou revient à l'image entière. */
    fun toggled(cx: Float, cy: Float) = if (zoomed) PhotoZoom() else by(TAP, cx, cy)
    fun towards(o: PhotoZoom, f: Float) = PhotoZoom(scale + (o.scale - scale) * f, x + (o.x - x) * f, y + (o.y - y) * f)

    companion object { const val MAX = 8f; const val TAP = 2.5f }
}
