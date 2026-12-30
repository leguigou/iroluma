package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.AppSettings
import com.iroluma.core.look.*
import com.iroluma.core.model.SaveMode
import com.iroluma.ui.AppModel
import com.iroluma.ui.camera.*
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt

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
fun displayKeywords() = (DisplayStyle.entries.map { it.title } + listOf(Res.string.d_style, Res.string.d_color, Res.string.d_date, Res.string.d_day_time, Res.string.d_time, Res.string.d_order, Res.string.d_corner, Res.string.d_direction, Res.string.d_vertical, Res.string.d_when, Res.string.d_when_custom, Res.string.d_date_help, Res.string.d_counter, Res.string.d_font, Res.string.d_opacity, Res.string.d_border, Res.string.d_border_perf, Res.string.d_indicators, Res.string.d_indicators_help)).map { stringResource(it) }

/** Couleurs proposées, dans l'ordre des pastilles. */
private val inks = listOf(DisplayColor.AUTO, DisplayColor.WHITE, DisplayColor.ORANGE, DisplayColor.RED, DisplayColor.YELLOW, DisplayColor.GREEN, DisplayColor.CUSTOM)
internal val DAYLIGHT = Brush.verticalGradient(0f to Color(0xFF6D8CA6), .55f to Color(0xFFD8B892), .56f to Color(0xFF4A5B5E), 1f to Color(0xFF2B3130))
private val DisplayColor.title get() = when (this) {
    DisplayColor.AUTO -> Res.string.d_color_auto; DisplayColor.WHITE -> Res.string.d_white; DisplayColor.ORANGE -> Res.string.d_orange; DisplayColor.RED -> Res.string.d_red
    DisplayColor.YELLOW -> Res.string.d_yellow; DisplayColor.GREEN -> Res.string.d_green; DisplayColor.CUSTOM -> Res.string.d_custom
}
private val BorderColor.title get() = when (this) { BorderColor.BLACK -> Res.string.d_black; BorderColor.AMBER -> Res.string.d_amber; BorderColor.WHITE -> Res.string.d_white; BorderColor.CREAM -> Res.string.d_cream }
private val YEARS = 1930..2035

/** Éditeur d'incrustations : l'aperçu reste en place pendant qu'on règle, et la date s'y déplace au doigt. */
@Composable
fun DisplayScreen(model: AppModel, s: AppSettings) {
    val o = s.overlay; val film = model.content.profile(s.profileId)
    fun change(t: (Overlay) -> Overlay) = model.edit { it.copy(overlay = t(it.overlay)) }
    val shown = o.on(film); var entry by remember { mutableStateOf<Int?>(null) }
    val now = remember { model.platform.clock(model.platform.nowMs()) }
    val state = remember(now) { OsdState(now, 72, 80) }
    Page(model, stringResource(Res.string.d_title)) {
        val insets = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(horizontal = 14.dp)
        BoxWithConstraints(insets) {
            // Téléphone couché : l'aperçu l'est aussi, à côté des réglages, pour rester assez grand sous le doigt.
            val wide = maxWidth > maxHeight; val ratio = s.capture.format.oriented(wide).ratio
            val hint = stringResource(if (shown.captions.isNotEmpty()) Res.string.d_drag_any else if (shown.stamped) Res.string.d_drag else Res.string.d_drag_empty)
            val place = { k: Int, spot: Spot -> change { v -> if (k < 0) v.copy(spot = spot) else v.copy(captions = v.captions.mapIndexed { i, c -> if (i == k) c.copy(spot = spot) else c }) } }
            if (wide) Row(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Center, Alignment.CenterHorizontally) { Preview(model, shown, state, ratio, s.watermark, Modifier.weight(1f, fill = false), place); Note(hint) }
                OverlaySettings(model, s, shown, ratio, now, Modifier.weight(1f).fillMaxHeight(), { entry = it }, ::change)
            } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Preview(model, shown, state, ratio, s.watermark, Modifier.padding(top = 14.dp).weight(1f, fill = false), place); Note(hint)
                OverlaySettings(model, s, shown, ratio, now, Modifier.weight(1.2f), { entry = it }, ::change)
            }
            // En haut de l'écran : le clavier couvre le bas.
            entry?.let { k -> CaptionEntry(o.captions.getOrNull(k)?.text.orEmpty(), { entry = null }) { text ->
                entry = null
                change { v -> v.copy(captions = if (k < v.captions.size) v.captions.mapIndexedNotNull { i, c -> if (i != k) c else if (text.isBlank()) null else c.copy(text = text) }
                    else if (text.isBlank()) v.captions else v.captions + Caption(text, Spot(.5f, .12f + .1f * v.captions.size))) }
            } }
        }
    }
}

