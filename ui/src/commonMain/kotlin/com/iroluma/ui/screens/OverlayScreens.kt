package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.OverlayCode
import com.iroluma.core.data.RecipeCode
import com.iroluma.core.look.*
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Screen
import org.jetbrains.compose.resources.stringResource

/** Modèles rangés, en vignettes : on touche pour poser. */
@Composable
internal fun Templates(model: AppModel, s: AppSettings, now: OsdClock) {
    val mine = remember(s.overlays) { s.templates }; val film = model.content.profile(s.profileId)
    val origin = AppSettings().overlay.copy(order = s.overlay.order); val on = mine.firstOrNull { it.overlay == s.overlay }
    val base = stringResource(Res.string.tpl_name)
    Row(Modifier.fillMaxWidth().selectableGroup().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 12.dp), Arrangement.spacedBy(12.dp)) {
        Thumb(model, stringResource(Res.string.d_color_auto), origin.on(film), now, s.overlay == origin) { model.workshop.useOverlay(null) }
        for (t in mine) Thumb(model, t.name, t.overlay.on(film), now, t == on) { model.workshop.useOverlay(t) }
    }
    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp)) {
        if (on != null) MetalButton(stringResource(Res.string.tpl_open), Modifier.fillMaxWidth()) { model.click(); model.open(Screen.OverlayCard(on.id)) }
        else if (s.overlay != origin) MetalButton(stringResource(Res.string.tpl_save), Modifier.fillMaxWidth()) { model.click(); model.workshop.saveOverlay { i -> "$base $i" } }
        MetalButton(stringResource(Res.string.tpl_add), Modifier.fillMaxWidth()) { model.click(); model.open(Screen.OverlayAdd) }
    }
}

