package com.iroluma.engine.camera

import android.graphics.SurfaceTexture
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import androidx.camera.core.CameraEffect
import androidx.camera.core.SurfaceOutput
import androidx.camera.core.SurfaceProcessor
import androidx.camera.core.SurfaceRequest
import com.iroluma.core.camera.ScanPath
import com.iroluma.core.model.QualityTier
import com.iroluma.core.render.Framing
import com.iroluma.core.render.Orientation
import com.iroluma.core.render.PixelSize
import com.iroluma.core.render.SlitScan
import com.iroluma.engine.gl.CodeScanner
import com.iroluma.engine.gl.Egl
import com.iroluma.engine.gl.FaceFinder
import com.iroluma.engine.gl.FilmRenderer
import com.iroluma.engine.gl.LightMeter
import com.iroluma.engine.gl.LookSlot
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException

/**
 * Reçoit le flux caméra et le développe vers le viseur et l'encodeur dans le même passage GPU.
 * Aucune image ne repasse par le CPU. Tout s'exécute sur un fil GL dédié.
 */
class FilmSurfaceProcessor(private val slot: LookSlot, private val onVideoSize: (PixelSize) -> Unit) : SurfaceProcessor {
    private val thread = HandlerThread("iroluma-gl", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    val executor = Executor { r -> if (!handler.post(r)) throw RejectedExecutionException("fil GL arrêté") }

    private var egl: Egl? = null
    private var renderer: FilmRenderer? = null
    private val outputs = LinkedHashMap<SurfaceOutput, Output>()
    private val upright = FloatArray(16).also { Orientation.upright(0, it) }

    @Volatile var bypassPreview = false
    /** Pendant une prise, « comparer » ne doit jamais toucher au fichier. */
    @Volatile var recording = false
    /** Prise suspendue : le compteur incrusté s'arrête avec elle. */
    @Volatile var paused = false
    private var lastTime = 0L
    var battery: () -> Int? = { null }
    @Volatile var tier = QualityTier.BALANCED
    /** Cherche un QR Code dans le flux brut. Ignoré pendant une prise. */
    @Volatile var onCode: ((String) -> Unit)? = null
    /** Recherche demandée : plus rapide que la veille du viseur. */
    @Volatile var searching = false
    private var scanner: CodeScanner? = null
    /** Bilan de la recherche en cours, côté caméra. */
    @Volatile var scanned = ScanPath()
    val stats = RenderStats()
    /** Heure (System.nanoTime) de la dernière image reçue de la caméra. */
    @Volatile var lastFrameNanos = 0L; private set

    /** La caméra ouverte sera montrée et enregistrée en miroir. */
    @Volatile var mirrored = false

    /** Photo à fente demandée au viseur. [onDone] reçoit l'image entière, ou `null` si le viseur s'est arrêté avant. Appels depuis le fil GL. */
    class SlitShot(val onProgress: (Float) -> Unit, val onDone: (android.graphics.Bitmap?) -> Unit) { val scan = SlitScan() }
    @Volatile private var slit: SlitShot? = null
    fun startSlit(s: SlitShot) { handler.post { slit = s } }
    fun cancelSlit(s: SlitShot) { handler.post { if (slit === s) endSlit(null) } }
    private fun endSlit(image: android.graphics.Bitmap?) { val s = slit ?: return; slit = null; s.onDone(image) }

    private class Output(val egl: EGLSurface, val target: FilmRenderer.Target, val size: PixelSize, val video: Boolean, val preview: Boolean) {
        val matrix = FloatArray(16)
        val orient = FloatArray(4)
        var announced = false
    }

    private fun renderer(): FilmRenderer {
        if (egl == null) egl = Egl()
        return renderer ?: FilmRenderer(external = true, slot).also { it.battery = battery; renderer = it }
    }

    override fun onInputSurface(request: SurfaceRequest) {
        try { renderer() } catch (e: RuntimeException) { Log.e(TAG, "GL", e); request.willNotProvideSurface(); return }
        val tex = FilmRenderer.texture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_CLAMP_TO_EDGE)
        val st = SurfaceTexture(tex).apply { setDefaultBufferSize(request.resolution.width, request.resolution.height) }
        val surface = Surface(st)
        val matrix = FloatArray(16)
        var last = 0L
        st.setOnFrameAvailableListener({
            if (it.isReleased) return@setOnFrameAvailableListener
            egl?.makeIdle()
            it.updateTexImage()
            val t = it.timestamp
            if (t != last) { last = t; lastFrameNanos = System.nanoTime(); it.getTransformMatrix(matrix); render(tex, matrix, t); measure(tex, t); scan(tex, matrix, request.resolution.width, request.resolution.height, t) }
        }, handler)
        request.setTransformationInfoListener(executor) { Orientation.upright(it.rotationDegrees, upright) }
        request.provideSurface(surface, executor) {
            st.setOnFrameAvailableListener(null); surface.release(); st.release()
            egl?.makeIdle(); GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
        }
    }

