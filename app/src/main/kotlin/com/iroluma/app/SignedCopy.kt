package com.iroluma.app

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import com.iroluma.core.data.ExportRequest
import com.iroluma.core.data.MediaEntry
import com.iroluma.core.look.ResolvedLook
import com.iroluma.core.model.ExportQuality
import com.iroluma.engine.media.AndroidExportEngine
import com.iroluma.engine.media.StillDeveloper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Copie signée à publier, dans le dossier temporaire des partages. Gardée un jour : publier ailleurs ne la refait pas. */
class SignedCopy(private val app: Context) {
    suspend fun make(m: MediaEntry, look: ResolvedLook, progress: (Float) -> Unit): Uri? {
        val dir = File(app.cacheDir, "share"); val out = File(dir, "IROLUMA-${m.id}-${look.markAt.name.lowercase()}.${if (m.photo) "jpg" else "mp4"}")
        val draft = File(dir, "${out.name}.part")
        return try {
            withContext(Dispatchers.IO) { dir.mkdirs() }
            if (!out.exists()) {
                if (m.photo) withContext(Dispatchers.IO) { photo(m, look, draft) } else AndroidExportEngine.copy(app, ExportRequest(m, look, quality = ExportQuality.MASTER), draft, progress)
                if (!draft.renameTo(out)) throw IOException("copie illisible")
            }
            // Le nettoyage des partages compte depuis le dernier envoi.
            out.setLastModified(System.currentTimeMillis())
            ShareProvider.getUriForFile(app, "${app.packageName}.share", out)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.e("IrolumaShare", "Copie signée", e); null } finally { draft.delete() }
    }

    private fun photo(m: MediaEntry, look: ResolvedLook, to: File) {
        val source = Recipes.bitmap(app, m.uri.toUri(), SIDE) ?: throw IOException("photo illisible")
        val signed = StillDeveloper.develop(source, look)
        if (!to.outputStream().use { signed.compress(Bitmap.CompressFormat.JPEG, 95, it) }) throw IOException("écriture refusée")
    }

    /** Au-delà, les réseaux réduisent eux-mêmes l'image, moins bien. */
    private companion object { const val SIDE = 2560 }
}
