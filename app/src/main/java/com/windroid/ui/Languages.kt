package com.windroid.ui

import android.content.Context
import androidx.preference.PreferenceManager

/** Windroid's UI language: Hebrew by default, English optional (stored in Winlator's "lc_index"). */
object Languages {
    private const val KEY = "lc_index"
    private const val HEBREW = 3   // index of he_IL in LocaleHelper.supportedLocales
    private const val ENGLISH = 0

    fun ensureDefault(context: Context): Context {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        if (!prefs.contains(KEY)) prefs.edit().putInt(KEY, HEBREW).commit()
        return context
    }

    fun isHebrew(context: Context) = PreferenceManager.getDefaultSharedPreferences(context).getInt(KEY, HEBREW) == HEBREW

    fun set(context: Context, hebrew: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putInt(KEY, if (hebrew) HEBREW else ENGLISH).commit()
    }
}
