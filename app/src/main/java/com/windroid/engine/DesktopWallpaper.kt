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
    /** The user's own picture from the gallery (WineThemeManager.getUserWallpaperFile). */
    const val USER = "user"
    const val DEFAULT = "wallpaper-4"
    private const val PLAIN_COLOR = "#f4f6fa"
    private const val DARK_COLOR = "#1b1d22"

    /** Built-in wallpapers, Windroid's own first. */
    val ALL = listOf("wallpaper-4", "wallpaper-5", "wallpaper-6", "wallpaper-7", "wallpaper-8", "wallpaper-9",
                     "wallpaper-1", "wallpaper-2", "wallpaper-3")

    fun selected(context: Context): String =
        PreferenceManager.getDefaultSharedPreferences(context).getString(PREF_KEY, DEFAULT)
            ?.takeIf { it == NONE || it in ALL || (it == USER && userFile(context).isFile) } ?: DEFAULT

    fun userFile(context: Context): java.io.File = WineThemeManager.getUserWallpaperFile(context)

    /** Saves the picture the user chose (scaled down to at most 1920 pixels) and selects it. */
    fun setUserPicture(context: Context, uri: android.net.Uri): Boolean {
        val bitmap = runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1920) sample *= 2
            context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }.getOrNull() ?: return false
        userFile(context).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        select(context, USER)
        return true
    }

    fun select(context: Context, id: String) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString(PREF_KEY, id).apply()
    }

    /** Value for Container.setDesktopTheme (parsed by WineThemeManager.ThemeInfo). */
    fun desktopTheme(context: Context, dark: Boolean = WindowStyle.isDark(context)): String {
        val theme = if (dark) WineThemeManager.Theme.DARK else WineThemeManager.Theme.LIGHT
        val color = if (dark) DARK_COLOR else PLAIN_COLOR
        return when (val id = selected(context)) {
            NONE -> "$theme,${WineThemeManager.BackgroundType.COLOR},$color"
            // The file's time makes a new picture a new theme value, so it is applied again.
            USER -> "$theme,${WineThemeManager.BackgroundType.IMAGE},$color,${userFile(context).lastModified()}"
            else -> "$theme,${WineThemeManager.BackgroundType.IMAGE},$color,$id"
        }
    }

    fun assetPath(context: Context, id: String): String = WineThemeManager.getWallpaperAssetPath(context, id)
}
