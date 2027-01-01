package com.iroluma.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iroluma.core.model.Logo

/** Jeu d'icônes original : grille 24, trait 1,7, extrémités rondes. Un seul style dans toute l'application. */
enum class Glyph(val stroke: String = "", val fill: String = "") {
    CLOSE("M6 6L18 18M18 6L6 18"),
    BACK("M14.5 5.5L8 12L14.5 18.5"),
    CHEVRON("M9.5 6L15.5 12L9.5 18"),
    GEAR("M12 8.6A3.4 3.4 0 1 0 12 15.4A3.4 3.4 0 1 0 12 8.6ZM10.6 2.8H13.4L13.9 5.3L15.7 6.05L17.8 4.65L19.8 6.65L18.4 8.75L19.1 10.5L21.6 11V13.6L19.1 14.1L18.35 15.9L19.75 18L17.75 20L15.65 18.6L13.9 19.3L13.4 21.8H10.6L10.1 19.3L8.3 18.55L6.2 19.95L4.2 17.95L5.6 15.85L4.9 14.1L2.4 13.6V10.8L4.9 10.3L5.65 8.5L4.25 6.4L6.25 4.4L8.35 5.8L10.1 5.1Z"),
    /** Trois curseurs : les valeurs de la pellicule. */
    TUNE("M6 3.6V11.2M6 16.2V20.4M12 3.6V5.2M12 10.2V20.4M18 3.6V12.8M18 17.8V20.4M3.6 13.7H8.4M9.6 7.7H14.4M15.6 15.3H20.4"),
    GRID("M4.2 4.2H10.2V10.2H4.2ZM13.8 4.2H19.8V10.2H13.8ZM4.2 13.8H10.2V19.8H4.2ZM13.8 13.8H19.8V19.8H13.8Z"),
    UNDO("M5 9.4H14.2A5.2 5.2 0 0 1 14.2 19.8H8.6M9 5L4.6 9.4L9 13.8"),
    CARTRIDGE("M3.2 7.2H13.2V20H3.2ZM5.4 7.2V5H11V7.2M7 5V3.4H9.4V5M13.2 9H21V18.2H13.2M16 9V11M18.6 9V11M16 16.2V18.2M18.6 16.2V18.2"),
    SWITCH("M4.6 10.2A7.8 7.8 0 0 1 18.4 7.6M19.4 13.8A7.8 7.8 0 0 1 5.6 16.4", "M20.3 3.9L20.1 9.6L15.2 7.2ZM3.7 20.1L3.9 14.4L8.8 16.8Z"),
    STAR("M12 3.6L14.5 9L20.4 9.7L16 13.7L17.2 19.5L12 16.6L6.8 19.5L8 13.7L3.6 9.7L9.5 9Z"),
    STAR_ON(fill = "M12 3.2L14.7 8.8L20.8 9.5L16.3 13.7L17.5 19.8L12 16.8L6.5 19.8L7.7 13.7L3.2 9.5L9.3 8.8Z"),
    LOCK("M6 10.6H18V20H6ZM8.4 10.6V7.8A3.6 3.6 0 0 1 15.6 7.8V10.6"),
    COMPARE("M12 3.5V20.5M4 6H12V18H4Z", "M12 6H20V18H12Z"),
    SAVE("M6 3.8H18V20.4L12 16L6 20.4Z"),
    SHARE("M8.6 10.8L15.4 7M8.6 13.2L15.4 17", "M14.7 5.7A3 3 0 1 0 20.7 5.7A3 3 0 1 0 14.7 5.7ZM3.3 12A3 3 0 1 0 9.3 12A3 3 0 1 0 3.3 12ZM14.7 18.3A3 3 0 1 0 20.7 18.3A3 3 0 1 0 14.7 18.3Z"),
    TRASH("M4.6 6.6H19.4M9.4 6.4V4H14.6V6.4M6.4 6.8L7.3 20.2H16.7L17.6 6.8M10.2 10.4V16.6M13.8 10.4V16.6"),
    INFO("M12 3.6A8.4 8.4 0 1 0 12 20.4A8.4 8.4 0 1 0 12 3.6ZM12 11V16.4", "M12 6.9A1.1 1.1 0 1 0 12 9.1A1.1 1.1 0 1 0 12 6.9Z"),
    DEVELOP("M4 19.6H20M6 19.6V11H18V19.6M8.6 11V7.2H15.4V11M10.4 7.2V4H13.6V7.2"),
    IMPORT("M12 3.8V15M7.8 11.2L12 15.2L16.2 11.2M4.6 16V20.4H19.4V16"),
    PLAY(fill = "M8 4.8L19.4 12L8 19.2Z"),
    PAUSE(fill = "M7 5H10.4V19H7ZM13.6 5H17V19H13.6Z"),
    FLASH(fill = "M13.8 2.4L5 13.4H10.8L9.2 21.6L19 9.8H12.8Z"),
    FLASH_AUTO("M14.6 20.6L17.8 12.2L21 20.6M15.7 17.9H19.9", "M10.8 2.4L2.6 12.6H7.8L6.4 20.4L15.4 9.4H9.8Z"),
    FLASH_OFF("M10.2 6.8L13.8 2.8L12.8 9.8H18.6L16.4 12.6M14.2 15.2L9.4 21.2L10.8 13.4H5.2L7.6 10.4M4.2 4.2L19.8 19.8"),
    MIC_OFF("M9 5.6A3 3 0 0 1 15 6V11.4M9 9V11.5A3 3 0 0 0 13.4 14.1M5.8 11A6.2 6.2 0 0 0 15.6 16.2M12 17.4V20.6M4.4 3.6L19.6 19.6"),
    MORE(fill = "M4 12A2 2 0 1 0 8 12A2 2 0 1 0 4 12ZM10 12A2 2 0 1 0 14 12A2 2 0 1 0 10 12ZM16 12A2 2 0 1 0 20 12A2 2 0 1 0 16 12Z"),
    BODY("M3.4 7.4H8L9.4 5H14.6L16 7.4H20.6V19H3.4ZM12 9.6A3.5 3.5 0 1 0 12 16.6A3.5 3.5 0 1 0 12 9.6Z"),
    FILM_CAMERA("M3 6.8H14.4V17.2H3ZM14.4 10.6L21 7.2V16.8L14.4 13.4"),
    SEARCH("M10.6 4A6.6 6.6 0 1 0 10.6 17.2A6.6 6.6 0 1 0 10.6 4ZM15.4 15.4L20.4 20.4"),
    CHECK("M5.8 12.6L10.2 17L18.4 7.6"),
    ;

