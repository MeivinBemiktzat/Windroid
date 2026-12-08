package com.windroid.programs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class InstalledProgramsTest {
    @get:Rule val tmp = TemporaryFolder()

    /** A minimal MS-SHLLINK file: header + LinkInfo with a local base path (ANSI and optionally Unicode). */
    private fun lnk(target: String, unicode: Boolean): ByteArray {
        val ansi = target.toByteArray(Charsets.ISO_8859_1) + 0
        val uni = (target + "\u0000").toByteArray(Charsets.UTF_16LE)
        val headerSize = if (unicode) 0x24 else 0x1C
        val pathOff = headerSize
        val uOff = pathOff + ansi.size
        val infoSize = uOff + (if (unicode) uni.size else 0)
        val b = ByteBuffer.allocate(0x4C + infoSize).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0, 0x4C); b.putInt(0x14, 0x2)                       // HasLinkInfo, no IDList
        val p = 0x4C
        b.putInt(p, infoSize); b.putInt(p + 4, headerSize); b.putInt(p + 8, 0x1)
        b.putInt(p + 0x10, pathOff)
        if (unicode) b.putInt(p + 0x1C, uOff)
        b.position(p + pathOff); b.put(ansi)
        if (unicode) { b.position(p + uOff); b.put(uni) }
        return b.array()
    }

    @Test fun parsesShortcutTargets() {
        assertEquals("C:\\Program Files\\Agron\\agron.exe", InstalledPrograms.lnkTarget(lnk("C:\\Program Files\\Agron\\agron.exe", false)))
        assertEquals("C:\\Program Files\\Agron\\agron.exe", InstalledPrograms.lnkTarget(lnk("C:\\Program Files\\Agron\\agron.exe", true)))
        assertNull(InstalledPrograms.lnkTarget(ByteArray(10)))
    }

    @Test fun findsInstalledProgramShortcutFirstAndSkipsUninstaller() {
        val c = tmp.newFolder("drive_c")
        val dir = File(c, "Program Files/Agron").apply { mkdirs() }
        File(dir, "agron.exe").writeBytes(ByteArray(1000))
        File(dir, "unins000.exe").writeBytes(ByteArray(5000))
        File(dir, "helper.exe").writeBytes(ByteArray(3000))
        val installer = File(c, "Programs/Agron Setup/AgronSetup.exe").apply { parentFile.mkdirs(); writeBytes(ByteArray(9000)) }
        val menu = File(c, "ProgramData/Microsoft/Windows/Start Menu/Programs/Agron").apply { mkdirs() }
        File(menu, "אגרון.lnk").writeBytes(lnk("C:\\Program Files\\Agron\\AGRON.EXE", true))
        File(menu, "Uninstall.lnk").writeBytes(lnk("C:\\Program Files\\Agron\\unins000.exe", false))

        val found = InstalledPrograms.find(c, installer)
        assertEquals("אגרון", found[0].label)
        assertTrue(found[0].fromShortcut)
        assertEquals(File(dir, "agron.exe").canonicalPath, found[0].file.canonicalPath)
        assertTrue(found.none { it.file.name.startsWith("unins") })
        assertTrue(found.none { it.file.name == "AgronSetup.exe" })
        assertTrue(found.any { it.file.name == "helper.exe" && !it.fromShortcut })
        assertEquals(2, found.size)
    }
}
