package com.iroluma.core.data

import com.iroluma.core.look.*
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Recette reçue d'une autre personne, déjà vérifiée et bornée. */
data class SharedRecipe(
    val name: String,
    val filmId: String,
    val lens: LensChoice? = null,
    val adjustments: LookAdjustments = LookAdjustments(),
    /** La recette s'appuie sur une LUT, qui ne tient pas dans un QR Code. */
    val usesLut: Boolean = false,
    val lut: LutText? = null,
    val frameId: String? = null,
)

@Serializable
data class LutText(val name: String, val cube: String)

/**
 * Recette écrite dans un lien : `https://iroluma.deloffre.fr/r/#v=1&n=Tokyo%20Rain&f=night-800&g=32…`
 * Tout suit le `#`, que les navigateurs n'envoient jamais au serveur. Seul ce qui diffère de la pellicule est écrit ;
 * les clés inconnues sont ignorées, pour qu'une ancienne version lise les recettes d'une nouvelle.
 */
object RecipeCode {
    const val LINK = Site.URL + "/r/#"
    const val SCHEME = "iroluma://recipe"
    const val NAME_MAX = 32
    private const val VERSION = 1
    private val ID = Regex("[a-z0-9-]{1,40}")

    fun link(r: Recipe) = LINK + encode(r)

    fun encode(r: Recipe): String = buildString {
        append("v=$VERSION&n=").append(escape(cleanName(r.name))).append("&f=").append(r.profileId)
        r.frameId?.let { append("&fr=").append(it) }
        r.lens?.let { append("&l=").append(it.id); if (it.intensity != 1f) append("&lf=").append(pct(it.intensity)) }
        val a = r.adjustments; val d = LookAdjustments()
        fun put(k: String, v: Float?, default: Float?) { if (v != null && v != default) append("&$k=").append(pct(v)) }
        put("i", a.intensity, d.intensity); put("g", a.grain, null); put("h", a.halation, null); put("d", a.diffusion, null)
        put("vg", a.vignette, null); put("im", a.imperfections, d.imperfections); put("ex", a.exposure, 0f)
        put("ct", a.contrast, 0f); put("st", a.saturation - 1f, 0f); put("sh", a.sharpness, 0f)
        a.temperature?.let { append("&k=").append(it) }
        if (a.lutId != null) append("&u=1")
    }

    /** Lit un lien, un lien `iroluma:` ou le contenu d'un fichier `.iroluma`. `null` si ce n'est pas une recette. */
    fun parse(text: String): SharedRecipe? {
        val t = text.trim()
        if (t.startsWith("{")) return RecipeFile.read(t)
        val body = when {
            Site.path(t)?.startsWith("/r") == true -> t.substringAfter('#', "")
            t.startsWith(SCHEME) -> t.substring(SCHEME.length).trimStart('/', '?', '#')
            else -> return null
        }
        return decode(body)
    }

    internal fun decode(body: String): SharedRecipe? {
        if (body.length > 2000) return null
        val m = body.split('&').mapNotNull { p -> p.indexOf('=').takeIf { it > 0 }?.let { p.substring(0, it) to p.substring(it + 1) } }.toMap()
        if ((m["v"]?.toIntOrNull() ?: 0) < 1) return null
        val film = m["f"]?.takeIf(ID::matches) ?: return null
        fun num(k: String, min: Int, max: Int): Float? = m[k]?.toIntOrNull()?.coerceIn(min, max)?.let { it / 100f }
        val d = LookAdjustments()
        return SharedRecipe(
            name = cleanName(unescape(m["n"].orEmpty())).ifEmpty { film },
            filmId = film,
            frameId = m["fr"]?.takeIf(ID::matches),
            lens = m["l"]?.takeIf(ID::matches)?.let { LensChoice(it, num("lf", 0, 100) ?: 1f) },
            adjustments = LookAdjustments(
                intensity = num("i", 0, 100) ?: d.intensity, grain = num("g", 0, 100), halation = num("h", 0, 100), diffusion = num("d", 0, 100),
                vignette = num("vg", 0, 100), imperfections = num("im", 0, 200) ?: d.imperfections, exposure = num("ex", -200, 200) ?: 0f,
                contrast = num("ct", -100, 100) ?: 0f, saturation = 1f + (num("st", -100, 100) ?: 0f), sharpness = num("sh", -100, 100) ?: 0f,
                temperature = m["k"]?.toIntOrNull()?.coerceIn(LookAdjustments.KELVIN),
            ),
            usesLut = m["u"] == "1",
        )
    }

    fun cleanName(s: String) = s.map { if (it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069') ' ' else it }.joinToString("").trim().let { n ->
        // Jamais une moitié de caractère en fin de nom.
        if (n.length <= NAME_MAX) n else n.take(NAME_MAX).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it }
    }

    private fun pct(v: Float) = (v * 100).roundToInt()

    internal fun escape(s: String) = buildString {
        for (b in s.encodeToByteArray()) {
            val c = b.toInt() and 255; val ch = c.toChar()
            if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch in "-_.~") append(ch)
            else append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
        }
    }

    internal fun unescape(s: String): String {
        val out = ArrayList<Byte>(s.length); var i = 0
        while (i < s.length) {
            val hex = if (s[i] == '%' && i + 2 < s.length) s.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (hex != null) { out += hex.toByte(); i += 3 }
            else { if (s[i] == '+') out += 32 else s[i].toString().encodeToByteArray().forEach { out += it }; i++ }
        }
        return out.toByteArray().decodeToString()
    }
}

/** Fichier `.iroluma` : le même code, et la LUT complète quand la recette en utilise une. */
@Serializable
data class RecipeFile(val format: String = FORMAT, val recipe: String, val lut: LutText? = null) {
    companion object {
        const val FORMAT = "iroluma-recipe"
        const val EXTENSION = "iroluma"
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true; explicitNulls = false }

        fun write(r: Recipe, lut: LutText?) = json.encodeToString(serializer(), RecipeFile(recipe = RecipeCode.encode(r), lut = lut))

        internal fun read(text: String): SharedRecipe? {
            val f = try { json.decodeFromString(serializer(), text) } catch (e: IllegalArgumentException) { return null }
            if (f.format != FORMAT) return null
            // Une LUT illisible n'empêche pas de reprendre les réglages.
            val lut = f.lut?.takeIf { l -> try { CubeLut.parse(l.cube); true } catch (e: IllegalArgumentException) { false } }
            return RecipeCode.decode(f.recipe)?.let { it.copy(lut = lut?.copy(name = RecipeCode.cleanName(lut.name))) }
        }
    }
}

/** Damier d'un QR Code, sans marge. */
class QrMatrix(val size: Int, private val dark: BooleanArray) {
    operator fun get(x: Int, y: Int) = dark[y * size + x]
}
