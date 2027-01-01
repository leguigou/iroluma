package com.iroluma.ui.parts

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Screen
import org.jetbrains.compose.resources.stringResource

val TUNE = 200.dp

@Composable
fun ControlCell(c: QuickControl, active: Boolean, locked: Boolean, modifier: Modifier, height: Dp = 72.dp, onClick: () -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val tint = if (active) skin.active else skin.textMuted
    Column(
        modifier.height(height).cell(skin, active).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { selected = active; if (!c.supported) disabled() }.alpha(if (c.supported) 1f else .42f).padding(horizontal = 4.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(c.label, style = fonts.label.copy(color = tint), maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Cadenas : réservé à Premium, ou fermé par l'objectif. Toucher la case dit lequel.
            if (locked || !c.supported) GlyphIcon(Glyph.LOCK, skin.textMuted, Modifier.padding(start = 3.dp), size = 13.dp)
            // Point : la valeur n'est plus celle de la pellicule.
            if (c.changed) Box(Modifier.padding(start = 5.dp).size(5.dp).background(skin.active, androidx.compose.foundation.shape.CircleShape))
        }
        Spacer(Modifier.height(3.dp))
        BasicText(c.value, style = fonts.value.copy(color = skin.text, fontSize = if (c.value.length > 9) 15.sp else 20.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ControlRuler(model: AppModel, c: QuickControl, locked: Boolean, recording: Boolean) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val message = when {
        !c.supported -> stringResource(Res.string.unsupported)
        locked -> stringResource(Res.string.premium_only)
        c.structural && recording -> stringResource(Res.string.locked_recording)
        else -> null
    }
    Box(Modifier.fillMaxWidth().height(62.dp), Alignment.Center) {
        if (message != null) {
            BasicText(message, Modifier.then(if (locked && c.supported) Modifier.clickable { model.open(Screen.Premium) } else Modifier).padding(12.dp), style = fonts.label.copy(color = if (!c.supported) skin.text else if (locked) skin.active else skin.textMuted, textAlign = TextAlign.Center))
        } else DialRuler(c.options.size, c.index.coerceAtLeast(0), c.label, c.value, { model.tick(); c.select(it) }, Modifier.padding(horizontal = 4.dp), origin = c.origin)
    }
}

@Composable
fun DarkKey(glyph: Glyph, label: String, active: Boolean = false, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(Modifier.size(44.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Button, onClick = onClick).semantics { contentDescription = label }, Alignment.Center) {
        GlyphIcon(glyph, if (active) skin.active else skin.textMuted, size = 22.dp)
    }
}

/** Comparaison avant/après : l'image brute s'affiche tant que la touche est maintenue. */
@Composable
fun CompareKey(model: AppModel, tint: Color? = null, onHold: (Boolean) -> Unit = model.camera::setBypassPreview) {
    val skin = LocalSkin.current
    val label = stringResource(Res.string.compare)
    var held by remember { mutableStateOf(false) }
    val hold by rememberUpdatedState(onHold)
    DisposableEffect(Unit) { onDispose { if (held) hold(false) } }
    Box(
        Modifier.size(44.dp).semantics { contentDescription = label; role = Role.Button; onClick { held = !held; hold(held); true } }
            .pointerInput(Unit) { detectTapGestures(onPress = { held = true; hold(true); tryAwaitRelease(); held = false; hold(false) }) },
        Alignment.Center,
    ) { GlyphIcon(Glyph.COMPARE, if (held) skin.active else tint ?: skin.textMuted, size = 22.dp) }
}