@Composable
private fun OverlaySettings(model: AppModel, s: AppSettings, shown: Overlay, ratio: Float, now: OsdClock, modifier: Modifier, onText: (Int) -> Unit, change: ((Overlay) -> Overlay) -> Unit) {
    val o = s.overlay
    Column(modifier.verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 14.dp), Arrangement.spacedBy(18.dp)) {
        Group(stringResource(Res.string.tpl_title)) { Templates(model, s, now) }
        Group(stringResource(Res.string.d_text)) {
            Switch(model, stringResource(Res.string.d_date), shown.date) { on -> change { it.copy(date = on, time = shown.time, tape = false) } }
            Switch(model, stringResource(Res.string.d_time), shown.time) { on -> change { it.copy(date = shown.date, time = on, tape = false) } }
            Switch(model, stringResource(Res.string.d_counter), o.counter) { on -> change { it.copy(counter = on) } }
            if (o.counter) Note(stringResource(Res.string.d_counter_help))
            WhenShown(model, o, now) { change(it) }
            // Le caméscope VHS n'a que deux écritures : « MAY.01 1988 » ou « 01.MAY 1988 ».
            val orders = if (shown.lettering == DisplayStyle.CAMCORDER) listOf(DateOrder.MDY, DateOrder.DMY) else DateOrder.entries
            // Sans « CAM 01 » ni compteur : la date seule est la dernière ligne.
            Choice(model, stringResource(Res.string.d_order), orders.map { Osd.stampLines(shown.copy(date = true, time = false, counter = false, order = it), now).last() }, orders.indexOf(o.order).coerceAtLeast(0)) { i -> change { it.copy(order = orders[i]) } }
            Switch(model, stringResource(Res.string.d_tape), o.tape) { on -> change { it.copy(tape = on) } }
            Note(stringResource(Res.string.d_date_help))
        }
        Group(stringResource(Res.string.d_writing)) {
            Choice(model, stringResource(Res.string.d_font), listOf(Res.string.d_by_camera, Res.string.d_font_vhs, Res.string.d_font_digital, Res.string.d_font_film).map { stringResource(it) }, o.font.ordinal) { i -> change { it.copy(font = StampFont.entries[i]) } }
            val own = when (shown.lettering) { DisplayStyle.DIGITAL -> DisplayColor.YELLOW; DisplayStyle.CINE, DisplayStyle.AUTO -> DisplayColor.ORANGE; else -> DisplayColor.WHITE }
            Swatches(model, stringResource(Res.string.d_color), inks.map { stringResource(it.title) }, inks.map { Color(Osd.ink(o.copy(color = it), own)) }, inks.indexOf(o.color), tuned = inks.lastIndex) { i -> change { it.copy(color = inks[i]) } }
            if (o.color == DisplayColor.CUSTOM) {
                Dial(model, stringResource(Res.string.d_hue), "${o.hue}°", 72, o.hue / 5) { i -> change { it.copy(hue = i * 5) } }
                Dial(model, stringResource(Res.string.d_vivid), "${o.vivid} %", 21, o.vivid / 5) { i -> change { it.copy(vivid = i * 5) } }
            }
            val op = (o.opacity * 20).roundToInt()
            Dial(model, stringResource(Res.string.d_opacity), "${op * 5} %", 18, op - 3) { i -> change { it.copy(opacity = (i + 3) / 20f) } }
        }
        Group(stringResource(Res.string.d_captions)) {
            o.captions.forEachIndexed { k, c ->
                val v = (c.size * 20).roundToInt()
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { model.click(); onText(k) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(c.text, Modifier.weight(1f)); GlyphIcon(Glyph.TUNE, LocalSkin.current.active, size = 20.dp)
                }
                Dial(model, stringResource(Res.string.d_size), "${v * 5} %", 21, v) { i -> change { x -> x.copy(captions = x.captions.mapIndexed { j, y -> if (j == k) y.copy(size = i / 20f) else y }) } }
            }
            if (o.captions.size < Osd.MAX_CAPTIONS) MetalButton(stringResource(Res.string.d_caption_add), Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) { model.click(); onText(o.captions.size) }
            Note(stringResource(Res.string.d_captions_help))
        }
        Group(stringResource(Res.string.d_place)) {
            // Le coin bas droit n'est proposé que si la signature n'y est pas.
            val corners = Corner.entries.filter { it != Corner.BOTTOM_RIGHT || !s.watermark }
            val place = Osd.place(shown, ratio, 1f, s.watermark)
            val names = corners.map { stringResource(it.title) } + if (o.spot != null) listOf(stringResource(Res.string.d_free)) else emptyList()
            Choice(model, stringResource(Res.string.d_corner), names, if (o.spot != null) names.lastIndex else corners.indexOf(if (o.corner == Corner.AUTO) o.corner else place.corner)) { i -> corners.getOrNull(i)?.let { c -> change { it.copy(corner = c, spot = null) } } }
            Choice(model, stringResource(Res.string.d_direction), listOf(Res.string.d_by_camera, Res.string.d_horizontal, Res.string.d_vertical).map { stringResource(it) }, o.direction.ordinal) { i -> change { it.copy(direction = Direction.entries[i]) } }
            if (s.watermark) Note(stringResource(Res.string.d_corner_help))
        }
        Group(stringResource(Res.string.d_border)) {
            val b = o.border
            Choice(model, stringResource(Res.string.d_show), listOf(Res.string.d_none, Res.string.d_border_perf, Res.string.d_border_s8, Res.string.d_border_gate, Res.string.d_border_paper).map { stringResource(it) }, b.kind.ordinal) { i -> change { it.copy(border = it.border.copy(kind = BorderKind.entries[i])) } }
            if (b.visible) {
                Swatches(model, stringResource(Res.string.d_color), BorderColor.entries.map { stringResource(it.title) }, BorderColor.entries.map { Color(it.argb) }, b.color.ordinal) { i -> change { it.copy(border = it.border.copy(color = BorderColor.entries[i])) } }
                val v = (b.width * 20).roundToInt()
                Dial(model, stringResource(Res.string.d_width), "${v * 5} %", 21, v) { i -> change { it.copy(border = it.border.copy(width = i / 20f)) } }
            }
            Note(stringResource(Res.string.d_border_help))
        }
        Group(stringResource(Res.string.d_indicators)) {
            // En automatique, le nom de l'affichage choisi par la pellicule est donné à côté.
            val styles = DisplayStyle.entries.map { stringResource(it.title) }
            val auto = if (o.style == DisplayStyle.AUTO) styles[0] + " · " + stringResource(shown.style.title) else styles[0]
            Choice(model, stringResource(Res.string.d_style), listOf(auto) + styles.drop(1), o.style.ordinal) { i -> change { it.copy(style = DisplayStyle.entries[i]) } }
            Choice(model, stringResource(Res.string.d_show), listOf(Res.string.d_none, Res.string.d_viewfinder, Res.string.d_video).map { stringResource(it) }, o.indicators.ordinal) { i -> change { it.copy(indicators = Indicators.entries[i]) } }
            Note(stringResource(Res.string.d_indicators_help))
            if (s.saveMode == SaveMode.ORIGINAL && shown.baked) Note(stringResource(Res.string.d_original_note))
        }
    }
}

