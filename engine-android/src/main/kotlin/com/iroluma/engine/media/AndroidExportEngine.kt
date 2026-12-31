@file:androidx.annotation.OptIn(UnstableApi::class)

package com.iroluma.engine.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.*
import com.iroluma.core.data.*
import com.iroluma.core.model.ExportCodec
import com.iroluma.core.model.QualityTier
import com.iroluma.core.render.Framing
import com.iroluma.core.render.PixelSize
import com.iroluma.engine.camera.AndroidCameraEngine
import com.iroluma.engine.gl.LookSlot
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Développement différé par Media3 Transformer. Écrit dans le cache puis publie un nouveau fichier. */
class AndroidExportEngine private constructor(private val app: Context) {
    companion object {
        private const val STALL_MS = 60_000L
        private val TRANSIENT = setOf(
            ExportException.ERROR_CODE_DECODER_INIT_FAILED, ExportException.ERROR_CODE_DECODING_FAILED,
            ExportException.ERROR_CODE_ENCODER_INIT_FAILED, ExportException.ERROR_CODE_ENCODING_FAILED,
            // Android gèle une application laissée en arrière-plan : au retour, Media3 croit l'écriture bloquée.
            ExportException.ERROR_CODE_MUXING_TIMEOUT,
        )

        fun create(app: Context, scope: CoroutineScope): ExportEngine {
            val engine = AndroidExportEngine(app)
            return DevelopQueue(scope, { it is ExportException && it.errorCode in TRANSIENT }, { Log.e("IrolumaExport", "Export", it) }, engine::develop)
        }

        /** Copie vers [out], hors de la file et de la galerie : la planche ne la montre pas. */
        suspend fun copy(app: Context, request: ExportRequest, out: File, progress: (Float) -> Unit) = withContext(Dispatchers.Main) {
            val slot = LookSlot().also { withContext(Dispatchers.Default) { it.setNow(request.look) } }
            AndroidExportEngine(app).transform(request, slot, out, progress)
        }
    }

    private suspend fun develop(request: ExportRequest, progress: (Float) -> Unit): MediaEntry = withContext(Dispatchers.Main) {
        val tmp = File(app.cacheDir, "develop-${System.currentTimeMillis()}.mp4")
        try {
            val slot = LookSlot().also { withContext(Dispatchers.Default) { it.setNow(request.look) } }
            val size = transform(request, slot, tmp, progress)
            withContext(Dispatchers.IO) { publish(request, tmp, size) }
        } finally { tmp.delete() }
    }

    private suspend fun transform(r: ExportRequest, slot: LookSlot, out: File, onProgress: (Float) -> Unit): PixelSize = coroutineScope {
        val s = r.source
        val size = r.format?.let { Framing.outputSize(s.width, s.height, it) } ?: PixelSize(s.width / 2 * 2, s.height / 2 * 2)
        val item = MediaItem.Builder().setUri(Uri.parse(s.uri)).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(r.startMs).apply { r.endMs?.let(::setEndPositionMs) }.build(),
        ).build()
        // Recadrage d'abord : vignettage, fuites et date suivent le cadre final.
        val effects = buildList {
            if (r.format != null) add(Presentation.createForWidthAndHeight(size.width, size.height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
            add(FilmVideoEffect(slot, s.createdAt, QualityTier.HIGH))
        }
        val edited = EditedMediaItem.Builder(item).setEffects(Effects(emptyList(), effects)).build()
        val composition = Composition.Builder(EditedMediaItemSequence.Builder(edited).build()).setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL).build()
        val bitrate = (size.width.toLong() * size.height * 30 * r.quality.bitsPerPixel * (if (r.codec == ExportCodec.H265) 0.65f else 1f)).toInt().coerceIn(2_000_000, 100_000_000)
        val done = CompletableDeferred<Unit>()
        val transformer = Transformer.Builder(app).setVideoMimeType(if (r.codec == ExportCodec.H265) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            // Repli autorisé : un téléphone sans H.265 exporte en H.264 plutôt que d'échouer.
            .setEncoderFactory(DefaultEncoderFactory.Builder(app).setEnableFallback(true).setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build())
            // Media3 abandonne par défaut après 10 s sans image produite : trop court quand le GPU sert aussi le viseur.
            .setMaxDelayBetweenMuxerSamplesMs(STALL_MS)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) { done.complete(Unit) }
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { done.completeExceptionally(exportException) }
            }).build()
        transformer.start(composition, out.absolutePath)
        val progress = launch {
            val h = ProgressHolder()
            while (isActive) { if (transformer.getProgress(h) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(h.progress / 100f); delay(200) }
        }
        try { done.await() } catch (e: CancellationException) { transformer.cancel(); throw e } finally { progress.cancel() }
        size
    }

    private fun publish(r: ExportRequest, file: File, size: PixelSize): MediaEntry {
        val now = System.currentTimeMillis(); val resolver = app.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "IROLUMA_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now)) + "_DEV")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) { put(MediaStore.Video.Media.RELATIVE_PATH, AndroidCameraEngine.FOLDER); put(MediaStore.Video.Media.IS_PENDING, 1) }
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("MediaStore a refusé la création")
        try {
            (resolver.openOutputStream(uri) ?: throw IOException("Flux indisponible")).use { o -> file.inputStream().use { it.copyTo(o) } }
            if (Build.VERSION.SDK_INT >= 29) resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } catch (e: IOException) { resolver.delete(uri, null, null); throw e }
        val duration = (r.endMs ?: r.source.durationMs) - r.startMs
        return MediaEntry("d$now", uri.toString(), now, duration, file.length(), size.width, size.height, MediaKind.DEVELOPED, r.look.profile.id, r.look.adjustments, sourceId = r.source.id).marked(r.look.watermark, r.look.overlay)
    }
}
