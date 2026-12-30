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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.core.data.*
import com.iroluma.ui.*
import com.iroluma.ui.camera.NoticeBar
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.stringResource

/** Place prise par les photos, les vidéos et les fichiers provisoires, celle qui reste sur le téléphone, et de quoi faire le ménage. */
@Composable
fun CacheScreen(model: AppModel) {
    val info by model.storage.collectAsState(); val library by model.library.collectAsState()
    LaunchedEffect(Unit) { model.readStorage() }
    var confirm by remember { mutableStateOf(false) }; var confirmOriginals by remember { mutableStateOf(false) }
    val jobs by model.jobs.collectAsState(); val spare = remember(library, jobs) { Library(entries = library, jobs = jobs).spareOriginals }
    val spareBytes = spare.sumOf { if (it.original != null) it.originalBytes else it.sizeBytes }
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Box(Modifier.fillMaxSize()) {
        Page(model, stringResource(Res.string.cache_title)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(14.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
            ) {
                val i = info ?: return@Column
                val photos = remember(library) { MediaUsage.of(library) { it.photo } }; val videos = remember(library) { MediaUsage.of(library) { !it.photo } }
                val originals = remember(library) { MediaUsage.of(library) { it.kind == MediaKind.ORIGINAL }.let { o -> val p = library.filter { it.original != null }; o.copy(count = o.count + p.size, bytes = o.bytes + p.sumOf { it.originalBytes }) } }
                val app = photos.bytes + videos.bytes + i.used
                Plate {
                    Total(stringResource(Res.string.sto_app), app)
                    Bar(PHOTOS to photos.bytes, VIDEOS to videos.bytes, TEMPORARY to i.used)
                    Line(stringResource(Res.string.sto_photos), photos.bytes, PHOTOS, "${photos.count}")
                    Line(stringResource(Res.string.sto_videos), videos.bytes, VIDEOS, if (videos.count > 0) "${videos.count} · ${formatLongDuration(videos.durationMs)}" else "0")
                    if (originals.count > 0) Line(stringResource(Res.string.sto_originals), originals.bytes, null, "${originals.count}")
                    Line(stringResource(Res.string.sto_cache), i.used, TEMPORARY)
                    if (spare.isNotEmpty()) MetalButton(stringResource(Res.string.org_free, formatBytes(spareBytes)), Modifier.padding(top = 10.dp).fillMaxWidth()) { model.click(); confirmOriginals = true }
                }
                Plate {
                    Total(stringResource(Res.string.cache_disk), i.total)
                    val other = (i.total - i.free - app).coerceAtLeast(0)
                    Bar(APP to app, OTHERS to other, Color.Transparent to i.free)
                    Line(stringResource(Res.string.sto_app_short), app, APP); Line(stringResource(Res.string.sto_others), other, OTHERS)
                    Line(stringResource(Res.string.s_free_space), i.free, Color.Transparent)
                }
                Plate {
                    Total(stringResource(Res.string.cache_size), i.used)
                    if (model.platform.updates.supported) Line(stringResource(Res.string.cache_updates), i.cache[CacheKind.UPDATES] ?: 0)
                    Line(stringResource(Res.string.cache_exports), i.cache[CacheKind.EXPORTS] ?: 0)
                    Line(stringResource(Res.string.cache_shared), i.cache[CacheKind.SHARED] ?: 0)
                    Line(stringResource(Res.string.cache_other), i.cache[CacheKind.OTHER] ?: 0)
                }
                BasicText(stringResource(Res.string.cache_safe), Modifier.widthIn(max = 460.dp).padding(horizontal = 6.dp), style = fonts.label.copy(color = skin.text))
                MetalButton(stringResource(Res.string.s_clear_cache), Modifier.widthIn(max = 460.dp).fillMaxWidth(), enabled = i.used > 0) { model.click(); confirm = true }
            }
        }
        NoticeBar(model, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp))
        if (confirmOriginals) Confirm(stringResource(Res.string.org_confirm, "${spare.size}", formatBytes(spareBytes)), stringResource(Res.string.delete), { confirmOriginals = false }) { model.deleteSpareOriginals() }
        if (confirm) Confirm(stringResource(Res.string.cache_confirm), stringResource(Res.string.delete), { confirm = false }) { model.clearCache() }
    }
}

@Composable
internal fun Plate(content: @Composable ColumnScope.() -> Unit) {
    val skin = LocalSkin.current; val shape = RoundedCornerShape(12.dp)
    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(shape).background(skin.panel).border(1.dp, skin.cellEdge, shape).padding(16.dp), content = content)
}

@Composable
private fun Total(label: String, bytes: Long) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Column(Modifier.semantics(mergeDescendants = true) { heading() }.padding(bottom = 8.dp)) {
        BasicText(label, style = fonts.label.copy(color = skin.textMuted))
        BasicText(formatBytes(bytes), Modifier.padding(top = 2.dp), style = fonts.title.copy(color = skin.text, fontSize = 28.sp))
    }
}

/** Teintes d'encres d'imprimerie, assez éloignées pour se distinguer sur la barre comme dans la légende. */
private val PHOTOS = Color(0xFFF0A81C)
private val VIDEOS = Color(0xFFD8452E)
private val TEMPORARY = Color(0xFF4FA39B)
private val APP = Color(0xFFF0A81C)
private val OTHERS = Color(0xFF9A8C7C)

/** Une ligne partagée en couleurs. Une part non nulle reste toujours visible ; la légende donne les vrais chiffres. */
@Composable
internal fun Bar(vararg parts: Pair<Color, Long>) {
    val skin = LocalSkin.current; val shape = RoundedCornerShape(7.dp); val sum = parts.sumOf { it.second }
    Canvas(Modifier.padding(bottom = 10.dp).fillMaxWidth().height(14.dp).clip(shape).background(Color.Black.copy(alpha = .55f)).border(1.dp, skin.cellEdge, shape).clearAndSetSemantics { }) {
        if (sum <= 0) return@Canvas
        val least = 5.dp.toPx(); val shown = parts.filter { it.second > 0 }
        val wide = shown.map { maxOf(least, size.width * (it.second.toDouble() / sum).toFloat()) }; val k = size.width / wide.sum()
        var x = 0f
        shown.forEachIndexed { n, (c, _) ->
            val w = wide[n] * k
            if (c != Color.Transparent) drawRect(c, Offset(x, 0f), Size((w - 1.5.dp.toPx()).coerceAtLeast(2f), size.height))
            x += w
        }
    }
}

@Composable
private fun Line(label: String, bytes: Long, color: Color? = null, detail: String? = null) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (color != null) Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(color).border(1.dp, skin.cellEdge, RoundedCornerShape(3.dp)))
        BasicText(label, Modifier.weight(1f).padding(start = if (color == null && detail != null) 24.dp else 0.dp), style = fonts.body.copy(color = skin.text))
        if (detail != null) BasicText(detail, style = fonts.label.copy(color = skin.textMuted))
        BasicText(formatBytes(bytes), style = fonts.body.copy(color = skin.text))
    }
}
