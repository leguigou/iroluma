package com.iroluma.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import androidx.core.net.toUri
import com.iroluma.core.data.*
import com.iroluma.engine.camera.AndroidCameraEngine
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** @param place demande où ranger un fichier · @param choose demande quel fichier ouvrir · @param share ouvre le partage du téléphone */
class AndroidBackupVault(
    private val app: Context, private val lutFile: (String) -> File,
    private val place: suspend (String) -> Uri?, private val choose: suspend () -> Uri?, private val share: (Uri) -> Unit,
) : BackupVault {
    /** Un partage est en préparation : le ménage du cache attend. */
    @Volatile var sending = false; private set
    private val resolver get() = app.contentResolver

    override suspend fun pick(): String? = choose()?.toString()

    override suspend fun save(m: BackupManifest, name: String, progress: (Float) -> Unit): BackupResult? {
        val uri = place(name) ?: return null
        return write(m, progress, { resolver.openOutputStream(uri, "wt") ?: throw IOException("Emplacement refusé") }) {
            // Une moitié de sauvegarde ferait croire qu'on en a une.
            try { DocumentsContract.deleteDocument(resolver, uri) } catch (e: Exception) { Log.w(TAG, "Fichier inachevé", e) }
        }
    }

    override suspend fun send(m: BackupManifest, name: String, progress: (Float) -> Unit): BackupResult {
        if (free() < m.bytes + MARGIN) return BackupResult(BackupEnd.NO_SPACE)
        val dir = File(app.cacheDir, "share").apply { mkdirs() }; val file = File(dir, name)
        sending = true
        try {
            // Une seule archive à la fois dans le cache : elles peuvent être très lourdes.
            withContext(Dispatchers.IO) { dir.listFiles { f -> f.extension == "iroluma" }?.forEach { it.delete() } }
            val r = write(m, progress, { file.outputStream() }) { file.delete() }
            if (r.end == BackupEnd.DONE) share(ShareProvider.getUriForFile(app, "${app.packageName}.share", file))
            return r
        } finally { sending = false }
    }

    private suspend fun write(m: BackupManifest, progress: (Float) -> Unit, out: () -> java.io.OutputStream, discard: () -> Unit): BackupResult = withContext(Dispatchers.IO) {
        var whole = false
        try {
            val (real, missing) = BackupArchive.measured(m, ::exact)
            BackupArchive.write(out(), real, { id -> lutFile(id).takeIf { it.exists() }?.readText() }, ::open, { ensureActive() }, steps(progress))
            whole = true
            BackupResult(BackupEnd.DONE, real.items.size, missing)
        } catch (e: IOException) { failed(e) } catch (e: SecurityException) { failed(e) } finally { if (!whole) discard() }
    }

    override suspend fun read(uri: String): BackupRead = withContext(Dispatchers.IO) {
        try { open(uri).use { BackupArchive.read(it, size(uri) ?: -1) } } catch (e: IOException) { BackupRead.Unreadable } catch (e: SecurityException) { BackupRead.Unreadable }
    }

    override suspend fun restore(uri: String, items: List<BackupItem>, luts: List<LutRef>, progress: (Float) -> Unit, added: suspend (MediaEntry) -> Unit): BackupResult = withContext(Dispatchers.IO) {
        val total = items.sumOf { it.bytes }
        if (free() < total + MARGIN) return@withContext BackupResult(BackupEnd.NO_SPACE)
        var done = 0L; val show = steps(progress)
        try {
            val n = open(uri).use { input ->
                BackupArchive.restore(input, items, luts, { id, t -> lutFile(id).writeText(t) }, { i, raw, s ->
                    publish(i, raw, s) { k -> ensureActive(); done += k; show((done.toFloat() / total.coerceAtLeast(1)).coerceAtMost(1f)) }
                }, added)
            }
            if (n == 0 && items.isNotEmpty()) BackupResult(BackupEnd.FAILED, 0, items.size) else BackupResult(BackupEnd.DONE, n, items.size - n)
        } catch (e: IOException) { failed(e) } catch (e: SecurityException) { failed(e) }
    }

    /** Copie un fichier de l'archive dans la galerie. Il n'y paraît qu'une fois complet. */
    private fun publish(i: BackupItem, raw: Boolean, input: InputStream, copied: (Int) -> Unit): Pair<String, Long> {
        val e = i.entry; val original = raw || e.kind == MediaKind.ORIGINAL; val limit = if (raw) e.originalBytes else e.sizeBytes
        val name = "IROLUMA_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(e.createdAt)) + if (raw) "_ORIGINAL" else if (!original && !e.photo) "_DEV" else ""
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name + if (e.photo) ".jpg" else ".mp4"); put(MediaStore.MediaColumns.MIME_TYPE, if (e.photo) "image/jpeg" else "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) { put(MediaStore.MediaColumns.DATE_TAKEN, e.createdAt); put(MediaStore.MediaColumns.RELATIVE_PATH, if (original) AndroidCameraEngine.CAMERA_ROLL else AndroidCameraEngine.FOLDER); put(MediaStore.MediaColumns.IS_PENDING, 1) }
        }
        val uri = try { resolver.insert(if (e.photo) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) } catch (x: Exception) { throw BackupArchive.WriteFailed(x) }
            ?: throw BackupArchive.WriteFailed(IOException("MediaStore a refusé la création"))
        var whole = false; var size = 0L
        try {
            val out = try { resolver.openOutputStream(uri)!! } catch (x: Exception) { throw BackupArchive.WriteFailed(x) }
            out.use { o ->
                val b = ByteArray(BackupArchive.BUFFER)
                while (true) {
                    val n = input.read(b); if (n < 0) break
                    size += n; if (size > limit) throw IOException("Plus long que prévu")
                    try { o.write(b, 0, n) } catch (x: IOException) { throw BackupArchive.WriteFailed(x) }
                    copied(n)
                }
            }
            if (size < limit) throw IOException("Fichier incomplet")
            if (Build.VERSION.SDK_INT >= 29) resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            whole = true
        } finally { if (!whole) resolver.delete(uri, null, null) }
        return uri.toString() to size
    }

    private fun failed(e: Exception): BackupResult { Log.e(TAG, "Sauvegarde", e); return BackupResult(if (free() < MARGIN / 5) BackupEnd.NO_SPACE else BackupEnd.FAILED) }
    /** Un pas pour mille : l'écran n'a pas à se redessiner à chaque bloc copié. */
    private fun steps(progress: (Float) -> Unit): (Float) -> Unit { var last = -1; return { v -> (v * 1000).toInt().let { if (it != last) { last = it; progress(v) } } } }
    private fun open(uri: String): InputStream = resolver.openInputStream(uri.toUri()) ?: throw IOException("Fichier inaccessible")
    /** `null` si le fichier n'existe plus ou ne s'ouvre pas ; négatif si sa taille est inconnue. */
    private fun size(uri: String): Long? = try { resolver.openAssetFileDescriptor(uri.toUri(), "r")?.use { it.length } } catch (e: IOException) { null } catch (e: SecurityException) { null }
    /** Le sommaire annonce des tailles vraies : elles servent à reconnaître un fichier abîmé. */
    private fun exact(uri: String): Long? = size(uri)?.let { n ->
        if (n >= 0) n else try { open(uri).use { s -> var c = 0L; val b = ByteArray(BackupArchive.BUFFER); while (true) { val k = s.read(b); if (k < 0) break; c += k }; c } } catch (e: IOException) { null }
    }
    @Suppress("DEPRECATION") private fun free() = StatFs(Environment.getExternalStorageDirectory().path).availableBytes

    private companion object { const val TAG = "IrolumaBackup"; const val MARGIN = 250L * 1024 * 1024 }
}
