package com.iroluma.app

import android.content.Context
import com.iroluma.core.data.BetaProgram
import com.iroluma.core.data.NoBeta
import com.iroluma.core.data.UnlockManager
import kotlinx.coroutines.CoroutineScope

/** La version Google Play n'accède pas au réseau : le bêta-test n'existe que dans la version du site. */
@Suppress("UNUSED_PARAMETER")
fun createBetaProgram(app: Context, scope: CoroutineScope, unlock: UnlockManager): BetaProgram = NoBeta
