package com.iroluma.app

import android.content.Context
import com.iroluma.core.data.NoReferral
import com.iroluma.core.data.ReferralManager
import com.iroluma.core.data.UnlockManager
import kotlinx.coroutines.CoroutineScope

/** Version Google Play : pas de parrainage récompensé, ni de réseau propre à l'application. */
@Suppress("UNUSED_PARAMETER")
fun createReferralManager(app: Context, scope: CoroutineScope, unlock: UnlockManager): ReferralManager = NoReferral