@Composable
private fun Thumb(model: AppModel, name: String, o: Overlay, now: OsdClock, on: Boolean, onUse: () -> Unit) {
    val skin = LocalSkin.current
    Column(Modifier.width(88.dp).selectable(on, role = Role.RadioButton) { model.click(); onUse() }, horizontalAlignment = Alignment.CenterHorizontally) {
        OverlayPicture(o, now, false, Modifier.fillMaxWidth().border(if (on) 2.dp else 1.dp, if (on) skin.active else Color.Black, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)))
        BasicText(name, Modifier.padding(vertical = 6.dp), style = LocalFonts.current.label.copy(color = if (on) skin.active else skin.text, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun OverlayPicture(o: Overlay, now: OsdClock, mark: Boolean, modifier: Modifier) = Box(modifier.aspectRatio(3f / 4).background(DAYLIGHT)) { OsdView(o, remember(now) { OsdState(now, 72, 80) }, true, true, mark, Modifier.fillMaxSize()) }

/** Modèle reçu, à regarder avant de le garder ; ou modèle rangé, à nommer, montrer et partager. */
@Composable
fun OverlayCardScreen(model: AppModel, s: AppSettings, id: String?) {
    val received by model.workshop.receivedOverlay.collectAsState()
    var last by remember(id, received) { mutableStateOf(if (id == null) received else s.templates.firstOrNull { it.id == id }) }
    s.templates.firstOrNull { it.id == id }?.let { last = it }
    val t = last
    if (t == null) { LaunchedEffect(Unit) { model.back() }; return }
    val now = remember { model.platform.clock(model.platform.nowMs()) }
    var confirm by remember { mutableStateOf(false) }; var naming by remember { mutableStateOf(false) }
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Box(Modifier.fillMaxSize()) {
        Page(model, stringResource(if (id == null) Res.string.tpl_received else Res.string.tpl_one)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(14.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
            ) {
                OverlayPicture(t.overlay.on(model.content.profile(s.profileId)), now, s.watermark, Modifier.widthIn(max = if (id == null) 300.dp else 190.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, Color.Black, RoundedCornerShape(10.dp)))
                if (id == null) {
                    BasicText(t.name, style = fonts.title.copy(color = skin.text, textAlign = TextAlign.Center))
                    MetalButton(stringResource(Res.string.tpl_use), Modifier.widthIn(max = 460.dp).fillMaxWidth()) { model.click(); model.workshop.keepOverlay() }
                } else {
                    Row(Modifier.widthIn(max = 460.dp).fillMaxWidth().heightIn(min = 52.dp).cell(skin).clickable(role = Role.Button) { model.click(); naming = true }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(stringResource(Res.string.recipe_name_label), Modifier.padding(end = 14.dp), style = fonts.label.copy(color = skin.textMuted))
                        BasicText(t.name, Modifier.weight(1f), style = fonts.title.copy(color = skin.text), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        GlyphIcon(Glyph.TUNE, skin.active, size = 20.dp)
                    }
                    QrView(remember(t.code) { model.platform.qr(t.link) }, stringResource(Res.string.body_qr, t.name), Modifier.widthIn(max = 260.dp).fillMaxWidth())
                    BasicText(stringResource(Res.string.tpl_qr_help), Modifier.widthIn(max = 460.dp), style = fonts.label.copy(color = skin.text, textAlign = TextAlign.Center))
                    Row(Modifier.widthIn(max = 460.dp).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                        MetalButton(stringResource(Res.string.delete), Modifier.weight(1f)) { model.click(); confirm = true }
                        MetalButton(stringResource(Res.string.g_share), Modifier.weight(1f)) { model.click(); model.platform.shareText(t.link) }
                    }
                }
            }
        }
        NoticeBar(model, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp))
        if (naming && id != null) TextEntry(stringResource(Res.string.recipe_name_label), t.name, null, { v -> v.replace("\n", "").take(RecipeCode.NAME_MAX) }, { naming = false }) { v -> naming = false; if (v.isNotBlank()) model.workshop.renameOverlay(id, v) }
        if (confirm && id != null) Confirm(stringResource(Res.string.tpl_delete, t.name), stringResource(Res.string.delete), { confirm = false }) { model.workshop.deleteOverlay(id) }
    }
}

@Composable
internal fun CaptionEntry(text: String, onDismiss: () -> Unit, onText: (String) -> Unit) =
    TextEntry(stringResource(Res.string.d_captions), text, stringResource(Res.string.d_caption_help), Osd::writable, onDismiss, onText)

/** Saisie d'une ligne, posée en haut de l'écran : le clavier ne la couvre jamais. */
@Composable
private fun TextEntry(label: String, text: String, help: String?, clean: (String) -> String, onDismiss: () -> Unit, onText: (String) -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current; val focus = remember { FocusRequester() }
    var v by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .66f)).clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss), Alignment.TopCenter) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(14.dp).widthIn(max = 460.dp).fillMaxWidth().cell(skin).clickable(remember { MutableInteractionSource() }, null) {}.padding(16.dp), Arrangement.spacedBy(12.dp)) {
            BasicText(label, style = fonts.label.copy(color = skin.textMuted))
            // Le curseur reste à sa place quand un caractère impossible est retiré ou remplacé.
            BasicTextField(v, { n -> val c = clean(n.text); v = if (c == n.text) n else TextFieldValue(c, TextRange((n.selection.end + c.length - n.text.length).coerceIn(0, c.length))) },
                Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label }, textStyle = fonts.title.copy(color = skin.text), singleLine = true, cursorBrush = SolidColor(skin.active),
                keyboardOptions = KeyboardOptions(capitalization = if (help != null) KeyboardCapitalization.Characters else KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onText(v.text.trim()) }))
            help?.let { BasicText(it, style = fonts.label.copy(color = skin.textMuted)) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                MetalButton(stringResource(Res.string.cancel), Modifier.weight(1f)) { onDismiss() }
                MetalButton(stringResource(Res.string.ok), Modifier.weight(1f)) { onText(v.text.trim()) }
            }
        }
    }
}

@Composable
fun OverlayAddScreen(model: AppModel) = Page(model, stringResource(Res.string.tpl_add)) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp), Arrangement.spacedBy(16.dp)) {
            BasicText(stringResource(Res.string.tpl_help), Modifier.fillMaxWidth().cell(skin).padding(20.dp), style = fonts.body.copy(color = skin.text))
            MetalButton(stringResource(Res.string.body_workshop), Modifier.fillMaxWidth()) { model.click(); model.platform.openLink(OverlayCode.WORKSHOP) }
            MetalButton(stringResource(Res.string.scan_title), Modifier.fillMaxWidth()) { model.click(); model.codes.scan(true) }
            MetalButton(stringResource(Res.string.import_image), Modifier.fillMaxWidth()) { model.click(); model.recipes.importRecipe(true) }
        }
        NoticeBar(model, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp))
    }
}
