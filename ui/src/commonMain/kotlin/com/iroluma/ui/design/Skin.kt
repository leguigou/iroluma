package com.iroluma.ui.design

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.iroluma.core.model.BodyTheme
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.*

fun hex(s: String): Color {
    val v = s.removePrefix("#").toLong(16)
    return if (s.length == 9) Color(v) else Color(0xFF000000 or v)
}

/** Thème de boîtier prêt à dessiner. Les textures sont teintées une seule fois au chargement. */
@Immutable
class Skin(
    val theme: BodyTheme,
    metalTexture: ImageBitmap,
    leatherTexture: ImageBitmap,
) {
    val metalBase = hex(theme.metal.base)
    val edgeLight = hex(theme.metal.edgeLight)
    val edgeDark = hex(theme.metal.edgeDark)
    val engraving = hex(theme.engraving)
    val engravingMuted = hex(theme.engravingMuted)
    val icon = hex(theme.icon)
    val filmIcon = hex(theme.filmIcon)
    val accent = hex(theme.accent)
    val buttonTop = hex(theme.button.top)
    val buttonBottom = hex(theme.button.bottom)
    val buttonRim = hex(theme.button.rim)
    val buttonInk = hex(theme.button.ink)
    val panel = hex(theme.panel.background)
    val cell = hex(theme.panel.cell)
    val cellEdge = hex(theme.panel.cellEdge)
    val text = hex(theme.panel.text)
    val textMuted = hex(theme.panel.textMuted)
    val active = hex(theme.panel.active)
    val shadow = theme.shadowStrength
    val pageVeil = if (hex(theme.leather.base).luminance() > .03f) panel.copy(alpha = .74f) else Color.Transparent
    val stitch = theme.leather.stitch?.let(::hex)
    val metal: ShaderBrush = tinted(metalTexture, metalBase)
    val leather: ShaderBrush = tinted(leatherTexture, hex(theme.leather.base))

    private fun tinted(texture: ImageBitmap, base: Color): ShaderBrush {
        val out = ImageBitmap(texture.width, texture.height)
        val canvas = Canvas(out)
        canvas.drawRect(0f, 0f, texture.width.toFloat(), texture.height.toFloat(), Paint().apply { color = base })
        // Destination explicite : drawImage() rééchelonne selon la densité et laisserait un raccord entre les tuiles.
        val size = androidx.compose.ui.unit.IntSize(texture.width, texture.height)
        canvas.drawImageRect(texture, srcSize = size, dstSize = size, paint = Paint().apply { blendMode = BlendMode.Overlay })
        val shader = ImageShader(out, TileMode.Repeated, TileMode.Repeated)
        return object : ShaderBrush() { override fun createShader(size: Size) = shader }
    }
}

val LocalSkin = staticCompositionLocalOf<Skin> { error("Skin absent") }
val LocalFonts = staticCompositionLocalOf<Fonts> { error("Polices absentes") }
/** Faux si l'utilisateur ou le système demande de réduire les animations. */
val LocalMotion = staticCompositionLocalOf { true }

@Immutable
class Fonts(val sans: FontFamily, val script: FontFamily) {
    val title = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = 0.1.sp)
    val body = TextStyle(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp)
    val value = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
    val label = TextStyle(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 14.sp)
    val engraved = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = 0.8.sp)
    val hud = TextStyle(
        fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Color.White, fontFeatureSettings = "tnum",
        shadow = Shadow(Color(0xA0000000), blurRadius = 6f),
    )
}

@Composable
fun rememberFonts(): Fonts {
    val medium = Font(Res.font.barlow_medium, FontWeight.Medium)
    val semi = Font(Res.font.barlow_semibold, FontWeight.SemiBold)
    val script = Font(Res.font.yellowtail)
    return remember(medium, semi, script) { Fonts(FontFamily(medium, semi), FontFamily(script)) }
}

/** Les textures sont désignées par leur nom dans le JSON du thème. */
private val textures: Map<String, DrawableResource> = mapOf(
    "metal_brushed" to Res.drawable.metal_brushed,
    "metal_matte" to Res.drawable.metal_matte,
    "leather" to Res.drawable.leather,
    "leather_fine" to Res.drawable.leather_fine,
    "leather_pebble" to Res.drawable.leather_pebble,
    "leather_saffiano" to Res.drawable.leather_saffiano,
)

@Composable
fun rememberSkins(themes: List<BodyTheme>): Map<String, Skin> {
    val images = textures.mapValues { imageResource(it.value) }
    // Pendant le chargement asynchrone, imageResource renvoie un bitmap 1×1 : on attend les vraies textures.
    val ready = images.values.all { it.width > 1 }
    // Installer un boîtier ne reteinte pas les autres.
    val made = remember { HashMap<BodyTheme, Skin>() }
    return remember(ready, themes) {
        made.keys.retainAll(themes.toSet())
        if (!ready) emptyMap() else themes.associate { t ->
            t.id to made.getOrPut(t) { Skin(t, images[t.metal.texture] ?: images.getValue("metal_brushed"), images[t.leather.texture] ?: images.getValue("leather")) }
        }
    }
}
