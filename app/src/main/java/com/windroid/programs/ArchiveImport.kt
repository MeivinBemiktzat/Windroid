package com.windroid.programs

import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.UnsupportedZipFeatureException
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Extracts program archives (ZIP, 7z, TAR, TAR.GZ/TGZ, TAR.XZ, TAR.BZ2) into a folder, safely:
 * entries that would escape the folder ("zip slip") and links are skipped, the free space is
 * checked as it goes, and errors are reported as a [Reason] the UI explains in words.
 */
object ArchiveImport {
    enum class Format { ZIP, SEVEN_Z, TAR, TAR_GZ, TAR_XZ, TAR_BZ2, RAR, UNKNOWN }

    enum class Reason { UNSUPPORTED, RAR, CORRUPT, ENCRYPTED, NO_SPACE, EMPTY }

    class ArchiveException(val reason: Reason, cause: Throwable? = null) : IOException(reason.name, cause)

    /** Bytes needed to tell the format (tar's "ustar" mark is at offset 257). */
    const val HEADER_SIZE = 512

    /** Space always left free on the device while extracting. */
    private const val SPARE_BYTES = 64L * 1024 * 1024

    /** File name of the description inside a Windroid program package (ProgramPackage). */
    const val PACKAGE_MANIFEST = "windroid-package.json"

    private val ARCHIVE_NAME = Regex("(?i).*\\.(zip|7z|tar|tgz|tar\\.gz|txz|tar\\.xz|tbz2?|tar\\.bz2|windroid)$")

    fun looksLikeArchiveName(name: String) = ARCHIVE_NAME.matches(name.trim())

