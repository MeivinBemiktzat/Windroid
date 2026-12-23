package com.windroid.programs

import android.graphics.BitmapFactory
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files

/**
 * Windroid program packages (.windroid, a ZIP file): a program's settings, icon and its own
 * folder, to move it to another device. Personal documents and the rest of the environment are
 * not included. The description is the first entry, so a package can be read as a stream.
 *
 * Layout: windroid-package.json, icon.png, files/<folder relative to drive C>/...
 */
object ProgramPackage {
    const val FORMAT = 1
    const val EXTENSION = "windroid"
    private const val FILES = "files/"

    class PackageException(val reason: Reason, cause: Throwable? = null) : IOException(reason.name, cause) {
        enum class Reason { NOT_A_PACKAGE, NEWER_FORMAT, NO_FOLDER, NO_SPACE, FAILED }
    }

    /** Folders of drive C that are never exported as a program's own folder. */
    private val SYSTEM_ROOTS = setOf("", "windows", "users", "programdata", "program files", "program files (x86)", "programs")

    /**
     * The folder exported with a program: the folder of its executable, relative to drive C
     * ('/'-separated), or null if the executable sits directly in a system folder (then only the
     * executable itself is exported).
     */
    fun programFolder(driveC: File, exe: File): String? {
        val rel = runCatching { exe.canonicalFile.parentFile!!.relativeTo(driveC.canonicalFile).invariantSeparatorsPath }.getOrNull() ?: return null
        if (rel.startsWith("..")) return null
        if (rel.lowercase() in SYSTEM_ROOTS) return null
        val top = rel.substringBefore('/').lowercase()
        if (top == "windows" || top == "users") return null
        return rel
    }

