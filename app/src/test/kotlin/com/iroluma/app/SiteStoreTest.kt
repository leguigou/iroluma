package com.iroluma.app

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.MainScope
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SiteStoreTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()

    /** La version du site n'embarque ni la boutique de Google, ni l'envoi de statistiques qu'elle apporte. */
    @Test fun noGoogleStatistics() {
        assertFalse(createPurchaseManager(app, MainScope()) { null }.store)
        for (c in listOf("com.android.billingclient.api.BillingClient", "com.google.android.datatransport.runtime.TransportRuntime")) assertFailsWith<ClassNotFoundException>(c) { Class.forName(c) }
        val p = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PERMISSIONS)
        val names = p.services.orEmpty().map { it.name } + p.receivers.orEmpty().map { it.name } + p.requestedPermissions.orEmpty()
        assertEquals(emptyList(), names.filter { "datatransport" in it || "BILLING" in it || "billing" in it })
    }
}
