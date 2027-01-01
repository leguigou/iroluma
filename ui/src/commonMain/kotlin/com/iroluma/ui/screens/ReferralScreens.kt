package com.iroluma.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.*
import com.iroluma.core.data.QrMatrix
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.FilmStrip
import com.iroluma.ui.parts.MetalButton
import com.iroluma.ui.parts.NoticeBar
import com.iroluma.ui.parts.Page
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Notice
import com.iroluma.ui.state.Screen
import kotlinx.coroutines.launch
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
    val r by model.referrals.refusal.collectAsState()
    val text = when (r) {
        null, ReferralResult.OK, ReferralResult.REWARD, ReferralResult.FRIEND -> return
        ReferralResult.OFFLINE -> Res.string.rf_offline
        ReferralResult.CLOSED -> Res.string.rf_closed
        ReferralResult.USED -> Res.string.rf_used
        ReferralResult.UNKNOWN -> Res.string.rf_unknown
        ReferralResult.NOT_NEW -> Res.string.rf_not_new
        ReferralResult.LIMIT -> Res.string.rf_limit
        ReferralResult.MOVED -> Res.string.rf_moved
        ReferralResult.TOO_SOON -> Res.string.rf_too_soon
        ReferralResult.BUSY -> Res.string.rf_busy
        ReferralResult.SPONSOR -> Res.string.rf_is_sponsor
        ReferralResult.NONE -> Res.string.rf_none
        ReferralResult.NO_INVITE -> Res.string.rf_no_invite
        ReferralResult.NO_KEY -> Res.string.rf_no_key
    }
    Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { Text(stringResource(text), LocalSkin.current.active) }
}

/** Où en est le filleul : combien de prises il lui reste avant sa période offerte. */
@Composable
internal fun GuestProgress(model: AppModel) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val state by model.platform.referral.state.collectAsState()
    if (!state.guest) return
    Column(Modifier.fillMaxWidth().cell(skin).padding(18.dp)) {
        BasicText(stringResource(Res.string.rf_progress, "${state.takes}", "$GUEST_TAKES"), Modifier.padding(bottom = 12.dp), style = fonts.title.copy(color = skin.text, fontSize = 20.sp))
        FilmStrip(GUEST_TAKES, state.takes, 0)
        Text(stringResource(if (state.takes < GUEST_TAKES) Res.string.rf_progress_help else Res.string.rf_progress_wait))
    }
}

