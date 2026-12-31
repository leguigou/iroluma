package com.iroluma.ui.design

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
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
        fun parsed(l: List<OsdPath>) = l.map { it to PathParser().parsePathString(it.data).toPath() }
        val w = size.width / m * 1000f; val h = size.height / m * 1000f
        val paths = if (m <= 0f) emptyList() else parsed(Osd.draw(o, s, w, h, date, indicators, mark))
        // La bordure va avec la date : le moteur les écrit ensemble dans l'image.
        val border = if (m <= 0f || !date) emptyList() else parsed(o.border.draw(w, h))
        val veil = Paint().apply { alpha = o.opacity.coerceIn(0f, 1f) }
        fun line(w: Float) = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind {
            fun DrawScope.put(all: List<Pair<OsdPath, Path>>) = scale(m / 1000f, Offset.Zero) {
                for ((p, path) in all) withTransform({ translate(p.x, p.y); rotate(p.angle, Offset.Zero) }) {
                    if (p.halo != 0) {
                        val n = if (p.soft) Osd.SOFT else 1
                        for (i in 1..n) drawPath(path, Color(p.halo), style = line(p.haloWidth * i / n))
                    }
                    drawPath(path, Color(p.color), style = if (p.stroke > 0f) line(p.stroke) else Fill)
                }
            }
            put(border)
            if (o.opacity < 1f) { drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), veil); put(paths); drawContext.canvas.restore() } else put(paths)
        }
    })
}

/** Échelle de distance du viseur photo. L'aiguille se redessine seule, sans retracer l'échelle. */
@Composable
fun DistanceView(o: Overlay, d: Distance, date: OsdClock, mark: Boolean, modifier: Modifier = Modifier) {
    val hand = com.iroluma.ui.camera.needle(d.at * SWEEP); val metric = d.metres != null
    val drawn = remember(o, metric, date, mark) { Modifier.drawWithCache {
        val m = size.minDimension; val w = size.width / m * 1000f; val h = size.height / m * 1000f
        // Une date écrite sur le bord gauche garde sa place : l'échelle se range à côté.
        val i = o.border.insets(w, h); val b = Osd.block(o, OsdState(date, null, null), w, h, mark)
        val low = Osd.distanceY(0f, h); val high = Osd.distanceY(1f, h) - 70f
        val shift = if (b != null && b.x < Osd.SCALE_X + 80f && b.y < low && b.y + b.h > high) b.x + b.w + 40f - Osd.SCALE_X else i.left
        val scale = if (m <= 0f) emptyList() else Osd.distance(o, h, metric, shift).map { it to PathParser().parsePathString(it.data).toPath() }
        val x = Osd.SCALE_X + shift
        val tip = Path().apply { moveTo(x - 6f, 0f); lineTo(x - 26f, -11f); lineTo(x - 26f, 11f); close() }
        onDrawBehind {
            scale(m / 1000f, Offset.Zero) {
                for ((p, path) in scale) { drawPath(path, Color(p.halo), style = Stroke(p.haloWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(path, Color(p.color), style = Stroke(p.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                withTransform({ translate(0f, Osd.distanceY((hand.value / SWEEP).coerceIn(0f, 1f), h)) }) { drawPath(tip, Color(0xB8000000), style = Stroke(4f)); drawPath(tip, Color(0xFFE5231B)) }
            }
        }
    } }
    Spacer(modifier.then(drawn))
}
/** Course de l'aiguille, dans l'unité de celle du posemètre : même élan, même amorti. */
private const val SWEEP = 3f

/** Tracés communs au viseur et au fichier, quand le petit côté de l'image fait [unit] dp pour 1000. */
@Composable
fun OsdPaths(paths: List<OsdPath>, unit: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    Spacer(modifier.drawWithCache {
        val parsed = paths.map { it to PathParser().parsePathString(it.data).toPath() }; val k = unit.toPx() / 1000f
        onDrawBehind { scale(k, Offset.Zero) { for ((p, path) in parsed) drawPath(path, Color(p.color), style = if (p.stroke > 0f) Stroke(p.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round) else Fill) } }
    })
}
