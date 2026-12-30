package com.iroluma.core.look

import kotlinx.serialization.Serializable

/** Bruit de déclencheur, un par type d'appareil. */
@Serializable
enum class ShutterSound { REFLEX, RANGEFINDER, MEDIUM, INSTANT, BOOTH, CINE, CAMCORDER, DIGITAL, NONE }
