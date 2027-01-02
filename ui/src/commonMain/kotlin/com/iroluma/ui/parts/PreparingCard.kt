package com.iroluma.ui.parts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.iroluma.ui.design.*
import com.iroluma.ui.res.*
import com.iroluma.ui.state.AppModel
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Avant la liste des applications : la copie signée se prépare. Rien ne s'affiche quand l'image part telle quelle. */
@Composable
internal fun PreparingCard(model: AppModel, modifier: Modifier) {
    val skin = LocalSkin.current; val p = model.sharing.preparing.collectAsState().value ?: return
    Column(modifier.fillMaxWidth().padding(12.dp).cell(skin).padding(vertical = 14.dp), Arrangement.spacedBy(10.dp)) {
        BasicText(stringResource(Res.string.pub_preparing, "${(p * 100).roundToInt()} %"), Modifier.fillMaxWidth().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = LocalFonts.current.body.copy(color = skin.text, textAlign = TextAlign.Center))
        MetalButton(stringResource(Res.string.cancel), Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { model.click(); model.sharing.cancel() }
    }
}
