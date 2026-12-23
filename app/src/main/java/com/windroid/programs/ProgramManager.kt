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
        // DOS .COM programs have no header at all: recognised by the file name.
        val dos = info.kind == PeKind.NOT_PE && name.endsWith(".com", true) && PeAnalyzer.looksLikeComProgram(info, name)
        return (if (dos) PeInfo(kind = PeKind.DOS16) else info) to name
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

        val (manager, container) = createEnvironment(name, id)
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

            val base = Program(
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
                components = com.windroid.engine.Components.suggested(info.imports, info.isDotNet),
                isDos = info.kind == PeKind.DOS16,
            )
            val program = withProfiles(base, exe.name, info)
            repository.programDir(id).mkdirs()
            icon?.let { bmp -> repository.iconFile(id).outputStream().use { Bitmap.createScaledBitmap(bmp, 192, 192, true).compress(Bitmap.CompressFormat.PNG, 100, it) } }
            repository.put(program)
            runCatching { library.updateEntry(id) { it.copy(detected = Library.detect(program, info.imports)) } }
            onProgress(100)
            return program
        } catch (e: Exception) {
            manager.removeContainer(container)
            if (e is AddException) throw e
            val reason = if (e is IOException && e.message?.contains("ENOSPC") == true) AddException.Reason.NO_SPACE else AddException.Reason.COPY_FAILED
            throw AddException(reason, e)
        }
    }

    /** Creates a new, empty Wine environment for program [id]. */
    internal fun createEnvironment(name: String, id: String): Pair<ContainerManager, Container> {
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
        return manager to container
    }

    /** Applies the matching ready-made compatibility profiles (CompatProfiles). */
    private fun withProfiles(program: Program, fileName: String, info: PeInfo): Program = runCatching {
        val profiles = CompatProfiles.load(context)
        profiles.apply(program, profiles.match(fileName, info))
    }.getOrDefault(program)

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
        runCatching { library.updateEntry(program.id) { it.copy(detected = Library.detect(program.copy(setupPending = false, name = name, isDotNet = info.isDotNet), info.imports)) } }
        return repository.update(program.id) {
            withProfiles(it.copy(
                name = name, windowsPath = choice.windowsPath, unixPath = choice.file.absolutePath,
                arch = info.arch, isDotNet = info.isDotNet, isConsole = info.subsystem == PeSubsystem.CONSOLE,
                publisher = info.companyName ?: it.publisher, version = info.fileVersion ?: it.version,
                setupPending = false,
                components = it.components + com.windroid.engine.Components.suggested(info.imports, info.isDotNet),
            ), choice.file.name, info)
        } ?: program
    }

    /** Windows path (C:\...) of a file inside [container]'s drive C. */
    private fun windowsPathOf(container: Container, file: File): String {
        val driveC = File(container.rootDir, ".wine/drive_c").canonicalFile
        return "C:\\" + file.canonicalFile.relativeTo(driveC).path.replace('/', '\\')
    }

    /**
     * Copies a file opened from another app ("Open with") into the program's environment
     * (C:\users\xuser\Documents\Windroid) so the program can open it. Returns the copy.
     */
    fun importFile(program: Program, uri: Uri): File? {
        val container = container(program) ?: return null
        val dir = File(container.rootDir, ".wine/drive_c/users/xuser/Documents/Windroid").apply { mkdirs() }
        val name = sanitize(queryName(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file")
        val dest = File(dir, name)
        return runCatching { copyUri(uri, dest); dest }.getOrNull()
    }

    fun container(program: Program): Container? = ContainerManager(context).getContainerById(program.containerId)

    /**
     * Applies the program's settings to its environment and returns the intent that runs it in
     * Windroid's display activity (engine process, its own Android task with the program's name/icon).
     */
    fun launchIntent(program: Program, device: DeviceInfo, preset: LaunchPreset? = null, openFile: File? = null): Intent? {
        val manager = ContainerManager(context)
        val container = manager.getContainerById(program.containerId) ?: return null
        applySettings(program, container, device)
        repository.update(program.id) { it.copy(lastLaunchedAt = System.currentTimeMillis(), launchCount = it.launchCount + 1) }

        return Intent(context, XServerDisplayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            data = Uri.parse("windroid://program/${program.id}")
            putExtra("container_id", container.id)
            putExtra("exec_path", program.unixPath)
            val userArgs = preset?.arguments ?: program.arguments
            val args = listOfNotNull(
                // Electron/Chromium-based programs: sandbox and GPU process off under Wine.
                if (program.setupPending) null else com.windroid.engine.AppFrameworks.extraArguments(File(program.unixPath), userArgs).takeIf { it.isNotBlank() },
                userArgs.takeIf { it.isNotBlank() },
                openFile?.let { "\"" + windowsPathOf(container, it) + "\"" },
            ).joinToString(" ")
            if (args.isNotBlank()) putExtra(EXTRA_EXEC_ARGS, args)
            putExtra(LaunchActivity.EXTRA_STANDALONE, true)
            putExtra(EXTRA_PROGRAM_ID, program.id)
            putExtra(EXTRA_PROGRAM_NAME, program.name)
            putExtra(EXTRA_FIT_WINDOWS, program.fitWindows)
            putExtra(EXTRA_DOTNET, program.isDotNet || "dotnet" in program.components)
            // An installer's windows are its own wizard pages: never maximized.
            putExtra(EXTRA_MAXIMIZE, program.maximizeWindow && !program.setupPending)
            putExtra(EXTRA_KEY_BUTTONS, program.keyButtons.toTypedArray())
            putExtra(EXTRA_ORIENTATION, program.orientation)
            putExtra(EXTRA_GAMEPAD_MODE, program.gamepadMode)
            putExtra(EXTRA_DOS, program.isDos)
        }
    }

    private fun applySettings(program: Program, container: Container, device: DeviceInfo) {
        container.setScreenSize(when {
            program.isDos -> com.windroid.engine.DosSupport.SCREEN_SIZE
            program.screenSize != "native" -> program.screenSize
            program.orientation == Program.ORIENTATION_PORTRAIT -> portraitScreenSize(program.graphicsMode == GraphicsMode.LITE || device.tier == DeviceInfo.Tier.LOW)
            program.graphicsMode == GraphicsMode.LITE || device.tier == DeviceInfo.Tier.LOW -> screenSizeWithHeight(LITE_HEIGHT)
            else -> nativeScreenSize()
        })
        val dark = com.windroid.engine.WindowStyle.isDark(context)
        container.setDesktopTheme(com.windroid.engine.DesktopWallpaper.desktopTheme(context, dark))
        com.windroid.engine.WindowStyle.apply(container.rootDir, dark, com.windroid.engine.WindowStyle.frames(context))
        container.setWinComponents(com.windroid.engine.Components.winComponents(program.components))
        container.setDXWrapper(when (program.graphicsMode) {
            GraphicsMode.LITE -> DXWrappers.WINED3D
            GraphicsMode.PERFORMANCE -> DXWrappers.DXVK
            GraphicsMode.AUTO -> if (device.hasVulkan && device.tier != DeviceInfo.Tier.LOW) DXWrappers.DXVK else DXWrappers.WINED3D
        })
        val envVars = com.winlator.core.EnvVars(container.getEnvVars())
        if (program.hebrewLocale) envVars.put("LC_ALL", "he_IL.UTF-8") else envVars.put("LC_ALL", "en_US.UTF-8")
        container.setEnvVars(envVars.toString())
        com.windroid.engine.ProgramTweaks.apply(context, program.id, container) // settings: advanced per-program settings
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

    /**
     * A tall desktop for portrait mode with the screen's aspect ratio: at least [PORTRAIT_WIDTH]
     * pixels wide (narrower than that, most windows would not fit), scaled to the phone's screen.
     */
    private fun portraitScreenSize(lite: Boolean): String {
        val dm = context.resources.displayMetrics
        val long = maxOf(dm.widthPixels, dm.heightPixels).toFloat()
        val short = minOf(dm.widthPixels, dm.heightPixels).toFloat()
        if (short <= 0f) return "800x1422"
        var width = if (lite) PORTRAIT_WIDTH else maxOf(PORTRAIT_WIDTH, short.toInt())
        width -= width % 2
        var height = Math.round(width * long / short)
        height -= height % 2
        return "${width}x$height"
    }

    /**
     * Removes the program. Its environment is deleted too, unless another library entry (a copy
     * made with [duplicate]) still runs in it.
     */
    fun remove(program: Program) {
        val shared = repository.all().any { it.id != program.id && it.containerId == program.containerId }
        if (!shared) ContainerManager(context).let { m -> m.getContainerById(program.containerId)?.let { m.removeContainer(it) } }
        repository.remove(program.id)
        library.remove(program.id)
    }

    /** Other library entries that run in the same environment as [program]. */
    fun sharingEnvironment(program: Program): List<Program> =
        repository.all().filter { it.id != program.id && it.containerId == program.containerId }

    /** The environment's drive C (null if the environment is gone). */
    fun driveC(program: Program): File? = container(program)?.rootDir?.let { File(it, ".wine/drive_c") }

    /** Renames a program (the name shown in Windroid; files are not renamed). */
    fun rename(program: Program, name: String): Program? =
        repository.update(program.id) { it.copy(name = name.trim().take(Library.MAX_NAME)) }

    /**
     * A second library entry for the same program, in the same environment, with its own name,
     * arguments and settings (for example, to open it with different options). Copying the whole
     * environment would take a lot of space, so files and saved data stay shared.
     */
    fun duplicate(program: Program): Program {
        val all = repository.all()
        val copy = program.copy(
            id = Program.newId(),
            name = Library.copyName(program.name, all.map { it.name }),
            addedAt = System.currentTimeMillis(),
            lastLaunchedAt = 0,
            launchCount = 0,
        )
        repository.programDir(copy.id).mkdirs()
        repository.iconFile(program.id).takeIf { it.isFile }?.copyTo(repository.iconFile(copy.id), overwrite = true)
        repository.put(copy)
        val entry = library.load().entry(program.id)
        library.updateEntry(copy.id) { entry.copy(favorite = false) }
        return copy
    }

    /** Writes [program] as a .windroid package (settings, icon and its own folder) to [uri]. */
    fun exportPackage(program: Program, uri: Uri, onProgress: (Int) -> Unit): Int {
        val driveC = driveC(program) ?: throw ProgramPackage.PackageException(ProgramPackage.PackageException.Reason.NO_FOLDER)
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("cannot open $uri")
        return out.use { ProgramPackage.export(program, library.load().entry(program.id), driveC, repository.iconFile(program.id), it, onProgress) }
    }

    /**
     * Adds a program from a .windroid package: a new environment is created and the package's
     * folder is placed where it was on the other device, so its paths stay the same.
     */
    fun importPackage(uri: Uri, onProgress: (Int) -> Unit): Program {
        val total = querySize(uri)
        var done = 0L
        var created: Pair<ContainerManager, Container>? = null
        val id = Program.newId()
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("cannot open $uri")
            val (desc, icon) = input.use {
                ProgramPackage.read(it, { d ->
                    onProgress(5)
                    val env = createEnvironment(d.program.name, id)
                    created = env
                    onProgress(35)
                    File(env.second.rootDir, ".wine/drive_c")
                }) { bytes ->
                    done += bytes
                    if (total > 0) onProgress(35 + (done * 60 / total).toInt().coerceIn(0, 60))
                }
            }
            val container = created!!.second
            val driveC = File(container.rootDir, ".wine/drive_c")
            val windowsRel = desc.program.windowsPath.removePrefix("C:\\").removePrefix("c:\\").replace('\\', '/')
            val exe = File(driveC, windowsRel)
            if (!exe.isFile) throw ProgramPackage.PackageException(ProgramPackage.PackageException.Reason.NO_FOLDER)
            val all = repository.all()
            val name = desc.program.name.let { n -> if (Library.checkName(n, all) == Library.NameProblem.TAKEN) Library.copyName(n, all.map { it.name }) else n }
            val program = desc.program.copy(
                id = id, name = name, unixPath = exe.absolutePath, containerId = container.id,
                addedAt = System.currentTimeMillis(), lastLaunchedAt = 0, launchCount = 0, trustConfirmed = false,
                sizeBytes = desc.folder?.let { StorageCleaner.sizeOf(File(driveC, it)) } ?: exe.length(),
            )
            repository.programDir(id).mkdirs()
            icon?.takeIf { ProgramPackage.isImage(it) }?.let { repository.iconFile(id).writeBytes(it) }
            repository.put(program)
            library.updateEntry(id) { desc.entry }
            onProgress(100)
            return program
        } catch (e: Exception) {
            created?.let { (m, c) -> runCatching { m.removeContainer(c) } }
            runCatching { repository.programDir(id).deleteRecursively() }
            if (e is ProgramPackage.PackageException) throw e
            if (e is IOException && e.message?.contains("ENOSPC") == true) throw ProgramPackage.PackageException(ProgramPackage.PackageException.Reason.NO_SPACE, e)
            throw ProgramPackage.PackageException(ProgramPackage.PackageException.Reason.FAILED, e)
        }
    }

    /** Size in bytes of a document, or -1 if unknown. */
    fun querySize(uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L
        } ?: -1L
    }.getOrDefault(-1L)

    /** Display name of a document (e.g. "game.7z"), if the provider tells it. */
    fun documentName(uri: Uri): String? = queryName(uri)

    /** Library extras: favorites, notes, categories, home screen view. */
    val library = LibraryPrefs(File(context.filesDir, "programs"))

    /** Disk usage of the program's whole environment. */
    fun environmentSize(program: Program): Long =
        container(program)?.rootDir?.walkTopDown()?.onEnter { !java.nio.file.Files.isSymbolicLink(it.toPath()) }
            ?.filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) }?.sumOf { it.length() } ?: 0

    companion object {
        const val EXTRA_PROGRAM_ID = "windroid_program_id"
        const val EXTRA_PROGRAM_NAME = "windroid_program_name"
        const val EXTRA_EXEC_ARGS = "windroid_exec_args"
        const val EXTRA_FIT_WINDOWS = "windroid_fit_windows"
        const val EXTRA_MAXIMIZE = "windroid_maximize"
        const val EXTRA_DOTNET = "windroid_dotnet"
        const val EXTRA_PRESET_ID = "windroid_preset_id"
        const val EXTRA_KEY_BUTTONS = "windroid_key_buttons"
        const val EXTRA_ORIENTATION = "windroid_orientation"
        const val EXTRA_GAMEPAD_MODE = "windroid_gamepad_mode"
        const val EXTRA_DOS = "windroid_dos"
        const val PORTRAIT_WIDTH = 800
        /** Shortest desktop height: fits windows made for 1024x768, the classic Windows screen. */
        const val MIN_HEIGHT = 768
        /** Light mode / weak devices: as tall as needed for such windows, but no more. */
        const val LITE_HEIGHT = MIN_HEIGHT
    }
}
