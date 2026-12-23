package com.windroid.engine

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/**
 * Files between the phone and the running program:
 *  - the last document the program saved during this session, shared with any Android app;
 *  - a file from the phone, copied into the program's Documents\Windroid folder.
 */
object SessionFiles {
    /** Folders under drive_c that hold program files, not documents. */
    private val SKIP_DIRS = setOf("appdata", "application data", "local settings", "temp", "windows", "program files",
                                  "program files (x86)", "programdata", "cookies", "recent", "sendto", "start menu", "templates", "nethood", "printhood")
    private val SKIP_EXT = setOf("tmp", "lock", "lnk", "ini", "log", "dat", "db", "db-journal", "bak", "~tmp")

    fun usersDir(containerRootDir: File) = File(containerRootDir, ".wine/drive_c/users")

    /** Where files sent from the phone go (C:\users\xuser\Documents\Windroid). */
    fun inboxDir(containerRootDir: File) = File(containerRootDir, ".wine/drive_c/users/xuser/Documents/Windroid")
    const val INBOX_WINDOWS_PATH = "C:\\users\\xuser\\Documents\\Windroid"

    /**
     * The most recently modified document under [root] changed at or after [since] (ms), or null.
     * Skips program data folders and temporary files; looks at most [maxDepth] folders deep.
     */
    fun newestDocument(root: File, since: Long, maxDepth: Int = 7): File? {
        var best: File? = null
        fun walk(dir: File, depth: Int) {
            val children = dir.listFiles() ?: return
            for (f in children) {
                val name = f.name.lowercase()
                if (name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (depth < maxDepth && name !in SKIP_DIRS) walk(f, depth + 1)
                } else if (f.isFile && f.length() > 0) {
                    val ext = name.substringAfterLast('.', "")
                    if (ext in SKIP_EXT || name.startsWith("~$") || name.endsWith("~")) continue
                    val m = f.lastModified()
                    if (m >= since && (best == null || m > best!!.lastModified())) best = f
                }
            }
        }
        if (root.isDirectory) walk(root, 0)
        return best
    }

    fun mimeType(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

    /**
     * A share-sheet intent for [file]. The file is copied to a private share folder first, so the
     * receiving app never holds the program's own file open.
     */
    fun shareIntent(context: Context, file: File, title: CharSequence): Intent? = runCatching {
        val dir = File(context.filesDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L) it.delete() }
        val copy = File(dir, file.name)
        file.copyTo(copy, overwrite = true)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".FileProvider", copy)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType(file.name)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(send, title)
    }.getOrNull()

    fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /** File names Windows accepts: no reserved characters, not empty. */
    fun safeName(name: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().trimEnd('.')
        return cleaned.ifEmpty { "file" }.take(150)
    }

    /** A name in [dir] that does not exist yet: "a.txt", "a (2).txt", ... */
    fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var i = 2
        while (f.exists()) f = File(dir, "$base ($i)$ext").also { i++ }
        return f
    }

    /** Copies [uri] into the program's inbox; returns the file, or null. */
    fun importIntoProgram(context: Context, uri: Uri, containerRootDir: File): File? = runCatching {
        val dir = inboxDir(containerRootDir).apply { mkdirs() }
        val dest = uniqueFile(dir, safeName(displayName(context, uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"))
        context.contentResolver.openInputStream(uri)!!.use { input -> dest.outputStream().use { input.copyTo(it) } }
        dest
    }.getOrNull()
}
