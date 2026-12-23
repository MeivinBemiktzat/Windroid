package com.windroid.engine

import java.io.File

/**
 * Recognises what a program is built with from the files next to its executable, and what it needs
 * to run under Wine on a phone. Decided at every launch, so programs picked after an installer
 * (InstalledPrograms) get it too, and an update of the program that changes its framework is seen.
 *
 *  - Electron / Chromium Embedded (CEF) / Chromium-based apps (Antigravity, VS Code and its forks,
 *    Discord, Slack-like apps, browsers): Chromium's sandbox cannot start under Wine and its GPU
 *    process crashes on the phone's GL; they run with the sandbox off and software rendering.
 *  - Qt, Java (launch4j / bundled JRE), Unity, GameMaker...: recognised for the program details
 *    screen and the problem report, no extra arguments.
 */
object AppFrameworks {
    enum class Framework(val label: String) {
        NONE(""), ELECTRON("Electron"), CEF("Chromium Embedded"), CHROMIUM("Chromium"), QT("Qt"),
        JAVA("Java"), UNITY("Unity"), GAMEMAKER("GameMaker"), DOTNET_CORE(".NET"), PYTHON("Python"), TAURI_WEBVIEW2("WebView2"),
    }

    /** The arguments Chromium-based programs need under Wine (sandbox off, GPU process off). */
    val CHROMIUM_ARGS = listOf("--no-sandbox", "--disable-gpu-sandbox", "--disable-gpu", "--disable-gpu-compositing", "--no-first-run")

    fun detect(exe: File): Framework {
        val dir = exe.parentFile ?: return Framework.NONE
        fun has(name: String) = File(dir, name).exists()
        val names = dir.list()?.map { it.lowercase() }?.toSet() ?: emptySet()
        return when {
            has("resources/app.asar") || has("resources/app") && has("v8_context_snapshot.bin") ||
                (has("resources") && "chrome_100_percent.pak" in names && "icudtl.dat" in names && "ffmpeg.dll" in names) -> Framework.ELECTRON
            "libcef.dll" in names -> Framework.CEF
            "chrome_elf.dll" in names || "chrome.dll" in names || "msedge.dll" in names -> Framework.CHROMIUM
            "qt5core.dll" in names || "qt6core.dll" in names || "qtcore4.dll" in names -> Framework.QT
            "unityplayer.dll" in names -> Framework.UNITY
            "data.win" in names -> Framework.GAMEMAKER
            has("jre/bin/java.exe") || has("runtime/bin/java.exe") || has("jre/bin/javaw.exe") -> Framework.JAVA
            names.any { it.startsWith("python3") && it.endsWith(".dll") } -> Framework.PYTHON
            "hostfxr.dll" in names || names.any { it.endsWith(".runtimeconfig.json") } -> Framework.DOTNET_CORE
            "webview2loader.dll" in names -> Framework.TAURI_WEBVIEW2
            else -> Framework.NONE
        }
    }

    fun isChromiumBased(f: Framework) = f == Framework.ELECTRON || f == Framework.CEF || f == Framework.CHROMIUM

    /**
     * The extra arguments to start [exe] with, given the arguments already set ([existing]): the
     * Chromium flags that are not there yet (the user can override any of them in the program's
     * arguments, e.g. "--enable-gpu" drops "--disable-gpu").
     */
    fun extraArguments(exe: File, existing: String): String = extraArguments(detect(exe), existing)

    fun extraArguments(framework: Framework, existing: String): String {
        if (!isChromiumBased(framework)) return ""
        val have = existing.split(' ').map { it.substringBefore('=').trim().lowercase() }.toSet()
        val wantsGpu = "--enable-gpu" in have || "--use-gl" in have || "--use-angle" in have
        return CHROMIUM_ARGS.filter { a ->
            a !in have && !(wantsGpu && a.startsWith("--disable-gpu"))
        }.joinToString(" ")
    }
}