    /** Writes the package to [out]. [onProgress] gets 0..100. Returns the number of files. */
    fun export(program: Program, entry: LibraryPrefs.Entry, driveC: File, icon: File?, out: OutputStream, onProgress: (Int) -> Unit = {}): Int {
        val exe = File(program.unixPath)
        if (!exe.isFile) throw PackageException(PackageException.Reason.NO_FOLDER)
        val folder = programFolder(driveC, exe)
        val files: List<Pair<File, String>> = if (folder == null) {
            listOf(exe to exe.canonicalFile.relativeTo(driveC.canonicalFile).invariantSeparatorsPath)
        } else {
            val dir = File(driveC, folder)
            dir.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }
                .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
                .map { it to "$folder/" + it.relativeTo(dir).invariantSeparatorsPath }.toList()
        }
        val total = files.sumOf { it.first.length() }.coerceAtLeast(1)
        var done = 0L
        ZipArchiveOutputStream(out).use { zip ->
            zip.setEncoding("UTF-8")
            zip.setUseLanguageEncodingFlag(true)
            fun put(name: String, bytes: ByteArray) {
                zip.putArchiveEntry(ZipArchiveEntry(name))
                zip.write(bytes)
                zip.closeArchiveEntry()
            }
            put(ArchiveImport.PACKAGE_MANIFEST, describe(program, entry, folder).toString(2).toByteArray())
            icon?.takeIf { it.isFile }?.let { put("icon.png", it.readBytes()) }
            for ((file, rel) in files) {
                val e = ZipArchiveEntry(FILES + rel)
                e.time = file.lastModified()
                zip.putArchiveEntry(e)
                file.inputStream().use { it.copyTo(zip, 256 * 1024) }
                zip.closeArchiveEntry()
                done += file.length()
                onProgress((done * 99 / total).toInt())
            }
        }
        onProgress(100)
        return files.size
    }

    fun describe(program: Program, entry: LibraryPrefs.Entry, folder: String?): JSONObject = JSONObject().apply {
        put("format", FORMAT)
        put("kind", "windroid-program")
        put("exported", System.currentTimeMillis())
        put("program", program.toJson())
        put("library", entry.copy(favorite = false).toJson())
        folder?.let { put("folder", it) }
    }

    /** What a package holds, read from its description. */
    data class Description(val program: Program, val entry: LibraryPrefs.Entry, val folder: String?)

    fun parse(json: JSONObject): Description {
        if (json.optString("kind") != "windroid-program") throw PackageException(PackageException.Reason.NOT_A_PACKAGE)
        if (json.optInt("format") > FORMAT) throw PackageException(PackageException.Reason.NEWER_FORMAT)
        val program = runCatching { Program.fromJson(json.getJSONObject("program")) }.getOrElse { throw PackageException(PackageException.Reason.NOT_A_PACKAGE, it) }
        val entry = json.optJSONObject("library")?.let { LibraryPrefs.Entry.fromJson(it) } ?: LibraryPrefs.Entry()
        return Description(program, entry, json.optString("folder").ifEmpty { null })
    }

    /**
     * Reads a package stream. [makeEnvironment] is called once the description was read and
     * returns the new environment's drive C, where the files go. Returns the description and the
     * icon bytes (if any).
     */
    fun read(input: InputStream, makeEnvironment: (Description) -> File, onFile: (Long) -> Unit = {}): Pair<Description, ByteArray?> {
        ZipArchiveInputStream(input.buffered(256 * 1024), "UTF8", true, true).use { zip ->
            val first = zip.nextEntry ?: throw PackageException(PackageException.Reason.NOT_A_PACKAGE)
            if (first.name != ArchiveImport.PACKAGE_MANIFEST) throw PackageException(PackageException.Reason.NOT_A_PACKAGE)
            val desc = parse(runCatching { JSONObject(zip.readBytes().toString(Charsets.UTF_8)) }.getOrElse { throw PackageException(PackageException.Reason.NOT_A_PACKAGE, it) })
            val driveC = makeEnvironment(desc)
            val root = driveC.canonicalPath + File.separator
            var icon: ByteArray? = null
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.name == "icon.png") { icon = zip.readBytes(); continue }
                if (!e.name.startsWith(FILES) || e.isUnixSymlink || !zip.canReadEntryData(e)) continue
                val out = ArchiveImport.safeTarget(driveC, root, e.name.removePrefix(FILES)) ?: continue
                if (e.isDirectory) { out.mkdirs(); continue }
                out.parentFile?.mkdirs()
                out.outputStream().use { zip.copyTo(it, 256 * 1024) }
                if (e.time > 0) out.setLastModified(e.time)
                onFile(out.length())
            }
            return desc to icon
        }
    }

    // ------------------------------------------------------------------ library backup

    /** A backup of the library list, every program's settings and the home screen extras. */
    fun backup(programs: List<Program>, library: LibraryPrefs.Snapshot): JSONObject = JSONObject().apply {
        put("kind", "windroid-library")
        put("format", FORMAT)
        put("created", System.currentTimeMillis())
        put("programs", JSONArray(programs.map { it.toJson() }))
        put("library", library.toJson())
    }

    data class RestoreResult(val restored: List<Program>, val notFound: Int, val library: LibraryPrefs.Snapshot)

    /**
     * Applies a backup to the programs on this device: a program is matched by id, else by its
     * Windows path (the same program added again). Its settings and name come from the backup;
     * where it is installed (environment, paths) stays as it is here. Programs that are not on
     * this device are counted in [RestoreResult.notFound].
     */
    fun restore(json: JSONObject, local: List<Program>, current: LibraryPrefs.Snapshot): RestoreResult {
        if (json.optString("kind") != "windroid-library") throw PackageException(PackageException.Reason.NOT_A_PACKAGE)
        if (json.optInt("format") > FORMAT) throw PackageException(PackageException.Reason.NEWER_FORMAT)
        val arr = json.optJSONArray("programs") ?: JSONArray()
        val saved = (0 until arr.length()).mapNotNull { runCatching { Program.fromJson(arr.getJSONObject(it)) }.getOrNull() }
        val lib = json.optJSONObject("library")?.let { LibraryPrefs.Snapshot.fromJson(it) } ?: LibraryPrefs.Snapshot()
        val restored = ArrayList<Program>()
        var entries = current.entries
        val used = HashSet<String>()
        var notFound = 0
        for (b in saved) {
            val match = local.firstOrNull { it.id == b.id && it.id !in used }
                ?: local.firstOrNull { it.id !in used && it.windowsPath.equals(b.windowsPath, ignoreCase = true) }
            if (match == null) { notFound++; continue }
            used += match.id
            restored += withSettings(match, b)
            lib.entries[b.id]?.let { entries = entries + (match.id to it) }
        }
        return RestoreResult(restored, notFound, current.copy(entries = entries, sort = lib.sort, view = lib.view, dismissedHints = current.dismissedHints + lib.dismissedHints))
    }

    /** [local] with the user's settings from [saved]; location and history stay local. */
    fun withSettings(local: Program, saved: Program): Program = local.copy(
        name = saved.name.ifBlank { local.name },
        arguments = saved.arguments, screenSize = saved.screenSize, graphicsMode = saved.graphicsMode,
        hebrewLocale = saved.hebrewLocale, fitWindows = saved.fitWindows, maximizeWindow = saved.maximizeWindow,
        components = saved.components, presets = saved.presets, fileTypes = saved.fileTypes, keyButtons = saved.keyButtons,
        orientation = saved.orientation, gamepadMode = saved.gamepadMode,
    )

    /** True if [bytes] decode as an image (icons in packages from other devices are checked). */
    fun isImage(bytes: ByteArray): Boolean = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) != null }.getOrDefault(false)
}
