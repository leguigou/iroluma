package com.iroluma.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.staticCompositionLocalOf
import platform.Foundation.NSUserDefaults

actual object AppLocale {
    private val Local = staticCompositionLocalOf<String?> { null }

    @Composable
    actual infix fun provides(language: String?): ProvidedValue<*> {
        val defaults = NSUserDefaults.standardUserDefaults
        if (language == null) defaults.removeObjectForKey("AppleLanguages") else defaults.setObject(listOf(language), "AppleLanguages")
        return Local provides language
    }
}