/** Une vue par filleul, ou par prise : développée, en attente (contour), ou vierge. Une vue de palier porte ce qu'elle ouvre. */
@Composable
private fun FilmStrip(total: Int, done: Int, waiting: Int, tiers: List<ReferralTier> = emptyList()) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current; val shape = RoundedCornerShape(3.dp)
    Column(Modifier.padding(bottom = 12.dp).clearAndSetSemantics { }, Arrangement.spacedBy(6.dp)) {
        (0 until total).chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth().height(58.dp).drawBehind {
                drawRect(Color(0xFF0B0B0C))
                val hole = Size(5.dp.toPx(), 4.dp.toPx()); val step = size.width / 30
                for (i in 0 until 30) { val x = i * step + (step - hole.width) / 2; drawRect(skin.textMuted, Offset(x, 2.dp.toPx()), hole); drawRect(skin.textMuted, Offset(x, size.height - 6.dp.toPx()), hole) }
            }.padding(vertical = 9.dp, horizontal = 2.dp)) {
                row.forEach { i ->
                    val color = when { i < done -> skin.active; else -> skin.textMuted.copy(alpha = .16f) }
                    Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 2.dp).clip(shape).background(color).then(if (i >= done && i < done + waiting) Modifier.border(2.dp, skin.active, shape) else Modifier), Alignment.Center) {
                        val tier = tiers.firstOrNull { it.guests == i + 1 }
                        if (i < done) GlyphIcon(Glyph.CHECK, Color(0xFF0B0B0C), size = 20.dp)
                        else if (tier != null) BasicText(months(tier.months), maxLines = 1, style = fonts.label.copy(color = Color.White, fontSize = 12.sp))
                    }
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** « Débloquer gratuitement » : l'accord d'abord, puis le compteur, les paliers et le lien à partager. */
@Composable
fun ReferralScreen(model: AppModel) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val state by model.platform.referral.state.collectAsState()
    val asking by model.referrals.asking.collectAsState()
    val s = state.sponsor
    Page(model, stringResource(Res.string.rf_title)) {
        Scroll {
            if (s == null) {
                Column(Modifier.fillMaxWidth().cell(skin).padding(18.dp), Arrangement.spacedBy(13.dp)) {
                    Text(stringResource(Res.string.rf_intro))
                    listOf(Res.string.rf_step1, Res.string.rf_step2, Res.string.rf_step3).forEach {
                        Row { GlyphIcon(Glyph.CHECK, skin.active, Modifier.padding(end = 12.dp), size = 20.dp); Text(stringResource(it)) }
                    }
                }
                Text(stringResource(Res.string.rf_privacy), skin.textMuted)
                MetalButton(stringResource(Res.string.rf_become), Modifier.fillMaxWidth(), !asking) { model.referrals.becomeSponsor() }
                Refusal(model)
                MetalButton(stringResource(Res.string.rf_rules), Modifier.fillMaxWidth()) { model.click(); model.platform.openLink(Site.UNLOCK) }
                Text(stringResource(Res.string.rf_lost))
                MetalButton(stringResource(Res.string.rf_recover), Modifier.fillMaxWidth()) { model.referrals.openRecover() }
            } else if (s.blocked) Text(stringResource(Res.string.rf_blocked), skin.active)
            else {
                val next = s.next; val goal = (next ?: s.tiers.last()).guests
                Column(Modifier.fillMaxWidth().cell(skin).padding(18.dp)) {
                    BasicText(stringResource(Res.string.rf_count, "${s.guests}", "$goal"), Modifier.padding(bottom = 12.dp), style = fonts.title.copy(color = skin.text, fontSize = 24.sp))
                    if (s.tiers.last().guests <= STRIP_MAX) FilmStrip(s.tiers.last().guests, s.guests, s.pending, s.tiers)
                    else Bar(skin.active to s.guests.coerceAtMost(goal).toLong(), Color.Transparent to (goal - s.guests).coerceAtLeast(0).toLong())
                    Text(if (next == null) stringResource(Res.string.rf_all) else stringResource(Res.string.rf_left, "${next.guests - s.guests}", months(next.months)))
                    if (s.pending > 0) BasicText(stringResource(Res.string.rf_pending, "${s.pending}"), Modifier.padding(top = 6.dp), style = fonts.label.copy(color = skin.textMuted))
                }
                val message = (if (s.guestDays > 0) stringResource(Res.string.rf_message, "${s.guestDays}") else stringResource(Res.string.rf_message_plain)) + " " + s.link
                MetalButton(stringResource(Res.string.rf_share), Modifier.fillMaxWidth()) { model.click(); model.platform.shareText(message) }
                QrView(remember(s.link) { model.platform.qr(s.link) }, stringResource(Res.string.rf_qr), Modifier.widthIn(max = 240.dp).fillMaxWidth().align(Alignment.CenterHorizontally))
                BasicText(stringResource(Res.string.rf_qr), Modifier.fillMaxWidth(), style = fonts.label.copy(color = skin.text, textAlign = TextAlign.Center))
                Column(Modifier.fillMaxWidth().cell(skin).padding(horizontal = 18.dp, vertical = 10.dp)) {
                    s.tiers.forEach { Entry(stringResource(Res.string.rf_tier, "${it.guests}"), months(it.months), s.guests >= it.guests) }
                    s.until?.takeIf { it > model.platform.nowMs() && it < FOREVER }?.let { Entry(stringResource(Res.string.rf_until), model.platform.formatDate(it)) }
                }
                MetalButton(stringResource(Res.string.rf_page), Modifier.fillMaxWidth()) { model.click(); model.platform.openLink(s.page) }
                Text(stringResource(Res.string.rf_page_help), skin.textMuted)
                MetalButton(stringResource(Res.string.rf_change), Modifier.fillMaxWidth()) { model.click(); model.open(Screen.Rescue) }
            }
        }
    }
}

/** Invitation reçue : rien n'est envoyé avant le bouton. */
@Composable
fun InviteScreen(model: AppModel, code: String) {
    val skin = LocalSkin.current
    val state by model.platform.referral.state.collectAsState()
    val asking by model.referrals.asking.collectAsState()
    Page(model, stringResource(Res.string.rf_invite)) {
        Scroll {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceEvenly) {
                listOf("chrome-64", "night-800", "vhs-1995").forEach { CartridgeView(model.content.profile(it), width = 88.dp) }
            }
            Box(Modifier.fillMaxWidth().cell(skin).padding(18.dp)) { Text(if (state.sponsor != null) stringResource(Res.string.rf_is_sponsor) else if (state.joined) stringResource(Res.string.rf_already) else stringResource(Res.string.rf_invited, "$GUEST_TAKES")) }
            GuestProgress(model)
            if (state.canJoin) {
                MetalButton(stringResource(Res.string.rf_accept), Modifier.fillMaxWidth(), !asking) { model.referrals.acceptInvite(code) }
                Refusal(model)
                Text(stringResource(Res.string.rf_privacy), skin.textMuted)
            }
        }
    }
}

