package com.iroluma.app

import android.content.Context
import com.iroluma.core.data.NoUnlock
import com.iroluma.core.data.UnlockManager
import kotlinx.coroutines.CoroutineScope

/** Version Google Play : la signature se retire par l'achat Premium, sans réseau propre à l'application. */
@Suppress("UNUSED_PARAMETER")
fun createUnlockManager(app: Context, scope: CoroutineScope): UnlockManager = NoUnlock
