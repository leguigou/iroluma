package com.iroluma.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.BetaResult
import com.iroluma.core.data.Report
import com.iroluma.core.data.ReportKind
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.Confirm
import com.iroluma.ui.parts.MetalButton
import com.iroluma.ui.parts.NoticeBar
import com.iroluma.ui.parts.Page
import com.iroluma.ui.parts.seasonArt
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import org.jetbrains.compose.resources.stringResource

internal val ReportKind.title get() = when (this) { ReportKind.BUG -> Res.string.report_bug; ReportKind.CHANGE -> Res.string.report_change; ReportKind.IDEA -> Res.string.report_idea; ReportKind.OTHER -> Res.string.report_other }

@Composable
private fun Words(text: String, muted: Boolean = false) = BasicText(text, style = LocalFonts.current.body.copy(color = if (muted) LocalSkin.current.textMuted else LocalSkin.current.text))

/** Zone de saisie avec son nom au-dessus. [height] au-delà d'une ligne : plusieurs lignes. */
@Composable
private fun Field(label: String, value: String, max: Int, height: Dp = 52.dp, hint: String = "", onChange: (String) -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current; val one = height <= 52.dp
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(label, Modifier.padding(start = 6.dp).clearAndSetSemantics {}, style = fonts.label.copy(color = skin.text))
        BasicTextField(
            value, { v -> onChange((if (one) v.replace("\n", " ") else v).take(max)) }, Modifier.fillMaxWidth().semantics { contentDescription = label },
            textStyle = fonts.body.copy(color = skin.text), singleLine = one, cursorBrush = SolidColor(skin.active),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = if (one) ImeAction.Next else ImeAction.Default),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().heightIn(min = height).cell(skin).padding(horizontal = 16.dp, vertical = 14.dp)) {
                    if (value.isEmpty() && hint.isNotEmpty()) BasicText(hint, Modifier.clearAndSetSemantics {}, style = fonts.body.copy(color = skin.textMuted))
                    field()
                }
            },
        )
    }
}

/** Tout ce qu'un testeur partage, dit de la même façon avant et après son accord. */
@Composable
private fun SharedList() {
    val skin = LocalSkin.current
    Column(Modifier.fillMaxWidth().cell(skin).padding(18.dp), Arrangement.spacedBy(12.dp)) {
        BasicText(stringResource(Res.string.beta_shared), Modifier.semantics { heading() }, style = LocalFonts.current.title.copy(color = skin.text, fontSize = 18.sp))
        listOf(Res.string.beta_s1, Res.string.beta_s2, Res.string.beta_s3, Res.string.beta_s4).forEach {
            Row { GlyphIcon(Glyph.CHECK, skin.active, Modifier.padding(end = 12.dp), size = 20.dp); Words(stringResource(it)) }
        }
        Row { GlyphIcon(Glyph.CLOSE, skin.textMuted, Modifier.padding(end = 12.dp), size = 20.dp); Words(stringResource(Res.string.beta_never)) }
        Words(stringResource(Res.string.beta_keep), muted = true)
    }
}

/** QR Code de bêta-testeur : rien n'est envoyé avant la case cochée et le bouton. */
@Composable
fun BetaJoinScreen(model: AppModel, code: String) {
    val skin = LocalSkin.current
    val asking by model.betaTests.asking.collectAsState(); val refusal by model.betaTests.refusal.collectAsState()
    var name by remember { mutableStateOf("") }
    var agreed by remember { mutableStateOf(false) }
    Page(model, stringResource(Res.string.beta_title)) {
        Box(Modifier.imePadding()) { Scroll {
            Words(stringResource(Res.string.beta_intro))
            Field(stringResource(Res.string.beta_name), name, Report.NAME_MAX) { name = it }
            SharedList()
            Row(Modifier.fillMaxWidth().cell(skin, agreed).toggleable(agreed, role = Role.Checkbox) { model.tick(); agreed = it }.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(stringResource(Res.string.beta_agree), Modifier.weight(1f).padding(end = 14.dp)); SelectMark(agreed)
            }
            MetalButton(stringResource(Res.string.beta_join), Modifier.fillMaxWidth(), agreed && name.isNotBlank() && !asking) { model.betaTests.join(code, name.trim()) }
            when (refusal) {
                null, BetaResult.OK -> null
                BetaResult.UNKNOWN -> Res.string.beta_unknown
                BetaResult.TOO_EARLY -> Res.string.beta_early
                BetaResult.EXCLUDED -> Res.string.beta_excluded
                BetaResult.UNREACHABLE -> Res.string.beta_offline
            }?.let { BasicText(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = LocalFonts.current.body.copy(color = skin.active)) }
        } }
    }
}