/** « J'ai une invitation », dans les paramètres : filmer le QR Code du parrain suffit. */
@Composable
fun GuestScreen(model: AppModel) {
    val state by model.platform.referral.state.collectAsState()
    Page(model, stringResource(Res.string.rf_mine)) {
        Scroll {
            if (state.canJoin) {
                Box(Modifier.fillMaxWidth().cell(LocalSkin.current).padding(18.dp)) { Text(stringResource(Res.string.rf_guest_help, "$GUEST_TAKES")) }
                MetalButton(stringResource(Res.string.scan_title), Modifier.fillMaxWidth()) { model.referrals.filmInvite() }
                MetalButton(stringResource(Res.string.rf_paste), Modifier.fillMaxWidth()) { model.referrals.pasteInvite() }
                Refusal(model)
            } else {
                Box(Modifier.fillMaxWidth().cell(LocalSkin.current).padding(18.dp)) { Text(stringResource(if (state.sponsor != null) Res.string.rf_is_sponsor else Res.string.rf_already)) }
                GuestProgress(model)
            }
        }
    }
}

private const val STRIP_MAX = 30

/** Image nette du QR Code, à ranger dans la galerie. */
private fun qrImage(m: QrMatrix): ImageBitmap {
    val step = 16; val side = (m.size + 8) * step
    return ImageBitmap(side, side).also {
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
            drawRect(Color.White)
            for (y in 0 until m.size) for (x in 0 until m.size) if (m[x, y]) drawRect(Color.Black, Offset((x + 4f) * step, (y + 4f) * step), Size(step.toFloat(), step.toFloat()))
        }
    }
}

/** « Changer de téléphone » : la clé de secours, à filmer avec le nouveau, ou à garder en cas de perte. */
@Composable
fun RescueScreen(model: AppModel) {
    val skin = LocalSkin.current; val scope = rememberCoroutineScope()
    val state by model.platform.referral.state.collectAsState()
    val s = state.sponsor
    if (s == null) { LaunchedEffect(Unit) { model.back() }; return }
    val qr = remember(s.rescue) { model.platform.qr(s.rescue) }
    Box(Modifier.fillMaxSize()) {
        Page(model, stringResource(Res.string.rf_change)) {
            Scroll {
                Box(Modifier.fillMaxWidth().cell(skin).padding(18.dp)) { Text(stringResource(Res.string.rf_rescue)) }
                QrView(qr, stringResource(Res.string.rf_change), Modifier.widthIn(max = 260.dp).fillMaxWidth().align(Alignment.CenterHorizontally))
                Text(stringResource(Res.string.rf_rescue_secret), skin.active)
                MetalButton(stringResource(Res.string.rf_rescue_save), Modifier.fillMaxWidth()) {
                    model.click(); scope.launch { model.say(if (model.platform.saveImage(qrImage(qr), "IROLUMA-secours")) Notice.IMAGE_SAVED else Notice.NO_SPACE) }
                }
            }
        }
        NoticeBar(model, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp))
    }
}

/** « Récupérer mon parrainage » : trois situations, un bouton pour chacune. */
@Composable
fun RecoverScreen(model: AppModel) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val asking by model.referrals.asking.collectAsState()
    @Composable fun way(title: String, help: String, button: String, act: () -> Unit) = Column(Modifier.fillMaxWidth().cell(skin).padding(18.dp), Arrangement.spacedBy(10.dp)) {
        BasicText(title, Modifier.semantics { heading() }, style = fonts.title.copy(color = skin.text, fontSize = 18.sp))
        Text(help, skin.textMuted)
        MetalButton(button, Modifier.fillMaxWidth(), !asking, act)
    }
    Page(model, stringResource(Res.string.rf_recover)) {
        Scroll {
            Refusal(model)
            way(stringResource(Res.string.rf_same), stringResource(Res.string.rf_same_help), stringResource(Res.string.rf_same_do)) { model.referrals.findSponsor() }
            way(stringResource(Res.string.rf_new), stringResource(Res.string.rf_new_help), stringResource(Res.string.scan_title)) { model.click(); model.codes.scan(true) }
            way(stringResource(Res.string.rf_saved), stringResource(Res.string.rf_saved_help), stringResource(Res.string.rf_saved_do)) { model.referrals.pickRescue() }
            Text(stringResource(Res.string.rf_privacy), skin.textMuted)
        }
    }
}

/** Le QR Code de secours d'un parrain, filmé sur son nouveau téléphone. */
@Composable
fun SponsorMoveScreen(model: AppModel, key: String) {
    val skin = LocalSkin.current
    val asking by model.referrals.asking.collectAsState()
    Page(model, stringResource(Res.string.rf_title)) {
        Scroll {
            Box(Modifier.fillMaxWidth().cell(skin).padding(18.dp)) { Text(stringResource(Res.string.rf_move)) }
            MetalButton(stringResource(Res.string.rf_move_do), Modifier.fillMaxWidth(), !asking) { model.referrals.moveSponsor(key) }
            Refusal(model)
            Text(stringResource(Res.string.rf_privacy), skin.textMuted)
        }
    }
}
