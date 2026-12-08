package com.windroid.programs

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** CPU architecture a Windows executable was built for. */
enum class PeArch(val label: String) {
    X86("x86 (32-bit)"),
    X64("x64 (64-bit)"),
    ARM("ARM (32-bit)"),
    ARM64("ARM64"),
    UNKNOWN("unknown")
}

enum class PeKind { EXE, DLL, MSI, DOS16, NE16, NOT_PE }

enum class PeSubsystem { GUI, CONSOLE, NATIVE, EFI, OTHER }

/** Installer engines that are recognisable from the file itself. */
enum class InstallerType { NONE, MSI, NSIS, INNO_SETUP, INSTALLSHIELD, WIX_BURN, SELF_EXTRACTING }

enum class Severity { INFO, WARNING, BLOCKER }

/** One compatibility note shown to the user before a program is added. [code] is stable, for UI strings. */
data class CompatNote(val code: String, val severity: Severity, val detail: String = "")

/** Result of the static analysis of a Windows file; reading it never runs or modifies the file. */
data class PeInfo(
    val kind: PeKind,
    val arch: PeArch = PeArch.UNKNOWN,
    val is64Bit: Boolean = false,
    val subsystem: PeSubsystem = PeSubsystem.OTHER,
    val isDotNet: Boolean = false,
    val imports: List<String> = emptyList(),
    val productName: String? = null,
    val fileDescription: String? = null,
    val companyName: String? = null,
    val fileVersion: String? = null,
    val installer: InstallerType = InstallerType.NONE,
    /** The best program icon as a complete .ico file (decodable by Android's BitmapFactory), or null. */
    val iconIco: ByteArray? = null,
) {
    /** Name to show for the program: version-info product/description, else the file name without extension. */
    fun displayName(fileName: String): String {
        val candidates = listOf(productName, fileDescription)
        val fromVersion = candidates.firstOrNull { !it.isNullOrBlank() && it.length <= 60 }?.trim()
        return fromVersion ?: fileName.substringBeforeLast('.')
    }

    val usesDirect3D: Boolean get() = imports.any { it.startsWith("d3d") || it.startsWith("dxgi") || it == "ddraw.dll" }
    val usesOpenGL: Boolean get() = imports.any { it == "opengl32.dll" }
    val usesVulkan: Boolean get() = imports.any { it == "vulkan-1.dll" }

    /** Honest compatibility assessment, derived only from what the file declares. */
    fun compatibilityNotes(): List<CompatNote> {
        val notes = ArrayList<CompatNote>()
        when (kind) {
            PeKind.NOT_PE -> notes += CompatNote("not_windows_program", Severity.BLOCKER)
            PeKind.DOS16 -> notes += CompatNote("dos_program", Severity.INFO)
            PeKind.NE16 -> notes += CompatNote("win16_program", Severity.BLOCKER)
            PeKind.DLL -> notes += CompatNote("dll_not_runnable", Severity.BLOCKER)
            PeKind.MSI -> notes += CompatNote("msi_installer", Severity.INFO)
            PeKind.EXE -> Unit
        }
        if (kind == PeKind.EXE) {
            when (arch) {
                PeArch.ARM, PeArch.ARM64 -> notes += CompatNote("windows_on_arm_binary", Severity.BLOCKER)
                PeArch.UNKNOWN -> notes += CompatNote("unknown_architecture", Severity.BLOCKER)
                else -> Unit
            }
            if (subsystem == PeSubsystem.NATIVE) notes += CompatNote("driver_or_native", Severity.BLOCKER)
            if (subsystem == PeSubsystem.EFI) notes += CompatNote("efi_binary", Severity.BLOCKER)
            if (subsystem == PeSubsystem.CONSOLE) notes += CompatNote("console_program", Severity.INFO)
            if (isDotNet) notes += CompatNote("dotnet_runtime_missing", Severity.WARNING)
            if (installer != InstallerType.NONE) notes += CompatNote("installer", Severity.INFO, installer.name)
            if (usesVulkan) notes += CompatNote("uses_vulkan", Severity.WARNING)
            if (usesDirect3D) notes += CompatNote("uses_direct3d", Severity.WARNING)
            if (usesOpenGL) notes += CompatNote("uses_opengl", Severity.INFO)
            val drivers = imports.filter { it in KERNEL_LEVEL_IMPORTS }
            if (drivers.isNotEmpty()) notes += CompatNote("kernel_level_access", Severity.WARNING, drivers.joinToString())
        }
        return notes
    }

    val isRunnable: Boolean get() = (kind == PeKind.EXE || kind == PeKind.MSI || kind == PeKind.DOS16) && compatibilityNotes().none { it.severity == Severity.BLOCKER }

    override fun equals(other: Any?) = other is PeInfo && other.toString() == toString() && other.iconIco.contentEquals(iconIco)
    override fun hashCode() = toString().hashCode()

    companion object {
        /** Imports that usually mean anti-cheat/copy-protection drivers or raw hardware access. */
        val KERNEL_LEVEL_IMPORTS = setOf("ntoskrnl.exe", "hal.dll", "fltlib.dll", "wdfldr.sys")
    }
}

