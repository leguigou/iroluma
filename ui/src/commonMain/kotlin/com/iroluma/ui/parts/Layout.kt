package com.iroluma.ui.parts

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iroluma.ui.design.LocalFonts
import com.iroluma.ui.design.LocalSkin
import com.iroluma.ui.design.Skin
import com.iroluma.ui.design.cell
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Sous le capot d'une page : les bords de l'écran et la barre de navigation restent libres. */
@Composable
fun Modifier.pageInsets() = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))

/** Creux sombre d'un tiroir, dans le métal. */
fun Modifier.well(skin: Skin) = padding(bottom = 4.dp).clip(RoundedCornerShape(12.dp)).background(skin.panel).border(1.dp, Color.Black.copy(alpha = .6f), RoundedCornerShape(12.dp))

@Composable
fun Hairline(margin: Dp = 0.dp) = Box(Modifier.fillMaxWidth().padding(horizontal = margin).height(1.dp).background(LocalSkin.current.cellEdge))

@Composable
fun BoxScope.BottomNotice(model: AppModel, progress: Boolean = true) = NoticeBar(model, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp), progress)

/** Page qui défile, contenu centré, messages en bas. [over] se pose par-dessus tout : confirmation, saisie. */
@Composable
fun ScrollPage(model: AppModel, title: String, over: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
    Page(model, title) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).pageInsets().padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally, content)
    }
    BottomNotice(model)
    over()
}

/** Page d'ajout : une explication, puis les façons de faire, chacune sur sa touche. */
@Composable
fun AddPage(model: AppModel, title: StringResource, help: StringResource, vararg ways: Pair<StringResource, () -> Unit>) = Page(model, stringResource(title)) {
    val skin = LocalSkin.current
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp), Arrangement.spacedBy(16.dp)) {
            BasicText(stringResource(help), Modifier.fillMaxWidth().cell(skin).padding(20.dp), style = LocalFonts.current.body.copy(color = skin.text))
            for ((name, act) in ways) MetalButton(stringResource(name), Modifier.fillMaxWidth()) { model.click(); act() }
        }
        BottomNotice(model)
    }
}
