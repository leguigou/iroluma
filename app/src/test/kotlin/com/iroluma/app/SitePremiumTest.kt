package com.iroluma.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SitePremiumTest {
    /** Même sur un téléphone où l'ancienne version avait enregistré « déverrouillé ». */
    @Test fun premiumIsLockedByDefault() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        app.getSharedPreferences("development", Context.MODE_PRIVATE).edit().putBoolean("premium", true).commit()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            val p = createPurchaseManager(app, scope) { null }; assertFalse(p.state.value.premium)
            p.toggleForDevelopment(); assertTrue(createPurchaseManager(app, scope) { null }.state.value.premium)
        } finally { scope.cancel() }
    }
}
