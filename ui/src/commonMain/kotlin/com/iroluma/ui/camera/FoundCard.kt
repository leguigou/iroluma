package com.iroluma.ui.camera

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.MetalButton
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Found
import com.iroluma.ui.state.FoundKind
import org.jetbrains.compose.resources.stringResource

/** Un QR Code IROLUMA est dans le viseur : plaque à toucher pour l'ouvrir. Rien ne se passe sans ce geste. */
@Composable
fun FoundCard(model: AppModel, found: Found?, modifier: Modifier = Modifier) {
    val motion = LocalMotion.current
    var last by remember { mutableStateOf<Found?>(null) }
    if (found != null) last = found
    AnimatedVisibility(
        found != null, modifier,
        enter = if (motion) slideInVertically { -it } + fadeIn() else EnterTransition.None,
        exit = if (motion) slideOutVertically { -it } + fadeOut() else ExitTransition.None,
    ) {
        val f = last ?: return@AnimatedVisibility; val skin = LocalSkin.current; val fonts = LocalFonts.current
        Column(Modifier.widthIn(max = 372.dp).fillMaxWidth().shadow(16.dp, RoundedCornerShape(14.dp)).metalPlate(skin).padding(5.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(skin.panel).padding(start = 14.dp, end = 10.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        BasicText(stringResource(when (f.kind) { FoundKind.BODY -> Res.string.found_body; FoundKind.OVERLAY -> Res.string.tpl_found; FoundKind.RECIPE -> Res.string.found_recipe; FoundKind.UNLOCK -> Res.string.found_unlock; FoundKind.INVITE -> Res.string.rf_invite; FoundKind.SPONSOR -> Res.string.rf_title; FoundKind.TRIAL -> Res.string.s_trial; FoundKind.BETA -> Res.string.beta_title }), style = fonts.label.copy(color = skin.textMuted))
                        if (f.name.isNotEmpty()) BasicText(f.name, style = fonts.title.copy(color = skin.text, fontSize = 20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (f.premium) BasicText(stringResource(Res.string.premium_only), Modifier.padding(top = 2.dp), style = fonts.label.copy(color = skin.active))
                    }
                    val close = stringResource(Res.string.close)
                    Box(Modifier.size(48.dp).clickable(role = Role.Button) { model.codes.dismissFound() }.semantics { contentDescription = close }, Alignment.Center) { GlyphIcon(Glyph.CLOSE, skin.textMuted, size = 22.dp) }
                }
                MetalButton(stringResource(Res.string.found_open), Modifier.fillMaxWidth().padding(end = 4.dp)) { model.codes.openFound() }
            }
        }
    }
}
