package com.windroid.engine

import com.windroid.engine.input.GamepadMapper
import com.windroid.engine.input.KeyCombo
import com.windroid.engine.input.Keysyms
import com.winlator.xserver.XKeycode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineLogicTest {
    @Test fun keyCombos() {
        val save = KeyCombo.parse("ctrl+s")!!
        assertEquals(listOf(XKeycode.KEY_CTRL_L), save.modifiers)
        assertEquals(XKeycode.KEY_S, save.key)
        assertEquals("Ctrl+S", save.label)
        assertEquals("Ctrl+Shift+Esc", KeyCombo.parse(" Ctrl + Shift + esc ")!!.label)
        assertEquals(XKeycode.KEY_F5, KeyCombo.parse("F5")!!.key)
        assertEquals("Alt+F4", KeyCombo.parse("alt+f4")!!.label)
        assertEquals(XKeycode.KEY_EQUAL, KeyCombo.parse("Ctrl++")!!.key)
        assertNull(KeyCombo.parse(""))
        assertNull(KeyCombo.parse("Ctrl+"))
        assertNull(KeyCombo.parse("S+Ctrl"))
        assertNull(KeyCombo.parse("Hyper+X"))
        KeyCombo.COMMON.forEach { assertTrue(it, KeyCombo.parse(it) != null) }
    }

    @Test fun unicodeKeysyms() {
        assertEquals('a'.code, Keysyms.forCodePoint('a'.code))
        assertEquals(0xE9, Keysyms.forCodePoint(0xE9))
        assertEquals(0x010005D0, Keysyms.forCodePoint('א'.code))
        assertEquals(0x010005B8, Keysyms.forCodePoint(0x05B8))   // qamatz
    }

    @Test fun helperCommand() {
        val cmd = WdHelper.command("C:\\Program\\ Files\\App", "C:\\Program Files\\App\\app.exe", " /x ", fit = true, maximize = false)
        assertEquals("/dir C:\\Program\\ Files\\App \"C:\\windows\\wdhelper.exe\" -fit -status \"C:\\windows\\temp\\wdhelper.status\" -- \"C:\\Program Files\\App\\app.exe\" /x", cmd)
        assertFalse(WdHelper.command("C:\\", "msiexec.exe", "", fit = false, maximize = true).contains("-fit"))
    }

    @Test fun helperStatus() {
        val s = WdHelper.parseStatus("skipped=MicrosoftEdgeWebView2RuntimeInstaller.exe\r\nskipped=MicrosoftEdgeWebView2RuntimeInstaller.exe\r\nexit=0xc0000005\r\n")
        assertEquals(0xC0000005L, s.exitCode)
        assertEquals(1, s.skipped.size)
        assertFalse(s.startFailed)
        assertTrue(WdHelper.parseStatus("startfail=2\n").startFailed)
        assertNull(WdHelper.parseStatus("").exitCode)
    }

    @Test fun problemsFromWineOutput() {
        val vc = ProblemDetector.parseLine("0024:err:module:import_dll Library MSVCR80.dll (which is needed by L\"C:\\\\app\\\\app.exe\") not found")!!
        assertEquals(ProblemDetector.Kind.COMPONENT_MISSING, vc.kind)
        assertEquals("vcrun2005", vc.component)
        assertEquals("msvcr80.dll", vc.dll)
        val vb = ProblemDetector.parseLine("0024:err:module:import_dll Library MSVBVM60.DLL (which is needed by L\"C:\\\\a.exe\") not found")!!
        assertEquals(ProblemDetector.Kind.DLL_MISSING, vb.kind)
        assertEquals("msvbvm60.dll", vb.dll)
        assertNull(ProblemDetector.parseLine("fixme:ntdll:NtQuerySystemInformation"))
        assertEquals(ProblemDetector.Kind.DOTNET_MISSING, ProblemDetector.forDll("mscoree.dll").kind)
    }

    @Test fun problemsFromStatus() {
        val crashed = ProblemDetector.fromStatus(WdHelper.Status(0xC0000005L, listOf("MicrosoftEdgeWebView2RuntimeInstaller.exe"), false))
        assertEquals(setOf(ProblemDetector.Kind.CRASHED, ProblemDetector.Kind.SKIPPED_WEBVIEW2), crashed.map { it.kind }.toSet())
        assertTrue(ProblemDetector.fromStatus(WdHelper.Status(0, emptyList(), false)).isEmpty())
        // A missing DLL explains the crash: only the DLL is reported.
        val combined = ProblemDetector.combine(crashed + ProblemDetector.forDll("msvcr80.dll") + ProblemDetector.forDll("MSVCR80.DLL"))
        assertEquals(listOf(ProblemDetector.Kind.COMPONENT_MISSING, ProblemDetector.Kind.SKIPPED_WEBVIEW2), combined.map { it.kind })
    }

    @Test fun problemsRoundTrip() {
        val f = java.io.File.createTempFile("last-run", ".json")
        val list = listOf(ProblemDetector.forDll("quartz.dll"), ProblemDetector.Problem(ProblemDetector.Kind.CRASHED))
        ProblemDetector.save(f, list)
        assertEquals(list, ProblemDetector.load(f))
        ProblemDetector.save(f, emptyList())
        assertFalse(f.exists())
    }

    @Test fun components() {
        val on = Components.winComponents(setOf("directshow", "vcrun2005", Components.DOTNET))
        assertTrue(on.contains("directshow=1")); assertTrue(on.contains("vcrun2005=1")); assertTrue(on.contains("directplay=0"))
        assertFalse(on.contains("dotnet"))
        assertEquals(setOf(Components.DOTNET, "vcrun2005"), Components.suggested(listOf("msvcr80.dll", "kernel32.dll"), isDotNet = true))
        assertTrue(Components.suggested(listOf("dplayx.dll"), false).contains("directplay"))
    }

    @Test fun gamepadCurves() {
        assertEquals(0f, GamepadMapper.dead(0.1f), 0f)
        assertEquals(0.5f, GamepadMapper.dead(0.5f), 0f)
        assertEquals(0.25f, GamepadMapper.curve(0.5f), 1e-6f)
        assertEquals(-0.25f, GamepadMapper.curve(-0.5f), 1e-6f)
        assertEquals(GamepadMapper.Mode.MOUSE, GamepadMapper.Mode.of("mouse"))
        assertEquals(GamepadMapper.Mode.XINPUT, GamepadMapper.Mode.of(null))
    }

    @Test fun dosConfig() {
        val c = DosSupport.config("/data/x/Programs/Game", "GAME.EXE", "/fast\n")
        assertTrue(c.contains("mount c \"/data/x/Programs/Game\""))
        assertTrue(c.contains("\nGAME.EXE /fast\n"))
        assertTrue(c.trimEnd().endsWith("exit"))
        assertTrue(c.contains("autolock=false"))
    }

    @Test fun comFilesAreDosPrograms() {
        val f = java.io.File.createTempFile("game", ".com")
        f.writeBytes(byteArrayOf(0xB4.toByte(), 0x4C, 0xCD.toByte(), 0x21))
        assertEquals(com.windroid.programs.PeKind.DOS16, com.windroid.programs.PeAnalyzer.analyze(f).kind)
        assertTrue(com.windroid.programs.PeAnalyzer.analyze(f).isRunnable)
        f.delete()
    }
}
