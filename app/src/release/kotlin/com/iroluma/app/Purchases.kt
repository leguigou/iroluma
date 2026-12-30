package com.iroluma.app

import android.app.Activity
import android.content.Context
import com.iroluma.core.data.PurchaseManager
import kotlinx.coroutines.CoroutineScope

/** Version publiée : la boutique est la seule source de droits. */
@Suppress("UNUSED_PARAMETER")
fun createPurchaseManager(app: Context, scope: CoroutineScope, activity: () -> Activity?): PurchaseManager = PlayPurchaseManager(app, activity)
