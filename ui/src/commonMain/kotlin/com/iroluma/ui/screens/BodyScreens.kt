package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.AppSettings
import com.iroluma.core.data.BodyCode
import com.iroluma.core.data.QrMatrix
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.AddPage
import com.iroluma.ui.parts.Confirm
import com.iroluma.ui.parts.MetalButton
import com.iroluma.ui.parts.ScrollPage
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Boîtier reçu, à essayer du regard avant de l'installer ; ou boîtier installé, à montrer et à partager. */
@Composable
fun BodyScreen(model: AppModel, s: AppSettings, id: String?) {
    val received by model.workshop.receivedBody.collectAsState()
    // Gardé pendant le fondu de sortie, quand il vient d'être supprimé.
    val b = remember(id, received) { if (id == null) received else s.customBodies.firstOrNull { it.id == id } }
    if (b == null) { LaunchedEffect(Unit) { model.back() }; return }
    val look = rememberSkins(remember(b) { listOf(b.theme) })[b.id]
    var confirm by remember { mutableStateOf(false) }
    ScrollPage(model, stringResource(if (id == null) Res.string.body_received else Res.string.body_custom), over = {
        if (confirm) Confirm(stringResource(Res.string.body_delete, b.name), stringResource(Res.string.delete), { confirm = false }) { model.workshop.deleteBody(b) }
    }) {
        look?.let { BodyPreview(it, b.name) }
        if (id == null) MetalButton(stringResource(Res.string.body_use), Modifier.widthIn(max = 460.dp).fillMaxWidth()) { model.click(); model.workshop.keepBody() }
        else ShareByCode(model, b.link, b.name, Res.string.body_qr_help) { confirm = true }
    }
}

/** Les vraies pièces de l'appareil, dans leurs matières, sans effet au toucher. */
@Composable
private fun BodyPreview(look: Skin, name: String) {
    val fonts = LocalFonts.current; val shape = RoundedCornerShape(16.dp)
    CompositionLocalProvider(LocalSkin provides look) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(shape).border(1.dp, Color.White.copy(alpha = .28f), shape).clearAndSetSemantics { contentDescription = name }
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } } },
        ) {
            Row(Modifier.fillMaxWidth().height(72.dp).metalPlate(look, 0.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                FnDial(null, {}, "")
                BasicText(name.uppercase(), Modifier.weight(1f).padding(horizontal = 10.dp), style = fonts.engraved.copy(color = look.engraving, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
                GlyphIcon(Glyph.GEAR, look.icon, size = 29.dp)
            }
            Row(Modifier.fillMaxWidth().height(176.dp).leather(look, 11.dp).padding(top = 12.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                ModeSwitch(false, "", "", true, {})
                ShutterButton(false, false, false, "", {}, {}, {})
                DialKey({}, "") { GlyphIcon(Glyph.SWITCH, look.buttonInk, size = 33.dp) }
            }
        }
    }
}

/** Ce que l'on a fait soi-même se donne par son QR Code ou son lien, ou se supprime. */
@Composable
internal fun ColumnScope.ShareByCode(model: AppModel, link: String, name: String, help: StringResource, onDelete: () -> Unit) {
    QrView(remember(link) { model.platform.qr(link) }, stringResource(Res.string.body_qr, name), Modifier.widthIn(max = 260.dp).fillMaxWidth())
    BasicText(stringResource(help), Modifier.widthIn(max = 460.dp), style = LocalFonts.current.label.copy(color = LocalSkin.current.text, textAlign = TextAlign.Center))
    Row(Modifier.widthIn(max = 460.dp).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        MetalButton(stringResource(Res.string.delete), Modifier.weight(1f)) { model.click(); onDelete() }
        MetalButton(stringResource(Res.string.g_share), Modifier.weight(1f)) { model.click(); model.platform.shareText(link) }
    }
}

@Composable
internal fun QrView(m: QrMatrix, label: String, modifier: Modifier) = Canvas(modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Color.White).semantics { contentDescription = label }) {
    // Marge de quatre modules, exigée par la norme ; pas entier, pour des bords francs.
    val step = kotlin.math.floor(size.width / (m.size + 8)); val o = kotlin.math.floor((size.width - step * m.size) / 2)
    for (y in 0 until m.size) for (x in 0 until m.size) if (m[x, y]) drawRect(Color.Black, Offset(o + x * step, o + y * step), Size(step, step))
}

@Composable
fun BodyAddScreen(model: AppModel) = AddPage(
    model, Res.string.body_add, Res.string.body_help,
    Res.string.body_workshop to { model.platform.openLink(BodyCode.WORKSHOP) },
    Res.string.scan_title to { model.codes.scan(true) },
    Res.string.import_image to { model.recipes.importRecipe(true) },
)
