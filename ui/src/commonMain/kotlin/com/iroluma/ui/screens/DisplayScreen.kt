package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.AppSettings
import com.iroluma.core.look.*
import com.iroluma.core.model.SaveMode
import com.iroluma.ui.AppModel
import com.iroluma.ui.camera.*
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.stringResource

val DisplayStyle.title get() = when (this) {
    DisplayStyle.AUTO -> Res.string.d_style_auto
    DisplayStyle.CINE -> Res.string.d_style_cine
    DisplayStyle.CAMCORDER -> Res.string.d_style_camcorder
    DisplayStyle.MINIDV -> Res.string.d_style_minidv
    DisplayStyle.DIGITAL -> Res.string.d_style_digital
    DisplayStyle.SURVEILLANCE -> Res.string.d_style_surveillance
}

private val Corner.title get() = when (this) {
    Corner.AUTO -> Res.string.d_by_camera
    Corner.BOTTOM_RIGHT -> Res.string.d_br
    Corner.BOTTOM_LEFT -> Res.string.d_bl
    Corner.TOP_RIGHT -> Res.string.d_tr
    Corner.TOP_LEFT -> Res.string.d_tl
}

/** Mots qui mènent à cet écran depuis la recherche des paramètres. */
@Composable
fun displayKeywords() = (DisplayStyle.entries.map { it.title } + listOf(Res.string.d_style, Res.string.d_color, Res.string.d_date, Res.string.d_day_time, Res.string.d_time, Res.string.d_order, Res.string.d_corner, Res.string.d_direction, Res.string.d_vertical, Res.string.d_year, Res.string.d_date_help, Res.string.d_indicators, Res.string.d_indicators_help)).map { stringResource(it) }

/** Date et affichages d'époque : l'aperçu reste en place pendant qu'on règle. */
@Composable
fun DisplayScreen(model: AppModel, s: AppSettings) {
    val o = s.overlay; val film = model.content.profile(s.profileId)
    fun change(t: (Overlay) -> Overlay) = model.edit { it.copy(overlay = t(it.overlay)) }
    val shown = o.on(film); val ratio = s.capture.format.ratio
    val now = remember { model.platform.clock(model.platform.nowMs()) }
    Page(model, stringResource(Res.string.d_title)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.padding(top = 14.dp).weight(1f, fill = false).aspectRatio(ratio, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(10.dp))
                    .background(Brush.verticalGradient(0f to Color(0xFF6D8CA6), .55f to Color(0xFFD8B892), .56f to Color(0xFF4A5B5E), 1f to Color(0xFF2B3130))).border(1.dp, Color.Black, RoundedCornerShape(10.dp)),
            ) { OsdView(shown, OsdState(now, 72, 80), true, true, s.watermark, Modifier.fillMaxSize()) }
            Column(Modifier.weight(1.2f).verticalScroll(rememberScrollState()).padding(vertical = 14.dp), Arrangement.spacedBy(18.dp)) {
                Group(stringResource(Res.string.d_look)) {
                    // En automatique, le nom de l'affichage choisi par la pellicule est donné à côté.
                    val styles = DisplayStyle.entries.map { stringResource(it.title) }
                    val auto = if (o.style == DisplayStyle.AUTO) styles[0] + " · " + stringResource(shown.style.title) else styles[0]
                    Choice(model, stringResource(Res.string.d_style), listOf(auto) + styles.drop(1), o.style.ordinal) { i -> change { it.copy(style = DisplayStyle.entries[i]) } }
                    Choice(model, stringResource(Res.string.d_color), listOf(Res.string.d_color_auto, Res.string.d_orange, Res.string.d_white, Res.string.d_yellow, Res.string.d_green, Res.string.d_red).map { stringResource(it) }, o.color.ordinal) { i -> change { it.copy(color = DisplayColor.entries[i]) } }
                }
                Group(stringResource(Res.string.d_date)) {
                    Choice(model, stringResource(Res.string.d_show), dateModes(), dateMode(shown)) { i -> change { it.withDateMode(i) } }
                    Switch(model, stringResource(Res.string.d_tape), o.tape) { on -> change { it.copy(tape = on) } }
                    // Le caméscope VHS n'a que deux écritures : « MAY.01 1988 » ou « 01.MAY 1988 ».
                    val orders = if (shown.style == DisplayStyle.CAMCORDER) listOf(DateOrder.MDY, DateOrder.DMY) else DateOrder.entries
                    Choice(model, stringResource(Res.string.d_order), orders.map { Osd.stampLines(shown.copy(date = true, time = false, order = it), now).first() }, orders.indexOf(o.order).coerceAtLeast(0)) { i -> change { it.copy(order = orders[i]) } }
                    // Le coin bas droit n'est proposé que si la signature n'y est pas.
                    val corners = Corner.entries.filter { it != Corner.BOTTOM_RIGHT || !s.watermark }
                    val place = Osd.place(shown, ratio, 1f, s.watermark)
                    Choice(model, stringResource(Res.string.d_corner), corners.map { stringResource(it.title) }, corners.indexOf(if (o.corner == Corner.AUTO) o.corner else place.corner)) { i -> change { it.copy(corner = corners[i]) } }
                    Choice(model, stringResource(Res.string.d_direction), listOf(Res.string.d_by_camera, Res.string.d_horizontal, Res.string.d_vertical).map { stringResource(it) }, o.direction.ordinal) { i -> change { it.copy(direction = Direction.entries[i]) } }
                    if (s.watermark) Note(stringResource(Res.string.d_corner_help))
                    Choice(model, stringResource(Res.string.d_year), listOf(stringResource(Res.string.d_year_real)) + years.map { "$it" }, years.indexOf(o.year) + 1) { i -> change { it.copy(year = years.getOrNull(i - 1)) } }
                    Note(stringResource(Res.string.d_date_help))
                }
                Group(stringResource(Res.string.d_indicators)) {
                    Choice(model, stringResource(Res.string.d_show), listOf(Res.string.d_none, Res.string.d_viewfinder, Res.string.d_video).map { stringResource(it) }, o.indicators.ordinal) { i -> change { it.copy(indicators = Indicators.entries[i]) } }
                    Note(stringResource(Res.string.d_indicators_help))
                    if (s.saveMode == SaveMode.ORIGINAL && shown.baked) Note(stringResource(Res.string.d_original_note))
                }
            }
        }
    }
}

private val years = listOf(1968, 1975, 1982, 1989, 1995, 1998, 2003, 2010)
