package com.iroluma.core.data

import com.iroluma.core.look.RecipeCode
import com.iroluma.core.model.BodyTheme
import com.iroluma.core.model.LocalizedText
import com.iroluma.core.model.LogoVariant
import kotlin.io.encoding.Base64
import kotlin.math.pow
import kotlin.math.roundToInt

/** Boîtier composé par quelqu'un, déjà vérifié. [code] en est l'écriture canonique, seule conservée. */
data class CustomBody(val code: String, val name: String, val theme: BodyTheme) {
    val id get() = theme.id
    val link get() = BodyCode.LINK + code
}

/**
 * Boîtier écrit dans un lien : `https://iroluma.deloffre.fr/b/#2z83KuUoS….Azur`
 * On n'y choisit que les matières visibles. Gravures, contours et tiroirs en sont déduits, avec un contraste garanti :
 * aucun code ne peut donner un boîtier illisible. `site/atelier/boitier.js` fait le même calcul pour l'aperçu du site ;
 * `BodyCodeTest` vérifie que les deux s'accordent.
 */
object BodyCode {
    const val LINK = "https://iroluma.deloffre.fr/b/#"
    const val SCHEME = "iroluma://body"
    const val WORKSHOP = "https://iroluma.deloffre.fr/atelier/"
    /** Chaque boîtier garde deux textures teintées en mémoire. */
    const val MAX = 20

    private val HEX = Regex("[0-9a-f]{6}")
    private val LEATHERS = listOf("leather", "leather_fine", "leather_pebble", "leather_saffiano", "metal_matte")

    /** `null` si ce n'est pas un boîtier. Une couleur absente ou abîmée reprend celle d'Heritage. */
    fun parse(text: String): CustomBody? {
        val t = text.trim()
        val body = when {
            t.startsWith("https://iroluma.deloffre.fr/b/") || t.startsWith(WORKSHOP) -> t.substringAfter('#', "")
            t.startsWith(SCHEME) -> t.substring(SCHEME.length).trimStart('/', '?', '#')
            else -> return null
        }
        return decode(body)
    }

    /**
     * Deux écritures : `2` + 21 octets en base 64 + `.` + nom, courte pour un QR Code facile à viser,
     * et la première, `v=1&n=…&m=…`, toujours lue.
     */
    fun decode(body: String): CustomBody? {
        if (body.length > 600) return null
        if (body.startsWith("2")) return short(body)
        val m = body.split('&').mapNotNull { p -> p.indexOf('=').takeIf { it > 0 }?.let { p.substring(0, it) to p.substring(it + 1) } }.toMap()
        if ((m["v"]?.toIntOrNull() ?: 0) < 1) return null
        fun color(k: String) = m[k]?.lowercase()?.takeIf(HEX::matches)
        fun num(k: String, d: Int) = m[k]?.toIntOrNull() ?: d
        val metal = color("m") ?: return null; val leather = color("c") ?: return null
        return body(m["n"].orEmpty(), metal, num("t", 0), leather, num("g", 0), color("s"), color("l") ?: "c80a0e", color("a") ?: "e8740c", color("b") ?: metal, num("k", 17), num("h", 110))
    }

    private fun short(body: String): CustomBody? {
        val x = try { Base64.UrlSafe.decode(body.substring(1).substringBefore('.')) } catch (e: IllegalArgumentException) { return null }
        if (x.size != 21) return null
        fun byte(i: Int) = x[i].toInt() and 255
        fun color(i: Int) = (i * 3 until i * 3 + 3).joinToString("") { byte(it).toString(16).padStart(2, '0') }
        val f = byte(18)
        return body(body.substringAfter('.', ""), color(0), f and 3, color(1), f shr 2 and 7, if (f and 32 != 0) color(5) else null, color(2), color(3), color(4), byte(19), byte(20))
    }

    private fun body(n: String, metal: String, t: Int, leather: String, g: Int, stitch: String?, lacquer: String, accent: String, key: String, k: Int, h: Int): CustomBody {
        val name = RecipeCode.cleanName(RecipeCode.unescape(n)).ifEmpty { "IROLUMA" }
        val finish = t.coerceIn(0, 2); val grain = g.coerceIn(LEATHERS.indices); val corner = k.coerceIn(5, 50); val knurls = h.coerceIn(40, 160)
        // L'identifiant suit la première écriture : un boîtier installé avant la courte reste le même.
        val id = "my-" + hash("v=1&n=" + RecipeCode.escape(name) + "&m=$metal&t=$finish&c=$leather&g=$grain" + (stitch?.let { "&s=$it" } ?: "") + "&l=$lacquer&a=$accent&b=$key&k=$corner&h=$knurls")
        val bytes = (metal + leather + lacquer + accent + key + (stitch ?: "000000")).chunked(2) { it.toString().toInt(16).toByte() } + listOf(finish or (grain shl 2) or (if (stitch != null) 32 else 0), corner, knurls).map { it.toByte() }
        val code = "2" + Base64.UrlSafe.encode(bytes.toByteArray()) + "." + RecipeCode.escape(name)
        return CustomBody(code, name, theme(id, name, metal, finish, leather, grain, stitch, lacquer, accent, key, corner, knurls))
    }

