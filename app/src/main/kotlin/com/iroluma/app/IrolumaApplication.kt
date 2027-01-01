package com.iroluma.app

import android.app.Application
import com.iroluma.core.data.Content
import com.iroluma.ui.res.Res
import com.iroluma.ui.state.AppModel
import kotlinx.coroutines.*

class IrolumaApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val platform by lazy { AndroidPlatform(this, scope) }

    /** Modèle unique du processus : il survit aux recréations de l'activité. */
    val model: Deferred<AppModel> by lazy {
        scope.async {
            val content = withContext(Dispatchers.Default) { Content.load { Res.readBytes("files/$it").decodeToString() } }
            // Avant le modèle : la pellicule de la dernière fois peut être une pellicule du moment.
            platform.seasons.load()
            platform.beta.load()
            AppModel(platform, content, scope)
        }
    }
}
