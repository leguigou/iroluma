package com.iroluma.ui.parts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.*
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.ShareTarget
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Publier : un geste par réseau, et la signature IROLUMA assurée si l'image ne la porte pas encore. */
@Composable
internal fun PublishCard(model: AppModel, m: MediaEntry, targets: List<ShareTarget>, modifier: Modifier) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val s = model.settings.collectAsState().value ?: return
    val premium by model.premium.collectAsState(); val progress by model.sharing.preparing.collectAsState()
    // Le choix d'une publication ne change pas le réglage de l'appareil.
    var sign by remember(m.id, s.watermark) { mutableStateOf(s.watermark) }
    // Téléphone couché, la hauteur manque : les trois touches tiennent sur une ligne.
    BoxWithConstraints(modifier.fillMaxWidth().padding(12.dp)) { val wide = maxWidth > 560.dp; Column(Modifier.fillMaxWidth().cell(skin).verticalScroll(rememberScrollState()).padding(vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
        val p = progress
        if (p != null) {
            BasicText(stringResource(Res.string.pub_preparing, "${(p * 100).roundToInt()} %"), Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = fonts.body.copy(color = skin.text, textAlign = TextAlign.Center))
            MetalButton(stringResource(Res.string.cancel), Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { model.click(); model.sharing.cancelPublish() }
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) {
            for (t in targets) MetalButton(t.label, Modifier.weight(1f)) { model.sharing.publish(m, t, sign) }
            if (wide) OtherApp(model, m, Modifier.weight(1.4f))
        }
        if (m.signable) {
            if (m.isSigned) BasicText(stringResource(Res.string.pub_signed), Modifier.fillMaxWidth().padding(horizontal = 16.dp), style = fonts.label.copy(color = skin.textMuted, textAlign = TextAlign.Center))
            else SwitchRow(model, stringResource(Res.string.pub_sign), sign, locked = !premium.premium) { on -> if (on || model.requirePremium()) sign = on }
        }
        if (!wide) OtherApp(model, m, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
    } }
}

@Composable
private fun OtherApp(model: AppModel, m: MediaEntry, modifier: Modifier) = MetalButton(stringResource(Res.string.pub_other), modifier) { model.click(); model.platform.share(m.uri) }
