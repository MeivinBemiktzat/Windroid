package com.windroid.programs

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.windroid.core.DeviceInfo
import com.winlator.LaunchActivity
import com.winlator.XServerDisplayActivity
import com.winlator.container.Container
import com.winlator.container.ContainerManager
import com.winlator.container.DXWrappers
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Adds, launches and removes programs. Every program gets its own Wine environment
 * (a separate prefix with its own registry, settings and C: drive); the program's files are copied
 * into C:\Programs\<name>\ of that environment, so the original is never modified.
 *
 * Separation note: environments are separate folders and Z: does not expose the runtime's root,
 * but all programs run under Windroid's single Android user id. This is NOT a security sandbox.
 */
class ProgramManager(private val context: Context) {
    val repository = ProgramRepository(File(context.filesDir, "programs"))

    /** A file or folder the user selected (Storage Access Framework URI, or a local file). */
    sealed class Source {
        data class SingleFile(val uri: Uri) : Source()
        /** A whole folder (portable programs need their DLLs/data files); [exeRelativePath] uses '/'. */
        data class Folder(val treeUri: Uri, val exeRelativePath: String, val rootDocumentId: String? = null) : Source() {
            val rootId: String get() = rootDocumentId ?: DocumentsContract.getTreeDocumentId(treeUri)
        }
        data class LocalFile(val file: File) : Source()
        data class LocalFolder(val dir: File, val exeRelativePath: String) : Source()
    }

