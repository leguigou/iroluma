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
import androidx.exifinterface.media.ExifInterface
import com.iroluma.core.look.PhotoNote
import com.iroluma.core.look.ResolvedLook
import com.iroluma.engine.camera.AndroidCameraEngine
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Du cliché de la caméra au fichier : redressement, développement, galerie. Appels bloquants, hors du fil principal. */
object PhotoLab {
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

    fun save(context: Context, image: Bitmap, takenAt: Long, original: Boolean, note: PhotoNote?): CapturedMedia {
        val name = "IROLUMA_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(takenAt)) + if (original) "_ORIGINAL" else ""
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg"); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) { put(MediaStore.Images.Media.DATE_TAKEN, takenAt); put(MediaStore.Images.Media.RELATIVE_PATH, if (original) AndroidCameraEngine.CAMERA_ROLL else AndroidCameraEngine.FOLDER); put(MediaStore.Images.Media.IS_PENDING, 1) }
        }
        // Préparée à part : la galerie ne reçoit qu'un fichier complet.
        val file = File.createTempFile("photo", ".jpg", context.cacheDir)
        try {
            if (!file.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 95, it) }) throw IOException("écriture refusée")
            // Une photo sans ses informations vaut mieux que pas de photo.
            try { describe(context, file, takenAt, note) } catch (e: IOException) { Log.w("IrolumaPhoto", "Informations de la photo", e) }
            return publish(context, file, values, image.width, image.height)
        } finally { file.delete() }
    }

    fun describe(context: Context, file: File, takenAt: Long, note: PhotoNote?) {
        val day = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(takenAt)); val zone = SimpleDateFormat("XXX", Locale.US).format(Date(takenAt)).replace("Z", "+00:00")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_SOFTWARE, "IROLUMA $version")
            for (t in listOf(ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED)) setAttribute(t, day)
            for (t in listOf(ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_DIGITIZED)) setAttribute(t, zone)
            if (note != null) {
                // Les galeries affichent ces champs comme l'appareil et son objectif.
                setAttribute(ExifInterface.TAG_MAKE, "IROLUMA"); setAttribute(ExifInterface.TAG_MODEL, note.film); setAttribute(ExifInterface.TAG_LENS_MODEL, note.lens)
                setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, "IROLUMA - ${note.film} - ${note.lens}"); setAttribute(ExifInterface.TAG_USER_COMMENT, note.text)
            }
            saveAttributes()
        }
    }

    /** Lien de la recette portée par une photo IROLUMA. */
    fun recipeLink(input: InputStream): String? = PhotoNote.link(ExifInterface(input).getAttribute(ExifInterface.TAG_USER_COMMENT))

    private fun publish(context: Context, file: File, values: ContentValues, width: Int, height: Int): CapturedMedia {
        val r = context.contentResolver
        val uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw IOException("galerie indisponible")
        try {
            val ok = r.openOutputStream(uri)?.use { o -> file.inputStream().use { it.copyTo(o) } }
            if (ok == null) throw IOException("écriture refusée")
            if (Build.VERSION.SDK_INT >= 29) r.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            val size = r.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0
            return CapturedMedia(uri.toString(), 0, size, width, height, photo = true)
        } catch (e: Exception) { runCatching { r.delete(uri, null, null) }; throw e }
    }
}
