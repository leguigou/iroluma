package com.iroluma.app

import android.app.Application
import com.iroluma.core.data.Content
import com.iroluma.ui.AppModel
import com.iroluma.ui.res.Res
import kotlinx.coroutines.*

class IrolumaApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val platform by lazy { AndroidPlatform(this, scope) }

    /** Modèle unique du processus : il survit aux recréations de l'activité. */
    val model: Deferred<AppModel> by lazy {
        scope.async {
            val content = withContext(Dispatchers.Default) { Content.load { Res.readBytes("files/$it").decodeToString() } }
            AppModel(platform, content, scope)
        }
    }
}