/**
 * Static analyser for Windows PE/COFF files (EXE/DLL), MS-DOS/Win16 executables and MSI packages.
 * Pure JVM code (no Android types) so it is covered by unit tests on the build machine.
 * It is defensive by design: every offset is bounds-checked, malformed files yield NOT_PE.
 */
object PeAnalyzer {
    private const val MAX_IMPORTS = 512
    private const val MAX_RESOURCE_ENTRIES = 4096
    internal val MSI_SIGNATURE = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())

    /** Large installers keep headers and resources at the start; the tail is payload, so read at most this much. */
    private const val MAX_READ = 96L * 1024 * 1024

    /** A .COM file (no header) is a DOS program if it fits in one 64 KB segment. */
    fun looksLikeComProgram(info: PeInfo, fileName: String): Boolean = info.kind == PeKind.NOT_PE && fileName.endsWith(".com", true)

    fun analyze(file: File): PeInfo = RandomAccessFile(file, "r").use { raf ->
        if (file.name.endsWith(".com", true) && raf.length() in 1..65280L) {
            val first = raf.read()
            raf.seek(0)
            if (first != 'M'.code) return@use PeInfo(kind = PeKind.DOS16)
        }
        val size = raf.length()
        val data = ByteArray(minOf(size, MAX_READ).toInt())
        raf.readFully(data)
        analyze(data, size)
    }

    fun analyze(data: ByteArray, fileSize: Long = data.size.toLong()): PeInfo = try {
        parse(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN), data, fileSize)
    } catch (e: RuntimeException) {
        // Any malformed structure (bad offsets, sizes, encodings) means "not a usable program".
        PeInfo(kind = PeKind.NOT_PE)
    }

    private class Section(val va: Long, val vsize: Long, val rawPtr: Long, val rawSize: Long)

    private fun parse(buf: ByteBuffer, data: ByteArray, fileSize: Long): PeInfo {
        if (data.size >= 8 && data.copyOfRange(0, 8).contentEquals(MSI_SIGNATURE)) {
            return PeInfo(kind = PeKind.MSI, installer = InstallerType.MSI)
        }
        if (data.size < 64 || buf.getShort(0) != 0x5A4D.toShort()) return PeInfo(kind = PeKind.NOT_PE)
        val lfanew = buf.getInt(0x3C)
        if (lfanew <= 0 || lfanew + 24 > data.size) return PeInfo(kind = PeKind.DOS16)
        val sig = buf.getInt(lfanew)
        if (sig != 0x00004550) {
            val sig16 = buf.getShort(lfanew).toInt() and 0xFFFF
            return PeInfo(kind = if (sig16 == 0x454E || sig16 == 0x454C || sig16 == 0x584C) PeKind.NE16 else PeKind.DOS16)
        }

        val coff = lfanew + 4
        val machine = buf.getShort(coff).toInt() and 0xFFFF
        val numSections = buf.getShort(coff + 2).toInt() and 0xFFFF
        val optSize = buf.getShort(coff + 16).toInt() and 0xFFFF
        val characteristics = buf.getShort(coff + 18).toInt() and 0xFFFF
        val opt = coff + 20
        val magic = buf.getShort(opt).toInt() and 0xFFFF
        val pe32Plus = magic == 0x20B
        if (magic != 0x10B && magic != 0x20B) return PeInfo(kind = PeKind.NOT_PE)

        val arch = when (machine) {
            0x14C -> PeArch.X86
            0x8664 -> PeArch.X64
            0x1C0, 0x1C2, 0x1C4 -> PeArch.ARM
            0xAA64 -> PeArch.ARM64
            else -> PeArch.UNKNOWN
        }
        val subsystemValue = buf.getShort(opt + 68).toInt() and 0xFFFF
        val subsystem = when (subsystemValue) {
            2 -> PeSubsystem.GUI
            3 -> PeSubsystem.CONSOLE
            1 -> PeSubsystem.NATIVE
            10, 11, 12, 13 -> PeSubsystem.EFI
            else -> PeSubsystem.OTHER
        }
        val numDirsOffset = opt + if (pe32Plus) 108 else 92
        val numDirs = buf.getInt(numDirsOffset).coerceIn(0, 16)
        val dirBase = numDirsOffset + 4
        fun dir(index: Int): Pair<Long, Long> =
            if (index < numDirs) (buf.getInt(dirBase + index * 8).toLong() and 0xFFFFFFFFL) to (buf.getInt(dirBase + index * 8 + 4).toLong() and 0xFFFFFFFFL)
            else 0L to 0L

        val sections = ArrayList<Section>()
        val secBase = opt + optSize
        for (i in 0 until minOf(numSections, 96)) {
            val s = secBase + i * 40
            if (s + 40 > data.size) break
            sections += Section(
                va = buf.getInt(s + 12).toLong() and 0xFFFFFFFFL,
                vsize = buf.getInt(s + 8).toLong() and 0xFFFFFFFFL,
                rawSize = buf.getInt(s + 16).toLong() and 0xFFFFFFFFL,
                rawPtr = buf.getInt(s + 20).toLong() and 0xFFFFFFFFL,
            )
        }
        fun rvaToOffset(rva: Long): Int {
            for (s in sections) {
                val span = maxOf(s.vsize, s.rawSize)
                if (rva >= s.va && rva < s.va + span) {
                    val off = rva - s.va + s.rawPtr
                    require(off >= 0 && off < data.size)
                    return off.toInt()
                }
            }
            require(rva < data.size)
            return rva.toInt()
        }

        val isDll = characteristics and 0x2000 != 0
        val clr = dir(14)
        val imports = readImports(buf, data, dir(1).first, pe32Plus, ::rvaToOffset)
        val resources = dir(2).first.takeIf { it != 0L }?.let { ResourceReader(buf, data, it, ::rvaToOffset) }
        val version = resources?.let { runCatching { readVersionStrings(it) }.getOrNull() } ?: emptyMap()
        val icon = resources?.let { runCatching { readIcon(it) }.getOrNull() }
        val overlayStart = sections.maxOfOrNull { it.rawPtr + it.rawSize } ?: 0L

        return PeInfo(
            kind = if (isDll) PeKind.DLL else PeKind.EXE,
            arch = arch,
            is64Bit = pe32Plus,
            subsystem = subsystem,
            isDotNet = clr.first != 0L && clr.second != 0L,
            imports = imports,
            productName = version["ProductName"],
            fileDescription = version["FileDescription"],
            companyName = version["CompanyName"],
            fileVersion = version["FileVersion"] ?: version["ProductVersion"],
            installer = detectInstaller(data, fileSize, overlayStart, version),
            iconIco = icon,
        )
    }

    private fun readImports(buf: ByteBuffer, data: ByteArray, importRva: Long, pe32Plus: Boolean, rvaToOffset: (Long) -> Int): List<String> {
        if (importRva == 0L) return emptyList()
        val result = LinkedHashSet<String>()
        var desc = runCatching { rvaToOffset(importRva) }.getOrNull() ?: return emptyList()
        while (desc + 20 <= data.size && result.size < MAX_IMPORTS) {
            val nameRva = buf.getInt(desc + 12).toLong() and 0xFFFFFFFFL
            val firstThunk = buf.getInt(desc + 16)
            if (nameRva == 0L && firstThunk == 0) break
            runCatching { readCString(data, rvaToOffset(nameRva)) }.getOrNull()?.let { if (it.isNotEmpty()) result += it.lowercase() }
            desc += 20
        }
        return result.toList()
    }

    private fun readCString(data: ByteArray, offset: Int, max: Int = 256): String {
        val sb = StringBuilder()
        var i = offset
        while (i < data.size && i < offset + max) {
            val b = data[i].toInt() and 0xFF
            if (b == 0) break
            sb.append(b.toChar())
            i++
        }
        return sb.toString()
    }

    // ------------------------------------------------------------------ resources

    private class ResourceReader(val buf: ByteBuffer, val data: ByteArray, val baseRva: Long, val rvaToOffset: (Long) -> Int) {
        val base = rvaToOffset(baseRva)
        private var budget = MAX_RESOURCE_ENTRIES

        class Entry(val id: Int?, val name: String?, val offset: Int, val isDir: Boolean)

        fun entries(dirOffset: Int): List<Entry> {
            val named = buf.getShort(dirOffset + 12).toInt() and 0xFFFF
            val ids = buf.getShort(dirOffset + 14).toInt() and 0xFFFF
            val list = ArrayList<Entry>()
            for (i in 0 until named + ids) {
                if (--budget < 0) break
                val e = dirOffset + 16 + i * 8
                val nameField = buf.getInt(e)
                val offField = buf.getInt(e + 4)
                val isNamed = nameField and 0x80000000.toInt() != 0
                val name = if (isNamed) readName(base + (nameField and 0x7FFFFFFF)) else null
                list += Entry(if (isNamed) null else nameField and 0xFFFF, name, base + (offField and 0x7FFFFFFF), offField and 0x80000000.toInt() != 0)
            }
            return list
        }

        private fun readName(offset: Int): String {
            val len = buf.getShort(offset).toInt() and 0xFFFF
            val chars = CharArray(len) { buf.getChar(offset + 2 + it * 2) }
            return String(chars)
        }

        /** Data bytes of a leaf (IMAGE_RESOURCE_DATA_ENTRY). */
        fun leafData(leafOffset: Int): ByteArray {
            val rva = buf.getInt(leafOffset).toLong() and 0xFFFFFFFFL
            val size = buf.getInt(leafOffset + 4)
            require(size in 0..(32 * 1024 * 1024))
            val off = rvaToOffset(rva)
            require(off + size <= data.size)
            return data.copyOfRange(off, off + size)
        }

        /** First language's data for type/name. */
        fun find(type: Int, name: Int? = null): ByteArray? = findAll(type).firstOrNull { name == null || it.first == name }?.second

        /** All (id, data) for a type, first language of each. */
        fun findAll(type: Int): List<Pair<Int?, ByteArray>> {
            val typeDir = entries(base).firstOrNull { it.id == type && it.isDir } ?: return emptyList()
            return entries(typeDir.offset).filter { it.isDir }.mapNotNull { nameEntry ->
                val lang = entries(nameEntry.offset).firstOrNull { !it.isDir } ?: return@mapNotNull null
                nameEntry.id to leafData(lang.offset)
            }
        }

        fun findByName(type: Int, id: Int?, name: String?): ByteArray? {
            val typeDir = entries(base).firstOrNull { it.id == type && it.isDir } ?: return null
            val nameEntry = entries(typeDir.offset).firstOrNull { it.isDir && (it.id == id && id != null || name != null && it.name == name) } ?: return null
            val lang = entries(nameEntry.offset).firstOrNull { !it.isDir } ?: return null
            return leafData(lang.offset)
        }
    }

    private const val RT_ICON = 3
    private const val RT_GROUP_ICON = 14
    private const val RT_VERSION = 16

    /** Builds a standalone .ico from the first RT_GROUP_ICON, keeping its best (largest, deepest) image. */
    private fun readIcon(res: ResourceReader): ByteArray? {
        val typeDirs = res.entries(res.base).firstOrNull { it.id == RT_GROUP_ICON && it.isDir } ?: return null
        val group = res.entries(typeDirs.offset).firstOrNull { it.isDir } ?: return null
        val groupLang = res.entries(group.offset).firstOrNull { !it.isDir } ?: return null
        val grp = ByteBuffer.wrap(res.leafData(groupLang.offset)).order(ByteOrder.LITTLE_ENDIAN)
        val count = grp.getShort(4).toInt() and 0xFFFF
        data class Img(val w: Int, val h: Int, val colors: Int, val planes: Int, val bits: Int, val id: Int)
        val images = (0 until count).mapNotNull { i ->
            val o = 6 + i * 14
            if (o + 14 > grp.limit()) return@mapNotNull null
            Img(
                w = (grp.get(o).toInt() and 0xFF).let { if (it == 0) 256 else it },
                h = (grp.get(o + 1).toInt() and 0xFF).let { if (it == 0) 256 else it },
                colors = grp.get(o + 2).toInt() and 0xFF,
                planes = grp.getShort(o + 4).toInt() and 0xFFFF,
                bits = grp.getShort(o + 6).toInt() and 0xFFFF,
                id = grp.getShort(o + 12).toInt() and 0xFFFF,
            )
        }
        val best = images.maxWithOrNull(compareBy<Img>({ it.w * it.h }, { it.bits })) ?: return null
        val image = res.findByName(RT_ICON, best.id, null) ?: return null
        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
        header.putShort(0).putShort(1).putShort(1)
        header.put((if (best.w >= 256) 0 else best.w).toByte()).put((if (best.h >= 256) 0 else best.h).toByte())
        header.put(best.colors.toByte()).put(0).putShort(best.planes.toShort()).putShort(best.bits.toShort())
        header.putInt(image.size).putInt(22)
        out.write(header.array())
        out.write(image)
        return out.toByteArray()
    }

    /** Reads StringFileInfo values (first string table) from VS_VERSIONINFO. */
    private fun readVersionStrings(res: ResourceReader): Map<String, String> {
        val raw = res.find(RT_VERSION) ?: return emptyMap()
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val result = LinkedHashMap<String, String>()

        fun align(x: Int) = (x + 3) and 3.inv()
        fun key(at: Int): Pair<String, Int> {
            val sb = StringBuilder()
            var i = at
            while (i + 1 < raw.size) {
                val c = b.getChar(i); i += 2
                if (c == '\u0000') break
                sb.append(c)
            }
            return sb.toString() to i
        }

        // Generic walk of the block tree: length, valueLength, type, key, padding, value, children.
        fun walk(start: Int, end: Int, depth: Int, inStringTable: Boolean) {
            var p = start
            while (p + 6 <= end && depth < 6) {
                val len = b.getShort(p).toInt() and 0xFFFF
                if (len == 0) break
                val valueLen = b.getShort(p + 2).toInt() and 0xFFFF
                val type = b.getShort(p + 4).toInt() and 0xFFFF
                val blockEnd = minOf(p + len, end)
                val (name, afterKey) = key(p + 6)
                val valueStart = align(afterKey)
                if (inStringTable && depth >= 3) {
                    // String: value is valueLen WORDs of UTF-16 (type 1).
                    val chars = if (type == 1) valueLen else valueLen / 2
                    val sb = StringBuilder()
                    for (i in 0 until chars) {
                        val o = valueStart + i * 2
                        if (o + 1 >= blockEnd) break
                        val c = b.getChar(o)
                        if (c == '\u0000') break
                        sb.append(c)
                    }
                    if (name.isNotEmpty() && !result.containsKey(name)) result[name] = sb.toString().trim()
                } else {
                    val valueBytes = if (type == 1) valueLen * 2 else valueLen
                    val childStart = align(valueStart + valueBytes)
                    val nextIsStrings = inStringTable || name == "StringFileInfo"
                    if (depth == 0 || name == "StringFileInfo" || inStringTable) walk(childStart, blockEnd, depth + 1, nextIsStrings)
                }
                p = align(p + len)
            }
        }
        walk(0, raw.size, 0, false)
        return result.filterValues { it.isNotEmpty() }
    }

    // ------------------------------------------------------------------ installers

    private fun detectInstaller(data: ByteArray, fileSize: Long, overlayStart: Long, version: Map<String, String>): InstallerType {
        fun contains(needle: String, from: Int = 0, to: Int = data.size): Boolean = indexOf(data, needle.toByteArray(Charsets.ISO_8859_1), from, to) >= 0
        val desc = (version["FileDescription"].orEmpty() + " " + version["Comments"].orEmpty()).lowercase()
        if (desc.contains("inno setup") || contains("Inno Setup Setup Data")) return InstallerType.INNO_SETUP
        if (contains("Nullsoft Install System") || contains("NullsoftInst")) return InstallerType.NSIS
        if (contains("InstallShield")) return InstallerType.INSTALLSHIELD
        if (contains(".wixburn")) return InstallerType.WIX_BURN
        if (desc.contains("setup") || desc.contains("installer")) return InstallerType.SELF_EXTRACTING
        val overlay = fileSize - overlayStart
        if (overlayStart in 1 until fileSize && overlay > 1024 * 1024 && overlay > fileSize / 2) return InstallerType.SELF_EXTRACTING
        return InstallerType.NONE
    }

    private fun indexOf(data: ByteArray, needle: ByteArray, from: Int, to: Int): Int {
        if (needle.isEmpty()) return -1
        val first = needle[0]
        val last = to - needle.size
        var i = from
        outer@ while (i <= last) {
            if (data[i] != first) { i++; continue }
            for (j in 1 until needle.size) if (data[i + j] != needle[j]) { i++; continue@outer }
            return i
        }
        return -1
    }
}