/** « Ma participation » : jusqu'à quand, ce qui est partagé, et la sortie. */
@Composable
fun BetaScreen(model: AppModel) {
    val skin = LocalSkin.current
    val pass by model.platform.beta.pass.collectAsState()
    var leaving by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Page(model, stringResource(Res.string.beta_title)) {
            Scroll {
                pass?.let { p ->
                    Column(Modifier.fillMaxWidth().cell(skin).padding(18.dp), Arrangement.spacedBy(4.dp)) {
                        BasicText(p.name, style = LocalFonts.current.title.copy(color = skin.text, fontSize = 20.sp))
                        Words(stringResource(Res.string.season_until, model.platform.formatDate(p.until - 1)), muted = true)
                    }
                    MetalButton(stringResource(Res.string.report_title), Modifier.fillMaxWidth()) { model.betaTests.write() }
                    SharedList()
                    MetalButton(stringResource(Res.string.beta_leave), Modifier.fillMaxWidth()) { model.click(); leaving = true }
                }
            }
        }
        NoticeBar(model, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp), progress = false)
        if (leaving) Confirm(stringResource(Res.string.beta_leave_confirm), stringResource(Res.string.beta_leave), { leaving = false }) { model.betaTests.leave() }
    }
}

/** Un type, un objet, un message : rien d'autre à remplir. */
@Composable
fun ReportScreen(model: AppModel) {
    val r by model.betaTests.draft.collectAsState(); val asking by model.betaTests.asking.collectAsState()
    Page(model, stringResource(Res.string.report_title)) {
        // Le clavier recouvre l'écran sans le pousser : la page se réduit, le champ en cours reste visible.
        Box(Modifier.imePadding()) { Scroll {
            Box(Modifier.fillMaxWidth().cell(LocalSkin.current)) { Choice(model, stringResource(Res.string.report_kind), ReportKind.entries.map { stringResource(it.title) }, r.kind.ordinal) { i -> model.betaTests.edit { it.copy(kind = ReportKind.entries[i]) } } }
            Field(stringResource(Res.string.report_subject), r.subject, Report.SUBJECT_MAX) { v -> model.betaTests.edit { it.copy(subject = v) } }
            Field(stringResource(Res.string.report_message), r.message, Report.MESSAGE_MAX, 190.dp, stringResource(Res.string.report_hint)) { v -> model.betaTests.edit { it.copy(message = v) } }
            MetalButton(if (asking) "…" else stringResource(Res.string.report_send), Modifier.fillMaxWidth(), r.complete && !asking) { model.betaTests.send() }
            Words(stringResource(Res.string.report_note), muted = true)
        } }
    }
}

/** Le cadre remis à la fin du test : il est déjà rangé avec les autres, cet écran ne fait que l'annoncer. */
@Composable
fun BetaGiftScreen(model: AppModel, id: String) {
    val contents by model.contents.collectAsState(); val skin = LocalSkin.current
    val frame = contents.profile(id); val card = frame.cards.firstOrNull()
    val art = seasonArt(model, card?.art?.get(""), 1100)
    Page(model, stringResource(Res.string.beta_gift_title)) { Scroll {
        Words(stringResource(Res.string.beta_gift_text))
        if (card != null) Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 300.dp).fillMaxWidth().aspectRatio(card.width / card.height.toFloat())) {
            art?.let { Image(it, frame.name, Modifier.fillMaxSize()) }
        }
        MetalButton(stringResource(Res.string.beta_gift_use), Modifier.fillMaxWidth()) { model.betaTests.useGift(id) }
    } }
}
