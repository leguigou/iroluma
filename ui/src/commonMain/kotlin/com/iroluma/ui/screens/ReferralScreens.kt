package com.iroluma.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.*
import com.iroluma.ui.AppModel
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.stringResource

/** Durée d'un palier, dans la langue de l'application. */
@Composable
private fun months(m: Int) = if (m == 12) stringResource(Res.string.rf_year) else if (m == 1) stringResource(Res.string.rf_month) else stringResource(Res.string.rf_months, "$m")

@Composable
private fun Text(text: String, color: Color = LocalSkin.current.text) = BasicText(text, style = LocalFonts.current.body.copy(color = color))

@Composable
private fun Entry(label: String, value: String, done: Boolean = false) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        if (done) GlyphIcon(Glyph.CHECK, skin.active, size = 20.dp)
        BasicText(label, Modifier.weight(1f), style = fonts.body.copy(color = if (done) skin.active else skin.text))
        BasicText(value, style = fonts.body.copy(color = if (done) skin.active else skin.textMuted, textAlign = TextAlign.End))
    }
}

/** Pourquoi la demande n'a pas abouti, sous le bouton qui l'a lancée. */
@Composable
private fun Refusal(model: AppModel) {
    val r by model.refusal.collectAsState()
    val text = when (r) {
        null, ReferralResult.OK, ReferralResult.REWARD -> return
        ReferralResult.OFFLINE -> Res.string.rf_offline
        ReferralResult.CLOSED -> Res.string.rf_closed
        ReferralResult.USED -> Res.string.rf_used
        ReferralResult.UNKNOWN -> Res.string.rf_unknown
        ReferralResult.NOT_NEW -> Res.string.rf_not_new
        ReferralResult.LIMIT -> Res.string.rf_limit
        ReferralResult.MOVED -> Res.string.rf_moved
        ReferralResult.TOO_SOON -> Res.string.rf_too_soon
        ReferralResult.BUSY -> Res.string.rf_busy
    }
    Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { Text(stringResource(text), LocalSkin.current.active) }
}

/** « Débloquer gratuitement » : l'accord d'abord, puis le compteur, les paliers et le lien à partager. */
@Composable
fun ReferralScreen(model: AppModel) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val state by model.platform.referral.state.collectAsState()
    val asking by model.asking.collectAsState()
    val s = state.sponsor
    Page(model, stringResource(if (s == null) Res.string.rf_open else Res.string.rf_title)) {
        Scroll {
            if (s == null) {
                Column(Modifier.fillMaxWidth().cell(skin).padding(18.dp), Arrangement.spacedBy(13.dp)) {
                    Text(stringResource(Res.string.rf_intro))
                    listOf(Res.string.rf_step1, Res.string.rf_step2, Res.string.rf_step3).forEach {
                        Row { GlyphIcon(Glyph.CHECK, skin.active, Modifier.padding(end = 12.dp), size = 20.dp); Text(stringResource(it)) }
                    }
                }
                Text(stringResource(Res.string.rf_privacy), skin.textMuted)
                MetalButton(stringResource(Res.string.rf_become), Modifier.fillMaxWidth(), !asking) { model.becomeSponsor() }
                Refusal(model)
                MetalButton(stringResource(Res.string.rf_rules), Modifier.fillMaxWidth()) { model.click(); model.platform.openLink(SponsorKey.RULES) }
            } else if (s.blocked) Text(stringResource(Res.string.rf_blocked), skin.active)
            else {
                val next = s.next; val goal = (next ?: s.tiers.last()).guests
                Column(Modifier.fillMaxWidth().cell(skin).padding(18.dp)) {
                    BasicText(stringResource(Res.string.rf_count, "${s.guests}", "$goal"), Modifier.padding(bottom = 12.dp), style = fonts.title.copy(color = skin.text, fontSize = 24.sp))
                    Bar(skin.active to s.guests.coerceAtMost(goal).toLong(), Color.Transparent to (goal - s.guests).coerceAtLeast(0).toLong())
                    Text(if (next == null) stringResource(Res.string.rf_all) else stringResource(Res.string.rf_left, "${next.guests - s.guests}", months(next.months)))
                    if (s.pending > 0) BasicText(stringResource(Res.string.rf_pending, "${s.pending}"), Modifier.padding(top = 6.dp), style = fonts.label.copy(color = skin.textMuted))
                }
                val message = (if (s.guestDays > 0) stringResource(Res.string.rf_message, "${s.guestDays}") else stringResource(Res.string.rf_message_plain)) + " " + s.link
                MetalButton(stringResource(Res.string.rf_share), Modifier.fillMaxWidth()) { model.click(); model.platform.shareText(message) }
                Column(Modifier.fillMaxWidth().cell(skin).padding(horizontal = 18.dp, vertical = 10.dp)) {
                    s.tiers.forEach { Entry(stringResource(Res.string.rf_tier, "${it.guests}"), months(it.months), s.guests >= it.guests) }
                    s.until?.takeIf { it > model.platform.nowMs() }?.let { Entry(stringResource(Res.string.rf_until), model.platform.formatDate(it)) }
                }
                MetalButton(stringResource(Res.string.rf_page), Modifier.fillMaxWidth()) { model.click(); model.platform.openLink(s.page) }
                Text(stringResource(Res.string.rf_page_help), skin.textMuted)
            }
        }
    }
}

/** Invitation reçue : rien n'est envoyé avant le bouton. */
@Composable
fun InviteScreen(model: AppModel, code: String) {
    val skin = LocalSkin.current
    val state by model.platform.referral.state.collectAsState()
    val asking by model.asking.collectAsState()
    Page(model, stringResource(Res.string.rf_invite)) {
        Scroll {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceEvenly) {
                listOf("chrome-64", "night-800", "vhs-1995").forEach { CartridgeView(model.content.profile(it), width = 88.dp) }
            }
            Box(Modifier.fillMaxWidth().cell(skin).padding(18.dp)) { Text(stringResource(if (state.joined) Res.string.rf_already else Res.string.rf_invited)) }
            if (!state.joined) {
                MetalButton(stringResource(Res.string.rf_accept), Modifier.fillMaxWidth(), !asking) { model.acceptInvite(code) }
                Refusal(model)
                Text(stringResource(Res.string.rf_privacy), skin.textMuted)
            }
        }
    }
}

/** Le QR Code de secours d'un parrain, filmé sur son nouveau téléphone. */
@Composable
fun SponsorMoveScreen(model: AppModel, key: String) {
    val skin = LocalSkin.current
    val asking by model.asking.collectAsState()
    Page(model, stringResource(Res.string.rf_title)) {
        Scroll {
            Box(Modifier.fillMaxWidth().cell(skin).padding(18.dp)) { Text(stringResource(Res.string.rf_move)) }
            MetalButton(stringResource(Res.string.rf_move_do), Modifier.fillMaxWidth(), !asking) { model.moveSponsor(key) }
            Refusal(model)
            Text(stringResource(Res.string.rf_privacy), skin.textMuted)
        }
    }
}
