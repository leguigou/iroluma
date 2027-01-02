package com.iroluma.engine.gl

import android.graphics.*
import android.opengl.GLES11Ext
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.opengl.Matrix
import androidx.core.graphics.PathParser
import com.iroluma.core.look.*
import com.iroluma.core.model.Logo
import com.iroluma.core.model.QualityTier
import com.iroluma.core.render.*
import java.nio.ByteBuffer
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Moteur argentique OpenGL ES 3. Unique implémentation des passes, utilisée par le viseur,
 * l'enregistrement et le développement différé : même look, même timestamp, même image.
 * Non réentrant ; à utiliser depuis un seul fil disposant d'un contexte courant.
 */
class FilmRenderer(private val external: Boolean, private val slot: LookSlot) {
    var tier = QualityTier.BALANCED
    /** Date incrustée. `null` = maintenant. */
    var stampTimeMs: Long? = null
    /** Une photo : la date est celle du déclenchement, et il n'y a pas de compteur. */
    var still = false
    /** Horodatage de la première image de la prise en direct. */
    var recordingSinceNs = Long.MIN_VALUE
    var battery: () -> Int? = { null }
    var faces: FaceSet? = null // visages de l'image à dessiner, pour un objectif qui les maquille

    private val source = Program(Shaders.VERTEX, if (external) Shaders.SOURCE_OES else Shaders.SOURCE_2D)
    private val highlights = Program(Shaders.VERTEX, Shaders.HIGHLIGHTS)
    private val blur = Program(Shaders.VERTEX, Shaders.BLUR)
    private val finishes = Variants(Shaders.FINISH)
    private val writing = Program(Shaders.VERTEX, Shaders.STAMP)
    private val glasses = Variants(LensShader.LENS)
    private var lights: LightPasses? = null; private var makeup: FacePass? = null
    private val vao = IntArray(1).also { glGenVertexArrays(1, it, 0) }[0]
    private val grain = texture(GL_TEXTURE_2D, GL_REPEAT).also {
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, GrainTexture.SIZE, GrainTexture.SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, tile())
    }
    private val lut = texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
    private val stamp = texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
    private val mark = texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
    private var markReady = false
    private var uploaded: PreparedLook? = null
    private val uniforms = FilmUniforms()
    private val painter = OsdPainter()
    private val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val upright = FloatArray(4).also(Orientation::identity)
    private val scene = FloatArray(16)

    /** Textures intermédiaires d'une sortie. Une instance par surface de sortie. */
    inner class Target {
        internal var w = 0; internal var h = 0; internal var scale = 0f
        internal var src: Buffer? = null
        /** Image d'avant la passe LENS : miroirs du kaléidoscope, ou date écrite sur la bande derrière un objectif qui déforme. */
        internal var bare: Buffer? = null
        internal val near = arrayOfNulls<Buffer>(2)
        internal val far = arrayOfNulls<Buffer>(2)
        internal val lit = LightPasses.Images(); internal val face = FacePass.Images()
        internal var held = Long.MIN_VALUE
        internal val dynamics = FrameDynamics()
        internal var osdTex = 0; internal var osdBitmap: Bitmap? = null; internal var osdOverlay: Overlay? = null; internal var osdLifted = false
        internal var osdTick = 0L; internal var osdElapsed = 0; internal var osdW = 0; internal var osdH = 0

        internal fun ensure(width: Int, height: Int) {
            val s = if (tier == QualityTier.ECO) 0.67f else 1f
            if (w == width && h == height && scale == s) return
            release()
            w = width; h = height; scale = s
            src = Buffer((width * s).toInt(), (height * s).toInt())
            // Les halos se calculent sur une image de taille fixe : la même largeur dans le viseur, la vidéo, une photo de 12 Mpx et l'export.
            val g = GLOW_SIDE / minOf(width, height); val nw = (width * g).roundToInt(); val nh = (height * g).roundToInt()
            for (i in 0..1) { near[i] = Buffer(nw, nh); far[i] = Buffer(nw / 3, nh / 3) }
        }

        fun release() {
            src?.delete(); src = null; bare?.delete(); bare = null
            for (i in 0..1) { near[i]?.delete(); near[i] = null; far[i]?.delete(); far[i] = null }
            lit.release(); face.release()
            if (osdTex != 0) { glDeleteTextures(1, intArrayOf(osdTex), 0); osdTex = 0 }
            osdBitmap?.recycle(); osdBitmap = null; osdOverlay = null
            w = 0; h = 0; held = Long.MIN_VALUE
        }
    }

    /**
     * @param texMatrix matrice tampon de sortie → texture d'entrée
     * @param bufferToScene orientation du tampon par rapport à la scène droite ([Orientation])
     * @param framebuffer destination, 0 = surface EGL courante
     * @param slit photo à fente en cours : les lignes déjà figées ne sont plus redessinées
     */
    fun draw(target: Target, input: Int, texMatrix: FloatArray = identity, bufferToScene: FloatArray = upright, framebuffer: Int, width: Int, height: Int, timeNs: Long, bypass: Boolean, slit: SlitScan? = null) {
        val p = slot.current
        glDisable(GL_BLEND); glDisable(GL_DEPTH_TEST); glDisable(GL_SCISSOR_TEST); glDisable(GL_CULL_FACE)
        glBindVertexArray(vao)
        val kind = if (external) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GL_TEXTURE_2D
        if (p == null || bypass || p.look.isNeutral && slit == null) {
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
        // Sur une bande, la date fait partie de l'image : elle en prend les défauts.
        val taped = look.overlay.baked && e.analog.dropouts > 0f && e.fisheye <= 0f
        val u = uniforms; u.update(look, d)
        val bent = taped && (u.lens[0] != 1f || u.lens[1] != 0f || u.lens[2] > 0f || u.lens[3] > 0f || u.blur[0] > 0f || u.blur[1] > 0f || u.air[1] > 0f)
        val blurred = u.blur[0] > 0f || u.blur[1] > 0f; val lit = blurred || u.air[0] > 0f || u.air[1] > 0f || u.air[2] > 0f
        // Le kaléidoscope est devant la pellicule : halos, grain et date gardent leur place.
        val folded = u.mirrors[0] > 0f
        // Cadence simulée : l'image captée est tenue jusqu'au cran suivant, le fichier garde sa cadence.
        if (e.visualFps == 0 || d.slot != target.held) {
            target.held = d.slot
            val src = target.src!!
            Orientation.sceneTextureMatrix(texMatrix, bufferToScene, scene)
            val bare = if (bent || folded) target.bare ?: Buffer(src.w, src.h).also { target.bare = it } else null
            val pass = if (look.optics.face > 0f && faces != null && slit == null) makeup ?: FacePass().also { makeup = it } else null
            val raw = pass?.begin(target.face, faces!!, scene, src, sw, sh)
            source.use(scene, upright); bind(0, kind, input, source, "uSrc")
            if (raw != null) { raw.bind(); quad(); pass.ready(target.face, sw, sh, look.optics.face, vao, identity, upright) }
            if (bare != null) {
                bare.bind(); quad()
                if (bent && blurred) { glow(target, bare); passes().soften(target.lit, bare, target.near[0]!!, target.far[1]!!, u, sw, sh) }
                val glass = glasses.pick(bent && lit); glass.use(identity, upright); bind(0, GL_TEXTURE_2D, bare.tex, glass, "uSrc")
                glUniform2f(glass["uRes"], sw.toFloat(), sh.toFloat()); if (bent) glUniform4fv(glass["uLens"], 1, u.lens, 0) else glUniform4f(glass["uLens"], 1f, 0f, 0f, 0f)
                glUniform1f(glass["uSharp"], u.analogA[0]); glUniform1fv(glass["uMirrors"], 1, u.mirrors, 0)
                bind(1, GL_TEXTURE_2D, (target.lit.soft[1] ?: target.near[0]!!).tex, glass, "uSoft"); glActiveTexture(GL_TEXTURE0)
                if (bent) { glUniform4fv(glass["uBlur"], 1, u.blur, 0); glUniform4fv(glass["uAir"], 1, u.air, 0) } else { glUniform4f(glass["uBlur"], 0f, 0f, 0f, 0f); glUniform4f(glass["uAir"], 0f, 0f, 0f, 0f) }
            }
            src.bind(); if (slit != null) freeze(slit, src, timeNs) else quad()
            // Avant la date : ses chiffres clairs ne doivent pas briller comme des lampes.
            if (u.air[0] > 0f) { glow(target, src); passes().stars(target.lit, src, target.near[0]!!, target.far[1]!!, look.optics.points) }
            if (taped) {
                overlay(target, look, sw, sh, timeNs)
                writing.use(identity, upright); bind(5, GL_TEXTURE_2D, target.osdTex, writing, "uStamp"); src.bind()
                glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA); quad(); glDisable(GL_BLEND)
            }
            val soften = blurred && !bent
            if (soften || e.halation > 0f || e.bloom > 0f || e.diffusion > 0f || look.optics.streak > 0f || look.optics.mist > 0f) glow(target, src)
            if (soften) passes().soften(target.lit, src, target.near[0]!!, target.far[1]!!, u, sw, sh)
        }
        val osd = look.overlay.baked && !taped
        // Avant de brancher l'image : créer la texture de la date occupe l'unité 0, celle de uSrc.
        if (osd) overlay(target, look, sw, sh, timeNs)
        val finish = finishes.pick(lit || u.skin[0] > 0f); finish.use(identity, bufferToScene)
        bind(0, GL_TEXTURE_2D, target.src!!.tex, finish, "uSrc")
        bind(1, GL_TEXTURE_2D, target.near[0]!!.tex, finish, "uNear")
        bind(2, GL_TEXTURE_2D, target.far[1]!!.tex, finish, "uFar")
        bind(3, GL_TEXTURE_2D, grain, finish, "uGrain")
        bind(4, GL_TEXTURE_2D, lut, finish, "uLut")
        bind(5, GL_TEXTURE_2D, if (osd) target.osdTex else stamp, finish, "uStamp")
        bind(6, GL_TEXTURE_2D, mark, finish, "uMark")
        bind(7, GL_TEXTURE_2D, (target.lit.soft[1] ?: target.near[0]!!).tex, finish, "uSoft")
        bind(8, GL_TEXTURE_2D, (target.lit.star[3] ?: target.near[0]!!).tex, finish, "uRays")
        glUniform1f(finish["uLutSize"], p.size.toFloat())
        glUniform2f(finish["uRes"], sw.toFloat(), sh.toFloat())
        glUniform1f(finish["uUnit"], minOf(sw, sh) / 1080f)
        glUniform1fv(finish["uSeconds"], 1, u.seconds, 0); glUniform1fv(finish["uSeed"], 1, u.seed, 0)
        glUniform4fv(finish["uWeave"], 1, u.weave, 0); glUniform4fv(finish["uGlow"], 1, u.glow, 0)
        glUniform4fv(finish["uOptics"], 1, u.optics, 0); glUniform4fv(finish["uGrainA"], 1, u.grainA, 0)
        glUniform2fv(finish["uGrainB"], 1, u.grainB, 0); glUniform4fv(finish["uLeak"], 1, u.leak, 0)
        glUniform4fv(finish["uAnalogA"], 1, u.analogA, 0); glUniform4fv(finish["uAnalogB"], 1, u.analogB, 0); glUniform4fv(finish["uTape"], 1, u.tape, 0)
        glUniform4fv(finish["uDust"], FrameDynamics.MAX_DUST, u.dust, 0); glUniform4fv(finish["uWear"], 1, u.wear, 0); glUniform4fv(finish["uHair"], FrameDynamics.MAX_HAIR, u.hair, 0)
        glUniform4fv(finish["uScratch"], FrameDynamics.MAX_SCRATCH, u.scratch, 0)
        if (bent) {
            glUniform4f(finish["uLens"], 1f, 0f, 0f, 0f); glUniform4f(finish["uBlur"], 0f, 0f, 0f, 0f); glUniform4f(finish["uAir"], u.air[0], 0f, u.air[2], 0f)
        } else { glUniform4fv(finish["uLens"], 1, u.lens, 0); glUniform4fv(finish["uBlur"], 1, u.blur, 0); glUniform4fv(finish["uAir"], 1, u.air, 0) }
        glUniform4fv(finish["uLensB"], 1, u.lensB, 0); glUniform1fv(finish["uSkin"], 1, u.skin, 0)
        if (look.watermark) {
            watermark()
            // À l'intérieur de la bordure de pellicule, s'il y en a une.
            val u1 = minOf(sw, sh) / 1000f; val edge = look.overlay.border.insets(sw / u1, sh / u1)
            // Le shader compte depuis le bas.
            val top = Signature.y(look.markAt, sw / u1, sh / u1, edge)
            glUniform4f(finish["uMarkRect"], Signature.x(look.markAt, sw / u1, edge) * u1 / sw, 1f - (top + Signature.HEIGHT) * u1 / sh, Signature.WIDTH * u1 / sw, Signature.HEIGHT * u1 / sh)
        } else glUniform4f(finish["uMarkRect"], 0f, 0f, 0f, 0f)
        glUniform4f(finish["uStampRect"], 0f, 0f, if (osd) 1f else 0f, if (osd) 1f else 0f)
        output(framebuffer, width, height); quad()
        finishFrame(GL_TEXTURE_2D)
    }

    /** Les lignes au-dessus de la fente gardent leur instant ; celles qu'elle franchit passent de l'image d'avant à celle-ci. */
    private fun freeze(s: SlitScan, src: Buffer, timeNs: Long) {
        s.step(timeNs, src.h)
        glEnable(GL_SCISSOR_TEST)
        if (s.to < src.h) { glScissor(0, 0, src.w, src.h - s.to); quad() }
        if (s.to > s.from) {
            glEnable(GL_BLEND); glBlendFunc(GL_CONSTANT_ALPHA, GL_ONE_MINUS_CONSTANT_ALPHA)
            val n = if (s.hurry) 1 else minOf(SlitScan.STEPS, s.to - s.from)
            for (i in 0 until n) {
                val a = s.from + (s.to - s.from) * i / n; val b = s.from + (s.to - s.from) * (i + 1) / n
                glBlendColor(0f, 0f, 0f, (i + 1f) / n); glScissor(0, src.h - b, src.w, b - a); quad()
            }
            glDisable(GL_BLEND)
        }
        glDisable(GL_SCISSOR_TEST)
    }

    /** L'image non développée d'une sortie, droite, relue une seule fois à la fin d'une photo à fente. */
    fun source(t: Target): Bitmap? {
        val b = t.src ?: return null
        glBindFramebuffer(GL_FRAMEBUFFER, b.id)
        val px = ByteBuffer.allocateDirect(b.w * b.h * 4); glReadPixels(0, 0, b.w, b.h, GL_RGBA, GL_UNSIGNED_BYTE, px); px.position(0)
        val raw = Bitmap.createBitmap(b.w, b.h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(px) }
        return Bitmap.createBitmap(raw, 0, 0, b.w, b.h, android.graphics.Matrix().apply { setScale(1f, -1f) }, false).also { if (it !== raw) raw.recycle() }
    }

    private fun glow(t: Target, src: Buffer) {
        val n0 = t.near[0]!!; val n1 = t.near[1]!!; val f0 = t.far[0]!!; val f1 = t.far[1]!!
        highlights.use(identity, upright); bind(0, GL_TEXTURE_2D, src.tex, highlights, "uSrc")
        glUniform2f(highlights["uStep"], .25f / n0.w, .25f / n0.h); n0.bind(); quad()
        fun pass(from: Buffer, to: Buffer, x: Float, y: Float) {
            blur.use(identity, upright); bind(0, GL_TEXTURE_2D, from.tex, blur, "uSrc"); glUniform2f(blur["uStep"], x, y); to.bind(); quad()
        }
        pass(n0, n1, 1f / n0.w, 0f); pass(n1, n0, 0f, 1f / n0.h)
        pass(n0, f0, 1.6f / f0.w, 0f); pass(f0, f1, 0f, 1.6f / f0.h)
    }

    private fun passes() = lights ?: LightPasses().also { lights = it }

    private fun upload(p: PreparedLook) {
        if (uploaded === p) return
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, lut)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB10_A2, p.size * p.size, p.size, 0, GL_RGBA, GL_UNSIGNED_INT_2_10_10_10_REV, p.lut)
        glBindTexture(GL_TEXTURE_2D, 0)
        uploaded = p
    }

    /** Date et témoins : redessinés seulement quand un chiffre change, dans une image réutilisée. */
    private fun overlay(t: Target, look: ResolvedLook, sw: Int, sh: Int, timeNs: Long) {
        val o = look.overlay
        val base = look.shotAt ?: stampTimeMs
        val live = base == null && !still
        val now = if (base == null) System.currentTimeMillis() else if (still) base else base + timeNs / 1_000_000
        val shown = o.indicators == Indicators.VIDEO
        val elapsed = when { !shown && !o.counter -> 0; still -> -1; !live -> (timeNs / 1_000_000_000).toInt().coerceAtLeast(0); recordingSinceNs == Long.MIN_VALUE -> -1; else -> ((timeNs - recordingSinceNs) / 1_000_000_000).toInt().coerceAtLeast(0) }
        val tick = if (!o.stamped) 0L else if (o.time && (o.lettering == DisplayStyle.MINIDV || o.lettering == DisplayStyle.SURVEILLANCE)) now / 1000 else now / 60_000
        if (t.osdOverlay != o || t.osdLifted != look.watermark || t.osdTick != tick || t.osdElapsed != elapsed || t.osdW != sw || t.osdH != sh) {
            t.osdOverlay = o; t.osdLifted = look.watermark; t.osdTick = tick; t.osdElapsed = elapsed; t.osdW = sw; t.osdH = sh
            val k = OSD_SIDE / minOf(sw, sh); val bw = (sw * k).toInt(); val bh = (sh * k).toInt()
            val fresh = t.osdBitmap?.let { it.width != bw || it.height != bh } ?: true
            if (fresh) { t.osdBitmap?.recycle(); t.osdBitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888) }
            val bmp = t.osdBitmap!!
            if (!fresh) bmp.eraseColor(0)
            val canvas = Canvas(bmp).apply { scale(OSD_SIDE / 1000f, OSD_SIDE / 1000f) }
            val state = OsdState(clock(now), elapsed.takeIf { it >= 0 }, if (live && shown) battery() else null)
            val uw = bw * 1000f / OSD_SIDE; val uh = bh * 1000f / OSD_SIDE
            painter.draw(canvas, o.border.draw(uw, uh))
            // L'opacité porte sur l'ensemble : trait et lueur ne doivent pas se voir l'un à travers l'autre.
            canvas.saveLayerAlpha(null, (o.opacity.coerceIn(0f, 1f) * 255).toInt()); painter.draw(canvas, Osd.draw(o, state, uw, uh, true, shown, look.watermark)); canvas.restore()
            if (t.osdTex == 0) t.osdTex = texture(GL_TEXTURE_2D, GL_CLAMP_TO_EDGE)
            glActiveTexture(GL_TEXTURE5); glBindTexture(GL_TEXTURE_2D, t.osdTex)
            if (fresh) GLUtils.texImage2D(GL_TEXTURE_2D, 0, bmp, 0) else GLUtils.texSubImage2D(GL_TEXTURE_2D, 0, 0, 0, bmp)
        }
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
        listOf(source, highlights, blur, writing).forEach { it.delete() }; finishes.delete(); glasses.delete()
        lights?.release(); lights = null; makeup?.release(); makeup = null
        glDeleteTextures(4, intArrayOf(grain, lut, stamp, mark), 0); glDeleteVertexArrays(1, intArrayOf(vao), 0)
        uploaded = null
    }

    companion object {
        /** Petit côté de l'image où se calculent les halos, en pixels. */
        private const val GLOW_SIDE = 270f
        /** Petit côté de l'image des témoins, en pixels. */
        private const val OSD_SIDE = 720f
        private const val MARK_W = 640; private const val MARK_H = 120; private const val MARK_PAD = 20

        /** Tuile calculée une fois par processus. */
        private val tileBytes: ByteArray by lazy { GrainTexture.generate() }
        private fun tile(): ByteBuffer = ByteBuffer.allocateDirect(tileBytes.size).apply { put(tileBytes); position(0) }

        fun clock(ms: Long): OsdClock = Calendar.getInstance().run { timeInMillis = ms; OsdClock(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH), get(Calendar.HOUR_OF_DAY), get(Calendar.MINUTE), get(Calendar.SECOND)) }

        fun texture(kind: Int, wrap: Int): Int {
            val id = IntArray(1); glGenTextures(1, id, 0); glActiveTexture(GL_TEXTURE0); glBindTexture(kind, id[0])
            glTexParameteri(kind, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(kind, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(kind, GL_TEXTURE_WRAP_S, wrap); glTexParameteri(kind, GL_TEXTURE_WRAP_T, wrap)
            return id[0]
        }
    }
}
