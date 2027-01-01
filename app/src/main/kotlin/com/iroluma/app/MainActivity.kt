package com.iroluma.app

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.lifecycleScope
import com.iroluma.ui.IrolumaApp
import com.iroluma.ui.state.AppModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val app get() = application as IrolumaApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Un appareil photo reste prêt : pas de veille tant que l'application est à l'écran, quel que soit l'écran ouvert.
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        app.platform.attach(this)
        setContent {
            val model by produceState<AppModel?>(null) { value = app.model.await() }
            model?.let { IrolumaApp(it) }
        }
        // Une rotation ou une recréation rejoue l'intention d'origine : elle n'est lue qu'une fois.
        if (savedInstanceState == null) receive(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); receive(intent) }

    private fun receive(i: Intent) {
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) { Recipes.fromIntent(this@MainActivity, i) } ?: return@launch
            app.model.await().codes.receive(text)
        }
    }

    override fun onResume() { super.onResume(); app.platform.onResume() }

    /** Ouvrir l'application lance la recherche ; revenir d'un sélecteur ou d'une autorisation n'est pas une ouverture. */
    private var leftAt = -AWAY_MS
    override fun onStart() {
        super.onStart()
        val away = SystemClock.elapsedRealtime() - leftAt >= AWAY_MS
        lifecycleScope.launch { app.model.await().run { betaTests.visible(true); if (away) checkForUpdates() else seasons.returned() } }
    }
    override fun onStop() {
        leftAt = SystemClock.elapsedRealtime()
        // Une rotation n'est pas un départ.
        if (!isChangingConfigurations) lifecycleScope.launch { app.model.await().betaTests.visible(false) }
        super.onStop()
    }
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); app.platform.onRotation(this) }
    override fun onDestroy() { app.platform.detach(this); super.onDestroy() }

    private companion object { const val AWAY_MS = 60_000L }
}