    override fun onOutputSurface(output: SurfaceOutput) {
        val r = try { renderer() } catch (e: RuntimeException) { output.close(); return }
        val surface = output.getSurface(executor) { drop(output); output.close() }
        val window = egl!!.window(surface)
        if (window == null) { output.close(); return }
        val video = output.targets and CameraEffect.VIDEO_CAPTURE != 0
        outputs[output] = Output(window, r.Target(), PixelSize(output.size.width, output.size.height), video, output.targets and CameraEffect.PREVIEW != 0)
    }

    private fun render(tex: Int, matrix: FloatArray, timeNs: Long) {
        val r = renderer ?: return; val gl = egl ?: return
        val begin = System.nanoTime()
        val shot = slit
        // Une photo à fente garde toute la définition du viseur, même sur un téléphone chaud.
        r.tier = if (shot != null) QualityTier.HIGH else tier
        if (!recording) r.recordingSinceNs = Long.MIN_VALUE else if (r.recordingSinceNs == Long.MIN_VALUE) r.recordingSinceNs = timeNs else if (paused) r.recordingSinceNs += timeNs - lastTime
        lastTime = timeNs
        for ((o, out) in outputs) o.updateTransformMatrix(out.matrix, matrix)
        faces(r, tex, timeNs, shot != null)
        var broken: SurfaceOutput? = null
        for ((o, out) in outputs) {
            // Le flux partagé viseur + vidéo arrive dans le sens du capteur ; CameraX le redresse ensuite.
            // Seul ce flux partagé est retourné après nous ; un aperçu séparé porte déjà le miroir dans sa matrice.
            Orientation.bufferToScene(upright, out.matrix, out.orient, mirrored && out.video && out.preview)
            if (!out.announced) {
                out.announced = true
                onVideoSize(Framing.rotated(out.size.width, out.size.height, if (Orientation.swapsAxes(out.orient)) 90 else 0))
            }
            if (!gl.makeCurrent(out.egl)) { broken = o; continue }
            r.draw(out.target, tex, out.matrix, out.orient, 0, out.size.width, out.size.height, timeNs, (bypassPreview || searching) && !(out.video && recording) && shot == null, shot?.scan?.takeIf { out.preview })
            if (shot != null && out.preview && slit === shot) {
                shot.onProgress(shot.scan.progress)
                if (shot.scan.done) endSlit(try { r.source(out.target) } catch (e: Throwable) { if (e !is Exception && e !is OutOfMemoryError) throw e; Log.e(TAG, "Photo à fente", e); null })
            }
            if (!gl.present(out.egl, timeNs)) broken = o else { if (out.video) stats.video(); if (out.preview) stats.preview() }
        }
        broken?.let(::drop)
        gl.makeIdle()
        stats.frame(timeNs, System.nanoTime() - begin)
    }

