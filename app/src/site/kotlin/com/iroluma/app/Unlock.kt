package com.iroluma.app

import android.content.Context
import android.util.Log
import com.iroluma.core.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.*
import java.io.IOException
import java.net.URL
import java.security.SecureRandom
import javax.net.ssl.HttpsURLConnection

fun createUnlockManager(app: Context, scope: CoroutineScope): UnlockManager = SiteUnlockManager(app, scope)

/**
 * Échange un QR Code contre une date de fin auprès d'iroluma.deloffre.fr (voir docs/DEPOT-APK.md).
 * Le site est joint une seule fois, quand un code est filmé. Il reçoit le code et un numéro tiré au hasard pour cette
 * installation : ce numéro permet de rejouer une demande dont la réponse s'est perdue, sans ouvrir le code à un autre téléphone.
 */
class SiteUnlockManager(
    app: Context, private val scope: CoroutineScope, private val io: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val post: (String) -> Pair<Int, String> = { postSite("/apk/redeem", it) },
) : UnlockManager {
    override val supported = true
    private val prefs = app.getSharedPreferences("unlock", Context.MODE_PRIVATE)
    private val _until = MutableStateFlow<Long?>(null)
    override val until: StateFlow<Long?> = _until
    private var expiry: Job? = null

    init { refresh() }

    /** L'heure la plus avancée déjà vue : reculer l'horloge du téléphone ne prolonge pas l'autorisation. */
    private fun now(): Long {
        val t = maxOf(clock(), prefs.getLong("seen", 0))
        prefs.edit().putLong("seen", t).apply()
        return t
    }

    override fun refresh() {
        expiry?.cancel()
        val end = maxOf(prefs.getLong("until", 0), prefs.getLong("until_sponsor", 0), prefs.getLong("until_guest", 0), prefs.getLong("until_beta", 0))
        if (end == 0L) { _until.value = null; return }
        val left = end - now()
        _until.value = end.takeIf { left > 0 }
        if (left > 0) expiry = scope.launch { delay(left); refresh() }
    }

    /** Premium gagné par parrainage, ou ouvert le temps d'un bêta-test, à côté de celui des QR Codes : la date la plus lointaine l'emporte. 0 le retire. */
    fun grant(source: String, end: Long) { prefs.edit().putLong("until_$source", end).apply(); refresh() }
    /** Le numéro de cette installation, si un QR Code a déjà été utilisé : le site met alors les durées bout à bout. */
    val install: String? get() = prefs.getString("device", null)
    /** Renseigné seulement si ce téléphone participe au parrainage. */
    var phone: String? = null

    override suspend fun redeem(token: String): UnlockResult {
        val device = prefs.getString("device", null) ?: ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
            .also { prefs.edit().putString("device", it).commit() }
        val (status, body) = try {
            withContext(io) { post(buildJsonObject { put("code", token); put("device", device); phone?.let { put("phone", it) } }.toString()) }
        } catch (e: IOException) { Log.i(TAG, "Site injoignable : ${e.message}"); return UnlockResult.UNREACHABLE }
        return when (status) {
            200 -> {
                val seconds = try { Json.parseToJsonElement(body).jsonObject["until"]?.jsonPrimitive?.longOrNull } catch (e: IllegalArgumentException) { null }
                    ?: return UnlockResult.UNREACHABLE
                prefs.edit().putLong("until", seconds * 1000).putLong("seen", clock()).apply(); refresh()
                if (_until.value != null) UnlockResult.OK else UnlockResult.USED
            }
            409 -> UnlockResult.USED
            400, 404 -> UnlockResult.UNKNOWN
            else -> UnlockResult.UNREACHABLE
        }
    }

    private companion object { const val TAG = "IrolumaUnlock" }
}

/** Une demande au site : (statut, réponse si elle est acceptée). Rien n'est envoyé d'autre que [json]. */
internal fun postSite(path: String, json: String): Pair<Int, String> {
    val c = URL(Site.URL + path).openConnection() as HttpsURLConnection
    try {
        c.instanceFollowRedirects = false; c.connectTimeout = 10_000; c.readTimeout = 20_000; c.useCaches = false
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("User-Agent", "IROLUMA"); c.setRequestProperty("Content-Type", "application/json")
        val data = json.toByteArray(); c.setFixedLengthStreamingMode(data.size); c.outputStream.use { it.write(data) }
        val status = c.responseCode
        return status to if (status == 200) c.inputStream.use { s -> with(SiteUpdateManager) { s.readAtMost(4096).decodeToString() } } else ""
    } finally { c.disconnect() }
}
