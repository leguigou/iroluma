package com.iroluma.app

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import android.util.Log
import com.iroluma.core.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.*
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

fun createReferralManager(app: Context, scope: CoroutineScope, unlock: UnlockManager): ReferralManager =
    SiteReferralManager(app, unlock as SiteUnlockManager, phoneOf(app), app.packageManager.getPackageInfo(app.packageName, 0).firstInstallTime)

/**
 * Condensé de l'identifiant qu'Android donne à cette application sur ce téléphone. Il survit à une réinstallation, pour qu'un
 * téléphone ne compte qu'une fois, et change avec la clé de signature. L'identifiant lui-même ne quitte pas le téléphone.
 */
@SuppressLint("HardwareIds")
private fun phoneOf(app: Context): String? = Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID)?.takeIf { it.isNotBlank() }
    ?.let { id -> MessageDigest.getInstance("SHA-256").digest("iroluma:$id".toByteArray()).take(16).joinToString("") { "%02x".format(it) } }

/** Parrainage auprès d'iroluma.deloffre.fr (voir docs/DEPOT-APK.md et server/referral.py). Le Premium gagné passe par [unlock], comme celui d'un QR Code. */
class SiteReferralManager(
    app: Context, private val unlock: SiteUnlockManager, private val phone: String?, private val installedAt: Long,
    private val io: CoroutineDispatcher = Dispatchers.IO, private val clock: () -> Long = System::currentTimeMillis,
    private val post: (String, String) -> Pair<Int, String> = ::postSite,
) : ReferralManager {
    override val supported = phone != null
    private val prefs = app.getSharedPreferences("referral", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    override val state: StateFlow<ReferralState> = _state

    init { if (_state.value.sponsor != null || _state.value.joined) unlock.phone = phone }

    private fun read(): ReferralState = ReferralState(
        prefs.getString("key", null)?.let { k -> prefs.getString("sponsor", null)?.let { parse(k, it) } }, prefs.getBoolean("joined", false), prefs.getBoolean("confirmed", false),
    )

    private fun parse(key: String, body: String): Sponsorship? = try {
        val o = Json.parseToJsonElement(body).jsonObject
        fun int(n: String) = o.getValue(n).jsonPrimitive.int
        Sponsorship(
            key, o.getValue("invite").jsonPrimitive.content, int("guests"), int("pending"),
            o.getValue("tiers").jsonArray.map { t -> ReferralTier(t.jsonArray[0].jsonPrimitive.int, t.jsonArray[1].jsonPrimitive.int) }, int("guestDays"), int("months"),
            o.getValue("until").jsonPrimitive.long.takeIf { it > 0 }?.times(1000), o.getValue("blocked").jsonPrimitive.boolean,
        ).takeIf { InviteCode.parse(it.link) != null }
    } catch (e: RuntimeException) { null }

    /** `null` : site injoignable. */
    private suspend fun ask(action: String, vararg fields: Pair<String, String>): Pair<Int, String>? = try {
        val json = buildJsonObject { fields.forEach { (k, v) -> put(k, v) }; put("device", phone); unlock.install?.let { put("install", it) } }
        withContext(io) { post("/apk/referral/$action", json.toString()) }
    } catch (e: IOException) { Log.i("IrolumaReferral", "Site injoignable : ${e.message}"); null }

    private fun keep(key: String, body: String): ReferralResult {
        val s = parse(key, body) ?: return ReferralResult.OFFLINE
        val before = _state.value.sponsor?.months ?: 0
        prefs.edit().putString("key", key).putString("sponsor", body).apply()
        unlock.phone = phone
        unlock.grant("sponsor", s.until ?: 0)
        _state.value = read()
        return if (s.months > before && !s.blocked) ReferralResult.REWARD else ReferralResult.OK
    }

    override suspend fun start(): ReferralResult {
        if (_state.value.sponsor != null) return sync()
        // La clé n'est gardée qu'avec la réponse : perdue en route, une nouvelle retrouve le même parrainage, reconnu au téléphone.
        val key = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(20).also(SecureRandom()::nextBytes))
        val (status, body) = ask("open", "key" to key) ?: return ReferralResult.OFFLINE
        return when (status) { 200 -> keep(key, body); 403 -> ReferralResult.CLOSED; 429 -> ReferralResult.LIMIT; else -> ReferralResult.OFFLINE }
    }

    override suspend fun sync(): ReferralResult {
        val key = _state.value.sponsor?.key ?: return ReferralResult.OK
        val (status, body) = ask("open", "key" to key) ?: return ReferralResult.OFFLINE
        return when (status) {
            200 -> keep(key, body)
            409 -> { prefs.edit().remove("key").remove("sponsor").apply(); unlock.grant("sponsor", 0); _state.value = read(); ReferralResult.MOVED }
            else -> ReferralResult.OFFLINE
        }
    }

    override suspend fun join(invite: String): ReferralResult {
        if (!_state.value.joined && clock() - installedAt > NEW_MS) return ReferralResult.NOT_NEW
        val (status, body) = ask("join", "invite" to invite) ?: return ReferralResult.OFFLINE
        return when (status) {
            200 -> {
                val o = try { Json.parseToJsonElement(body).jsonObject } catch (e: IllegalArgumentException) { return ReferralResult.OFFLINE }
                val until = (o["until"]?.jsonPrimitive?.longOrNull ?: return ReferralResult.OFFLINE) * 1000
                prefs.edit().putBoolean("joined", true).putBoolean("confirmed", o["valid"]?.jsonPrimitive?.booleanOrNull == true).putLong("gift", until).apply()
                unlock.phone = phone
                unlock.grant("guest", until)
                _state.value = read()
                ReferralResult.OK
            }
            404 -> ReferralResult.UNKNOWN
            409 -> ReferralResult.USED
            410 -> ReferralResult.NOT_NEW
            429 -> ReferralResult.LIMIT
            else -> ReferralResult.OFFLINE
        }
    }

    override suspend fun confirm() {
        if (!_state.value.joined || _state.value.confirmed) return
        val status = ask("valid")?.first
        // 404 : le site ne connaît pas ce filleul, insister n'y changerait rien.
        if (status == 200 || status == 404) { prefs.edit().putBoolean("confirmed", true).apply(); _state.value = read() }
    }

    override suspend fun restore(key: String): ReferralResult {
        val (status, body) = ask("move", "key" to key) ?: return ReferralResult.OFFLINE
        return when (status) {
            200 -> keep(key, body).let { if (it == ReferralResult.REWARD) ReferralResult.OK else it }
            404 -> ReferralResult.UNKNOWN
            409 -> ReferralResult.BUSY
            429 -> ReferralResult.TOO_SOON
            else -> ReferralResult.OFFLINE
        }
    }

    override fun giftJustEnded(): Boolean {
        val gift = prefs.getLong("gift", 0)
        if (gift == 0L || clock() < gift || prefs.getBoolean("told", false) || _state.value.sponsor != null) return false
        prefs.edit().putBoolean("told", true).apply()
        return true
    }

    private companion object { const val NEW_MS = 30 * 86_400_000L }
}