    val strokePath: Path by lazy { PathParser().parsePathString(stroke).toPath() }
    val fillPath: Path by lazy { PathParser().parsePathString(fill).toPath() }
}

@Composable
fun GlyphIcon(glyph: Glyph, color: Color, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    val stroke = remember { Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            if (glyph.stroke.isNotEmpty()) drawPath(glyph.strokePath, color, style = stroke)
            if (glyph.fill.isNotEmpty()) drawPath(glyph.fillPath, color)
        }
    }
}

/** Logotype IROLUMA : le O est le soleil. Tracés vectoriels, même géométrie que branding/ et que l'icône. */
object LogoPaths {
    val letters: Path by lazy { PathParser().parsePathString(Logo.LETTERS).toPath().apply { fillType = PathFillType.EvenOdd } }
    val sun: Path by lazy { PathParser().parsePathString(Logo.SUN).toPath() }
}

val Vermilion = Color(0xFFC8100E)

@Composable
fun IrolumaLogo(ink: Color, modifier: Modifier = Modifier, sun: Color = Vermilion, width: Dp = 160.dp) {
    Canvas(modifier.size(width, width * (Logo.HEIGHT / Logo.WIDTH))) {
        scale(size.width / Logo.WIDTH, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(LogoPaths.letters, ink)
            drawPath(LogoPaths.sun, sun)
        }
    }
}
