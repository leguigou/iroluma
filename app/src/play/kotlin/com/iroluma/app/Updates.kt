package com.iroluma.app

import android.app.Activity
import android.content.Context
import com.iroluma.core.data.NoUpdates
import com.iroluma.core.data.UpdateManager
import kotlinx.coroutines.CoroutineScope

/** Google Play interdit à une application de se mettre à jour elle-même : ni réseau, ni installation. */
@Suppress("UNUSED_PARAMETER")
fun createUpdateManager(app: Context, scope: CoroutineScope, activity: () -> Activity?): UpdateManager = NoUpdates
