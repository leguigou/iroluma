package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.*
import com.iroluma.ui.design.*
import com.iroluma.ui.parts.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import com.iroluma.ui.state.Screen
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private val filmBase = Color(0xFF17100B)
private val edgeInk = Color(0xFFE79A2E)

/** Planche contact : bandes de film perforées, numéros de vue exposés dans la marge. */
@Composable
fun GalleryScreen(model: AppModel) {
    val library by model.library.collectAsState()
    val favorites by model.gallery.favorites.collectAsState()
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val shown = if (favorites) library.filter { it.favorite } else library
    val place = rememberLazyListState(model.gallery.row, model.gallery.rowOffset)
    DisposableEffect(Unit) { onDispose { model.gallery.row = place.firstVisibleItemIndex; model.gallery.rowOffset = place.firstVisibleItemScrollOffset } }
    Page(model, stringResource(Res.string.gallery_title), trailing = {
        PhysicalKey({ model.click(); model.gallery.showFavorites(!favorites) }, stringResource(if (favorites) Res.string.g_all else Res.string.g_favorites), size = 40.dp) { GlyphIcon(if (favorites) Glyph.STAR_ON else Glyph.STAR, skin.buttonInk, size = 22.dp) }
        PhysicalKey({ model.click(); model.gallery.importVideo() }, stringResource(Res.string.g_import), size = 40.dp) { GlyphIcon(Glyph.IMPORT, skin.buttonInk, size = 22.dp) }
    }) {
        DevelopBand(model)
        Box(Modifier.fillMaxSize().background(Color(0xFFE9E6DF))) {
            if (shown.isEmpty()) BasicText(stringResource(Res.string.g_empty), Modifier.align(Alignment.Center).padding(44.dp), style = fonts.body.copy(color = Color(0xFF3A3630), textAlign = TextAlign.Center))
            BoxWithConstraints {
                val columns = if (maxWidth > 700.dp) 5 else 3
                val rows = shown.chunked(columns)
                LazyColumn(state = place, contentPadding = PaddingValues(top = 18.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    itemsIndexed(rows) { r, row -> Strip(model, row, r * columns, shown.size, columns) }
                }
            }
            NoticeBar(model, Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp).navigationBarsPadding(), progress = false)
        }
    }
}

/** Développements en cours ou arrêtés. Rien ne s'affiche quand tout est rangé. */
@Composable
private fun DevelopBand(model: AppModel) {
    val jobs by model.developments.jobs.collectAsState(); val export by model.platform.exporter.state.collectAsState()
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val running = export as? ExportState.Running; val stopped = jobs.count { it.stopped }
    if (running == null && stopped == 0) return
    Column(Modifier.fillMaxWidth().background(skin.panel).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
        if (running != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(stringResource(Res.string.dev_running, "${(running.progress * 100).roundToInt()} %"), style = fonts.body.copy(color = skin.text))
                val waiting = jobs.count { !it.stopped && it.id != running.jobId }
                if (waiting > 0) BasicText(stringResource(Res.string.dev_waiting, "$waiting"), style = fonts.label.copy(color = skin.textMuted))
            }
            MetalButton(stringResource(Res.string.cancel)) { model.click(); model.developments.cancelDevelopment() }
        }
        if (stopped > 0) {
            BasicText(stringResource(Res.string.dev_stopped, "$stopped"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = fonts.body.copy(color = skin.text))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                MetalButton(stringResource(Res.string.dev_drop), Modifier.weight(1f)) { model.developments.dropStoppedJobs() }
                MetalButton(stringResource(Res.string.dev_resume), Modifier.weight(1f)) { model.developments.resumeJobs() }
            }
        }
    }
}

@Composable
private fun Strip(model: AppModel, row: List<MediaEntry>, first: Int, total: Int, columns: Int) {
    val fonts = LocalFonts.current
    val ink = fonts.label.copy(color = edgeInk, fontSize = 11.sp, letterSpacing = 1.sp)
    Column(Modifier.fillMaxWidth().background(filmBase).drawBehind {
        val w = 6.5.dp.toPx(); val h = 8.dp.toPx(); val step = 13.5.dp.toPx(); val m = 4.dp.toPx()
        var x = step * .3f
        while (x < size.width) {
            drawRoundRect(Color(0xFFE9E6DF), Offset(x, m), Size(w, h), CornerRadius(1.6.dp.toPx())); drawRoundRect(Color(0xFFE9E6DF), Offset(x, size.height - m - h), Size(w, h), CornerRadius(1.6.dp.toPx())); x += step
        }
    }.padding(vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween) { BasicText("IROLUMA", style = ink); BasicText("▸ ${total - first}", style = ink) }
        Row(Modifier.padding(horizontal = 5.dp, vertical = 2.dp), Arrangement.spacedBy(5.dp)) {
            row.forEach { m -> Frame(model, m, Modifier.weight(1f)) }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
        Row(Modifier.padding(horizontal = 5.dp), Arrangement.spacedBy(5.dp)) {
            row.forEachIndexed { i, m -> BasicText("${total - first - i}" + if (m.photo) "" else "  ${formatDuration(m.durationMs)}", Modifier.weight(1f).padding(start = 6.dp), style = ink, maxLines = 1) }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun Frame(model: AppModel, m: MediaEntry, modifier: Modifier) {
    val image by produceState<ImageBitmap?>(null, m.uri) { value = model.platform.thumbnail(m.uri) }
    val film = m.profileId?.let { model.content.profile(it).fullName } ?: stringResource(Res.string.kind_imported)
    val label = "$film, ${model.platform.formatDate(m.createdAt)}" + if (m.photo) ", " + stringResource(Res.string.mode_photo) else ", ${formatDuration(m.durationMs)}"
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(3.dp)).background(Color(0xFF070504)).clickable(role = Role.Button) { model.tick(); model.open(Screen.Player(m.id)) }.semantics { contentDescription = label }) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (m.favorite) GlyphIcon(Glyph.STAR_ON, Color(0xFFF0A81C), Modifier.align(Alignment.TopEnd).padding(5.dp), size = 17.dp)
        if (m.kind == MediaKind.ORIGINAL) GlyphIcon(Glyph.DEVELOP, Color.White, Modifier.align(Alignment.BottomEnd).padding(5.dp), size = 17.dp)
    }
}
