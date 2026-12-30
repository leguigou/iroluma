package com.iroluma.ui.design

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import com.iroluma.core.look.*

/** Affichage d'époque, tracé par [Osd] comme dans le fichier. */
@Composable
fun OsdView(o: Overlay, s: OsdState, date: Boolean, indicators: Boolean, mark: Boolean, modifier: Modifier = Modifier) {
    Spacer(modifier.drawWithCache {
        val m = size.minDimension
        val paths = if (m <= 0f) emptyList() else Osd.draw(o, s, size.width / m * 1000f, size.height / m * 1000f, date, indicators, mark).map { it to PathParser().parsePathString(it.data).toPath() }
        fun line(w: Float) = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind {
            scale(m / 1000f, Offset.Zero) {
                for ((p, path) in paths) withTransform({ translate(p.x, p.y); rotate(p.angle, Offset.Zero) }) {
                    if (p.halo != 0) {
                        val n = if (p.soft) Osd.SOFT else 1
                        for (i in 1..n) drawPath(path, Color(p.halo), style = line(p.haloWidth * i / n))
                    }
                    drawPath(path, Color(p.color), style = if (p.stroke > 0f) line(p.stroke) else Fill)
                }
            }
        }
    })
}
