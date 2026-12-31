package com.iroluma.ui.camera

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.GUEST_TAKES
import com.iroluma.ui.AppModel
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.stringResource

/** Premier lancement : retrouver l'invitation d'un ami sans repasser par son navigateur. Fermée, la plaque ne revient pas. */
@Composable
fun WelcomeCard(model: AppModel, visible: Boolean, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current; val skin = LocalSkin.current; val fonts = LocalFonts.current
    AnimatedVisibility(
        visible, modifier,
        enter = if (motion) slideInVertically { -it } + fadeIn() else EnterTransition.None,
        exit = if (motion) slideOutVertically { -it } + fadeOut() else ExitTransition.None,
    ) {
        Column(Modifier.widthIn(max = 372.dp).fillMaxWidth().shadow(16.dp, RoundedCornerShape(14.dp)).metalPlate(skin).padding(5.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(skin.panel).padding(start = 14.dp, end = 10.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(stringResource(Res.string.rf_have), Modifier.weight(1f).semantics { heading() }, style = fonts.title.copy(color = skin.text, fontSize = 18.sp, lineHeight = 22.sp))
                    val close = stringResource(Res.string.close)
                    Box(Modifier.size(48.dp).clickable(role = Role.Button) { model.click(); model.dismissWelcome() }.semantics { contentDescription = close }, Alignment.Center) { GlyphIcon(Glyph.CLOSE, skin.textMuted, size = 22.dp) }
                }
                BasicText(stringResource(Res.string.rf_have_help, "$GUEST_TAKES"), Modifier.padding(end = 4.dp, bottom = 12.dp), style = fonts.label.copy(color = skin.textMuted))
                Row(Modifier.fillMaxWidth().padding(end = 4.dp), Arrangement.spacedBy(10.dp)) {
                    PlateKey(stringResource(Res.string.rf_film), false, Modifier.weight(1f)) { model.filmInvite() }
                    PlateKey(stringResource(Res.string.rf_paste), true, Modifier.weight(1.3f)) { model.pasteInvite() }
                }
            }
        }
    }
}
