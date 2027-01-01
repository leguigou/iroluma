package com.iroluma.ui.parts

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.iroluma.core.data.*
import com.iroluma.ui.design.LocalSkin
import com.iroluma.ui.res.*

@Composable
internal fun Plate(content: @Composable ColumnScope.() -> Unit) {
    val skin = LocalSkin.current; val shape = RoundedCornerShape(12.dp)
    Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(shape).background(skin.panel).border(1.dp, skin.cellEdge, shape).padding(16.dp), content = content)
}