/** L'image telle qu'elle sera écrite. Le doigt déplace la date d'où qu'il parte : elle reste visible sous lui. */
@Composable
private fun Preview(model: AppModel, shown: Overlay, state: OsdState, ratio: Float, mark: Boolean, modifier: Modifier, onPlace: (Int, Spot) -> Unit) {
    // Ce qui est tenu : la date (-1) ou un texte libre, et sa place.
    var held by remember { mutableStateOf<Pair<Int, Spot>?>(null) }
    // La place tenue s'efface quand le réglage enregistré la rattrape, sans que la date saute entre les deux.
    var moving by remember { mutableStateOf(false) }
    LaunchedEffect(shown.spot, shown.captions) { if (!moving) held = null }
    fun Overlay.with(k: Int, at: Spot) = if (k < 0) copy(spot = at) else copy(captions = captions.mapIndexed { i, c -> if (i == k) c.copy(spot = at) else c })
    val o = held?.let { (k, at) -> shown.with(k, at) } ?: shown
    val latest by rememberUpdatedState(shown); val place by rememberUpdatedState(onPlace)
    val skin = LocalSkin.current; val label = stringResource(if (shown.stamped) Res.string.d_drag else Res.string.d_drag_empty)
    val w = if (ratio < 1f) 1000f else 1000f * ratio; val h = if (ratio < 1f) 1000f / ratio else 1000f
    fun blocks(v: Overlay) = listOfNotNull(Osd.block(v, state, w, h, mark)?.let { -1 to it }) + v.captions.mapIndexedNotNull { i, c -> Osd.block(v, c, w, h, mark)?.let { i to it } }
    BoxWithConstraints(
        modifier.aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1f).clip(RoundedCornerShape(10.dp))
            .background(DAYLIGHT).border(1.dp, Color.Black, RoundedCornerShape(10.dp))
            .semantics { contentDescription = label }
            .pointerInput(mark, ratio) {
                val k = 1000f / minOf(size.width, size.height); var x = 0f; var y = 0f; var snapped = false
                fun centre(v: Overlay, k: Int): Spot? { val b = blocks(v).firstOrNull { it.first == k }?.second ?: return null; val i = v.border.insets(w, h); return Spot((b.x + b.w / 2 - i.left) / (w - i.left - i.right), (b.y + b.h / 2 - i.top) / (h - i.top - i.bottom)) }
                detectDragGestures(
                    onDragStart = { p ->
                        // Le texte le plus proche du doigt.
                        fun far(b: Osd.Block): Float { val dx = maxOf(b.x - p.x * k, 0f, p.x * k - b.x - b.w); val dy = maxOf(b.y - p.y * k, 0f, p.y * k - b.y - b.h); return dx * dx + dy * dy }
                        val n = blocks(latest).minByOrNull { far(it.second) }?.first
                        if (n != null) centre(latest, n)?.let { c -> x = c.x; y = c.y; moving = true; held = n to c; model.tick() }
                    },
                    onDragEnd = { if (moving) { held?.let { (n, c) -> centre(latest.with(n, c), n)?.let { held = n to it; place(n, it) } }; model.click() }; moving = false },
                    onDragCancel = { moving = false; held = null },
                ) { change, d ->
                    if (!moving) return@detectDragGestures
                    change.consume(); val i = latest.border.insets(w, h)
                    x = (x + d.x * k / (w - i.left - i.right)).coerceIn(0f, 1f); y = (y + d.y * k / (h - i.top - i.bottom)).coerceIn(0f, 1f)
                    // Un cran au milieu, pour centrer sans viser.
                    val cx = abs(x - .5f) < .02f; val cy = abs(y - .5f) < .02f
                    if ((cx || cy) != snapped) { snapped = cx || cy; if (snapped) model.tick() }
                    held = (held?.first ?: -1) to Spot(if (cx) .5f else x, if (cy) .5f else y)
                }
            },
    ) {
        OsdView(o, state, true, true, mark, Modifier.fillMaxSize())
        val u = minOf(maxWidth, maxHeight) / 1000f; val i = o.border.insets(w, h)
        if (mark) IrolumaLogo(Color(0xFFFBF8F1), Modifier.align(Alignment.BottomEnd).padding(end = u * (37f + i.right), bottom = u * (37f + i.bottom)), width = u * 215f)
        // Quatre équerres autour de chaque texte, comme les repères du viseur.
        for ((n, b) in blocks(o)) {
            val mine = moving && held?.first == n
            Spacer(Modifier.fillMaxSize().drawBehind {
                val k = size.minDimension / 1000f; val g = 14f * k; val l = 26f * k; val c = if (mine) skin.active else Color.White.copy(alpha = .75f)
                val a = Offset(b.x * k - g, b.y * k - g); val z = Size(b.w * k + 2 * g, b.h * k + 2 * g)
                for (sx in 0..1) for (sy in 0..1) {
                    val p = a + Offset(z.width * sx, z.height * sy); val dx = if (sx == 0) l else -l; val dy = if (sy == 0) l else -l
                    drawLine(c, p, p + Offset(dx, 0f), 1.5.dp.toPx()); drawLine(c, p, p + Offset(0f, dy), 1.5.dp.toPx())
                }
                if (mine) held?.second?.let { s ->
                    val left = i.left * k; val top = i.top * k; val iw = size.width - (i.left + i.right) * k; val ih = size.height - (i.top + i.bottom) * k
                    if (s.x == .5f) drawLine(skin.active, Offset(left + iw / 2, top), Offset(left + iw / 2, top + ih), 1.dp.toPx())
                    if (s.y == .5f) drawLine(skin.active, Offset(left, top + ih / 2), Offset(left + iw, top + ih / 2), 1.dp.toPx())
                }
            })
        }
    }
}

