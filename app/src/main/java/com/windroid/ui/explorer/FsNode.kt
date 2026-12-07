package com.windroid.ui.explorer

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * A file or folder shown in Windroid's file explorer. Two kinds exist:
 *  - [Local]: inside Windroid's private storage (the program environments' drives);
 *  - [Doc]: inside a folder the user granted through the Storage Access Framework (official API,
 *    no broad storage permission).
 */
sealed class FsNode {
    abstract val name: String
    abstract val isDirectory: Boolean
    abstract val size: Long
    abstract val modified: Long
    /** Human-readable location, for details and breadcrumbs. */
    abstract val displayPath: String

    val extension: String get() = name.substringAfterLast('.', "").lowercase()

    data class Local(val file: File, val label: String? = null, val displayRoot: String? = null) : FsNode() {
        override val name get() = label ?: file.name
        override val isDirectory get() = file.isDirectory
        override val size get() = if (file.isFile) file.length() else 0
        override val modified get() = file.lastModified()
        override val displayPath get() = displayRoot ?: file.path
    }

    data class Doc(
        val treeUri: Uri,
        val documentId: String,
        override val name: String,
        override val isDirectory: Boolean,
        override val size: Long,
        override val modified: Long,
        override val displayPath: String,
    ) : FsNode() {
        val uri: Uri get() = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
    }
}

/** File operations over both node kinds. All functions are blocking; call them off the main thread. */
class Fs(private val context: Context) {
    private val resolver get() = context.contentResolver

    fun list(dir: FsNode): List<FsNode> = when (dir) {
        is FsNode.Local -> (dir.file.listFiles()?.toList() ?: emptyList()).map { FsNode.Local(it, displayRoot = dir.displayPath + "/" + it.name) }
        is FsNode.Doc -> {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(dir.treeUri, dir.documentId)
            val result = ArrayList<FsNode>()
            resolver.query(childrenUri, PROJECTION, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    result += FsNode.Doc(
                        dir.treeUri, c.getString(0), name,
                        isDirectory = c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR,
                        size = if (c.isNull(3)) 0 else c.getLong(3),
                        modified = if (c.isNull(4)) 0 else c.getLong(4),
                        displayPath = dir.displayPath + "/" + name,
                    )
                }
            }
            result
        }
    }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))

    fun mkdir(parent: FsNode, name: String): Boolean = when (parent) {
        is FsNode.Local -> File(parent.file, clean(name)).mkdir()
        is FsNode.Doc -> DocumentsContract.createDocument(resolver, parent.uri, DocumentsContract.Document.MIME_TYPE_DIR, clean(name)) != null
    }

    fun rename(node: FsNode, newName: String): Boolean = when (node) {
        is FsNode.Local -> node.file.renameTo(File(node.file.parentFile, clean(newName)))
        is FsNode.Doc -> DocumentsContract.renameDocument(resolver, node.uri, clean(newName)) != null
    }

    fun delete(node: FsNode): Boolean = when (node) {
        is FsNode.Local -> deleteLocal(node.file)
        is FsNode.Doc -> DocumentsContract.deleteDocument(resolver, node.uri)
    }

    /** Deletes a local tree without following symlinks (environments link to shared runtime files). */
    private fun deleteLocal(file: File): Boolean {
        if (file.isDirectory && !java.nio.file.Files.isSymbolicLink(file.toPath())) file.listFiles()?.forEach { deleteLocal(it) }
        return file.delete()
    }

    fun copy(src: FsNode, destDir: FsNode): Boolean {
        if (src.isDirectory) {
            if (isInside(destDir, src)) return false
            val created = createChildDir(destDir, uniqueName(destDir, src.name)) ?: return false
            return list(src).all { copy(it, created) }
        }
        val out = createChildFile(destDir, uniqueName(destDir, src.name)) ?: return false
        return openIn(src).use { input -> openOut(out).use { output -> input.copyTo(output, 256 * 1024); true } }
    }

    fun move(src: FsNode, destDir: FsNode): Boolean {
        if (src is FsNode.Local && destDir is FsNode.Local) {
            if (isInside(destDir, src)) return false
            if (src.file.renameTo(File(destDir.file, uniqueName(destDir, src.name)))) return true
        }
        if (src is FsNode.Doc && destDir is FsNode.Doc && src.treeUri == destDir.treeUri) {
            val parent = runCatching { DocumentsContract.findDocumentPath(resolver, src.uri)?.path }.getOrNull()
            val parentId = parent?.getOrNull(parent.size - 2)
            if (parentId != null) {
                val moved = runCatching {
                    DocumentsContract.moveDocument(resolver, src.uri, DocumentsContract.buildDocumentUriUsingTree(src.treeUri, parentId), destDir.uri)
                }.getOrNull()
                if (moved != null) return true
            }
        }
        return copy(src, destDir) && delete(src)
    }

    fun openIn(node: FsNode): InputStream = when (node) {
        is FsNode.Local -> node.file.inputStream()
        is FsNode.Doc -> resolver.openInputStream(node.uri) ?: throw java.io.IOException("cannot open ${node.name}")
    }

    private fun openOut(node: FsNode): OutputStream = when (node) {
        is FsNode.Local -> node.file.outputStream()
        is FsNode.Doc -> resolver.openOutputStream(node.uri, "w") ?: throw java.io.IOException("cannot write ${node.name}")
    }

    fun uriOf(node: FsNode): Uri = when (node) {
        is FsNode.Local -> Uri.fromFile(node.file)
        is FsNode.Doc -> node.uri
    }

    private fun createChildDir(parent: FsNode, name: String): FsNode? = when (parent) {
        is FsNode.Local -> File(parent.file, name).takeIf { it.mkdir() }?.let { FsNode.Local(it, displayRoot = parent.displayPath + "/" + name) }
        is FsNode.Doc -> DocumentsContract.createDocument(resolver, parent.uri, DocumentsContract.Document.MIME_TYPE_DIR, name)?.let {
            FsNode.Doc(parent.treeUri, DocumentsContract.getDocumentId(it), name, true, 0, 0, parent.displayPath + "/" + name)
        }
    }

    private fun createChildFile(parent: FsNode, name: String): FsNode? = when (parent) {
        is FsNode.Local -> File(parent.file, name).let { FsNode.Local(it) }
        is FsNode.Doc -> DocumentsContract.createDocument(resolver, parent.uri, "application/octet-stream", name)?.let {
            FsNode.Doc(parent.treeUri, DocumentsContract.getDocumentId(it), name, false, 0, 0, parent.displayPath + "/" + name)
        }
    }

    private fun uniqueName(dir: FsNode, name: String): String {
        val existing = list(dir).map { it.name.lowercase() }.toSet()
        if (name.lowercase() !in existing) return name
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var i = 2
        while ("$base ($i)$ext".lowercase() in existing) i++
        return "$base ($i)$ext"
    }

    private fun isInside(dir: FsNode, ancestor: FsNode): Boolean =
        dir is FsNode.Local && ancestor is FsNode.Local && (dir.file.canonicalPath + "/").startsWith(ancestor.file.canonicalPath + "/")

    private fun clean(name: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()

    companion object {
        private val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        /** Root node of a granted tree. */
        fun treeRoot(context: Context, treeUri: Uri): FsNode.Doc {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            var name = docId.substringAfterLast(':').substringAfterLast('/').ifEmpty { docId }
            context.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) name = it.getString(0) ?: name
            }
            return FsNode.Doc(treeUri, docId, name, true, 0, 0, name)
        }
    }
}
