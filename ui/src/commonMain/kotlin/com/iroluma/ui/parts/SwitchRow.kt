package com.iroluma.ui.parts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.iroluma.ui.design.*
import com.iroluma.ui.state.AppModel

/** Interrupteur à glissière mécanique. */
@Composable
fun SwitchRow(model: AppModel, label: String, value: Boolean, locked: Boolean = false, onChange: (Boolean) -> Unit) {
    val skin = LocalSkin.current
    val f by animateFloatAsState(if (value) 1f else 0f, label = "switch")
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(value, role = Role.Switch) { model.click(); onChange(it) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, Modifier.weight(1f).padding(end = 12.dp), style = LocalFonts.current.body.copy(color = if (locked) skin.textMuted else skin.text))
        if (locked) GlyphIcon(Glyph.LOCK, skin.textMuted, Modifier.padding(end = 8.dp), size = 19.dp)
        Box(Modifier.size(50.dp, 26.dp).alpha(if (locked) .4f else 1f).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Color(0xFF0B0B0C), cornerRadius = r); drawRoundRect(skin.active.copy(alpha = .85f * f), cornerRadius = r)
            drawRoundRect(Color.Black.copy(alpha = .6f), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            val k = size.height * .42f; val cx = size.height / 2 + (size.width - size.height) * f
            drawCircle(Color.Black.copy(alpha = .4f), k * 1.1f, Offset(cx, size.height / 2 + 1.dp.toPx()))
            drawCircle(Brush.verticalGradient(listOf(Color(0xFFF7F6F4), Color(0xFF9A9998))), k, Offset(cx, size.height / 2))
            for (i in -1..1) drawLine(Color(0xFF77767A), Offset(cx + i * k * .32f, size.height * .36f), Offset(cx + i * k * .32f, size.height * .64f), 1.dp.toPx())
        })
    }
}
