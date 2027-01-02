package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.FOREVER
import com.iroluma.core.data.OfferPeriod
import com.iroluma.core.data.Site
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.MetalButton
import com.iroluma.ui.parts.Page
import com.iroluma.ui.parts.pageInsets
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Scroll(content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
    Column(Modifier.widthIn(max = 620.dp).fillMaxSize().verticalScroll(rememberScrollState()).pageInsets().padding(18.dp), Arrangement.spacedBy(16.dp), content = content)
}

internal val OfferPeriod.title get() = when (this) { OfferPeriod.MONTHLY -> Res.string.p_monthly; OfferPeriod.YEARLY -> Res.string.p_yearly; OfferPeriod.LIFETIME -> Res.string.p_lifetime }

@Composable
fun PremiumScreen(model: AppModel) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val p by model.premium.collectAsState()
    LaunchedEffect(Unit) { model.platform.purchases.refresh() }
    Page(model, stringResource(Res.string.p_title)) {
        Scroll {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceEvenly) {
                listOf("chrome-64", "night-800", "vhs-1995").forEach { CartridgeView(model.content.profile(it), width = 88.dp) }
            }
            GuestProgress(model)
            Column(Modifier.fillMaxWidth().cell(skin).padding(18.dp), Arrangement.spacedBy(13.dp)) {
                listOf(Res.string.p_line_films, Res.string.p_line_bodies, Res.string.p_line_lenses, Res.string.p_line_watermark, Res.string.p_line_4k, Res.string.p_line_tools).forEach {
                    Row { GlyphIcon(Glyph.CHECK, skin.active, Modifier.padding(end = 12.dp), size = 20.dp); BasicText(stringResource(it), style = fonts.body.copy(color = skin.text)) }
                }
            }
            val referral by model.platform.referral.state.collectAsState()
            when {
                p.premium -> {
                    BasicText(stringResource(Res.string.p_active), style = fonts.body.copy(color = skin.active))
                    p.until?.let { BasicText(if (it >= FOREVER) stringResource(Res.string.p_forever) else stringResource(Res.string.p_until) + " " + model.platform.formatDate(it), style = fonts.body.copy(color = skin.text)) }
                    // Google Play ne communique pas l'échéance à une application sans serveur : on renvoie vers elle plutôt que de la deviner.
                    p.plan?.let { plan ->
                        val end = stringResource(if (plan == OfferPeriod.LIFETIME) Res.string.p_forever else if (p.renews) Res.string.p_renews else Res.string.p_ends)
                        BasicText(stringResource(plan.title) + "\n" + end, style = fonts.body.copy(color = skin.text))
                        if (plan != OfferPeriod.LIFETIME) MetalButton(stringResource(Res.string.p_manage), Modifier.fillMaxWidth()) { model.click(); model.platform.openLink("https://play.google.com/store/account/subscriptions") }
                    }
                }
                p.pending -> BasicText(stringResource(Res.string.p_pending), style = fonts.body.copy(color = skin.active))
                !model.platform.purchases.store -> Unit
                p.offers.isEmpty() -> BasicText(if (p.loading) "…" else stringResource(Res.string.p_unavailable), style = fonts.body.copy(color = skin.textMuted))
                // Les prix affichés sont ceux renvoyés par la boutique, dans la devise de l'utilisateur.
                else -> p.offers.sortedBy { it.period }.forEach { o ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).metalPlate(skin, 10.dp).clickable(role = Role.Button) { model.click(); model.platform.purchases.purchase(o.id) }.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(stringResource(o.period.title), Modifier.weight(1f), style = fonts.engraved.copy(color = skin.engraving))
                        BasicText(o.price, style = fonts.value.copy(color = skin.engraving))
                    }
                }
            }
            if (model.platform.referral.supported) {
                if (referral.sponsor == null) {
                    MetalButton(stringResource(Res.string.rf_site), Modifier.fillMaxWidth()) { model.referrals.openRules() }
                    BasicText(stringResource(Res.string.rf_site_help), style = fonts.label.copy(color = skin.textMuted))
                }
                MetalButton(stringResource(Res.string.rf_title), Modifier.fillMaxWidth()) { model.referrals.openReferral() }
            }
            if (model.platform.purchases.store) MetalButton(stringResource(Res.string.p_restore), Modifier.fillMaxWidth()) { model.click(); model.platform.purchases.restore() }
        }
    }
}

@Composable
fun PrivacyScreen(model: AppModel) = Page(model, stringResource(Res.string.s_privacy)) {
    val p = model.platform
    Scroll {
        // Seulement les échanges que cette version peut faire.
        val parts = listOfNotNull(
            Res.string.privacy_text, Res.string.privacy_store.takeIf { p.purchases.store }, Res.string.privacy_updates.takeIf { p.updates.supported },
            Res.string.privacy_seasons.takeIf { p.seasons.supported }, Res.string.privacy_unlock.takeIf { p.unlock.supported },
            Res.string.rf_privacy.takeIf { p.referral.supported }, Res.string.privacy_beta.takeIf { p.beta.supported },
        ).map { stringResource(it) }
        BasicText(parts.joinToString("\n\n"), Modifier.fillMaxWidth().cell(LocalSkin.current).padding(20.dp), style = LocalFonts.current.body.copy(color = LocalSkin.current.text))
        MetalButton(stringResource(Res.string.privacy_full), Modifier.fillMaxWidth()) { model.click(); p.openLink(Site.PRIVACY) }
    }
}

private val billing = "Google Play Billing Library — Google" to "Android Software Development Kit License"
private val components = listOf(
    "Kotlin, kotlinx.coroutines, kotlinx.serialization — JetBrains" to "Apache License 2.0",
    "Compose Multiplatform — JetBrains" to "Apache License 2.0",
    "AndroidX (CameraX, Media3, DataStore, Activity, Core) — The Android Open Source Project" to "Apache License 2.0",
    "Okio — Square, Inc." to "Apache License 2.0",
    "LiteRT, MediaPipe Face Landmarker — Google" to "Apache License 2.0",
    "ZXing core — The ZXing Authors" to "Apache License 2.0",
    "Barlow — The Barlow Project Authors" to "SIL Open Font License 1.1",
    "Yellowtail — Astigmatic (AOETI)" to "Apache License 2.0",
    "Freesound 253141, 234118, 520683, 444682, 569532, 676889, 409096" to "Creative Commons CC0 1.0",
)

@Composable
fun LicensesScreen(model: AppModel) = Page(model, stringResource(Res.string.s_licenses)) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Scroll {
        Column(Modifier.fillMaxWidth().cell(skin).padding(20.dp), Arrangement.spacedBy(16.dp)) {
            (components + listOfNotNull(billing.takeIf { model.platform.purchases.store })).forEach { (n, l) -> Column { BasicText(n, style = fonts.body.copy(color = skin.text)); BasicText(l, style = fonts.label.copy(color = skin.textMuted)) } }
        }
    }
}
