package com.windroid.engine

import com.windroid.programs.PeAnalyzer
import com.windroid.programs.PeArch
import com.winlator.container.Container
import com.winlator.core.KeyValueSet
import com.winlator.core.WineRegistryEditor
import java.io.File

/**
 * Optional Windows components a program can turn on, all bundled (offline):
 *  - "dotnet": .NET Framework programs (Wine Mono, DotNetSupport);
 *  - Winlator's bundled Microsoft runtime DLL sets (assets/wincomponents): DirectShow, DirectPlay,
 *    Visual C++ 2005. The common ones (Direct3D, DirectSound, XAudio, VC++ 2010, media decoders)
 *    are always on. Visual C++ 2015-2022 is built into Wine and needs nothing.
 * Programs that need a DLL Windroid does not ship (e.g. the VB6 runtime msvbvm60.dll) get it from a
 * file the user has, via [addDlls].
 */
object Components {
    const val DOTNET = "dotnet"
    /** Optional components, in the order shown. */
    val OPTIONAL = listOf(DOTNET, "directshow", "directplay", "vcrun2005")

    /** Container.wincomponents value for a program with [enabled] optional components. */
    fun winComponents(enabled: Set<String>): String {
        val set = KeyValueSet(Container.DEFAULT_WINCOMPONENTS)
        for (id in OPTIONAL) if (id != DOTNET) set.put(id, if (id in enabled) "1" else "0")
        return set.toString()
    }

    /** Which optional components a program's imports suggest (used when it is added). */
    fun suggested(imports: List<String>, isDotNet: Boolean): Set<String> {
        val s = HashSet<String>()
        if (isDotNet || imports.contains("mscoree.dll")) s += DOTNET
        if (imports.any { it in setOf("quartz.dll", "qedit.dll", "amstream.dll") }) s += "directshow"
        if (imports.any { it.startsWith("dplay") || it.startsWith("dpnet") }) s += "directplay"
        if (imports.any { it in setOf("msvcr80.dll", "msvcp80.dll", "atl80.dll") }) s += "vcrun2005"
        return s
    }

    /**
     * Copies DLL files into the environment's Windows folder (64-bit DLLs to system32, 32-bit to
     * syswow64) and makes Wine prefer them over its own versions. Returns the names added.
     */
    fun addDlls(containerRootDir: File, dlls: List<File>): List<String> {
        val windows = File(containerRootDir, ".wine/drive_c/windows")
        val added = ArrayList<String>()
        for (dll in dlls) {
            if (!dll.isFile || !dll.name.endsWith(".dll", true)) continue
            val info = PeAnalyzer.analyze(dll)
            val dir = when (info.arch) {
                PeArch.X64 -> "system32"
                PeArch.X86 -> "syswow64"
                else -> continue
            }
            val name = dll.name.lowercase()
            dll.copyTo(File(windows, "$dir/$name"), overwrite = true)
            added += name.removeSuffix(".dll")
        }
        val userReg = File(containerRootDir, ".wine/user.reg")
        if (added.isNotEmpty() && userReg.isFile) {
            WineRegistryEditor(userReg).use { reg ->
                reg.setCreateKeyIfNotExist(true)
                added.forEach { reg.setStringValue("Software\\Wine\\DllOverrides", it, "native,builtin") }
            }
        }
        return added
    }
}