    private fun theme(id: String, name: String, metal: String, finish: Int, leather: String, grain: Int, stitch: String?, lacquer: String, accent: String, key: String, corner: Int, knurls: Int): BodyTheme {
        val m = rgb(metal); val c = rgb(leather); val l = rgb(lacquer); val b = rgb(key); val a = rgb(accent)
        val shine = minOf(1.0, lum(m) * 2)
        val ink = ink(m)
        // Le dégradé des touches se resserre jusqu'à ce que leur gravure se lise en haut comme en bas.
        val keyInk = ink(b); var spread = 1.0
        while (spread > 0 && minOf(contrast(keyInk, mix(b, WHITE, .55 * spread)), contrast(keyInk, mix(b, BLACK, .2 * spread))) < 4.5) spread -= .125
        val cell = mix(c, NIGHT, .74)
        val none = LocalizedText(emptyMap())
        return BodyTheme(
            id = id, name = name, description = none, inspiration = none,
            metal = BodyTheme.Metal(if (finish == 0) "metal_brushed" else "metal_matte", hex(m), hex(mix(m, WHITE, .25 + .65 * shine)), hex(mix(m, BLACK, .5)), listOf(.55f, .3f, .7f)[finish], finish == 2),
            leather = BodyTheme.Leather(LEATHERS[grain], hex(c), stitch?.let { hex(rgb(it)) }),
            engraving = hex(ink), engravingMuted = hex(fade(ink, m, .3, 3.0)), icon = hex(ink), filmIcon = hex(ink), accent = hex(a),
            button = BodyTheme.ButtonMaterial(hex(mix(b, WHITE, .55 * spread)), hex(mix(b, BLACK, .2 * spread)), hex(mix(b, BLACK, .45)), finish == 0, hex(keyInk), corner / 100f),
            shutter = BodyTheme.Shutter(hex(l), hex(mix(l, BLACK, .5)), hex(mix(l, WHITE, .5)), hex(mix(m, WHITE, .35 + .4 * shine)), hex(mix(m, BLACK, .6)), knurls),
            panel = BodyTheme.Panel(hex(mix(c, NIGHT, .86)), hex(cell), hex(mix(c, NIGHT, .55)), hex(PAPER), hex(fade(PAPER, cell, .3, 4.5)), hex(lift(a, cell))),
            shadowStrength = .55f, logo = if (lum(ink) < .5) LogoVariant.DARK_ON_LIGHT else LogoVariant.LIGHT_ON_DARK,
        )
    }

    // --- Couleurs : entiers arrondis à chaque étape, pour un résultat identique en JavaScript.
    private val WHITE = intArrayOf(255, 255, 255); private val BLACK = intArrayOf(0, 0, 0)
    private val NIGHT = intArrayOf(14, 13, 12); private val PAPER = intArrayOf(247, 242, 234); private val SOOT = intArrayOf(23, 18, 14)

    private fun rgb(h: String) = IntArray(3) { h.substring(it * 2, it * 2 + 2).toInt(16) }
    private fun hex(c: IntArray) = "#" + c.joinToString("") { it.toString(16).padStart(2, '0') }.uppercase()
    private fun mix(a: IntArray, b: IntArray, t: Double) = IntArray(3) { (a[it] + (b[it] - a[it]) * t).roundToInt() }
    private fun lum(c: IntArray): Double {
        fun f(v: Int): Double { val x = v / 255.0; return if (x <= .03928) x / 12.92 else ((x + .055) / 1.055).pow(2.4) }
        return .2126 * f(c[0]) + .7152 * f(c[1]) + .0722 * f(c[2])
    }
    private fun contrast(a: IntArray, b: IntArray): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + .05) / (minOf(x, y) + .05) }
    /** Gravure sombre ou claire ; noir ou blanc purs quand la matière est entre les deux. */
    private fun ink(on: IntArray): IntArray {
        val dark = contrast(BLACK, on) >= contrast(WHITE, on); val soft = if (dark) SOOT else PAPER
        return if (contrast(soft, on) >= 6) soft else if (dark) BLACK else WHITE
    }
    private fun fade(ink: IntArray, on: IntArray, by: Double, min: Double): IntArray {
        var t = by
        while (t > 0 && contrast(mix(ink, on, t), on) < min) t -= .0625
        return mix(ink, on, maxOf(t, 0.0))
    }
    private fun lift(c: IntArray, on: IntArray): IntArray {
        var t = 0.0
        while (t < 1 && contrast(mix(c, WHITE, t), on) < 4.5) t += .0625
        return mix(c, WHITE, t)
    }
    private fun hash(s: String): String { var h = -0x7ee3623b; for (ch in s) { h = h xor ch.code; h *= 16777619 }; return h.toUInt().toString(16) }
}