    /** Detects the format from the first bytes, falling back to the file name. */
    fun detect(header: ByteArray, name: String? = null): Format {
        fun at(i: Int, vararg b: Int) = header.size >= i + b.size && b.indices.all { header[i + it] == b[it].toByte() }
        return when {
            at(0, 0x50, 0x4B, 0x03, 0x04) || at(0, 0x50, 0x4B, 0x05, 0x06) || at(0, 0x50, 0x4B, 0x07, 0x08) -> Format.ZIP
            at(0, 0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> Format.SEVEN_Z
            at(0, 0x1F, 0x8B) -> Format.TAR_GZ
            at(0, 0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00) -> Format.TAR_XZ
            at(0, 0x42, 0x5A, 0x68) -> Format.TAR_BZ2
            at(0, 0x52, 0x61, 0x72, 0x21) -> Format.RAR
            at(257, 0x75, 0x73, 0x74, 0x61, 0x72) -> Format.TAR
            else -> byName(name)
        }
    }

    fun byName(name: String?): Format {
        val n = name?.lowercase()?.trim() ?: return Format.UNKNOWN
        return when {
            n.endsWith(".zip") || n.endsWith(".windroid") -> Format.ZIP
            n.endsWith(".7z") -> Format.SEVEN_Z
            n.endsWith(".tar.gz") || n.endsWith(".tgz") -> Format.TAR_GZ
            n.endsWith(".tar.xz") || n.endsWith(".txz") -> Format.TAR_XZ
            n.endsWith(".tar.bz2") || n.endsWith(".tbz2") || n.endsWith(".tbz") -> Format.TAR_BZ2
            n.endsWith(".tar") -> Format.TAR
            n.endsWith(".rar") -> Format.RAR
            else -> Format.UNKNOWN
        }
    }

    /** True if a ZIP header starts with the Windroid package description (ProgramPackage writes it first). */
    fun isPackageHeader(header: ByteArray): Boolean {
        if (detect(header) != Format.ZIP || header.size < 30) return false
        val nameLen = (header[26].toInt() and 0xFF) or ((header[27].toInt() and 0xFF) shl 8)
        if (header.size < 30 + nameLen) return false
        return String(header, 30, nameLen, Charsets.UTF_8) == PACKAGE_MANIFEST
    }

    /** Reads up to [HEADER_SIZE] bytes. */
    fun readHeader(input: InputStream): ByteArray {
        val buf = ByteArray(HEADER_SIZE)
        var n = 0
        while (n < buf.size) {
            val r = input.read(buf, n, buf.size - n)
            if (r < 0) break
            n += r
        }
        return buf.copyOf(n)
    }

    /**
     * Extracts an archive into [dest]. [open] opens the archive afresh (it may be called more than
     * once: 7z needs a real file, copied into [scratchDir]). [totalBytes] is the archive's size if
     * known (for progress 0..100). Returns the number of files written.
     */
    fun extract(
        open: () -> InputStream,
        name: String?,
        totalBytes: Long,
        dest: File,
        scratchDir: File,
        onProgress: (Int) -> Unit = {},
    ): Int {
        val header = open().use { readHeader(it) }
        val format = detect(header, name)
        dest.mkdirs()
        val count = try {
            when (format) {
                Format.ZIP -> try {
                    streamed(open, totalBytes, onProgress) { ZipArchiveInputStream(it, "UTF8", true, true) }.let { extractStream(it.first, dest, it.second) }
                } catch (e: UnsupportedZipFeatureException) {
                    if (e.feature == UnsupportedZipFeatureException.Feature.ENCRYPTION) throw ArchiveException(Reason.ENCRYPTED, e)
                    // Some ZIP files can only be read through their central directory.
                    dest.deleteRecursively(); dest.mkdirs()
                    withCopy(open, totalBytes, scratchDir, onProgress) { extractZipFile(it, dest) }
                }
                Format.TAR -> streamed(open, totalBytes, onProgress) { TarArchiveInputStream(it) }.let { extractStream(it.first, dest, it.second) }
                Format.TAR_GZ -> streamed(open, totalBytes, onProgress) { TarArchiveInputStream(GzipCompressorInputStream(it, true)) }.let { extractStream(it.first, dest, it.second) }
                Format.TAR_XZ -> streamed(open, totalBytes, onProgress) { TarArchiveInputStream(XZCompressorInputStream(it)) }.let { extractStream(it.first, dest, it.second) }
                Format.TAR_BZ2 -> streamed(open, totalBytes, onProgress) { TarArchiveInputStream(BZip2CompressorInputStream(it)) }.let { extractStream(it.first, dest, it.second) }
                Format.SEVEN_Z -> withCopy(open, totalBytes, scratchDir, { onProgress(it / 3) }) { extractSevenZ(it, dest) { p -> onProgress(33 + p * 67 / 100) } }
                Format.RAR -> throw ArchiveException(Reason.RAR)
                Format.UNKNOWN -> throw ArchiveException(Reason.UNSUPPORTED)
            }
        } catch (e: ArchiveException) {
            throw e
        } catch (e: org.apache.commons.compress.PasswordRequiredException) {
            throw ArchiveException(Reason.ENCRYPTED, e)
        } catch (e: IOException) {
            if (e.message?.contains("ENOSPC") == true || e.message?.contains("No space", true) == true) throw ArchiveException(Reason.NO_SPACE, e)
            throw ArchiveException(Reason.CORRUPT, e)
        } catch (e: RuntimeException) {
            throw ArchiveException(Reason.CORRUPT, e)
        }
        if (count == 0) throw ArchiveException(Reason.EMPTY)
        onProgress(100)
        return count
    }

    private class Counting(input: InputStream, private val total: Long, private val onProgress: (Int) -> Unit) : FilterInputStream(input) {
        var read = 0L
        private var last = -1
        private fun step(n: Long) {
            if (n <= 0) return
            read += n
            if (total > 0) {
                val p = (read * 99 / total).toInt().coerceIn(0, 99)
                if (p != last) { last = p; onProgress(p) }
            }
        }
        override fun read(): Int = super.read().also { if (it >= 0) step(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { step(it.toLong()) }
    }

    private fun <T : ArchiveInputStream<*>> streamed(open: () -> InputStream, total: Long, onProgress: (Int) -> Unit, wrap: (InputStream) -> T): Pair<T, () -> Unit> {
        val raw = open()
        val s = wrap(Counting(raw.buffered(256 * 1024), total, onProgress))
        return s to { s.close() }
    }

    private fun extractStream(input: ArchiveInputStream<*>, dest: File, close: () -> Unit): Int {
        @Suppress("UNCHECKED_CAST")
        val archive = input as ArchiveInputStream<ArchiveEntry>
        try {
            var files = 0
            val root = dest.canonicalPath + File.separator
            while (true) {
                val entry: ArchiveEntry = archive.nextEntry ?: break
                if (entry is TarArchiveEntry && (entry.isSymbolicLink || entry.isLink || !(entry.isFile || entry.isDirectory))) continue
                if (entry is ZipArchiveEntry && entry.isUnixSymlink) continue
                if (!archive.canReadEntryData(entry)) {
                    if (entry is ZipArchiveEntry && entry.generalPurposeBit.usesEncryption()) throw ArchiveException(Reason.ENCRYPTED)
                    continue
                }
                val out = safeTarget(dest, root, entry.name) ?: continue
                if (entry.isDirectory) { out.mkdirs(); continue }
                ensureSpace(dest, entry.size)
                out.parentFile?.mkdirs()
                out.outputStream().use { archive.copyTo(it, 256 * 1024) }
                files++
            }
            return files
        } finally {
            close()
        }
    }

    private fun <R> withCopy(open: () -> InputStream, total: Long, scratchDir: File, onProgress: (Int) -> Unit, use: (File) -> R): R {
        scratchDir.mkdirs()
        val tmp = File.createTempFile("archive", ".bin", scratchDir)
        try {
            open().use { input -> Counting(input, total, onProgress).use { c -> tmp.outputStream().use { c.copyTo(it, 256 * 1024) } } }
            return use(tmp)
        } finally {
            tmp.delete()
        }
    }

    private fun extractZipFile(file: File, dest: File): Int {
        var files = 0
        val root = dest.canonicalPath + File.separator
        ZipFile.builder().setFile(file).get().use { zip ->
            for (entry in zip.entries) {
                if (entry.isUnixSymlink) continue
                if (!zip.canReadEntryData(entry)) {
                    if (entry.generalPurposeBit.usesEncryption()) throw ArchiveException(Reason.ENCRYPTED)
                    continue
                }
                val out = safeTarget(dest, root, entry.name) ?: continue
                if (entry.isDirectory) { out.mkdirs(); continue }
                ensureSpace(dest, entry.size)
                out.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it, 256 * 1024) } }
                files++
            }
        }
        return files
    }

