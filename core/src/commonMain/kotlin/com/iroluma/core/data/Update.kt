package com.iroluma.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable

/** Version annoncée par `https://iroluma.deloffre.fr/apk/latest.json` (voir docs/DEPOT-APK.md). */
@Serializable
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String = "",
    val file: String,
    val size: Long = 0,
    val sha256: String,
) {
    companion object {
        private val fileName = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,120}\\.apk")
        private val digest = Regex("[0-9a-f]{64}")

        /** `null` si le fichier est illisible, incomplet ou suspect : une mise à jour douteuse n'est jamais proposée. */
        fun parse(json: String): UpdateInfo? = try {
            IrolumaJson.decodeFromString(serializer(), json).takeIf {
                it.versionCode > 0 && fileName.matches(it.file) && ".." !in it.file && digest.matches(it.sha256) && it.size in 1..MAX_BYTES
            }
        } catch (e: SerializationException) { null } catch (e: IllegalArgumentException) { null }

        const val MAX_BYTES = 300L * 1024 * 1024
    }
}

sealed interface UpdateState {
    data object None : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object Unreachable : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class Ready(val info: UpdateInfo) : UpdateState
    data class Failed(val info: UpdateInfo) : UpdateState
}

/** Mises à jour hors boutique. Rien n'est téléchargé sans un geste de l'utilisateur ; Android demande toujours son accord pour installer. */
interface UpdateManager {
    /** Faux dans la version Google Play, qui s'actualise par la boutique. */
    val supported: Boolean
    val state: StateFlow<UpdateState>
    fun check()
    fun download()
    fun install()
    fun later()
    /** Le fichier téléchargé va être effacé : la version reste proposée. Faux si un téléchargement est en cours. */
    fun forget(): Boolean = true
}

object NoUpdates : UpdateManager {
    override val supported = false
    override val state: StateFlow<UpdateState> = MutableStateFlow(UpdateState.None)
    override fun check() = Unit
    override fun download() = Unit
    override fun install() = Unit
    override fun later() = Unit
}
