package com.iroluma.app

import com.iroluma.core.data.*
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Archive d'une sauvegarde : un ZIP ordinaire, sommaire en tête, qu'on peut donc ouvrir sans IROLUMA.
 * Lue et écrite d'un trait : une vidéo de plusieurs gigaoctets ne passe jamais par la mémoire.
 */
object BackupArchive {
    /** Ajuste le sommaire à ce qui existe vraiment. [size] rend `null` pour un fichier disparu. Rend aussi le nombre de projets perdus. */
    fun measured(m: BackupManifest, size: (String) -> Long?): Pair<BackupManifest, Int> {
        val items = m.items.mapNotNull { i ->
            val bytes = size(i.entry.uri) ?: return@mapNotNull null
            val raw = i.originalFile?.let { i.entry.original }?.let(size)
            i.copy(entry = i.entry.copy(sizeBytes = bytes, originalBytes = raw ?: 0), originalFile = i.originalFile.takeIf { raw != null })
        }
        return m.copy(items = items) to m.items.size - items.size
    }

    fun write(out: OutputStream, m: BackupManifest, lut: (String) -> String?, open: (String) -> InputStream, check: () -> Unit = {}, progress: (Float) -> Unit) {
        val total = m.bytes.coerceAtLeast(1); var done = 0L; val buffer = ByteArray(BUFFER)
        ZipOutputStream(out.buffered(BUFFER)).use { zip ->
            // Vidéos et photos sont déjà compressées : les recompresser ne ferait que chauffer le téléphone.
            zip.setLevel(Deflater.NO_COMPRESSION)
            fun text(name: String, t: String) { zip.putNextEntry(ZipEntry(name)); zip.write(t.encodeToByteArray()); zip.closeEntry() }
            fun media(name: String, uri: String) {
                zip.putNextEntry(ZipEntry(name))
                open(uri).use { s -> while (true) { check(); val n = s.read(buffer); if (n < 0) break; zip.write(buffer, 0, n); done += n; progress((done.toFloat() / total).coerceAtMost(1f)) } }
                zip.closeEntry()
            }
            // Les adresses de ce téléphone n'ont pas de sens ailleurs.
            text(BackupManifest.FILE, BackupManifest.write(m.copy(items = m.items.map { it.copy(entry = it.entry.copy(uri = "", original = null)) })))
            for (l in m.luts) lut(l.id)?.let { text(BackupManifest.lutFile(l.id), it) }
            // L'original d'abord : la photo est rangée en dernier, déjà complète.
            for (i in m.items) { i.originalFile?.let { media(it, i.entry.original!!) }; media(i.file, i.entry.uri) }
        }
    }

    /** @param size taille du fichier, ou un nombre négatif si le téléphone ne la connaît pas */
    fun read(input: InputStream, size: Long): BackupRead = try {
        ZipInputStream(input.buffered(BUFFER)).use { zip ->
            if (zip.nextEntry?.name != BackupManifest.FILE) return BackupRead.Unreadable
            val text = zip.limited(BackupManifest.MAX_BYTES) ?: return BackupRead.Unreadable
            val m = BackupManifest.read(text) ?: return if (BackupManifest.newer(text)) BackupRead.Newer else BackupRead.Unreadable
            BackupRead.Ok(m, size < 0 || size >= m.bytes)
        }
    } catch (e: IOException) { BackupRead.Unreadable } catch (e: IllegalArgumentException) { BackupRead.Unreadable }

    /** Une écriture refusée arrête tout ; une archive abîmée rend ce qui la précède. */
    class WriteFailed(cause: Exception) : IOException(cause)

    /**
     * Rend les projets [items], dans l'ordre de l'archive. [store] range un fichier à partir du flux qu'il copie lui-même, et rend son adresse.
     * @return nombre de projets rangés
     */
    suspend fun restore(
        input: InputStream, items: List<BackupItem>, luts: List<LutRef>, saveLut: (String, String) -> Unit,
        store: (BackupItem, original: Boolean, InputStream) -> Pair<String, Long>, added: suspend (MediaEntry) -> Unit,
    ): Int {
        val files = items.associateBy { it.file }; val raws = items.filter { it.originalFile != null }.associateBy { it.originalFile!! }
        val texts = luts.associateBy { BackupManifest.lutFile(it.id) }
        val originals = HashMap<String, Pair<String, Long>>(); var count = 0
        try {
            ZipInputStream(input.buffered(BUFFER)).use { zip ->
                while (count < items.size || texts.isNotEmpty()) {
                    val name = zip.nextEntry?.name ?: break
                    // Les LUT précèdent les projets : sans projet demandé, inutile de parcourir les vidéos.
                    if (items.isEmpty() && name.startsWith("projets/")) break
                    texts[name]?.let { l -> zip.limited(MAX_LUT)?.let { saveLut(l.id, it) } }
                    raws[name]?.let { originals[it.file] = store(it, true, zip) }
                    files[name]?.let { i ->
                        val (uri, bytes) = store(i, false, zip); val raw = originals[i.file]
                        added(i.entry.copy(uri = uri, sizeBytes = bytes, original = raw?.first, originalBytes = raw?.second ?: 0)); count++
                    }
                }
            }
        } catch (e: WriteFailed) { throw e } catch (e: IOException) { /* Fin prématurée ou octets abîmés : le compte dira ce qui manque. */ }
        return count
    }

    /** Lit la suite comme un texte, sans dépasser [max] octets. */
    private fun InputStream.limited(max: Int): String? {
        val out = java.io.ByteArrayOutputStream(); val b = ByteArray(BUFFER)
        while (true) { val n = read(b); if (n < 0) return out.toString("UTF-8"); out.write(b, 0, n); if (out.size() > max) return null }
    }

    const val BUFFER = 256 * 1024
    private const val MAX_LUT = 12_000_000
}
