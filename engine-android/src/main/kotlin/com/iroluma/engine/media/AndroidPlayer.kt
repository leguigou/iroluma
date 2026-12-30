@file:androidx.annotation.OptIn(UnstableApi::class)

package com.iroluma.engine.media

import android.content.Context
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.iroluma.core.data.PlayerController
import com.iroluma.core.data.PlayerState
import com.iroluma.core.look.ResolvedLook
import com.iroluma.core.model.QualityTier
import com.iroluma.engine.gl.LookSlot
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

class AndroidPlayer(context: Context, uri: String, develop: Boolean) : PlayerController {
    private val _state = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = _state
    private val scope = MainScope()
    private val slot = LookSlot()
    private val effect = FilmVideoEffect(slot, System.currentTimeMillis(), QualityTier.BALANCED)
    private val player = ExoPlayer.Builder(context).build()

    init {
        // Les effets doivent être déclarés avant la préparation ; leurs réglages restent modifiables ensuite.
        if (develop) { effect.bypass = true; player.setVideoEffects(listOf(effect)) }
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) = refresh()
            override fun onPlayerError(error: PlaybackException) { _state.update { it.copy(failed = true, playing = false) } }
        })
        player.setMediaItem(MediaItem.fromUri(uri)); player.prepare()
        scope.launch { while (isActive) { delay(100); if (player.isPlaying) refresh() } }
    }

    private fun refresh() {
        val d = player.duration
        _state.update { it.copy(positionMs = player.currentPosition, durationMs = if (d == C.TIME_UNSET) 0 else d, playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED && !it.failed, width = player.videoSize.width, height = player.videoSize.height) }
    }

    fun attach(view: TextureView) = player.setVideoTextureView(view)
    fun detach(view: TextureView) = player.clearVideoTextureView(view)

    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun seekTo(ms: Long) { player.seekTo(ms); refresh() }
    override fun setLook(look: ResolvedLook?) {
        effect.bypass = look == null
        if (look == null) redraw() else slot.set(look) { scope.launch { redraw() } }
    }
    /** En pause, un repositionnement sur place force le rendu de l'image avec le nouveau look. */
    private fun redraw() { if (!player.isPlaying && player.playbackState == Player.STATE_READY) player.seekTo(player.currentPosition) }
    override fun release() { scope.cancel(); player.release() }
}
