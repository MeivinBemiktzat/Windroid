package com.windroid.engine

import android.content.Context
import com.winlator.core.FileUtils
import com.winlator.core.TarCompressorUtils
import com.winlator.xenvironment.RootFS
import com.winlator.xenvironment.RootFSInstaller
import java.io.File

/**
 * Installs the bundled Windows-compatibility runtime (Linux userland, Box64, Wine) from the APK's
 * assets into app-private storage. Fully offline: nothing is downloaded. Runs once (about 600 MB
 * on disk) and again only when the app ships a newer runtime.
 */
object RuntimeInstaller {
    /** Bump when assets/windroid/overlay.tzst changes. */
    const val OVERLAY_VERSION = 1
    private const val OVERLAY_ASSET = "windroid/overlay.tzst"
    private const val OVERLAY_MARKER = ".windroid-overlay"

    enum class State { NOT_INSTALLED, NEEDS_UPDATE, READY }

    @JvmStatic
    fun state(context: Context): State {
        val rootFS = RootFS.find(context)
        if (!rootFS.isValid) return State.NOT_INSTALLED
        if (rootFS.version < RootFSInstaller.LATEST_VERSION) return State.NEEDS_UPDATE
        val marker = File(rootFS.rootDir, OVERLAY_MARKER)
        if (!marker.isFile || FileUtils.readString(marker).trim() != OVERLAY_VERSION.toString()) return State.NEEDS_UPDATE
        return State.READY
    }

    /** Blocking. [onProgress] receives 0..100. Returns false if extraction failed (e.g. no free space). */
    fun install(context: Context, onProgress: (Int) -> Unit): Boolean {
        val rootFS = RootFS.find(context)
        val needsRootFs = !rootFS.isValid || rootFS.version < RootFSInstaller.LATEST_VERSION
        if (needsRootFs) {
            val ok = RootFSInstaller.installBlocking(context) { onProgress((it * 0.97f).toInt()) }
            if (!ok) return false
        }
        val ok = installOverlay(context, rootFS.rootDir)
        onProgress(100)
        return ok
    }

    /** Extracts Windroid's additions (fonts with Hebrew, he_IL locale) over the runtime. */
    private fun installOverlay(context: Context, rootDir: File): Boolean {
        if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, OVERLAY_ASSET, rootDir)) return false
        // Wine's own Tahoma lacks Hebrew and would win over the registry replacement; remove it.
        File(rootDir, "opt/wine/share/wine/fonts").listFiles()?.forEach {
            if (it.name.lowercase().startsWith("tahoma")) it.delete()
        }
        FileUtils.writeString(File(rootDir, OVERLAY_MARKER), OVERLAY_VERSION.toString())
        return true
    }

    /** Free bytes on the volume that holds the runtime. */
    fun freeSpace(context: Context): Long = context.filesDir.usableSpace

    const val REQUIRED_SPACE_BYTES = 900L * 1024 * 1024
}
