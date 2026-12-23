package com.windroid.engine

import android.content.Context
import com.windroid.core.ProgramPrefs
import com.windroid.core.WindowsVersion
import com.winlator.container.Container
import com.winlator.core.EnvVars
import com.winlator.core.WineRegistryEditor
import java.io.File

/**
 * Applies a program's advanced settings (ProgramPrefs) to its environment just before it starts:
 * Windows version (registry), environment variables, DLL overrides (WINEDLLOVERRIDES), CPU cores
 * and the Box64 preset. Called from ProgramManager.applySettings; the caller saves the container.
 * Variables set here last time are removed first, so deleting one really removes it.
 */
object ProgramTweaks {
    private const val EXTRA_KEYS = "windroidUserEnvKeys"
    /** Values the environment had before a program's own variable replaced them (restored when removed). */
    private const val EXTRA_ORIGINALS = "windroidUserEnvOriginals"

    @JvmStatic
    fun apply(context: Context, programId: String, container: Container) {
        val prefs = ProgramPrefs.load(context, programId)
        val env = EnvVars(container.getEnvVars())
        container.getExtra(EXTRA_KEYS).split(',').filter { it.isNotEmpty() }.forEach { env.remove(it) }
        env.putAll(EnvVars(container.getExtra(EXTRA_ORIGINALS)))
        val wanted = LinkedHashMap<String, String>()
        prefs.envVars.forEach { (name, value) -> wanted[name] = value }
        ProgramPrefs.wineDllOverrides(prefs.dllOverrides).takeIf { it.isNotEmpty() }?.let { wanted["WINEDLLOVERRIDES"] = it }
        val originals = EnvVars()
        for ((name, value) in wanted) {
            if (env.has(name)) originals.put(name, env.get(name))
            env.put(name, value)
        }
        container.setEnvVars(env.toString())
        container.putExtra(EXTRA_KEYS, wanted.keys.joinToString(",").ifEmpty { null })
        container.putExtra(EXTRA_ORIGINALS, originals.toString().ifEmpty { null })

        val cpu = ProgramPrefs.cpuList(prefs.cpuCores, Runtime.getRuntime().availableProcessors())
        container.setCPUList(cpu)
        container.setCPUListWoW64(cpu)
        container.setBox64Preset(prefs.box64.presetId)

        applyWindowsVersion(container.getRootDir(), prefs.windowsVersion)
    }

    fun applyWindowsVersion(containerDir: File, version: WindowsVersion) {
        val userReg = File(containerDir, ".wine/user.reg")
        if (!userReg.isFile) return
        runCatching {
            WineRegistryEditor(userReg).use { reg ->
                val current = reg.getStringValue("Software\\Wine", "Version", "")
                if (version == WindowsVersion.DEFAULT) {
                    if (current.isNotEmpty()) reg.removeValue("Software\\Wine", "Version")
                } else if (current != version.wineValue) {
                    reg.setCreateKeyIfNotExist(true)
                    reg.setStringValue("Software\\Wine", "Version", version.wineValue)
                }
            }
        }
    }
}
