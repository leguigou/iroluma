package com.iroluma.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import com.iroluma.core.data.*
import kotlinx.coroutines.MainScope
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.*

/** Ce que Google Play exige ou interdit, et ce que cette version partage avec celle du site. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PlayStoreTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()

    @Test fun neverUpdatesItself() {
        assertFalse(createUpdateManager(app, MainScope()) { null }.supported)
        val p = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS or PackageManager.GET_PROVIDERS)
        assertFalse("android.permission.REQUEST_INSTALL_PACKAGES" in p.requestedPermissions.orEmpty())
        assertTrue(p.providers.orEmpty().none { it.authority.orEmpty().endsWith(".updates") })
    }

    @Test fun sameFeaturesAsTheSite() {
        val scope = MainScope(); val unlock = createUnlockManager(app, scope)
        assertTrue(unlock.supported); assertTrue(createSeasonFeed(app, scope).supported)
        assertIs<SiteReferralManager>(createReferralManager(app, scope, unlock)); assertIs<SiteBetaProgram>(createBetaProgram(app, scope, unlock))
        for (link in listOf(UnlockCode.LINK, InviteCode.LINK, SponsorKey.LINK, BetaCode.LINK, "iroluma://unlock?", "iroluma://beta?"))
            assertNotNull(app.packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, (link + "x").toUri()).addCategory(Intent.CATEGORY_BROWSABLE), PackageManager.MATCH_DEFAULT_ONLY), link)
    }
}
