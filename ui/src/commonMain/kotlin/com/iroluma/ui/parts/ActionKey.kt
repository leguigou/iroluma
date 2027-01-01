package com.iroluma.ui.parts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.iroluma.ui.design.*

/** Grande touche nommée : une icône et un mot. [lead] : celle qu'on doit voir d'abord, en émail de la couleur active du boîtier ; l'autre reste en creux sombre. Jamais en rouge : il annonce une suppression. */
@Composable
fun ActionKey(glyph: Glyph, text: String, lead: Boolean, modifier: Modifier = Modifier, height: Dp = 54.dp, onClick: () -> Unit) {
    val skin = LocalSkin.current; val source = remember { MutableInteractionSource() }; val depth = pressDepth(source)
    val ink = if (!lead) skin.text else if (skin.active.luminance() > .18f) Color(0xFF14110C) else Color.White
    Row(
        modifier.height(height).graphicsLayer { val s = 1f - depth.value * .025f; scaleX = s; scaleY = s }
            .then(if (lead) Modifier.enamel(skin.active, depth) else Modifier.cell(skin))
            .clickable(source, null, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        GlyphIcon(glyph, ink, size = if (lead) 26.dp else 22.dp)
        BasicText(text, Modifier.padding(start = 9.dp).weight(1f, fill = false), style = LocalFonts.current.engraved.copy(color = ink, fontSize = 17.sp, letterSpacing = .5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, autoSize = TextAutoSize.StepBased(11.sp, 17.sp, .5.sp))
    }
}

/** Émail bombé. */
private fun Modifier.enamel(color: Color, depth: State<Float>): Modifier = drawWithCache {
    val r = CornerRadius(9.dp.toPx()); val px = 1.dp.toPx()
    val fill = Brush.verticalGradient(listOf(lerp(color, Color.White, .16f), color, lerp(color, Color.Black, .2f)))
    val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = .55f), Color.White.copy(alpha = .08f), Color.Black.copy(alpha = .45f)))
    onDrawBehind {
        drawRoundRect(Color.Black.copy(alpha = .45f), Offset(0f, px * 2f), size, r)
        drawRoundRect(fill, cornerRadius = r)
        drawRoundRect(rim, Offset(px / 2, px / 2), Size(size.width - px, size.height - px), r, style = Stroke(px))
        if (depth.value > 0f) drawRoundRect(Color.Black, cornerRadius = r, alpha = .2f * depth.value)
    }
}
