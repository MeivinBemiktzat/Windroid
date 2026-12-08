package com.windroid.engine

import android.content.Context
import com.winlator.core.TarCompressorUtils
import com.winlator.xenvironment.RootFS
import java.io.File

/**
 * .NET Framework support: Wine Mono (open-source .NET implementation by the Wine project), bundled
 * in the APK and unpacked into the runtime's shared folder the first time a program needs it
 * (about 230 MB on disk, shared by all programs). Wine finds it there by itself; nothing is
 * downloaded and no per-program install is needed.
 */
object DotNetSupport {
    const val MONO_VERSION = "10.1.0"
    private const val ASSET = "windroid/wine-mono.tar.xz"

    private fun monoDir(rootDir: File) = File(rootDir, "opt/wine/share/wine/mono/wine-mono-$MONO_VERSION")

    @JvmStatic
    fun isInstalled(context: Context): Boolean = File(monoDir(RootFS.find(context).rootDir), "lib/mono/4.5/mscorlib.dll").isFile

    /** Blocking; does nothing when already unpacked. Returns false if unpacking failed (e.g. no space). */
    @JvmStatic
    fun ensureInstalled(context: Context): Boolean {
        if (isInstalled(context)) return true
        val rootDir = RootFS.find(context).rootDir
        val shared = File(rootDir, "opt/wine/share/wine/mono")
        val tmp = File(shared, ".unpacking")
        tmp.deleteRecursively(); tmp.mkdirs()
        if (!TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, context, ASSET, tmp)) { tmp.deleteRecursively(); return false }
        val unpacked = File(tmp, "wine-mono-$MONO_VERSION")
        monoDir(rootDir).deleteRecursively()
        val ok = unpacked.renameTo(monoDir(rootDir))
        tmp.deleteRecursively()
        return ok && isInstalled(context)
    }

    /**
     * Makes the shared Wine Mono visible inside an environment as C:\windows\mono\mono-2.0 (where
     * Wine looks first). Needed because Windroid environments have no drive letter for the runtime's
     * folders (Z: is isolated), so Wine cannot find the shared copy by itself. A link, not a copy.
     */
    @JvmStatic
    fun linkIntoEnvironment(context: Context, containerRootDir: File) {
        val shared = monoDir(RootFS.find(context).rootDir)
        if (!shared.isDirectory) return
        val link = File(containerRootDir, ".wine/drive_c/windows/mono/mono-2.0")
        link.parentFile?.mkdirs()
        val current = runCatching { java.nio.file.Files.readSymbolicLink(link.toPath()).toString() }.getOrNull()
        if (current == shared.absolutePath) return
        link.delete()
        com.winlator.core.FileUtils.symlink(shared.absolutePath, link.path)
    }
}
