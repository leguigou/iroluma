package com.iroluma.app

import android.content.ComponentName
import android.content.ContentProvider
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.iroluma.core.data.Content
import com.iroluma.ui.IrolumaApp
import com.iroluma.ui.res.Res
import com.iroluma.ui.state.AppModel
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowLooper

/** Le contenu livré, tel que l'application le lit. Robolectric n'instancie pas le ContentProvider qui initialise les ressources Compose. */
fun shippedContent(): Content {
    @Suppress("UNCHECKED_CAST")
    Robolectric.setupContentProvider(Class.forName("org.jetbrains.compose.resources.AndroidContextProvider") as Class<ContentProvider>)
    return runBlocking { Content.load { Res.readBytes("files/$it").decodeToString() } }
}

/** L'application entière dans un vrai écran, pour les essais au doigt. */
class Stage(val platform: DemoPlatform, private val step: Long = 100) {
    private val job = Job()
    val content = shippedContent()
    val model = AppModel(platform, content, CoroutineScope(Dispatchers.Unconfined + job))
    lateinit var view: View private set

    fun start() {
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { IrolumaApp(model) }
        view = activity.window.decorView
    }

    fun idle(ms: Long = step) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

    /** Un doigt, de ([x0], [y0]) à ([x1], [y1]), en vingt points. */
    fun drag(x0: Float, y0: Float, x1: Float, y1: Float) {
        val t = SystemClock.uptimeMillis()
        fun send(action: Int, i: Int) { val e = MotionEvent.obtain(t, t + i * 16, action, x0 + (x1 - x0) * i / 20, y0 + (y1 - y0) * i / 20, 0); view.dispatchTouchEvent(e); e.recycle(); idle() }
        send(MotionEvent.ACTION_DOWN, 0); for (i in 1..20) send(MotionEvent.ACTION_MOVE, i); send(MotionEvent.ACTION_UP, 20)
    }

    fun stop() = job.cancel()
}
