package com.iroluma.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import java.util.Locale

actual object AppLocale {
    private val system: Locale = Locale.getDefault()

    @Composable
    actual infix fun provides(language: String?): ProvidedValue<*> {
        val locale = language?.let(Locale::forLanguageTag) ?: system
        Locale.setDefault(locale)
        val c = Configuration(LocalConfiguration.current).apply { setLocale(locale) }
        return LocalConfiguration provides c
    }
}
