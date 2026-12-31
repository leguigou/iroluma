package com.iroluma.core.look

/**
 * Place de la signature IROLUMA dans l'image. Repère : le petit côté vaut 1000, origine en haut à gauche.
 * En bas à droite à la prise de vue. Une copie préparée pour un réseau social peut la porter ailleurs.
 */
object Signature {
    const val WIDTH = 230f
    const val HEIGHT = WIDTH * 120f / 640f
    private const val MARGIN = 30f
    /** Haut d'une vidéo 9:16 que les réseaux sociaux couvrent de leur propre bandeau, en part de la hauteur. */
    private const val HEADER = .14f
    private const val TALL = 1.7f

    fun right(at: Corner) = at != Corner.TOP_LEFT && at != Corner.BOTTOM_LEFT
    fun top(at: Corner) = at == Corner.TOP_LEFT || at == Corner.TOP_RIGHT

    fun x(at: Corner, w: Float, edge: FilmBorder.Insets) = if (right(at)) w - WIDTH - MARGIN - edge.right else MARGIN + edge.left
    fun y(at: Corner, w: Float, h: Float, edge: FilmBorder.Insets) = if (!top(at)) h - HEIGHT - MARGIN - edge.bottom else maxOf(MARGIN + edge.top, if (h > w * TALL) h * HEADER else 0f)

    /**
     * Coin où ajouter la signature après coup, sans couvrir la date ni un texte déjà inscrits.
     * Sur une vidéo publiée, le bas et la droite passent sous les boutons du réseau : le haut à gauche d'abord, sauf si les témoins y sont.
     */
    fun room(written: Overlay, w: Int, h: Int, photo: Boolean): Corner {
        val k = 1000f / minOf(w, h).coerceAtLeast(1); val uw = w * k; val uh = h * k
        val edge = written.border.insets(uw, uh)
        // La place d'une date ne dépend pas de sa valeur, à un caractère près.
        val state = OsdState(OsdClock(2000, 12, 28, 22, 58, 58), 0, null, photo = photo)
        val taken = listOfNotNull(Osd.block(written, state, uw, uh, false)) + written.captions.mapNotNull { Osd.block(written, it, uw, uh, false) }
        val lit = !photo && written.indicators == Indicators.VIDEO
        val order = if (photo || lit) BELOW + ABOVE else ABOVE + BELOW
        return order.firstOrNull { c ->
            val x = x(c, uw, edge); val y = y(c, uw, uh, edge)
            !(lit && top(c)) && taken.none { it.x < x + WIDTH + GAP && it.x + it.w > x - GAP && it.y < y + HEIGHT + GAP && it.y + it.h > y - GAP }
        } ?: order.first()
    }
    private const val GAP = 12f
    private val BELOW = listOf(Corner.BOTTOM_RIGHT, Corner.BOTTOM_LEFT)
    private val ABOVE = listOf(Corner.TOP_LEFT, Corner.TOP_RIGHT)
}
