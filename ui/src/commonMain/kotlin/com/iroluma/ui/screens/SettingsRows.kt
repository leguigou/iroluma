package com.iroluma.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.*
import com.iroluma.core.model.*
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import org.jetbrains.compose.resources.stringResource

/** Texte cherché dans les paramètres ; vide : tout est affiché. */
internal val LocalQuery = compositionLocalOf { "" }

@Composable
internal fun found(vararg texts: String, more: List<String> = emptyList()): Boolean {
    val q = LocalQuery.current
    return q.isEmpty() || Search.matches(q, texts.asList() + more)
}

@Composable
internal fun ColumnScope.SearchField(model: AppModel, query: String, onChange: (String) -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current; val focus = LocalFocusManager.current
    val label = stringResource(Res.string.s_search)
    Row(
        Modifier.align(Alignment.CenterHorizontally).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(start = 14.dp, end = 14.dp, top = 12.dp)
            .widthIn(max = 620.dp).fillMaxWidth().height(50.dp).cell(skin, radius = 12.dp).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphIcon(Glyph.SEARCH, skin.textMuted, size = 21.dp)
        BasicTextField(
            query, { onChange(it.take(60)) }, Modifier.weight(1f).padding(horizontal = 12.dp).semantics { contentDescription = label },
            textStyle = fonts.body.copy(color = skin.text), singleLine = true, cursorBrush = SolidColor(skin.active),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { field ->
                Box(Modifier.fillMaxHeight(), Alignment.CenterStart) {
                    if (query.isEmpty()) BasicText(label, Modifier.clearAndSetSemantics {}, style = fonts.body.copy(color = skin.textMuted), maxLines = 1)
                    field()
                }
            },
        )
        val clear = stringResource(Res.string.s_search_clear)
        if (query.isNotEmpty()) Box(Modifier.size(48.dp).clickable(role = Role.Button) { model.tick(); onChange("") }.semantics { contentDescription = clear }, Alignment.Center) { GlyphIcon(Glyph.CLOSE, skin.text, size = 19.dp) }
    }
}

/** Empile les groupes en ignorant ceux que la recherche a vidés ; [empty] s'affiche s'il ne reste rien. */
@Composable
internal fun SettingsList(modifier: Modifier, empty: @Composable () -> Unit, content: @Composable () -> Unit) = Layout(listOf(content, empty), modifier) { (groups, none), k ->
    val c = k.copy(minWidth = 0, minHeight = 0)
    val shown = groups.map { it.measure(c) }.filter { it.height > 0 }.ifEmpty { none.map { it.measure(c) } }
    val gap = 18.dp.roundToPx()
    layout(k.maxWidth, (shown.sumOf { it.height } + gap * (shown.size - 1)).coerceAtLeast(k.minHeight)) {
        var y = 0
        for (p in shown) { p.place((k.maxWidth - p.width) / 2, y); y += p.height + gap }
    }
}

/** Un titre qui correspond à la recherche garde tout son groupe ; un groupe sans ligne disparaît. */
@Composable
internal fun Group(title: String?, content: @Composable ColumnScope.() -> Unit) {
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    val whole = title != null && found(title)
    Layout({
        CompositionLocalProvider(LocalQuery provides if (whole) "" else LocalQuery.current) { Column(Modifier.fillMaxWidth().cell(skin, radius = 12.dp).padding(vertical = 4.dp), content = content) }
        title?.let { BasicText(it, Modifier.padding(start = 6.dp, bottom = 8.dp).semantics { heading() }, style = fonts.engraved.copy(color = skin.active)) }
    }, Modifier.widthIn(max = 620.dp).fillMaxWidth()) { m, k ->
        val c = k.copy(minHeight = 0)
        val card = m[0].measure(c)
        val head = m.getOrNull(1)?.measure(c.copy(minWidth = 0))
        if (card.height <= 9.dp.roundToPx()) layout(0, 0) {}
        else layout(card.width, card.height + (head?.height ?: 0)) { head?.place(0, 0); card.place(0, head?.height ?: 0) }
    }
}

@Composable
internal fun Label(text: String, modifier: Modifier = Modifier, color: Color = LocalSkin.current.text) = BasicText(text, modifier, style = LocalFonts.current.body.copy(color = color))

@Composable
internal fun Note(text: String) { if (found(text)) BasicText(text, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = LocalFonts.current.label.copy(color = LocalSkin.current.textMuted)) }

@Composable
internal fun Value(label: String, value: String, modifier: Modifier = Modifier) { if (found(label)) Row(modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Label(label, Modifier.weight(1f)); Label(value, color = LocalSkin.current.textMuted)
} }

@Composable
internal fun Link(label: String, value: String, accent: Boolean = false, locked: Boolean = false, keywords: List<String> = emptyList(), onClick: () -> Unit) {
    if (!found(label, value, more = keywords)) return
    val skin = LocalSkin.current
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.weight(1f), if (accent) skin.active else skin.text)
        Label(value, color = skin.textMuted)
        GlyphIcon(if (locked) Glyph.LOCK else Glyph.CHEVRON, skin.textMuted, Modifier.padding(start = 6.dp), size = 19.dp)
    }
}

/** Interrupteur à glissière mécanique. */
@Composable
internal fun Switch(model: AppModel, label: String, value: Boolean, locked: Boolean = false, keywords: List<String> = emptyList(), onChange: (Boolean) -> Unit) {
    if (!found(label, more = keywords)) return
    val skin = LocalSkin.current
    val f by animateFloatAsState(if (value) 1f else 0f, label = "switch")
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(value, role = Role.Switch) { model.click(); onChange(it) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.weight(1f).padding(end = 12.dp), if (locked) skin.textMuted else skin.text)
        if (locked) GlyphIcon(Glyph.LOCK, skin.textMuted, Modifier.padding(end = 8.dp), size = 19.dp)
        Box(Modifier.size(50.dp, 26.dp).alpha(if (locked) .4f else 1f).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Color(0xFF0B0B0C), cornerRadius = r); drawRoundRect(skin.active.copy(alpha = .85f * f), cornerRadius = r)
            drawRoundRect(Color.Black.copy(alpha = .6f), cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            val k = size.height * .42f; val cx = size.height / 2 + (size.width - size.height) * f
            drawCircle(Color.Black.copy(alpha = .4f), k * 1.1f, Offset(cx, size.height / 2 + 1.dp.toPx()))
            drawCircle(Brush.verticalGradient(listOf(Color(0xFFF7F6F4), Color(0xFF9A9998))), k, Offset(cx, size.height / 2))
            for (i in -1..1) drawLine(Color(0xFF77767A), Offset(cx + i * k * .32f, size.height * .36f), Offset(cx + i * k * .32f, size.height * .64f), 1.dp.toPx())
        })
    }
}

/** Liste de choix qui se déplie sur place. */
@Composable
internal fun Choice(model: AppModel, label: String, options: List<String>, index: Int, onSelect: (Int) -> Unit) {
    if (!found(label, more = options)) return
    val skin = LocalSkin.current
    var open by remember { mutableStateOf(false) }
    Column(if (LocalMotion.current) Modifier.animateContentSize() else Modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.DropdownList) { model.tick(); open = !open }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(label, Modifier.weight(1f).padding(end = 12.dp)); Label(options.getOrElse(index) { "—" }, color = skin.active)
        }
        if (open) Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .25f))) {
            options.forEachIndexed { i, o ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(i == index, role = Role.RadioButton) { model.click(); onSelect(i); open = false }.padding(start = 28.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(o, Modifier.weight(1f)); SelectMark(i == index)
                }
            }
        }
    }
}
