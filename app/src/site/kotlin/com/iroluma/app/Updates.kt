package com.iroluma.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import com.iroluma.core.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

fun createUpdateManager(app: Context, scope: CoroutineScope, activity: () -> Activity?): UpdateManager = SiteUpdateManager(app, scope, activity)

/**
 * Mises à jour depuis iroluma.deloffre.fr/apk. La requête ne contient aucun identifiant.
 * Le fichier est comparé à l'empreinte annoncée, puis Android vérifie qu'il porte la même signature que l'application installée.
 */
class SiteUpdateManager(
    private val app: Context, private val scope: CoroutineScope, private val activity: () -> Activity?,
    private val installed: Int = BuildConfig.VERSION_CODE, private val io: CoroutineDispatcher = Dispatchers.IO,
    private val open: (String) -> InputStream = ::openHttps,
) : UpdateManager {
    override val supported = true
    private val _state = MutableStateFlow<UpdateState>(UpdateState.None)
    override val state: StateFlow<UpdateState> = _state
    private val folder = File(app.cacheDir, "updates")
    private var job: Job? = null

    override fun check() {
        if (job?.isActive == true) return
        val before = _state.value
        if (before is UpdateState.Ready) return
        // Une carte déjà affichée le reste pendant la nouvelle recherche.
        if (before !is UpdateState.Available) _state.value = UpdateState.Checking
        job = scope.launch {
            val info = try {
                withContext(io) { open("latest.json").use { UpdateInfo.parse(it.readAtMost(64 * 1024).decodeToString()) } }
            } catch (e: IOException) {
                Log.i(TAG, "Site injoignable : ${e.message}")
                if (before !is UpdateState.Available) _state.value = UpdateState.Unreachable
                return@launch
            }
            if (info != null && info.versionCode > installed) _state.value = UpdateState.Available(info)
            else { _state.value = UpdateState.UpToDate; withContext(io) { folder.deleteRecursively() } }
        }
    }

    override fun download() {
        if (job?.isActive == true) return
        val info = when (val s = _state.value) { is UpdateState.Available -> s.info; is UpdateState.Failed -> s.info; else -> return }
        _state.value = UpdateState.Downloading(info, 0f)
        job = scope.launch {
            val ok = try { withContext(io) { fetch(info) } } catch (e: IOException) { Log.w(TAG, "Téléchargement", e); false }
            _state.value = if (ok) UpdateState.Ready(info) else UpdateState.Failed(info)
            if (ok) install()
        }
    }

    private suspend fun fetch(info: UpdateInfo): Boolean {
        folder.deleteRecursively(); if (!folder.mkdirs()) return false
        val part = File(folder, "iroluma.part")
        val sum = MessageDigest.getInstance("SHA-256")
        var done = 0L; var shown = 0
        open(info.file).use { input ->
            part.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf); if (n < 0) break
                    done += n; if (done > info.size) return false
                    out.write(buf, 0, n); sum.update(buf, 0, n)
                    val pct = (done * 100 / info.size).toInt()
                    if (pct != shown) { shown = pct; _state.value = UpdateState.Downloading(info, pct / 100f) }
                }
            }
        }
        val digest = sum.digest().joinToString("") { "%02x".format(it) }
        if (done != info.size || digest != info.sha256) { Log.w(TAG, "Empreinte différente"); part.delete(); return false }
        return part.renameTo(apk())
    }

    private fun apk() = File(folder, "iroluma.apk")

    override fun install() {
        val s = _state.value as? UpdateState.Ready ?: return
        val a = activity() ?: return // Revenu en arrière-plan : le bouton « Installer » reste affiché.
        if (!apk().isFile) { _state.value = UpdateState.Available(s.info); return }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", apk())
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: ActivityNotFoundException) { _state.value = UpdateState.Failed(s.info) }
    }

    /** Refus pour cette fois : la prochaine ouverture reposera la question. */
    override fun later() {
        if (_state.value is UpdateState.Downloading) job?.cancel()
        _state.value = UpdateState.None
    }

    override fun forget(): Boolean {
        when (val s = _state.value) { is UpdateState.Downloading -> return false; is UpdateState.Ready -> _state.value = UpdateState.Available(s.info); else -> Unit }
        return true
    }

    companion object {
        private const val TAG = "IrolumaUpdate"
        private const val BASE = Site.URL + "/apk/"

        internal fun openHttps(name: String): InputStream = openHttps(name, null)
        /** [trial] : code du mode essai, seul ajout possible à une demande. */
        internal fun openHttps(name: String, trial: String?): InputStream {
            val c = URL(BASE + name).openConnection() as HttpsURLConnection
            // Aucune redirection : le fichier vient de ce site ou n'est pas pris.
            c.instanceFollowRedirects = false; c.connectTimeout = 10_000; c.readTimeout = 20_000; c.useCaches = false
            c.setRequestProperty("User-Agent", "IROLUMA"); if (trial != null) c.setRequestProperty("X-Iroluma-Trial", trial)
            if (c.responseCode != 200) { c.disconnect(); if (c.responseCode == 404 && name.endsWith(".json")) return "".byteInputStream(); if (c.responseCode == 403) throw RefusedBySite(); throw IOException("HTTP ${c.responseCode}") }
            return c.inputStream
        }

        internal fun InputStream.readAtMost(max: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream(); val b = ByteArray(8192)
            while (out.size() <= max) { val n = read(b); if (n < 0) return out.toByteArray(); out.write(b, 0, n) }
            throw IOException("Réponse trop longue")
        }
    }
}

/** Le site répond, et refuse. */
internal class RefusedBySite : IOException("HTTP 403")

/** Dessin d'un cadre, pris sur le site. Son nom est son empreinte : un fichier altéré est refusé. */
internal fun ((String) -> InputStream).drawing(name: String, size: Long): ByteArray {
    val data = invoke("films/$name").use { with(SiteUpdateManager) { it.readAtMost(size.toInt()) } }
    if (MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) } != name.substringBefore('.')) throw IOException("empreinte différente")
    return data
}

/** Écrit à part puis renomme : un fichier coupé en plein milieu n'est jamais pris pour bon. */
internal fun File.replaceWith(data: ByteArray) { val part = File("$path.part"); part.writeBytes(data); if (!part.renameTo(this)) { part.delete(); throw IOException("écriture refusée") } }
