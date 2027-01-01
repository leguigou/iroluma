package com.iroluma.ui.parts

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.iroluma.core.camera.*
import com.iroluma.ui.design.LocalFonts
import com.iroluma.ui.design.LocalSkin
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Notice
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

@Composable
fun NoticeBar(model: AppModel, modifier: Modifier, /** Faux là où l'avancement s'affiche déjà. */ progress: Boolean = true) {
    val notice by model.notice.collectAsState()
    val export by model.platform.exporter.state.collectAsState()
    val fonts = LocalFonts.current; val skin = LocalSkin.current
    LaunchedEffect(notice?.first) { notice?.let { delay(3200); model.dismissNotice(it.first) } }
    val running = export as? com.iroluma.core.data.ExportState.Running
    val referral by model.platform.referral.state.collectAsState()
    val text = notice?.second?.let { if (it == Notice.GUEST_TAKE) stringResource(it.text, "${referral.takes}", "${com.iroluma.core.data.GUEST_TAKES}") else stringResource(it.text) } ?: running?.takeIf { progress }?.let { stringResource(Res.string.developing) + " ${(it.progress * 100).roundToInt()} %" } ?: return
    Box(modifier.padding(horizontal = 28.dp).background(skin.panel.copy(alpha = .93f), RoundedCornerShape(7.dp)).border(1.dp, skin.cellEdge, RoundedCornerShape(7.dp)).padding(horizontal = 15.dp, vertical = 9.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        BasicText(text, style = fonts.label.copy(color = skin.text, textAlign = TextAlign.Center))
    }
}

private val Notice.text get() = when (this) {
    Notice.UNSUPPORTED -> Res.string.unsupported
    Notice.SAVED -> Res.string.saved
    Notice.UNLOCKED -> Res.string.un_done
    Notice.BETA_ON -> Res.string.beta_on
    Notice.BETA_ENDED -> Res.string.beta_ended
    Notice.BETA_GIFT -> Res.string.beta_gift_notice
    Notice.REPORT_SENT -> Res.string.report_sent
    Notice.REPORT_KEPT -> Res.string.report_kept
    Notice.TRIAL_ON -> Res.string.trial_on
    Notice.UNLOCK_USED -> Res.string.un_used
    Notice.UNLOCK_UNKNOWN -> Res.string.un_unknown
    Notice.UNLOCK_OFFLINE -> Res.string.un_offline
    Notice.INVITED -> Res.string.rf_joined
    Notice.GUEST_TAKE -> Res.string.rf_progress
    Notice.GIFT -> Res.string.rf_gift
    Notice.FRIEND -> Res.string.rf_friend
    Notice.TIER_REACHED -> Res.string.rf_reached
    Notice.BE_SPONSOR -> Res.string.rf_be_sponsor
    Notice.SPONSOR_MOVED -> Res.string.rf_moved
    Notice.UP_TO_DATE -> Res.string.up_latest
    Notice.NO_SPACE -> Res.string.err_space
    Notice.INTERRUPTED -> Res.string.err_interrupted
    Notice.TOO_SHORT -> Res.string.err_short
    Notice.FAILED -> Res.string.err_record
    Notice.EXPORT_FAILED -> Res.string.err_export
    Notice.PUBLISH_FAILED -> Res.string.err_publish
    Notice.LUT_ERROR -> Res.string.err_lut
    Notice.IMPORT_ERROR -> Res.string.err_import
    Notice.HEAT -> Res.string.warn_heat
    Notice.FRAME_ENDED -> Res.string.frame_ended
    Notice.PHOTO_ONLY -> Res.string.photo_only
    Notice.FILM_ENDED -> Res.string.film_ended
    Notice.SWITCH_REFUSED -> Res.string.switch_refused
    Notice.WIDE_REFUSED -> Res.string.wide_refused
    Notice.AUDIO_LOST -> Res.string.warn_audio
    Notice.MIC_DENIED -> Res.string.mic_denied
    Notice.RECIPE_UNREADABLE -> Res.string.recipe_unreadable
    Notice.RECIPE_NEWER -> Res.string.recipe_newer
    Notice.IMAGE_SAVED -> Res.string.image_saved
    Notice.CACHE_CLEARED -> Res.string.cache_done
    Notice.CACHE_IN_USE -> Res.string.cache_partly
    Notice.BODIES_FULL -> Res.string.body_full
    Notice.OVERLAYS_FULL -> Res.string.tpl_full
    Notice.RECIPE_SAVED -> Res.string.recipe_saved
    Notice.FLASH_OFF -> Res.string.flash_off
    Notice.FLASH_AUTO -> Res.string.flash_auto
    Notice.FLASH_ON -> Res.string.flash_on
    Notice.LAMP_OFF -> Res.string.lamp_off
    Notice.FLASH_MANUAL -> Res.string.flash_manual
    Notice.LAMP_ON -> Res.string.lamp_on
    Notice.LOCKED -> Res.string.locked_recording
    Notice.DELETE_FAILED -> Res.string.g_delete_failed
    Notice.ORIGINALS_DELETED -> Res.string.org_done
}
