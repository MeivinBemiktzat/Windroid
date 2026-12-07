package com.windroid.engine

import android.content.Context
import androidx.preference.PreferenceManager
import com.winlator.core.WineThemeManager

/**
 * The picture shown around a program (the Wine desktop). Default: a wallpaper, never a black or
 * empty background. Stored in the app's default preferences; applied to a program's environment
 * on every launch (ProgramManager), so a change in Settings applies to all programs.
 */
object DesktopWallpaper {
    const val PREF_KEY = "windroid_wallpaper"
    const val NONE = "none"
    const val DEFAULT = "wallpaper-4"
    private const val PLAIN_COLOR = "#f4f6fa"

    /** Built-in wallpapers, Windroid's own first. */
    val ALL = listOf("wallpaper-4", "wallpaper-5", "wallpaper-6", "wallpaper-7", "wallpaper-8", "wallpaper-9",
                     "wallpaper-1", "wallpaper-2", "wallpaper-3")

    fun selected(context: Context): String =
        PreferenceManager.getDefaultSharedPreferences(context).getString(PREF_KEY, DEFAULT)
            ?.takeIf { it == NONE || it in ALL } ?: DEFAULT

    fun select(context: Context, id: String) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString(PREF_KEY, id).apply()
    }

    /** Value for Container.setDesktopTheme (parsed by WineThemeManager.ThemeInfo). */
    fun desktopTheme(context: Context): String {
        val light = WineThemeManager.Theme.LIGHT
        return when (val id = selected(context)) {
            NONE -> "$light,${WineThemeManager.BackgroundType.COLOR},$PLAIN_COLOR"
            else -> "$light,${WineThemeManager.BackgroundType.IMAGE},$PLAIN_COLOR,$id"
        }
    }

    fun assetPath(context: Context, id: String): String = WineThemeManager.getWallpaperAssetPath(context, id)
}
