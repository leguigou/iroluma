package com.iroluma.engine.gl

import android.graphics.*
import android.opengl.GLES11Ext
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.opengl.Matrix
import androidx.core.graphics.PathParser
import com.iroluma.core.model.Logo
import com.iroluma.core.model.QualityTier
import com.iroluma.core.render.*
import java.nio.ByteBuffer
import java.util.Calendar
import java.util.Locale

/**
 * Moteur argentique OpenGL ES 3. Unique implémentation des passes, utilisée par le viseur,
 * l'enregistrement et le développement différé : même look, même timestamp, même image.
 * Non réentrant ; à utiliser depuis un seul fil disposant d'un contexte courant.
 */
class FilmRenderer(private val external: Boolean, private val slot: LookSlot) {
    var tier = QualityTier.BALANCED
    /** Date incrustée. `null` = maintenant. */
    var stampTimeMs: Long? = null

    private val source = Program(Shaders.VERTEX, if (external) Shaders.SOURCE_OES else Shaders.SOURCE_2D)
    private val highlights = Program(Shaders.VERTEX, Shaders.HIGHLIGHTS)
    private val blur = Program(Shaders.VERTEX, Shaders.BLUR)
    private val finish = Program(Shaders.VERTEX, Shaders.FINISH)
    private val vao = IntArray(1).also { glGenVertexArrays(1, it, 0) }[0]
    private val grain = texture(GL_TEXTURE_2D, GL_REPEAT).also {
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, GrainTexture.SIZE, GrainTexture.SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, tile())
    }
    private val lut = texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
    private val stamp = texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
    private val mark = texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
    private var markReady = false
    private var uploaded: PreparedLook? = null
    private var stampText = ""
    private var stampRatio = 1f
    private val uniforms = FilmUniforms()
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val upright = FloatArray(4).also(Orientation::identity)
    private val scene = FloatArray(16)

    /** Textures intermédiaires d'une sortie. Une instance par surface de sortie. */
    inner class Target {
        internal var w = 0; internal var h = 0; internal var div = 0; internal var scale = 0f
        internal var src: Buffer? = null
        internal val near = arrayOfNulls<Buffer>(2)
        internal val far = arrayOfNulls<Buffer>(2)
        internal var held = Long.MIN_VALUE
        internal val dynamics = FrameDynamics()

        internal fun ensure(width: Int, height: Int) {
            val s = if (tier == QualityTier.ECO) 0.67f else 1f
            val d = when (tier) { QualityTier.ECO -> 6; QualityTier.BALANCED -> 4; QualityTier.HIGH -> 3 }
            if (w == width && h == height && div == d && scale == s) return
            release()
            w = width; h = height; div = d; scale = s
            src = Buffer((width * s).toInt(), (height * s).toInt())
            for (i in 0..1) { near[i] = Buffer(width / d, height / d); far[i] = Buffer(width / d / 3, height / d / 3) }
        }

        fun release() {
            src?.delete(); src = null
            for (i in 0..1) { near[i]?.delete(); near[i] = null; far[i]?.delete(); far[i] = null }
            w = 0; h = 0; held = Long.MIN_VALUE
        }
    }

    /**
     * @param texMatrix matrice tampon de sortie → texture d'entrée
     * @param bufferToScene orientation du tampon par rapport à la scène droite ([Orientation])
     * @param framebuffer destination, 0 = surface EGL courante
     */
    fun draw(target: Target, input: Int, texMatrix: FloatArray = identity, bufferToScene: FloatArray = upright, framebuffer: Int, width: Int, height: Int, timeNs: Long, bypass: Boolean) {
        val p = slot.current
        glDisable(GL_BLEND); glDisable(GL_DEPTH_TEST); glDisable(GL_SCISSOR_TEST); glDisable(GL_CULL_FACE)
        glBindVertexArray(vao)
        val kind = if (external) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GL_TEXTURE_2D
        if (p == null || bypass || p.look.isNeutral) {
            source.use(texMatrix, upright); bind(0, kind, input, source, "uSrc")
            output(framebuffer, width, height); quad()
            target.held = Long.MIN_VALUE
            finishFrame(kind); return
        }
        upload(p)
        val look = p.look; val e = look.effects
        val swap = Orientation.swapsAxes(bufferToScene)
        val sw = if (swap) height else width; val sh = if (swap) width else height
        target.ensure(sw, sh)
        val d = target.dynamics
        d.update(timeNs, e)
        // Cadence simulée : l'image captée est tenue jusqu'au cran suivant, le fichier garde sa cadence.
        if (e.visualFps == 0 || d.slot != target.held) {
            target.held = d.slot
            val src = target.src!!
            Orientation.sceneTextureMatrix(texMatrix, bufferToScene, scene)
            source.use(scene, upright); bind(0, kind, input, source, "uSrc"); src.bind(); quad()
            if (e.halation > 0f || e.bloom > 0f || e.diffusion > 0f || look.optics.streak > 0f || look.optics.mist > 0f) glow(target, src)
        }
        uniforms.update(look, d)
        finish.use(identity, bufferToScene)
        bind(0, GL_TEXTURE_2D, target.src!!.tex, finish, "uSrc")
        bind(1, GL_TEXTURE_2D, target.near[0]!!.tex, finish, "uNear")
        bind(2, GL_TEXTURE_2D, target.far[1]!!.tex, finish, "uFar")
        bind(3, GL_TEXTURE_2D, grain, finish, "uGrain")
        bind(4, GL_TEXTURE_2D, lut, finish, "uLut")
        bind(5, GL_TEXTURE_2D, stamp, finish, "uStamp")
        bind(6, GL_TEXTURE_2D, mark, finish, "uMark")
        val u = uniforms
        glUniform1f(finish["uLutSize"], p.size.toFloat())
        glUniform2f(finish["uRes"], sw.toFloat(), sh.toFloat())
        glUniform1f(finish["uUnit"], minOf(sw, sh) / 1080f)
        glUniform1fv(finish["uSeconds"], 1, u.seconds, 0); glUniform1fv(finish["uSeed"], 1, u.seed, 0)
        glUniform4fv(finish["uWeave"], 1, u.weave, 0); glUniform4fv(finish["uGlow"], 1, u.glow, 0)
        glUniform4fv(finish["uOptics"], 1, u.optics, 0); glUniform4fv(finish["uGrainA"], 1, u.grainA, 0)
        glUniform2fv(finish["uGrainB"], 1, u.grainB, 0); glUniform4fv(finish["uLeak"], 1, u.leak, 0)
        glUniform4fv(finish["uAnalogA"], 1, u.analogA, 0); glUniform4fv(finish["uAnalogB"], 1, u.analogB, 0)
        glUniform4fv(finish["uDust"], FrameDynamics.MAX_DUST, u.dust, 0); glUniform4fv(finish["uWear"], 1, u.wear, 0); glUniform4fv(finish["uHair"], FrameDynamics.MAX_HAIR, u.hair, 0)
        glUniform4fv(finish["uScratch"], FrameDynamics.MAX_SCRATCH, u.scratch, 0)
        glUniform4fv(finish["uLens"], 1, u.lens, 0); glUniform4fv(finish["uLensB"], 1, u.lensB, 0)
        var stampY = 0.045f
        if (look.watermark) {
            watermark()
            val mw = MARK_WIDTH * minOf(sw, sh) / sw; val mh = mw * sw * MARK_H / MARK_W / sh
            glUniform4f(finish["uMarkRect"], 1f - mw - 0.03f * minOf(sw, sh) / sw, 0.03f * minOf(sw, sh) / sh, mw, mh)
            // La date garde son coin, juste au-dessus de la signature.
            stampY = 0.03f * minOf(sw, sh) / sh + mh * 1.1f
        } else glUniform4f(finish["uMarkRect"], 0f, 0f, 0f, 0f)
        if (look.adjustments.dateStamp) {
            stamp()
            val hh = 0.052f * minOf(sw, sh) / sh; val ww = hh * sh * stampRatio / sw
            glUniform4f(finish["uStampRect"], 1f - ww - 0.045f, stampY, ww, hh)
        } else glUniform4f(finish["uStampRect"], 0f, 0f, 0f, 0f)
        output(framebuffer, width, height); quad()
        finishFrame(GL_TEXTURE_2D)
    }

    private fun glow(t: Target, src: Buffer) {
        val n0 = t.near[0]!!; val n1 = t.near[1]!!; val f0 = t.far[0]!!; val f1 = t.far[1]!!
        highlights.use(identity, upright); bind(0, GL_TEXTURE_2D, src.tex, highlights, "uSrc")
        glUniform2f(highlights["uStep"], 1f / src.w, 1f / src.h); n0.bind(); quad()
        fun pass(from: Buffer, to: Buffer, x: Float, y: Float) {
            blur.use(identity, upright); bind(0, GL_TEXTURE_2D, from.tex, blur, "uSrc"); glUniform2f(blur["uStep"], x, y); to.bind(); quad()
        }
        pass(n0, n1, 1f / n0.w, 0f); pass(n1, n0, 0f, 1f / n0.h)
        pass(n0, f0, 1.6f / f0.w, 0f); pass(f0, f1, 0f, 1.6f / f0.h)
    }

    private fun upload(p: PreparedLook) {
        if (uploaded === p) return
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, lut)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB10_A2, p.size * p.size, p.size, 0, GL_RGBA, GL_UNSIGNED_INT_2_10_10_10_REV, p.lut)
        glBindTexture(GL_TEXTURE_2D, 0)
        uploaded = p
    }

    /** Dos dateur : chiffres orangés, redessinés seulement quand la minute change. */
    private fun stamp() {
        val c = Calendar.getInstance().apply { stampTimeMs?.let { timeInMillis = it } }
        val text = String.format(Locale.US, "'%02d %2d %2d  %02d:%02d", c[Calendar.YEAR] % 100, c[Calendar.MONTH] + 1, c[Calendar.DAY_OF_MONTH], c[Calendar.HOUR_OF_DAY], c[Calendar.MINUTE])
        if (text == stampText) return
        stampText = text
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); textSize = 54f; letterSpacing = 0.06f }
        val bmp = Bitmap.createBitmap((paint.measureText(text) + 24).toInt(), 72, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        paint.color = 0xB0FF4A10.toInt(); paint.maskFilter = BlurMaskFilter(7f, BlurMaskFilter.Blur.NORMAL); canvas.drawText(text, 12f, 54f, paint)
        paint.color = 0xFFFF9A3C.toInt(); paint.maskFilter = null; canvas.drawText(text, 12f, 54f, paint)
        stampRatio = bmp.width / bmp.height.toFloat()
        glActiveTexture(GL_TEXTURE5); glBindTexture(GL_TEXTURE_2D, stamp)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0); bmp.recycle()
    }

    /** Signature dessinée une fois, avec une ombre pour rester lisible sur un ciel clair. */
    private fun watermark() {
        if (markReady) return
        val bmp = Bitmap.createBitmap(MARK_W, MARK_H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp); val k = (MARK_W - 2f * MARK_PAD) / Logo.WIDTH
        canvas.translate(MARK_PAD.toFloat(), MARK_PAD.toFloat()); canvas.scale(k, k)
        val letters = PathParser.createPathFromPathData(Logo.LETTERS)!!.apply { fillType = Path.FillType.EVEN_ODD }
        val sun = PathParser.createPathFromPathData(Logo.SUN)!!
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0x99000000.toInt(); paint.maskFilter = BlurMaskFilter(26f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(letters, paint); canvas.drawPath(sun, paint)
        paint.maskFilter = null
        paint.color = 0xFFFBF8F1.toInt(); canvas.drawPath(letters, paint)
        paint.color = 0xFFE02A1C.toInt(); canvas.drawPath(sun, paint)
        glActiveTexture(GL_TEXTURE6); glBindTexture(GL_TEXTURE_2D, mark)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0); bmp.recycle()
        glGenerateMipmap(GL_TEXTURE_2D)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
        markReady = true
    }

    private fun output(fb: Int, w: Int, h: Int) { glBindFramebuffer(GL_FRAMEBUFFER, fb); glViewport(0, 0, w, h) }
    private fun quad() = glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    private fun bind(unit: Int, kind: Int, tex: Int, p: Program, name: String) { glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(kind, tex); glUniform1i(p[name], unit) }
    private fun finishFrame(kind: Int) { glActiveTexture(GL_TEXTURE0); glBindTexture(kind, 0); glBindVertexArray(0); glUseProgram(0) }

    fun release() {
        listOf(source, highlights, blur, finish).forEach { it.delete() }
        glDeleteTextures(4, intArrayOf(grain, lut, stamp, mark), 0); glDeleteVertexArrays(1, intArrayOf(vao), 0)
        uploaded = null
    }

    internal class Buffer(width: Int, height: Int) {
        val w = width.coerceAtLeast(2); val h = height.coerceAtLeast(2)
        val tex = texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
        private val fbo = IntArray(1)
        init {
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
            glGenFramebuffers(1, fbo, 0); glBindFramebuffer(GL_FRAMEBUFFER, fbo[0])
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex, 0)
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "Tampon GL incomplet $w×$h" }
        }
        fun bind() { glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]); glViewport(0, 0, w, h) }
        fun delete() { glDeleteFramebuffers(1, fbo, 0); glDeleteTextures(1, intArrayOf(tex), 0) }
    }

    internal class Program(vertex: String, fragment: String) {
        private val id = glCreateProgram()
        private val locations = HashMap<String, Int>()
        init {
            val v = shader(GL_VERTEX_SHADER, vertex); val f = shader(GL_FRAGMENT_SHADER, fragment)
            glAttachShader(id, v); glAttachShader(id, f); glLinkProgram(id); glDeleteShader(v); glDeleteShader(f)
            val ok = IntArray(1); glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
            check(ok[0] == GL_TRUE) { "Édition de liens GLSL : ${glGetProgramInfoLog(id)}" }
        }
        operator fun get(name: String): Int = locations[name] ?: glGetUniformLocation(id, name).also { locations[name] = it }
        fun use(tex: FloatArray, orient: FloatArray) { glUseProgram(id); glUniformMatrix4fv(this["uTex"], 1, false, tex, 0); glUniform4fv(this["uOrient"], 1, orient, 0) }
        fun delete() = glDeleteProgram(id)

        private fun shader(type: Int, src: String): Int {
            val s = glCreateShader(type); glShaderSource(s, src); glCompileShader(s)
            val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] == GL_TRUE) { "Compilation GLSL : ${glGetShaderInfoLog(s)}" }
            return s
        }
    }

    companion object {
        private const val MARK_W = 640; private const val MARK_H = 120; private const val MARK_PAD = 20
        /** Largeur de la signature, en part du petit côté de l'image. */
        private const val MARK_WIDTH = 0.23f

        /** Tuile calculée une fois par processus. */
        private val tileBytes: ByteArray by lazy { GrainTexture.generate() }
        private fun tile(): ByteBuffer = ByteBuffer.allocateDirect(tileBytes.size).apply { put(tileBytes); position(0) }

        fun texture(kind: Int, wrap: Int): Int {
            val id = IntArray(1); glGenTextures(1, id, 0); glActiveTexture(GL_TEXTURE0); glBindTexture(kind, id[0])
            glTexParameteri(kind, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(kind, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(kind, GL_TEXTURE_WRAP_S, wrap); glTexParameteri(kind, GL_TEXTURE_WRAP_T, wrap)
            return id[0]
        }
    }
}
