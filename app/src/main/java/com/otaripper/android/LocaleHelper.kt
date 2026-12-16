package com.otaripper.android

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object LocaleHelper {
    const val PREFS = "otaripper_prefs"
    const val KEY = "language_mode"

    fun getMode(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "system") ?: "system"
    }

    fun wrap(base: Context): Context {
        val mode = getMode(base)
        if (mode.isBlank() || mode == "system") {
            return base
        }
        val locale = Locale.forLanguageTag(mode)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
