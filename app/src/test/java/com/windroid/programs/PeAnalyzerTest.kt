package com.windroid.programs

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Runs the analyser on the real test programs built by tests/exe/build.sh (mingw-w64).
 * Tests that need them are skipped when they were not built.
 */
class PeAnalyzerTest {
    private fun testExe(arch: String, name: String): File {
        val candidates = listOf(File("../tests/exe/out/$arch/$name"), File("tests/exe/out/$arch/$name"))
        val file = candidates.firstOrNull { it.isFile }
        assumeTrue("test programs not built (tests/exe/build.sh)", file != null)
        return file!!
    }

    @Test fun x64GuiProgram() {
        val info = PeAnalyzer.analyze(testExe("x64", "wdgui.exe"))
        assertEquals(PeKind.EXE, info.kind)
        assertEquals(PeArch.X64, info.arch)
        assertTrue(info.is64Bit)
        assertEquals(PeSubsystem.GUI, info.subsystem)
        assertFalse(info.isDotNet)
        assertTrue(info.imports.contains("user32.dll"))
        assertTrue(info.imports.contains("gdi32.dll"))
        assertEquals("Windroid GUI Test", info.productName)
        assertEquals("Windroid Project", info.companyName)
        assertEquals("1.2.3.4", info.fileVersion)
        assertEquals("Windroid GUI Test", info.displayName("wdgui.exe"))
        val ico = info.iconIco
        assertNotNull(ico)
        // ICONDIR header: reserved 0, type 1, count 1; the best image is the 64x64 one.
        assertArrayEquals(byteArrayOf(0, 0, 1, 0, 1, 0), ico!!.copyOfRange(0, 6))
        assertEquals(64, ico[6].toInt() and 0xFF)
        File("build/test-ico").mkdirs(); File("build/test-ico/wdgui.ico").writeBytes(ico)
        assertTrue(info.isRunnable)
    }

    @Test fun x86ConsoleProgram() {
        val info = PeAnalyzer.analyze(testExe("x86", "wdtest.exe"))
        assertEquals(PeKind.EXE, info.kind)
        assertEquals(PeArch.X86, info.arch)
        assertFalse(info.is64Bit)
        assertEquals(PeSubsystem.CONSOLE, info.subsystem)
        assertTrue(info.imports.contains("kernel32.dll"))
        assertNull(info.iconIco)
        assertEquals("wdtest", info.displayName("wdtest.exe"))
        assertTrue(info.compatibilityNotes().any { it.code == "console_program" })
        assertTrue(info.isRunnable)
    }

    @Test fun dllIsNotRunnable() {
        val info = PeAnalyzer.analyze(testExe("x64", "testdll.dll"))
        assertEquals(PeKind.DLL, info.kind)
        assertFalse(info.isRunnable)
    }

    @Test fun dotNetAndArmAreFlagged() {
        val bytes = testExe("x64", "wdtest.exe").readBytes()
        val lfanew = le32(bytes, 0x3C)
        val opt = lfanew + 24
        // Mark the CLR directory (#14) present.
        val clr = opt + 112 + 14 * 8
        put32(bytes, clr, 0x2000); put32(bytes, clr + 4, 0x48)
        val dotnet = PeAnalyzer.analyze(bytes)
        assertTrue(dotnet.isDotNet)
        assertTrue(dotnet.compatibilityNotes().any { it.code == "dotnet_runtime_missing" })

        // Machine = ARM64 -> blocker.
        bytes[lfanew + 4] = 0x64; bytes[lfanew + 5] = 0xAA.toByte()
        val arm = PeAnalyzer.analyze(bytes)
        assertEquals(PeArch.ARM64, arm.arch)
        assertFalse(arm.isRunnable)
    }

    @Test fun garbageAndDosAndMsi() {
        assertEquals(PeKind.NOT_PE, PeAnalyzer.analyze(ByteArray(10)).kind)
        assertEquals(PeKind.NOT_PE, PeAnalyzer.analyze("hello world, not a program".toByteArray()).kind)
        val dos = ByteArray(128); dos[0] = 'M'.code.toByte(); dos[1] = 'Z'.code.toByte()
        assertEquals(PeKind.DOS16, PeAnalyzer.analyze(dos).kind)
        val ne = ByteArray(256); ne[0] = 'M'.code.toByte(); ne[1] = 'Z'.code.toByte(); ne[0x3C] = 0x80.toByte(); ne[0x80] = 'N'.code.toByte(); ne[0x81] = 'E'.code.toByte()
        assertEquals(PeKind.NE16, PeAnalyzer.analyze(ne).kind)
        assertFalse(PeAnalyzer.analyze(ne).isRunnable)
        val msi = PeAnalyzer.MSI_SIGNATURE + ByteArray(512)
        assertEquals(PeKind.MSI, PeAnalyzer.analyze(msi).kind)
    }

    @Test fun truncatedFilesNeverThrow() {
        val bytes = testExe("x64", "wdgui.exe").readBytes()
        for (len in listOf(64, 200, 400, 1024, 4096, bytes.size / 2)) {
            PeAnalyzer.analyze(bytes.copyOf(len)) // must not throw
        }
        val random = java.util.Random(1)
        repeat(200) {
            val copy = bytes.copyOf()
            repeat(20) { copy[random.nextInt(copy.size)] = random.nextInt(256).toByte() }
            PeAnalyzer.analyze(copy)
        }
    }

    private fun le32(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)
    private fun put32(b: ByteArray, o: Int, v: Int) { for (i in 0..3) b[o + i] = (v shr (8 * i)).toByte() }
}
