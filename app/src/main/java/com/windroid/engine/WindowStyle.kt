package com.windroid.engine

import android.content.Context
import android.content.res.Configuration
import androidx.preference.PreferenceManager
import com.winlator.core.WineRegistryEditor
import java.io.File

/**
 * How Windows windows look inside programs: light or dark colours (dark can follow the phone) and
 * a modern or classic window frame. Applied to a program's environment on every launch.
 *
 * Modern: Wine's "Light" visual style for controls, thin 1-pixel borders, taller flat title bars.
 * Dark: dark colours for windows, menus and controls (the visual style is turned off, because it
 * would draw light controls over the dark colours).
 */
object WindowStyle {
    enum class Colors { LIGHT, DARK, SYSTEM }
    enum class Frames { MODERN, CLASSIC }

    const val PREF_COLORS = "windroid_windows_colors"
    const val PREF_FRAMES = "windroid_window_frames"

    fun colors(context: Context): Colors = PreferenceManager.getDefaultSharedPreferences(context)
        .getString(PREF_COLORS, null)?.let { runCatching { Colors.valueOf(it) }.getOrNull() } ?: Colors.SYSTEM

    fun frames(context: Context): Frames = PreferenceManager.getDefaultSharedPreferences(context)
        .getString(PREF_FRAMES, null)?.let { runCatching { Frames.valueOf(it) }.getOrNull() } ?: Frames.MODERN

    fun setColors(context: Context, c: Colors) = PreferenceManager.getDefaultSharedPreferences(context).edit().putString(PREF_COLORS, c.name).apply()
    fun setFrames(context: Context, f: Frames) = PreferenceManager.getDefaultSharedPreferences(context).edit().putString(PREF_FRAMES, f.name).apply()

    /** True when programs should use dark colours now. */
    fun isDark(context: Context): Boolean = when (colors(context)) {
        Colors.LIGHT -> false
        Colors.DARK -> true
        Colors.SYSTEM -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    /** Values written to HKCU\Control Panel\Desktop\WindowMetrics (twips: -15 = 1 pixel). */
    val MODERN_METRICS = linkedMapOf(
        "BorderWidth" to "-15", "PaddedBorderWidth" to "0",
        "CaptionHeight" to "-375", "CaptionWidth" to "-375",
        "SmCaptionHeight" to "-300", "SmCaptionWidth" to "-300",
        "MenuHeight" to "-330", "MenuWidth" to "-330",
        "ScrollHeight" to "-255", "ScrollWidth" to "-255",
    )

    fun apply(containerRootDir: File, dark: Boolean, frames: Frames) {
        val userReg = File(containerRootDir, ".wine/user.reg")
        if (!userReg.isFile) return
        WineRegistryEditor(userReg).use { reg ->
            reg.setCreateKeyIfNotExist(true)
            val themed = !dark && frames == Frames.MODERN
            reg.setStringValue("Software\\Microsoft\\Windows\\CurrentVersion\\ThemeManager", "ThemeActive", if (themed) "1" else "0")
            for ((name, value) in MODERN_METRICS) {
                if (frames == Frames.MODERN) reg.setStringValue("Control Panel\\Desktop\\WindowMetrics", name, value)
                else reg.removeValue("Control Panel\\Desktop\\WindowMetrics", name)
            }
        }
    }
}
