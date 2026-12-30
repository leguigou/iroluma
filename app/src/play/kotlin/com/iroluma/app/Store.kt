package com.iroluma.app

import android.app.Activity
import android.content.Context
import com.iroluma.core.data.PurchaseManager

fun createStore(app: Context, activity: () -> Activity?): PurchaseManager = PlayPurchaseManager(app, activity)
