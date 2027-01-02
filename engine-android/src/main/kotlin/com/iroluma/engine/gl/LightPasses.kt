package com.iroluma.engine.gl

import android.opengl.GLES30.*
import android.opengl.Matrix
import com.iroluma.core.render.FilmUniforms
import com.iroluma.core.render.LightShaders
import com.iroluma.core.render.Orientation
import com.iroluma.core.render.Shaders
import kotlin.math.roundToInt

/** Petites passes des objectifs à étoile et à flou, avant le développement. Créées au premier objectif qui les demande. */
internal class LightPasses {
    private val shrink = Program(Shaders.VERTEX, LightShaders.SHRINK)
    private val soft = Program(Shaders.VERTEX, LightShaders.SOFT)
    private val pick = Program(Shaders.VERTEX, LightShaders.PICK)
    private val ray = Program(Shaders.VERTEX, LightShaders.RAY)
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val upright = FloatArray(4).also(Orientation::identity)

    /** Images de travail d'une cible, gardées d'une image à l'autre. */
    class Images {
        /** Image réduite, puis floue. */
        internal val soft = arrayOfNulls<Buffer>(2)
        /** Deux tampons d'une branche, les lampes, puis les étoiles entières. */
        internal val star = arrayOfNulls<Buffer>(4)
        fun release() = listOf(soft, star).forEach { l -> for (i in l.indices) { l[i]?.delete(); l[i] = null } }
    }

    /** Bokeh et miniature. [near] et [far] : les halos de [src]. */
    fun soften(to: Images, src: Buffer, near: Buffer, far: Buffer, u: FilmUniforms, sw: Int, sh: Int) {
        create(to.soft, src, LightShaders.SOFT_SIDE)
        reduce(src, near, far, to.soft[0]!!)
        soft.use(identity, upright); bind(0, to.soft[0]!!, soft, "uSrc")
        glUniform2f(soft["uRes"], sw.toFloat(), sh.toFloat()); glUniform4fv(soft["uBlur"], 1, u.blur, 0)
        to.soft[1]!!.bind(); quad(); glActiveTexture(GL_TEXTURE0)
    }

    /** Étoile à [points] branches autour des lampes. [near] et [far] : les halos de [src]. */
    fun stars(to: Images, src: Buffer, near: Buffer, far: Buffer, points: Int) {
        create(to.star, src, LightShaders.STAR_SIDE)
        val a = to.star[0]!!; val b = to.star[1]!!; val lamps = to.star[2]!!; val whole = to.star[3]!!
        reduce(src, near, far, a)
        pick.use(identity, upright); bind(0, a, pick, "uSrc"); bind(1, near, pick, "uNear"); lamps.bind(); quad()
        whole.bind(); glClearColor(0f, 0f, 0f, 1f); glClear(GL_COLOR_BUFFER_BIT)
        ray.use(identity, upright)
        for (k in 0 until points) {
            val x = LightShaders.rayX(k, points); val y = LightShaders.rayY(k, points)
            step(0, lamps, a, x, y); step(1, a, b, x, y)
            // Les branches se croisent sans s'additionner.
            glEnable(GL_BLEND); glBlendEquation(GL_MAX); glBlendFunc(GL_ONE, GL_ONE)
            step(2, b, whole, x, y)
            glBlendEquation(GL_FUNC_ADD); glDisable(GL_BLEND)
        }
        glActiveTexture(GL_TEXTURE0)
    }

    private fun step(n: Int, from: Buffer, to: Buffer, x: Float, y: Float) {
        val s = LightShaders.STAR_STEPS[n]
        bind(0, from, ray, "uSrc"); glUniform2f(ray["uStep"], x * s / from.w, y * s / from.h); glUniform1f(ray["uFade"], LightShaders.fade(s))
        to.bind(); quad()
    }

    private fun reduce(src: Buffer, near: Buffer, far: Buffer, to: Buffer) {
        shrink.use(identity, upright); bind(0, src, shrink, "uSrc"); bind(1, near, shrink, "uNear"); bind(2, far, shrink, "uFar")
        glUniform2f(shrink["uStep"], .25f / to.w, .25f / to.h); to.bind(); quad()
    }

    private fun create(l: Array<Buffer?>, src: Buffer, side: Float) {
        if (l[0] != null) return
        val g = side / minOf(src.w, src.h)
        for (i in l.indices) l[i] = Buffer((src.w * g).roundToInt(), (src.h * g).roundToInt())
    }

    private fun bind(unit: Int, from: Buffer, p: Program, name: String) { glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(GL_TEXTURE_2D, from.tex); glUniform1i(p[name], unit) }
    private fun quad() = glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)

    fun release() = listOf(shrink, soft, pick, ray).forEach { it.delete() }
}
