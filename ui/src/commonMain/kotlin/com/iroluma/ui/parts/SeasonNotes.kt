package com.iroluma.ui.parts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.Season
import com.iroluma.ui.design.LocalFonts
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import kotlin.math.cos
import kotlin.math.sin
import org.jetbrains.compose.resources.stringResource

/** Dessin d'une pellicule du moment, lu une fois sur le téléphone. */
@Composable
internal fun seasonArt(model: AppModel, name: String?, side: Int = 1600): ImageBitmap? {
    val art by produceState<ImageBitmap?>(null, name, side) { value = name?.let { model.platform.seasonArt(it, side) } }
    return art
}

/** « Jusqu'au 14 févr. », puis le compte à rebours. `null` si la date ne doit pas se voir. */
@Composable
internal fun seasonNote(model: AppModel, s: Season): String? {
    val today by model.seasons.day.collectAsState(); val left = s.left(today)
    return when {
        s.kept -> stringResource(Res.string.beta_vip)
        !s.showEnd -> null
        left == 1 && s.countdown > 0 -> stringResource(Res.string.season_last)
        left in 2..s.countdown -> stringResource(Res.string.season_left, "$left")
        else -> stringResource(Res.string.season_until, model.platform.formatDay(s.until))
    }
}

/** Pastille festonnée collée sur une cartouche nouvelle. */
@Composable
internal fun NewSeal(modifier: Modifier, size: Dp) {
    val text = stringResource(Res.string.season_new); val fonts = LocalFonts.current
    Box(modifier.size(size).rotate(-10f).drawBehind {
        fun scallop(r: Float) = Path().apply {
            for (i in 0..120) { val a = i * 2 * kotlin.math.PI.toFloat() / 120; val k = r * (.95f + .05f * cos(a * 14)); val p = center + Offset(cos(a) * k, sin(a) * k); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            close()
        }
        val r = this.size.minDimension / 2
        drawPath(scallop(r), Color.Black.copy(alpha = .35f)); drawPath(scallop(r * .97f), Color(0xFFF6EBD2)); drawPath(scallop(r * .87f), Color(0xFFC8201A))
    }, Alignment.Center) {
        BasicText(text, style = fonts.value.copy(color = Color(0xFFF6EBD2), fontWeight = FontWeight.Bold, fontSize = (size.value * (if (text.length > 5) .17f else if (text.length > 3) .21f else .31f)).sp), maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
    }
}
