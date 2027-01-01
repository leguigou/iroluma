package com.iroluma.app

import android.content.*
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.*
import com.iroluma.core.data.*
import com.iroluma.core.look.ShutterSound
import com.iroluma.ui.state.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class AndroidHaptics(app: Context) : HapticFeedbackManager {
    private val vibrator: Vibrator? = (if (Build.VERSION.SDK_INT >= 31) app.getSystemService(VibratorManager::class.java)?.defaultVibrator
    else @Suppress("DEPRECATION") app.getSystemService(Vibrator::class.java))?.takeIf { it.hasVibrator() }

    private fun play(effect: Int, ms: Long, amplitude: Int) {
        val v = vibrator ?: return
        v.vibrate(if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(effect) else VibrationEffect.createOneShot(ms, amplitude))
    }
    override fun tick() = play(2 /* EFFECT_TICK */, 8, 60)
    override fun click() = play(0 /* EFFECT_CLICK */, 14, 110)
    override fun shutter() = play(5 /* EFFECT_HEAVY_CLICK */, 28, 200)
}

class AndroidSounds(private val app: Context) : SoundManager {
    private var pool: SoundPool? = null
    private var click = 0; private val shutters = java.util.EnumMap<ShutterSound, Int>(ShutterSound::class.java)
    override fun load() {
        if (pool != null) return
        val p = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        click = p.load(app, R.raw.click, 1); for (s in ShutterSound.entries) resource(s)?.let { shutters[s] = p.load(app, it, 1) }; pool = p
    }
    override fun click() { pool?.play(click, .35f, .35f, 1, 0, 1f) }
    override fun shutter(sound: ShutterSound) { shutters[sound]?.let { pool?.play(it, .8f, .8f, 2, 0, 1f) } }
    private fun resource(s: ShutterSound) = when (s) {
        ShutterSound.REFLEX -> R.raw.shutter_reflex
        ShutterSound.RANGEFINDER -> R.raw.shutter_rangefinder
        ShutterSound.MEDIUM -> R.raw.shutter_medium
        ShutterSound.INSTANT -> R.raw.shutter_instant
        ShutterSound.BOOTH -> R.raw.shutter_booth
        ShutterSound.CINE -> R.raw.shutter_cine
        ShutterSound.CAMCORDER -> R.raw.shutter_camcorder
        ShutterSound.DIGITAL -> R.raw.shutter_digital
        ShutterSound.NONE -> null
    }
}