/** Date du moment, ou jour, mois et année choisis. */
@Composable
private fun ColumnScope.WhenShown(model: AppModel, o: Overlay, now: OsdClock, change: ((Overlay) -> Overlay) -> Unit) {
    val custom = o.year != null || o.month != null || o.day != null
    val y = o.year ?: now.year; val m = o.month ?: now.month; val d = (o.day ?: now.day).coerceAtMost(Osd.daysIn(y, m))
    fun set(year: Int = y, month: Int = m, day: Int = d) = change { it.copy(year = year, month = month, day = day.coerceAtMost(Osd.daysIn(year, month))) }
    Choice(model, stringResource(Res.string.d_when), listOf(stringResource(Res.string.d_when_auto), stringResource(Res.string.d_when_custom)), if (custom) 1 else 0) { i -> if (i == 1) set() else change { it.copy(year = null, month = null, day = null) } }
    if (!custom) return
    Dial(model, stringResource(Res.string.d_dial_day), "$d", Osd.daysIn(y, m), d - 1) { set(day = it + 1) }
    Dial(model, stringResource(Res.string.d_dial_month), "$m", 12, m - 1) { set(month = it + 1) }
    Dial(model, stringResource(Res.string.d_dial_year), "$y", YEARS.count(), y - YEARS.first) { set(year = YEARS.first + it) }
}

