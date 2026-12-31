package com.iroluma.app

import android.content.Context
import com.iroluma.core.data.NoSeasons
import com.iroluma.core.data.SeasonFeed
import kotlinx.coroutines.CoroutineScope

/** La version Google Play n'accède pas au réseau : elle n'a que les pellicules livrées avec elle. */
@Suppress("UNUSED_PARAMETER")
fun createSeasonFeed(app: Context, scope: CoroutineScope): SeasonFeed = NoSeasons
