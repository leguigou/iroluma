package com.iroluma.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.zxing.*
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import com.iroluma.core.look.QrMatrix
import com.iroluma.core.look.RecipeCode
import java.io.ByteArrayOutputStream
import com.iroluma.ui.Backups
import java.io.File

/** QR Codes, images et fichiers de recettes. Rien ne quitte le téléphone sans un partage explicite. */
object Recipes {
    fun qr(text: String): QrMatrix {
        val m = Encoder.encode(text, ErrorCorrectionLevel.M, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")).matrix
        return QrMatrix(m.width, BooleanArray(m.width * m.height) { m.get(it % m.width, it / m.width).toInt() == 1 })
    }

    /** Cherche un QR Code dans l'image, à plusieurs tailles : une capture d'écran en contient souvent un petit. */
    fun decode(source: Bitmap): String? {
        val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")
        for (side in listOf(1600, 1000, 640)) {
            val k = side.toFloat() / maxOf(source.width, source.height)
            if (k > 1f && side != 1600) continue
            val b = if (k >= 1f) source else Bitmap.createScaledBitmap(source, (source.width * k).toInt().coerceAtLeast(1), (source.height * k).toInt().coerceAtLeast(1), true)
            val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
            val light = RGBLuminanceSource(b.width, b.height, px)
            for (bin in listOf(HybridBinarizer(light), GlobalHistogramBinarizer(light))) try {
                return QRCodeReader().decode(BinaryBitmap(bin), hints).text
            } catch (_: ReaderException) { }
        }
        return null
    }

    /** Image ou fichier → texte de la recette, ou texte vide. Le contenu décide, pas l'extension ni le type annoncé. */
    fun read(context: Context, uri: Uri): String = try {
        // Une sauvegarde se reconnaît à ses premiers octets ; elle peut peser des gigaoctets et ne se lit pas ici.
        if (archive(context, uri)) Backups.PREFIX + uri else content(context, uri)
    } catch (e: Exception) { "" }

    private fun content(context: Context, uri: Uri): String {
        // Une photo prise avec IROLUMA porte sa recette ; à défaut, on cherche un QR Code dans l'image.
        val carried = runCatching { context.contentResolver.openInputStream(uri)?.use(com.iroluma.engine.media.PhotoLab::recipeLink) }.getOrNull()
        return (carried ?: bitmap(context, uri, 2400)?.let { decode(it).orEmpty() } ?: text(context, uri)).takeUnless { it.startsWith(Backups.PREFIX) }.orEmpty()
    }

    private fun archive(context: Context, uri: Uri) = context.contentResolver.openInputStream(uri)?.use { s -> s.read() == 'P'.code && s.read() == 'K'.code && s.read() == 3 } == true

    private fun text(context: Context, uri: Uri): String {
        val out = ByteArrayOutputStream(); val buf = ByteArray(64 * 1024)
        context.contentResolver.openInputStream(uri)?.use { s ->
            while (true) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > MAX_FILE) return "" }
        }
        return out.toString("UTF-8")
    }

    /** `null` si ce n'est pas une image. Réduite au décodage : une photo de 50 Mpx ne remplit pas la mémoire. */
    internal fun bitmap(context: Context, uri: Uri, max: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) return null
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = max.toFloat() / maxOf(info.size.width, info.size.height)
            if (k < 1f) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        }
        val s = BitmapFactory.Options().apply { inSampleSize = generateSequence(1) { it * 2 }.first { maxOf(o.outWidth, o.outHeight) / it <= max } }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, s) }
    }

    /** Photo recadrée au centre, à la taille exacte de l'affiche. */
    fun photo(context: Context, uri: Uri, w: Int, h: Int): Bitmap? = bitmap(context, uri, 3000)?.let { crop(it, w, h) }

    internal fun crop(b: Bitmap, w: Int, h: Int): Bitmap {
        val k = maxOf(w.toFloat() / b.width, h.toFloat() / b.height)
        val m = Matrix().apply { setScale(k, k); postTranslate((w - b.width * k) / 2, (h - b.height * k) / 2) }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    /** Fichier temporaire partagé par autorisation ponctuelle. */
    fun shareable(context: Context, name: String, write: (java.io.OutputStream) -> Unit): Uri {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        // Les partages de la veille ont été lus depuis longtemps.
        dir.listFiles { f -> System.currentTimeMillis() - f.lastModified() > 86_400_000 }?.forEach { it.delete() }
        val f = File(dir, name).apply { outputStream().use(write) }
        return ShareProvider.getUriForFile(context, "${context.packageName}.share", f)
    }

    fun saveToGallery(context: Context, bmp: Bitmap, name: String): Boolean {
        val r = context.contentResolver
        val v = ContentValues().apply { put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png"); put(MediaStore.Images.Media.MIME_TYPE, "image/png") }
        if (Build.VERSION.SDK_INT >= 29) { v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/IROLUMA"); v.put(MediaStore.Images.Media.IS_PENDING, 1) }
        val uri = try { r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) } catch (e: Exception) { null } ?: return false
        return try {
            r.openOutputStream(uri)!!.use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            if (Build.VERSION.SDK_INT >= 29) r.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            true
        } catch (e: Exception) { r.delete(uri, null, null); false }
    }

    /** Lien ouvert, image ou fichier envoyé à IROLUMA. `null` pour un lancement ordinaire. */
    fun fromIntent(context: Context, i: Intent): String? {
        val data = i.data
        return when (i.action) {
            Intent.ACTION_VIEW -> when (data?.scheme) { "https", "iroluma" -> data.toString(); "content" -> read(context, data); else -> null }
            Intent.ACTION_SEND -> stream(i)?.let { read(context, it) } ?: i.getStringExtra(Intent.EXTRA_TEXT)?.let { t ->
                // Un message partagé contient souvent autre chose que le lien.
                t.split(Regex("\\s+")).firstOrNull { it.startsWith("https://iroluma") || it.startsWith("iroluma://") } ?: ""
            }
            else -> null
        }
    }

    @Suppress("DEPRECATION")
    private fun stream(i: Intent): Uri? = (if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM))?.takeIf { it.scheme == "content" }

    private const val MAX_FILE = 12_000_000
}

/** Sous-classe dédiée : Android refuse deux FileProvider du même nom dans une application. */
class ShareProvider : androidx.core.content.FileProvider() {
    companion object { fun getUriForFile(c: Context, authority: String, f: File): Uri = androidx.core.content.FileProvider.getUriForFile(c, authority, f) }
}