    class AddException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
        enum class Reason { NOT_A_PROGRAM, NO_SPACE, COPY_FAILED, ENVIRONMENT_FAILED }
    }

    // ------------------------------------------------------------------ analysis

    /** Reads the selected executable into a temp file and analyses it (no changes anywhere). */
    fun analyze(source: Source): Pair<PeInfo, String> {
        val name = displayName(source)
        val info = when (source) {
            is Source.LocalFile -> PeAnalyzer.analyze(source.file)
            is Source.LocalFolder -> PeAnalyzer.analyze(File(source.dir, source.exeRelativePath))
            is Source.SingleFile, is Source.Folder -> {
                val uri = if (source is Source.SingleFile) source.uri else (source as Source.Folder).let { childUri(it.treeUri, it.exeRelativePath, it.rootId) }
                val tmp = File.createTempFile("analyze", ".bin", context.cacheDir)
                try {
                    context.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
                        ?: throw IOException("cannot open")
                    PeAnalyzer.analyze(tmp)
                } finally {
                    tmp.delete()
                }
            }
        }
        return info to name
    }

    fun displayName(source: Source): String = when (source) {
        is Source.LocalFile -> source.file.name
        is Source.LocalFolder -> source.exeRelativePath.substringAfterLast('/')
        is Source.Folder -> source.exeRelativePath.substringAfterLast('/')
        is Source.SingleFile -> queryName(source.uri) ?: source.uri.lastPathSegment?.substringAfterLast('/') ?: "program.exe"
    }

    fun decodeIcon(info: PeInfo): Bitmap? = info.iconIco?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

    // ------------------------------------------------------------------ adding

    /** Blocking: creates the program's environment and copies its files. [onProgress] gets 0..100. */
    fun add(source: Source, info: PeInfo, name: String, icon: Bitmap?, onProgress: (Int) -> Unit = {}): Program {
        if (!info.isRunnable) throw AddException(AddException.Reason.NOT_A_PROGRAM)
        val id = Program.newId()
        val safeName = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "Program" }.take(60)
        onProgress(2)

        val manager = ContainerManager(context)
        val data = JSONObject().apply {
            put("name", "Windroid: $name")
            put("drives", "")
            put("screenSize", "native")
            put("desktopTheme", com.windroid.engine.DesktopWallpaper.desktopTheme(context))
        }
        val container = manager.createContainer(data) ?: throw AddException(AddException.Reason.ENVIRONMENT_FAILED)
        container.putExtra("windroidProgramId", id)
        container.saveData()
        onProgress(40)

        try {
            val programDir = File(container.rootDir, ".wine/drive_c/Programs/$safeName")
            programDir.mkdirs()
            val exeName: String
            when (source) {
                is Source.SingleFile -> {
                    exeName = sanitize(displayName(source))
                    copyUri(source.uri, File(programDir, exeName))
                }
                is Source.LocalFile -> {
                    exeName = sanitize(source.file.name)
                    source.file.copyTo(File(programDir, exeName), overwrite = true)
                }
                is Source.LocalFolder -> {
                    exeName = source.exeRelativePath
                    source.dir.copyRecursively(programDir, overwrite = true)
                }
                is Source.Folder -> {
                    exeName = source.exeRelativePath
                    copyTree(source.treeUri, source.rootId, programDir) { onProgress(40 + it * 55 / 100) }
                }
            }
            val exe = File(programDir, exeName)
            if (!exe.isFile) throw AddException(AddException.Reason.COPY_FAILED)
            onProgress(96)

            val program = Program(
                id = id,
                name = name.trim().take(60),
                windowsPath = "C:\\Programs\\$safeName\\" + exeName.replace('/', '\\'),
                unixPath = exe.absolutePath,
                originalName = displayName(source),
                arch = info.arch,
                isDotNet = info.isDotNet,
                isConsole = info.subsystem == PeSubsystem.CONSOLE,
                containerId = container.id,
                addedAt = System.currentTimeMillis(),
                publisher = info.companyName,
                version = info.fileVersion,
                sizeBytes = programDir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
                hebrewLocale = true,
                setupPending = info.installer != InstallerType.NONE || info.kind == PeKind.MSI,
            )
            repository.programDir(id).mkdirs()
            icon?.let { bmp -> repository.iconFile(id).outputStream().use { Bitmap.createScaledBitmap(bmp, 192, 192, true).compress(Bitmap.CompressFormat.PNG, 100, it) } }
            repository.put(program)
            onProgress(100)
            return program
        } catch (e: Exception) {
            manager.removeContainer(container)
            if (e is AddException) throw e
            val reason = if (e is IOException && e.message?.contains("ENOSPC") == true) AddException.Reason.NO_SPACE else AddException.Reason.COPY_FAILED
            throw AddException(reason, e)
        }
    }

    private fun sanitize(fileName: String) = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")

    private fun copyUri(uri: Uri, dest: File) {
        context.contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it, 256 * 1024) } }
            ?: throw IOException("cannot open $uri")
    }

    private fun copyTree(treeUri: Uri, documentId: String, dest: File, onProgress: (Int) -> Unit) {
        val children = listChildren(treeUri, documentId)
        children.forEachIndexed { index, child ->
            val target = File(dest, sanitize(child.name))
            if (child.isDirectory) {
                target.mkdirs()
                copyTree(treeUri, child.documentId, target) {}
            } else {
                copyUri(DocumentsContract.buildDocumentUriUsingTree(treeUri, child.documentId), target)
            }
            onProgress((index + 1) * 100 / maxOf(1, children.size))
        }
    }

    data class DocChild(val documentId: String, val name: String, val isDirectory: Boolean, val size: Long, val modified: Long)

    fun listChildren(treeUri: Uri, documentId: String): List<DocChild> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val result = ArrayList<DocChild>()
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                result += DocChild(
                    documentId = c.getString(0),
                    name = c.getString(1) ?: "?",
                    isDirectory = c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR,
                    size = if (c.isNull(3)) 0 else c.getLong(3),
                    modified = if (c.isNull(4)) 0 else c.getLong(4),
                )
            }
        }
        return result
    }

    /** Resolves a '/'-separated path below a tree URI to a document URI. */
    fun childUri(treeUri: Uri, relativePath: String, startDocumentId: String = DocumentsContract.getTreeDocumentId(treeUri)): Uri {
        var docId = startDocumentId
        for (part in relativePath.split('/').filter { it.isNotEmpty() }) {
            docId = listChildren(treeUri, docId).firstOrNull { it.name == part }?.documentId ?: throw IOException("not found: $relativePath")
        }
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
    }

    private fun queryName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    // ------------------------------------------------------------------ launching / removing

    /** Programs an installer put into [program]'s environment (see InstalledPrograms). */
    fun installedCandidates(program: Program): List<InstalledPrograms.Candidate> {
        val driveC = container(program)?.rootDir?.let { File(it, ".wine/drive_c") } ?: return emptyList()
        return InstalledPrograms.find(driveC, File(program.unixPath))
    }

    /** Turns an installer entry into the installed program [choice]: path, name, icon and details. */
    fun completeSetup(program: Program, choice: InstalledPrograms.Candidate): Program {
        val (info, _) = analyze(Source.LocalFile(choice.file))
        val name = (if (choice.fromShortcut) choice.label else info.displayName(choice.file.name)).ifBlank { choice.file.nameWithoutExtension }.take(60)
        decodeIcon(info)?.let { bmp ->
            repository.iconFile(program.id).outputStream().use { Bitmap.createScaledBitmap(bmp, 192, 192, true).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return repository.update(program.id) {
            it.copy(
                name = name, windowsPath = choice.windowsPath, unixPath = choice.file.absolutePath,
                arch = info.arch, isDotNet = info.isDotNet, isConsole = info.subsystem == PeSubsystem.CONSOLE,
                publisher = info.companyName ?: it.publisher, version = info.fileVersion ?: it.version,
                setupPending = false,
            )
        } ?: program
    }

    fun container(program: Program): Container? = ContainerManager(context).getContainerById(program.containerId)

    /**
     * Applies the program's settings to its environment and returns the intent that runs it in
     * Windroid's display activity (engine process, its own Android task with the program's name/icon).
     */
    fun launchIntent(program: Program, device: DeviceInfo): Intent? {
        val manager = ContainerManager(context)
        val container = manager.getContainerById(program.containerId) ?: return null
        applySettings(program, container, device)
        repository.update(program.id) { it.copy(lastLaunchedAt = System.currentTimeMillis(), launchCount = it.launchCount + 1) }

        return Intent(context, XServerDisplayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            data = Uri.parse("windroid://program/${program.id}")
            putExtra("container_id", container.id)
            putExtra("exec_path", program.unixPath)
            if (program.arguments.isNotBlank()) putExtra(EXTRA_EXEC_ARGS, program.arguments)
            putExtra(LaunchActivity.EXTRA_STANDALONE, true)
            putExtra(EXTRA_PROGRAM_ID, program.id)
            putExtra(EXTRA_PROGRAM_NAME, program.name)
        }
    }

    private fun applySettings(program: Program, container: Container, device: DeviceInfo) {
        container.setScreenSize(when {
            program.screenSize != "native" -> program.screenSize
            program.graphicsMode == GraphicsMode.LITE || device.tier == DeviceInfo.Tier.LOW -> screenSizeWithHeight(LITE_HEIGHT)
            else -> nativeScreenSize()
        })
        container.setDesktopTheme(com.windroid.engine.DesktopWallpaper.desktopTheme(context))
        container.setDXWrapper(when (program.graphicsMode) {
            GraphicsMode.LITE -> DXWrappers.WINED3D
            GraphicsMode.PERFORMANCE -> DXWrappers.DXVK
            GraphicsMode.AUTO -> if (device.hasVulkan && device.tier != DeviceInfo.Tier.LOW) DXWrappers.DXVK else DXWrappers.WINED3D
        })
        val envVars = com.winlator.core.EnvVars(container.getEnvVars())
        if (program.hebrewLocale) envVars.put("LC_ALL", "he_IL.UTF-8") else envVars.put("LC_ALL", "en_US.UTF-8")
        container.setEnvVars(envVars.toString())
        container.saveData()
    }

    /**
     * The phone's own resolution, but never shorter than [MIN_HEIGHT]: many Windows programs have
     * fixed windows sized for 1024x768 screens and would be cut off on a small screen. The picture
     * is scaled to fit the phone's screen, so a taller desktop only makes it smaller, never cut.
     */
    private fun nativeScreenSize(): String {
        val dm = context.resources.displayMetrics
        return if (minOf(dm.widthPixels, dm.heightPixels) >= MIN_HEIGHT) "native" else screenSizeWithHeight(MIN_HEIGHT)
    }

    /** A resolution [height] pixels tall with the screen's own aspect ratio, so the picture fills it (no black bars). */
    private fun screenSizeWithHeight(height: Int): String {
        val dm = context.resources.displayMetrics
        val long = maxOf(dm.widthPixels, dm.heightPixels).toFloat()
        val short = minOf(dm.widthPixels, dm.heightPixels).toFloat()
        if (short <= 0f) return "1366x768"
        var width = Math.round(height * long / short)
        width -= width % 2
        return "${width}x$height"
    }

    fun remove(program: Program) {
        ContainerManager(context).let { m -> m.getContainerById(program.containerId)?.let { m.removeContainer(it) } }
        repository.remove(program.id)
    }

    /** Disk usage of the program's whole environment. */
    fun environmentSize(program: Program): Long =
        container(program)?.rootDir?.walkTopDown()?.onEnter { !java.nio.file.Files.isSymbolicLink(it.toPath()) }
            ?.filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) }?.sumOf { it.length() } ?: 0

    companion object {
        const val EXTRA_PROGRAM_ID = "windroid_program_id"
        const val EXTRA_PROGRAM_NAME = "windroid_program_name"
        const val EXTRA_EXEC_ARGS = "windroid_exec_args"
        /** Shortest desktop height: fits windows made for 1024x768, the classic Windows screen. */
        const val MIN_HEIGHT = 768
        /** Light mode / weak devices: as tall as needed for such windows, but no more. */
        const val LITE_HEIGHT = MIN_HEIGHT
    }
}
