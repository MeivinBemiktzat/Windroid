package com.windroid.engine

import com.winlator.container.Container
import com.winlator.core.WineRegistryEditor
import java.io.File

/**
 * Windroid's registry defaults for a Wine prefix: modern light visual style, no Wine taskbar,
 * and Hebrew-capable fonts. Wine's bundled Tahoma (the default UI font) has no Hebrew glyphs, so
 * Tahoma and the usual Windows UI/Hebrew fonts are replaced by Liberation Sans (OFL, has Hebrew),
 * which RuntimeInstaller installs from the bundled overlay. Verified on the ARM64 engine: Hebrew
 * text in buttons and GDI output renders instead of boxes.
 *
 * The same values are in runtime/reg/windroid-defaults.reg (used by the CI engine tests).
 */
object PrefixDefaults {
    /** Bump when the values below change, so existing environments are updated at next launch. */
    const val VERSION = 3

    const val DESKTOP_NAME = "windroid"

    private val FONT_REPLACEMENTS = linkedMapOf(
        "Tahoma" to "Liberation Sans",
        "Tahoma Bold" to "Liberation Sans",
        "MS Shell Dlg" to "Liberation Sans",
        "MS Shell Dlg 2" to "Liberation Sans",
        "MS Sans Serif" to "Liberation Sans",
        "Microsoft Sans Serif" to "Liberation Sans",
        "Segoe UI" to "Liberation Sans",
        "Arial" to "Liberation Sans",
        "Arial Hebrew" to "Liberation Sans",
        "Helvetica" to "Liberation Sans",
        "Verdana" to "Liberation Sans",
        "Calibri" to "Liberation Sans",
        "Miriam" to "Liberation Sans",
        "Gisha" to "Liberation Sans",
        "Aharoni" to "Liberation Sans",
        "Levenim MT" to "Liberation Sans",
        "Times New Roman" to "Liberation Serif",
        "Times" to "Liberation Serif",
        "David" to "Liberation Serif",
        "FrankRuehl" to "Liberation Serif",
        "Narkisim" to "Liberation Serif",
        "Courier New" to "Liberation Mono",
        "Consolas" to "Liberation Mono",
        "Miriam Fixed" to "Liberation Mono",
    )

    @JvmStatic
    fun applyIfNeeded(container: Container) {
        // Cheap and idempotent: also fixes runtimes installed by earlier versions.
        container.rootDir.parentFile?.parentFile?.let { HebrewFonts.cleanRuntime(it) }
        // Every launch: applyGeneralPatches (rootfs_patches) puts these fonts back into the environment.
        HebrewFonts.cleanEnvironment(container.rootDir)
        if (container.getExtra("windroidPrefixDefaults") == VERSION.toString()) return
        apply(container)
        container.putExtra("windroidPrefixDefaults", VERSION.toString())
        container.saveData()
    }

    @JvmStatic
    fun apply(container: Container) {
        HebrewFonts.cleanEnvironment(container.rootDir)
        val userReg = File(container.rootDir, ".wine/user.reg")
        if (!userReg.isFile) return
        WineRegistryEditor(userReg).use { reg ->
            reg.setCreateKeyIfNotExist(true)
            (FONT_REPLACEMENTS + HebrewFonts.REPLACEMENTS).forEach { (from, to) -> reg.setStringValue("Software\\Wine\\Fonts\\Replacements", from, to) }
            for (desktop in listOf(DESKTOP_NAME, "Default")) {
                reg.setDwordValue("Software\\Wine\\Explorer\\Desktops\\$desktop", "EnableShell", 0)
            }
            reg.setStringValue("Software\\Microsoft\\Windows\\CurrentVersion\\ThemeManager", "ThemeActive", "1")
            reg.setStringValue("Software\\Microsoft\\Windows\\CurrentVersion\\ThemeManager", "DllName", "C:\\windows\\resources\\themes\\light\\light.msstyles")
            reg.setStringValue("Software\\Microsoft\\Windows\\CurrentVersion\\ThemeManager", "ColorName", "NormalColor")
            reg.setStringValue("Software\\Microsoft\\Windows\\CurrentVersion\\ThemeManager", "SizeName", "NormalSize")
        }
    }
}