@Composable
private fun Dial(model: AppModel, label: String, value: String, count: Int, index: Int, onIndex: (Int) -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Label(label, Modifier.weight(1f)); Label(value, color = LocalSkin.current.active) }
        DialRuler(count, index.coerceIn(0, count - 1), label, value, { model.tick(); onIndex(it) }, Modifier.padding(horizontal = 10.dp))
    }
}

/** Pastilles de couleur. [tuned] porte le repère de réglage : c'est celle qu'on compose soi-même. */
@Composable
private fun Swatches(model: AppModel, label: String, names: List<String>, colors: List<Color>, index: Int, tuned: Int = -1, onSelect: (Int) -> Unit) {
    val skin = LocalSkin.current
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth()) { Label(label, Modifier.weight(1f)); Label(names.getOrElse(index) { "" }, color = skin.active) }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            colors.forEachIndexed { i, c ->
                Box(Modifier.weight(1f, fill = false).widthIn(max = 52.dp).fillMaxWidth().height(48.dp).selectable(i == index, role = Role.RadioButton) { model.click(); onSelect(i) }.semantics { contentDescription = names[i] }, Alignment.Center) {
                    Spacer(Modifier.size(30.dp).drawBehind {
                        val r = size.minDimension / 2
                        drawCircle(Color.Black.copy(alpha = .6f), r); drawCircle(c, r - 2.dp.toPx())
                        if (i == index) drawCircle(skin.active, r + 3.dp.toPx(), style = Stroke(2.dp.toPx()))
                    })
                    // La première pastille est la couleur d'origine de l'écriture.
                    if (i == 0 && tuned >= 0) GlyphIcon(Glyph.CARTRIDGE, Color(0xCC000000), size = 17.dp)
                    if (i == tuned) GlyphIcon(Glyph.TUNE, Color(0xCC000000), size = 17.dp)
                }
            }
        }
    }
}
