package com.windroid.programs

import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveImportTest {
    private val tmp = Files.createTempDirectory("archive").toFile()
    @After fun cleanup() { tmp.deleteRecursively() }

    private val files = mapOf("Game/game.exe" to "MZ-program", "Game/data/level1.dat" to "x".repeat(5000), "Game/readme.txt" to "שלום")

    private fun zipBytes(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> entries.forEach { (n, v) -> z.putNextEntry(ZipEntry(n)); z.write(v.toByteArray()); z.closeEntry() } }
        return out.toByteArray()
    }

    private fun tar(out: OutputStream, entries: Map<String, String>) {
        TarArchiveOutputStream(out).use { t ->
            t.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            entries.forEach { (n, v) ->
                val bytes = v.toByteArray()
                t.putArchiveEntry(TarArchiveEntry(n).apply { size = bytes.size.toLong() })
                t.write(bytes)
                t.closeArchiveEntry()
            }
        }
    }

    private fun extract(bytes: ByteArray, name: String?): File {
        val dest = File(tmp, "out-" + System.nanoTime())
        val progress = ArrayList<Int>()
        ArchiveImport.extract({ ByteArrayInputStream(bytes) }, name, bytes.size.toLong(), dest, File(tmp, "scratch")) { progress += it }
        assertEquals(100, progress.last())
        return dest
    }

    private fun assertExtracted(dest: File) {
        files.forEach { (n, v) -> assertEquals(n, v, File(dest, n).readText()) }
    }

    @Test fun zip() = assertExtracted(extract(zipBytes(files), "game.zip"))

    @Test fun tarGzAndTarXzAndPlainTar() {
        val gz = ByteArrayOutputStream().also { tar(GzipCompressorOutputStream(it), files) }.toByteArray()
        assertEquals(ArchiveImport.Format.TAR_GZ, ArchiveImport.detect(gz))
        assertExtracted(extract(gz, "game.tgz"))
        val xz = ByteArrayOutputStream().also { tar(XZCompressorOutputStream(it), files) }.toByteArray()
        assertEquals(ArchiveImport.Format.TAR_XZ, ArchiveImport.detect(xz))
        assertExtracted(extract(xz, null))
        val plain = ByteArrayOutputStream().also { tar(it, files) }.toByteArray()
        assertEquals(ArchiveImport.Format.TAR, ArchiveImport.detect(plain))
        assertExtracted(extract(plain, null))
    }

    @Test fun sevenZip() {
        val f = File(tmp, "game.7z")
        SevenZOutputFile(f).use { sz ->
            files.forEach { (n, v) ->
                val e = sz.createArchiveEntry(File(tmp, "x"), n)
                sz.putArchiveEntry(e); sz.write(v.toByteArray()); sz.closeArchiveEntry()
            }
        }
        val bytes = f.readBytes()
        assertEquals(ArchiveImport.Format.SEVEN_Z, ArchiveImport.detect(bytes))
        assertExtracted(extract(bytes, "game.7z"))
        assertTrue("scratch copy removed", File(tmp, "scratch").listFiles()!!.isEmpty())
    }

    @Test fun skipsEntriesThatEscapeTheFolder() {
        val dest = extract(zipBytes(mapOf("../evil.exe" to "x", "/abs.exe" to "y", "ok/a.exe" to "z", "a/../../b.exe" to "w")), "x.zip")
        assertFalse(File(tmp, "evil.exe").exists())
        assertFalse(File(dest.parentFile, "b.exe").exists())
        assertTrue(File(dest, "abs.exe").isFile)
        assertTrue(File(dest, "ok/a.exe").isFile)
    }

    @Test fun reportsProblemsAsReasons() {
        fun reason(bytes: ByteArray, name: String?): ArchiveImport.Reason {
            try { extract(bytes, name); fail("no error") } catch (e: ArchiveImport.ArchiveException) { return e.reason }
            error("unreachable")
        }
        assertEquals(ArchiveImport.Reason.RAR, reason("Rar!\u001a\u0007\u0000xxxx".toByteArray(), "a.rar"))
        assertEquals(ArchiveImport.Reason.UNSUPPORTED, reason("hello world".toByteArray(), "a.bin"))
        assertEquals(ArchiveImport.Reason.EMPTY, reason(zipBytes(emptyMap()), "a.zip"))
        val truncated = ByteArrayOutputStream().also { tar(GzipCompressorOutputStream(it), files) }.toByteArray().let { it.copyOf(it.size / 2) }
        assertEquals(ArchiveImport.Reason.CORRUPT, reason(truncated, "a.tar.gz"))
    }

    @Test fun detectsByName() {
        assertEquals(ArchiveImport.Format.TAR_BZ2, ArchiveImport.byName("x.tar.bz2"))
        assertEquals(ArchiveImport.Format.ZIP, ArchiveImport.byName("Game.WINDROID"))
        assertEquals(ArchiveImport.Format.UNKNOWN, ArchiveImport.byName("setup.exe"))
        assertTrue(ArchiveImport.looksLikeArchiveName("a.tar.gz"))
        assertFalse(ArchiveImport.looksLikeArchiveName("a.exe"))
    }

    @Test fun unwrapsASingleTopFolder() {
        val dest = extract(zipBytes(files), "game.zip")
        assertEquals("Game", com.windroid.ui.PendingAdd.unwrap(dest).name)
    }

    // ---------------------------------------------------------------- packages

    private fun program(driveC: File, rel: String) = Program(
        id = "0123456789ab", name = "My Game", windowsPath = "C:\\" + rel.replace('/', '\\'), unixPath = File(driveC, rel).path,
        originalName = "game.exe", arch = PeArch.X86, isDotNet = false, isConsole = false, containerId = 3, addedAt = 1,
        launchCount = 7, arguments = "-windowed", keyButtons = listOf("Ctrl+S"),
    )

    @Test fun packageRoundTrip() {
        val driveC = File(tmp, "envA/drive_c")
        files.forEach { (n, v) -> File(driveC, "Programs/$n").apply { parentFile!!.mkdirs(); writeText(v) } }
        File(driveC, "users/xuser/Documents/private.txt").apply { parentFile!!.mkdirs(); writeText("secret") }
        val prog = program(driveC, "Programs/Game/game.exe")
        assertEquals("Programs/Game", ProgramPackage.programFolder(driveC, File(prog.unixPath)))

        val out = ByteArrayOutputStream()
        val count = ProgramPackage.export(prog, LibraryPrefs.Entry(favorite = true, note = "n"), driveC, null, out)
        assertEquals(3, count)
        val bytes = out.toByteArray()
        assertTrue(ArchiveImport.isPackageHeader(bytes.copyOf(512)))

        val target = File(tmp, "envB/drive_c")
        val (desc, icon) = ProgramPackage.read(ByteArrayInputStream(bytes), { target })
        assertEquals("My Game", desc.program.name)
        assertEquals("-windowed", desc.program.arguments)
        assertEquals("n", desc.entry.note)
        assertFalse("favorite is personal", desc.entry.favorite)
        assertEquals(null, icon)
        files.forEach { (n, v) -> assertEquals(v, File(target, "Programs/$n").readText()) }
        assertFalse("documents are not exported", File(target, "users").exists())
    }

    @Test fun programInSystemFolderExportsOnlyItsFile() {
        val driveC = File(tmp, "env/drive_c")
        File(driveC, "windows/notepad.exe").apply { parentFile!!.mkdirs(); writeText("MZ") }
        assertEquals(null, ProgramPackage.programFolder(driveC, File(driveC, "windows/notepad.exe")))
        assertEquals(null, ProgramPackage.programFolder(driveC, File(driveC, "Program Files/app.exe")))
        assertEquals("Program Files/Vendor/App", ProgramPackage.programFolder(driveC, File(driveC, "Program Files/Vendor/App/app.exe")))
    }

    @Test fun notAPackage() {
        try {
            ProgramPackage.read(ByteArrayInputStream(zipBytes(files)), { tmp })
            fail("no error")
        } catch (e: ProgramPackage.PackageException) {
            assertEquals(ProgramPackage.PackageException.Reason.NOT_A_PACKAGE, e.reason)
        }
    }

    @Test fun backupRestoreMatchesByIdOrPath() {
        val driveC = File(tmp, "c")
        val saved = program(driveC, "Programs/Game/game.exe").copy(name = "Renamed", arguments = "-fast")
        val other = saved.copy(id = "0123456789ac", windowsPath = "C:\\Programs\\Gone\\gone.exe")
        val lib = LibraryPrefs.Snapshot(entries = mapOf(saved.id to LibraryPrefs.Entry(favorite = true)), sort = Library.SortOrder.MOST_USED)
        val json = JSONObject(ProgramPackage.backup(listOf(saved, other), lib).toString())

        // Same program added again on a new device: another id and environment, same Windows path.
        val local = saved.copy(id = "fedcba987654", name = "game", arguments = "", containerId = 9, unixPath = "/new/path", launchCount = 2)
        val r = ProgramPackage.restore(json, listOf(local), LibraryPrefs.Snapshot())
        assertEquals(1, r.restored.size)
        assertEquals(1, r.notFound)
        val restored = r.restored[0]
        assertEquals("Renamed", restored.name)
        assertEquals("-fast", restored.arguments)
        assertEquals(9, restored.containerId)
        assertEquals("/new/path", restored.unixPath)
        assertEquals(2, restored.launchCount)
        assertTrue(r.library.entry(local.id).favorite)
        assertEquals(Library.SortOrder.MOST_USED, r.library.sort)
    }

    // ---------------------------------------------------------------- storage

    @Test fun storageCleanerOnlyTouchesTempAndFinishedInstallers() {
        val env = File(tmp, "env")
        val driveC = File(env, ".wine/drive_c")
        val temp1 = File(driveC, "windows/temp/a.tmp").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(1000)) }
        val temp2 = File(driveC, "users/xuser/AppData/Local/Temp/sub/b.tmp").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(500)) }
        val doc = File(driveC, "users/xuser/Documents/keep.doc").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(300)) }
        val installer = File(driveC, "Programs/Setup/setup.exe").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(2000)) }
        val installed = File(driveC, "Program Files/App/app.exe").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(100)) }
        val prog = program(driveC, "Program Files/App/app.exe").copy(originalName = "setup.exe", unixPath = installed.path)

        val usage = StorageCleaner.usage(env, listOf(prog))
        assertEquals(3900, usage.total)
        assertEquals(3500, usage.cleanable)
        // While setup is not finished, the installer is kept.
        assertEquals(1500, StorageCleaner.usage(env, listOf(prog.copy(setupPending = true))).cleanable)

        assertEquals(3500, StorageCleaner.clean(usage.items))
        assertFalse(temp1.exists()); assertFalse(temp2.exists()); assertFalse(installer.exists())
        assertTrue(doc.exists()); assertTrue(installed.exists())
        assertTrue("temp folders themselves stay", File(driveC, "windows/temp").isDirectory)
    }
}