    private var finder: FaceFinder? = null
    /** Un objectif qui maquille suit les visages du viseur ; la vidéo reçoit les mêmes, à la même image. */
    private fun faces(r: FilmRenderer, tex: Int, timeNs: Long, still: Boolean) {
        val out = outputs.values.firstOrNull { it.preview } ?: outputs.values.firstOrNull()
        if (out == null || still || (slot.current?.look?.optics?.face ?: 0f) <= 0f) { finder?.let { r.faces = null; it.release(); finder = null }; return }
        Orientation.bufferToScene(upright, out.matrix, out.orient, mirrored && out.video && out.preview)
        val f = finder ?: FaceFinder().also { finder = it; r.faces = it.faces }; val w = out.size.width.toFloat(); val h = out.size.height.toFloat()
        try { f.follow(r, tex, out.matrix, out.orient, if (Orientation.swapsAxes(out.orient)) h / w else w / h, timeNs, if (tier == QualityTier.ECO) 90_000_000L else 0L) } catch (e: RuntimeException) { Log.e(TAG, "Suivi du visage", e) }
    }

    /** Demandé par un viseur optique : la lumière de la scène, quelques fois par seconde. */
    @Volatile var onLight: ((ev: Float) -> Unit)? = null
    private var light: LightMeter? = null
    private fun measure(tex: Int, timeNs: Long) {
        val report = onLight
        if (report == null) { light?.let { egl?.makeIdle(); it.release(); light = null }; return }
        val r = renderer ?: return
        // Ce que montre le viseur, cadrage et sens compris.
        val out = outputs.values.firstOrNull { it.preview } ?: return
        try { val m = light ?: LightMeter().also { light = it }; if (m.offer(r, tex, out.matrix, out.orient, timeNs)) report(m.ev) } catch (e: RuntimeException) { Log.e(TAG, "Posemètre", e) }
    }

    private fun scan(tex: Int, matrix: FloatArray, w: Int, h: Int, timeNs: Long) {
        val wanted = onCode != null && !recording && (searching || tier != QualityTier.ECO)
        if (!wanted) { scanner?.let { egl?.makeIdle(); it.release(); scanner = null }; return }
        val r = renderer ?: return
        try { (scanner ?: CodeScanner({ scanned = it.copy(images = scanned.images + 1) }) { onCode?.invoke(it) }.also { scanner = it }).offer(r, tex, matrix, w, h, timeNs, searching) }
        catch (e: RuntimeException) { Log.e(TAG, "Lecture du QR Code", e) }
    }

    private fun drop(o: SurfaceOutput) {
        val out = outputs.remove(o) ?: return
        if (out.preview) endSlit(null)
        egl?.makeIdle(); out.target.release(); egl?.destroy(out.egl)
    }

    fun release() {
        handler.post {
            outputs.keys.toList().forEach { drop(it); it.close() }
            egl?.makeIdle(); scanner?.release(); scanner = null; light?.release(); light = null; finder?.release(); finder = null
            renderer?.release(); renderer = null; egl?.release(); egl = null
            thread.quitSafely()
        }
    }

    private companion object { const val TAG = "IrolumaGL" }
}

/** Compteurs sans allocation, relevés une fois par seconde par l'outil de diagnostic. */
class RenderStats {
    private var frames = 0; private var previews = 0; private var videos = 0; private var cost = 0L; private var last = 0L
    private var interval = 0L
    var dropped = 0L; private set

    @Synchronized fun frame(timeNs: Long, renderNs: Long) {
        val dt = timeNs - last
        if (last != 0L && dt in 1..1_000_000_000L) {
            if (interval > 0 && dt > interval * 3 / 2) dropped += (dt + interval / 2) / interval - 1
            interval = if (interval == 0L) dt else minOf(interval + interval / 50, dt.coerceAtLeast(interval - interval / 10))
        }
        last = timeNs; frames++; cost += renderNs
    }
    @Synchronized fun preview() { previews++ }
    @Synchronized fun video() { videos++ }
    /** entrée, aperçu, vidéo (images/s) et coût moyen (ms). */
    @Synchronized fun take(seconds: Float): FloatArray {
        val r = floatArrayOf(frames / seconds, previews / seconds, videos / seconds, if (frames > 0) cost / frames / 1e6f else 0f)
        frames = 0; previews = 0; videos = 0; cost = 0; return r
    }
    @Synchronized fun reset() { dropped = 0; last = 0; interval = 0 }
}
