package com.iroluma.core.data

import com.iroluma.core.look.*
import kotlin.io.encoding.Base64
import kotlin.math.roundToInt

/** Modèle d'incrustation, déjà vérifié. [code] en est l'écriture canonique, seule conservée. */
data class OverlayTemplate(val code: String, val name: String, val overlay: Overlay) {
    /** Le même habillage sous deux noms reste le même modèle. */
    val id get() = code.substringBefore('.')
    val link get() = OverlayCode.LINK + code
}

/**
 * Modèle d'incrustation écrit dans un lien : `https://iroluma.deloffre.fr/o/#1<octets en base 64>.<nom>`
 * Treize octets de réglages, puis les textes libres. Chaque valeur est ramenée dans ses bornes à la lecture : un code abîmé
 * ou écrit par un tiers ne donne jamais mieux ni pire que ce que l'éditeur permet.
 * `site/atelier/incrustations/osd.js` lit et écrit la même chose ; `OverlayCodeTest` vérifie que les deux s'accordent.
 * L'ordre des énumérations d'[Overlay] fait partie de cette écriture : on n'ajoute qu'à la fin.
 */
object OverlayCode {
    const val LINK = Site.URL + "/o/#"
    const val SCHEME = "iroluma://overlay"
    const val WORKSHOP = Site.URL + "/atelier/incrustations/"
    const val MAX = 30
    private const val HEAD = 13

    /** `null` si ce n'est pas un modèle d'incrustation. */
    fun parse(text: String): OverlayTemplate? {
        val t = text.trim()
        return decode(when {
            Site.path(t)?.let { it.startsWith("/o/") || it.startsWith("/atelier/incrustations/") } == true -> t.substringAfter('#', "")
            t.startsWith(SCHEME) -> t.substring(SCHEME.length).trimStart('/', '?', '#')
            else -> return null
        })
    }

    fun decode(body: String): OverlayTemplate? {
        if (body.length > 600 || !body.startsWith("1")) return null
        val x = try { Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(body.substring(1).substringBefore('.')) } catch (e: IllegalArgumentException) { return null }
        if (x.size < HEAD) return null
        fun b(i: Int) = x[i].toInt() and 255
        val captions = ArrayList<Caption>(); var i = HEAD
        while (captions.size < Osd.MAX_CAPTIONS && i + 4 <= x.size) {
            val n = b(i + 3); if (i + 4 + n > x.size) break
            val text = Osd.writable((0 until n).map { b(i + 4 + it).toChar() }.joinToString("")).trim()
            if (text.isNotEmpty()) captions += Caption(text, Spot(share(b(i)), share(b(i + 1))), percent(b(i + 2)))
            i += 4 + n
        }
        val year = (1900 + b(10)).coerceIn(1930, 2035); val month = b(11).coerceIn(1, 12)
        val chosen = b(2) and 32 != 0
        return encode(Overlay(
            style = pick(b(0) and 7), date = b(0) and 8 != 0, time = b(0) and 16 != 0, counter = b(0) and 32 != 0, order = pick(b(0) shr 6),
            corner = pick(b(1) and 7), direction = pick(b(1) shr 3 and 3), indicators = pick(b(1) shr 5 and 3), spot = if (b(1) and 128 != 0) Spot(share(b(8)), share(b(9))) else null,
            color = pick(b(2) and 7), font = pick(b(2) shr 3 and 3), tape = b(2) and 64 != 0,
            hue = (b(3) * 5) % 360, vivid = b(4).coerceAtMost(100), opacity = percent(b(5)).coerceAtLeast(.15f),
            border = FilmBorder(pick(b(6) and 7), percent(b(7)), pick(b(6) shr 3 and 3)),
            year = year.takeIf { chosen }, month = month.takeIf { chosen }, day = b(12).coerceIn(1, Osd.daysIn(year, month)).takeIf { chosen },
            captions = captions,
        ), RecipeCode.unescape(body.substringAfter('.', "")))
    }

    /** Écrit [o] ; le réglage rendu est celui que tout le monde relira. */
    fun encode(o: Overlay, name: String): OverlayTemplate {
        val label = RecipeCode.cleanName(name).ifEmpty { "IROLUMA" }
        val year = (o.year ?: 1990).coerceIn(1930, 2035); val month = (o.month ?: 1).coerceIn(1, 12); val chosen = o.year != null || o.month != null || o.day != null
        fun flag(on: Boolean, v: Int) = if (on) v else 0
        val x = ArrayList<Int>()
        x += o.style.ordinal or flag(o.date, 8) or flag(o.time, 16) or flag(o.counter, 32) or (o.order.ordinal shl 6)
        x += o.corner.ordinal or (o.direction.ordinal shl 3) or (o.indicators.ordinal shl 5) or flag(o.spot != null, 128)
        x += o.color.ordinal or (o.font.ordinal shl 3) or flag(chosen, 32) or flag(o.tape, 64)
        x += o.hue.mod(360) / 5; x += o.vivid.coerceIn(0, 100); x += hundred(o.opacity).coerceAtLeast(15)
        x += o.border.kind.ordinal or (o.border.color.ordinal shl 3); x += hundred(o.border.width)
        x += o.spot?.let { step(it.x) } ?: 0; x += o.spot?.let { step(it.y) } ?: 0
        x += if (chosen) year - 1900 else 0; x += if (chosen) month else 0; x += if (chosen) (o.day ?: 1).coerceIn(1, Osd.daysIn(year, month)) else 0
        val captions = o.captions.map { it.copy(text = Osd.writable(it.text).trim()) }.filter { it.text.isNotEmpty() }.take(Osd.MAX_CAPTIONS)
        for (c in captions) { x += step(c.spot.x); x += step(c.spot.y); x += hundred(c.size); x += c.text.length; c.text.forEach { x += it.code } }
        val code = "1" + Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(ByteArray(x.size) { x[it].toByte() }) + "." + RecipeCode.escape(label)
        fun spot(s: Spot) = Spot(share(step(s.x)), share(step(s.y)))
        return OverlayTemplate(code, label, o.copy(
            hue = o.hue.mod(360) / 5 * 5, vivid = o.vivid.coerceIn(0, 100), opacity = percent(hundred(o.opacity).coerceAtLeast(15)), spot = o.spot?.let(::spot),
            border = o.border.copy(width = percent(hundred(o.border.width))), year = year.takeIf { chosen }, month = month.takeIf { chosen }, day = (o.day ?: 1).coerceIn(1, Osd.daysIn(year, month)).takeIf { chosen },
            captions = captions.map { Caption(it.text, spot(it.spot), percent(hundred(it.size))) },
        ))
    }

    private inline fun <reified E : Enum<E>> pick(i: Int): E = enumValues<E>().let { it.getOrElse(i) { _ -> it[0] } }
    private fun step(v: Float) = (v.coerceIn(0f, 1f) * 200).roundToInt()
    private fun share(v: Int) = v.coerceAtMost(200) / 200f
    private fun hundred(v: Float) = (v.coerceIn(0f, 1f) * 100).roundToInt()
    private fun percent(v: Int) = v.coerceAtMost(100) / 100f
}