    private fun extractSevenZ(file: File, dest: File, onProgress: (Int) -> Unit): Int {
        var files = 0
        val root = dest.canonicalPath + File.separator
        SevenZFile.builder().setFile(file).get().use { sz ->
            val total = sz.entries.sumOf { if (it.hasStream()) it.size else 0L }.coerceAtLeast(1)
            var done = 0L
            while (true) {
                val entry = sz.nextEntry ?: break
                if (entry.isAntiItem) continue
                val out = safeTarget(dest, root, entry.name) ?: continue
                if (entry.isDirectory) { out.mkdirs(); continue }
                ensureSpace(dest, entry.size)
                out.parentFile?.mkdirs()
                out.outputStream().use { o ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = sz.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                    }
                }
                onProgress((done * 99 / total).toInt().coerceIn(0, 99))
                files++
            }
        }
        return files
    }

    /** The file an entry is written to, or null if its name is unsafe (absolute, "..", empty). */
    internal fun safeTarget(dest: File, root: String, entryName: String): File? {
        val clean = entryName.replace('\\', '/').trimStart('/')
        if (clean.isEmpty() || clean.split('/').any { it == ".." }) return null
        val parts = clean.split('/').filter { it.isNotEmpty() && it != "." }.map { sanitizePart(it) }
        if (parts.isEmpty()) return null
        val out = File(dest, parts.joinToString(File.separator))
        return out.takeIf { it.canonicalPath.startsWith(root) }
    }

    /** Characters Windows does not allow in names (they would confuse Wine) become '_'. */
    private fun sanitizePart(part: String) = part.replace(Regex("[:*?\"<>|\\u0000-\\u001f]"), "_")

    private fun ensureSpace(dest: File, needed: Long) {
        val free = generateSequence(dest) { it.parentFile }.firstOrNull { it.exists() }?.usableSpace ?: return
        if (free > 0 && needed > 0 && free - needed < SPARE_BYTES) throw ArchiveException(Reason.NO_SPACE)
    }
}
