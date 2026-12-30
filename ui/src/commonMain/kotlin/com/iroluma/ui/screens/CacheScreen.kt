package com.iroluma.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iroluma.ui.*
import com.iroluma.ui.camera.NoticeBar
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import org.jetbrains.compose.resources.stringResource

/** Ce que l'application garde provisoirement, la place qui reste sur le téléphone, et de quoi faire le ménage. */
@Composable
fun CacheScreen(model: AppModel) {
    val info by model.storage.collectAsState()
    LaunchedEffect(Unit) { model.readStorage() }
    var confirm by remember { mutableStateOf(false) }
    val skin = LocalSkin.current; val fonts = LocalFonts.current
    Box(Modifier.fillMaxSize()) {
        Page(model, stringResource(Res.string.cache_title)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(14.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
            ) {
                val i = info ?: return@Column
                Plate {
                    BasicText(stringResource(Res.string.cache_size), style = fonts.label.copy(color = skin.textMuted))
                    BasicText(formatBytes(i.used), Modifier.padding(top = 2.dp, bottom = 10.dp), style = fonts.title.copy(color = skin.text, fontSize = 32.sp))
                    if (model.platform.updates.supported) Line(stringResource(Res.string.cache_updates), i.cache[CacheKind.UPDATES] ?: 0)
                    Line(stringResource(Res.string.cache_exports), i.cache[CacheKind.EXPORTS] ?: 0)
                    Line(stringResource(Res.string.cache_shared), i.cache[CacheKind.SHARED] ?: 0)
                    Line(stringResource(Res.string.cache_other), i.cache[CacheKind.OTHER] ?: 0)
                }
                Plate {
                    BasicText(stringResource(Res.string.cache_disk), style = fonts.label.copy(color = skin.textMuted))
                    val taken = if (i.total > 0) (1 - i.free.toFloat() / i.total).coerceIn(0f, 1f) else 0f
                    Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = .55f)).border(1.dp, skin.cellEdge, RoundedCornerShape(6.dp)).clearAndSetSemantics { }) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(taken).background(skin.active))
                    }
                    Line(stringResource(Res.string.s_free_space), i.free); Line(stringResource(Res.string.cache_total), i.total)
                }
                BasicText(stringResource(Res.string.cache_safe), Modifier.widthIn(max = 460.dp).padding(horizontal = 6.dp), style = fonts.label.copy(color = skin.text))
                MetalButton(stringResource(Res.string.s_clear_cache), Modifier.widthIn(max = 460.dp).fillMaxWidth(), enabled = i.used > 0) { model.click(); confirm = true }
            }
        }
        NoticeBar(model, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp))
        if (confirm) Confirm(stringResource(Res.string.cache_confirm), stringResource(Res.string.delete), { confirm = false }) { model.clearCache() }
    }
}

@Composable
private fun Plate(content: @Composable ColumnScope.() -> Unit) {
    val skin = LocalSkin.current; val shape = RoundedCornerShape(12.dp)
    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(shape).background(skin.panel).border(1.dp, skin.cellEdge, shape).padding(16.dp), content = content)
}

@Composable
private fun Line(label: String, bytes: Long) {
    val skin = LocalSkin.current; val body = LocalFonts.current.body
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        BasicText(label, Modifier.weight(1f), style = body.copy(color = skin.text)); BasicText(formatBytes(bytes), style = body.copy(color = skin.textMuted))
    }
}
