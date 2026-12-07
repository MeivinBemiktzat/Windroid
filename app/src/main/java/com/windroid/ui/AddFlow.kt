package com.windroid.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.windroid.programs.ProgramManager
import java.io.File
import java.util.zip.ZipInputStream

/**
 * What the user picked for "add program": either a ready [source], or a folder/ZIP whose
 * executables ([candidates], '/'-separated relative paths) the user still has to choose from.
 */
class PendingAdd(
    val candidates: List<String>,
    private val makeSource: (String) -> ProgramManager.Source,
    val source: ProgramManager.Source? = null,
) {
    fun choose(path: String) = PendingAdd(candidates, makeSource, makeSource(path))

    companion object {
        private val RUNNABLE = Regex(".*\\.(exe|msi)$", RegexOption.IGNORE_CASE)
        private const val MAX_DEPTH = 4
        private const val MAX_CANDIDATES = 200

        fun file(uri: Uri) = PendingAdd(emptyList(), { ProgramManager.Source.SingleFile(uri) }, ProgramManager.Source.SingleFile(uri))

        fun localFile(file: File) = PendingAdd(emptyList(), { ProgramManager.Source.LocalFile(file) }, ProgramManager.Source.LocalFile(file))

        fun localFolder(dir: File): PendingAdd {
            val found = dir.walkTopDown().maxDepth(MAX_DEPTH).filter { it.isFile && RUNNABLE.matches(it.name) }
                .map { it.relativeTo(dir).invariantSeparatorsPath }.take(MAX_CANDIDATES).toList().sortedWith(candidateOrder)
            return PendingAdd(found, { ProgramManager.Source.LocalFolder(dir, it) }).autoChoose()
        }

        /** Blocking: lists executables below a granted folder (Storage Access Framework). */
        fun tree(manager: ProgramManager, treeUri: Uri): PendingAdd {
            val found = ArrayList<String>()
            fun walk(docId: String, prefix: String, depth: Int) {
                if (depth > MAX_DEPTH || found.size >= MAX_CANDIDATES) return
                for (child in manager.listChildren(treeUri, docId)) {
                    if (child.isDirectory) walk(child.documentId, prefix + child.name + "/", depth + 1)
                    else if (RUNNABLE.matches(child.name)) found += prefix + child.name
                }
            }
            walk(DocumentsContract.getTreeDocumentId(treeUri), "", 0)
            return PendingAdd(found.sortedWith(candidateOrder), { ProgramManager.Source.Folder(treeUri, it) }).autoChoose()
        }

        /** Blocking: extracts a ZIP (from any URI) into app cache and lists its executables. */
        fun zip(context: Context, uri: Uri): PendingAdd {
            val dir = File(context.cacheDir, "zip-import/" + System.currentTimeMillis())
            dir.mkdirs()
            val root = dir.canonicalPath + File.separator
            context.contentResolver.openInputStream(uri)?.use { input ->
                ZipInputStream(input.buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val out = File(dir, entry.name)
                        // Reject "zip slip" entries that would escape the target directory.
                        if (!out.canonicalPath.startsWith(root)) continue
                        if (entry.isDirectory) out.mkdirs() else {
                            out.parentFile?.mkdirs()
                            out.outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
            }
            return localFolder(dir)
        }

        /** Shallow paths first, then "setup"/"uninstall" helpers last, then by name. */
        private val candidateOrder = compareBy<String>(
            { it.count { c -> c == '/' } },
            { Regex("(?i)unins|setup|install|update|crash|helper").containsMatchIn(it.substringAfterLast('/')) },
            { it.lowercase() },
        )

        /** Clears extracted ZIP imports (after the program was copied into its environment). */
        fun clearZipCache(context: Context) = File(context.cacheDir, "zip-import").deleteRecursively()
    }

    private fun autoChoose() = if (candidates.size == 1) choose(candidates[0]) else this
}
