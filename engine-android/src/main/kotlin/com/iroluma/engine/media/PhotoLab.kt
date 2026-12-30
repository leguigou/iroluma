package com.iroluma.engine.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.iroluma.core.camera.CapturedMedia
import com.iroluma.core.look.ResolvedLook
import com.iroluma.engine.camera.AndroidCameraEngine
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Du cliché de la caméra au fichier : redressement, développement, galerie. Appels bloquants, hors du fil principal. */
internal object PhotoLab {
    /** Recadre comme le viseur, puis remet la scène droite. */
    fun upright(raw: Bitmap, crop: Rect, degrees: Int, mirror: Boolean): Bitmap {
        val c = Rect(crop).apply { if (!intersect(0, 0, raw.width, raw.height)) set(0, 0, raw.width, raw.height) }
        val m = Matrix().apply { postRotate(degrees.toFloat()); if (mirror) postScale(-1f, 1f) }
        return Bitmap.createBitmap(raw, c.left, c.top, c.width(), c.height(), m, true)
    }

    /** Si la mémoire du téléphone ne suffit pas, mieux vaut une photo plus petite que pas de photo. */
    fun develop(source: Bitmap, look: ResolvedLook, timeNs: Long, takenAt: Long): Bitmap {
        var input = source
        while (true) try { return StillDeveloper.develop(input, look, timeNs, takenAt) }
        catch (e: Throwable) {
            if (e !is OutOfMemoryError && e !is RuntimeException || minOf(input.width, input.height) < 1400) throw e
            Log.w("IrolumaPhoto", "Développement réduit de moitié depuis ${input.width}×${input.height}", e)
            input = Bitmap.createScaledBitmap(source, input.width / 2, input.height / 2, true)
        }
    }

    fun save(context: Context, image: Bitmap, takenAt: Long, original: Boolean): CapturedMedia {
        val name = "IROLUMA_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(takenAt)) + if (original) "_ORIGINAL" else ""
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) { put(MediaStore.Images.Media.DATE_TAKEN, takenAt); put(MediaStore.Images.Media.RELATIVE_PATH, if (original) AndroidCameraEngine.CAMERA_ROLL else AndroidCameraEngine.FOLDER); put(MediaStore.Images.Media.IS_PENDING, 1) }
        }
        val r = context.contentResolver
        val uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("galerie indisponible")
        try {
            val ok = r.openOutputStream(uri)?.use { image.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            if (ok != true) throw IOException("écriture refusée")
            if (Build.VERSION.SDK_INT >= 29) r.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            val size = r.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0
            return CapturedMedia(uri.toString(), 0, size, image.width, image.height, photo = true)
        } catch (e: Exception) { runCatching { r.delete(uri, null, null) }; throw e }
    }
}
