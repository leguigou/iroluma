package com.iroluma.app

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.iroluma.ui.AppModel
import com.iroluma.ui.IrolumaApp

class MainActivity : ComponentActivity() {
    private val app get() = application as IrolumaApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        app.platform.attach(this)
        setContent {
            val model by produceState<AppModel?>(null) { value = app.model.await() }
            model?.let { IrolumaApp(it) }
        }
    }

    override fun onResume() { super.onResume(); app.platform.onResume(); lifecycleScope.launch { app.model.await().checkForUpdates() } }
    override fun onConfigurationChanged(newConfig: Configuration) { super.onConfigurationChanged(newConfig); app.platform.onRotation(this) }
    override fun onDestroy() { app.platform.detach(this); super.onDestroy() }
}
