package com.windroid.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.windroid.programs.ArchiveImport
import com.windroid.programs.ProgramManager
import java.io.File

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
        private val RUNNABLE = Regex(".*\\.(exe|msi|com)$", RegexOption.IGNORE_CASE)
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
        fun zip(context: Context, uri: Uri): PendingAdd = archive(context, uri)

        /**
         * Blocking: extracts an archive (ZIP, 7z, TAR, TAR.GZ, TAR.XZ, TAR.BZ2) from any URI into
         * app cache and lists its executables. Throws [ArchiveImport.ArchiveException].
         */
        fun archive(context: Context, uri: Uri, onProgress: (Int) -> Unit = {}): PendingAdd {
            val dir = File(context.cacheDir, "zip-import/" + System.currentTimeMillis())
            val manager = ProgramManager(context)
            try {
                ArchiveImport.extract(
                    open = { context.contentResolver.openInputStream(uri) ?: throw java.io.IOException("cannot open $uri") },
                    name = manager.documentName(uri) ?: uri.lastPathSegment,
                    totalBytes = manager.querySize(uri),
                    dest = dir,
                    scratchDir = File(context.cacheDir, "archive-scratch"),
                    onProgress = onProgress,
                )
            } catch (e: Exception) {
                dir.deleteRecursively()
                throw e
            }
            return localFolder(unwrap(dir))
        }

        /** An archive that holds just one folder (common): that folder is the program's folder. */
        internal fun unwrap(dir: File): File {
            var d = dir
            repeat(3) {
                val children = d.listFiles()?.filter { !it.name.startsWith("__MACOSX") && it.name != ".DS_Store" } ?: return d
                if (children.size == 1 && children[0].isDirectory) d = children[0] else return d
            }
            return d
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
