package com.iroluma.engine.gl

import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.graphics.PathParser
import com.iroluma.core.look.Osd
import com.iroluma.core.look.OsdPath

/** Trace les [OsdPath] communs au viseur et aux fichiers. */
class OsdPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    fun draw(canvas: Canvas, paths: List<OsdPath>) {
        for (p in paths) {
            val path = PathParser.createPathFromPathData(p.data) ?: continue
            canvas.save(); canvas.translate(p.x, p.y); canvas.rotate(p.angle)
            if (p.halo != 0) {
                paint.style = Paint.Style.STROKE; paint.color = p.halo
                val n = if (p.soft) Osd.SOFT else 1
                for (i in 1..n) { paint.strokeWidth = p.haloWidth * i / n; canvas.drawPath(path, paint) }
            }
            paint.color = p.color; paint.strokeWidth = p.stroke; paint.style = if (p.stroke > 0f) Paint.Style.STROKE else Paint.Style.FILL
            canvas.drawPath(path, paint); canvas.restore()
        }
    }
}
