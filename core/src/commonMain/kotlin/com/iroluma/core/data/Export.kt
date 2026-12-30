package com.iroluma.core.data

import com.iroluma.core.look.ResolvedLook
import com.iroluma.core.model.AspectFormat
import com.iroluma.core.model.ExportCodec
import com.iroluma.core.model.ExportQuality
import kotlinx.coroutines.flow.StateFlow

data class ExportRequest(
    val source: MediaEntry,
    val look: ResolvedLook,
    /** `null` = format de la source. */
    val format: AspectFormat? = null,
    val startMs: Long = 0,
    val endMs: Long? = null,
    val codec: ExportCodec = ExportCodec.H264,
    val quality: ExportQuality = ExportQuality.STANDARD,
)

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val sourceId: String, val progress: Float) : ExportState
    data class Done(val entry: MediaEntry) : ExportState
    data class Failed(val sourceId: String) : ExportState
}

/** Développement différé. Produit toujours un nouveau fichier ; la source n'est jamais ouverte en écriture. */
interface ExportEngine {
    val state: StateFlow<ExportState>
    fun start(request: ExportRequest)
    fun cancel()
    fun acknowledge()
}

data class PlayerState(
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val playing: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    val failed: Boolean = false,
)

interface PlayerController {
    val state: StateFlow<PlayerState>
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    /** `null` = lecture brute. */
    fun setLook(look: ResolvedLook?)
    fun release()
}
