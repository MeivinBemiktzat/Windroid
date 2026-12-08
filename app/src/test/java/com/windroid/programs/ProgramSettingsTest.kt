package com.windroid.programs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProgramSettingsTest {
    private fun program() = Program(
        id = "0123456789ab", name = "Test", windowsPath = "C:\\t\\t.exe", unixPath = "/x/t.exe", originalName = "t.exe",
        arch = PeArch.X86, isDotNet = false, isConsole = false, containerId = 3, addedAt = 1,
    )

    @Test fun jsonRoundTripKeepsNewSettings() {
        val p = program().copy(
            fitWindows = false, maximizeWindow = false, components = setOf("directshow"),
            presets = listOf(LaunchPreset("aaaaaaaaaaaa", "Safe", "/safe")), fileTypes = listOf("txt", "log"),
            keyButtons = listOf("Ctrl+S", "F5"), profileId = "notepadpp",
            orientation = Program.ORIENTATION_PORTRAIT, gamepadMode = Program.GAMEPAD_MOUSE,
        )
        assertEquals(p, Program.fromJson(p.toJson()))
    }

    @Test fun oldJsonGetsDefaults() {
        val o = program().toJson()
        listOf("fitWindows", "maximizeWindow", "components", "presets", "fileTypes", "keyButtons", "orientation", "gamepadMode").forEach { o.remove(it) }
        val p = Program.fromJson(o)
        assertTrue(p.fitWindows); assertTrue(p.maximizeWindow)
        assertTrue(p.presets.isEmpty())
        assertEquals(Program.ORIENTATION_LANDSCAPE, p.orientation)
        assertEquals(Program.GAMEPAD_XINPUT, p.gamepadMode)
        o.put("orientation", "sideways")
        assertEquals(Program.ORIENTATION_LANDSCAPE, Program.fromJson(o).orientation)
    }

    private val shipped by lazy {
        val f = listOf("src/main/assets/windroid/compat_profiles.json", "app/src/main/assets/windroid/compat_profiles.json").map(::File).first { it.isFile }
        CompatProfiles(f.readText())
    }

    @Test fun profilesByFileName() {
        val matched = shipped.match("notepad++.exe", PeInfo(PeKind.EXE))
        assertEquals("notepadpp", matched.first().id)
        val p = shipped.apply(program(), matched)
        assertEquals("notepadpp", p.profileId)
        assertTrue("txt" in p.fileTypes)
        assertTrue(p.keyButtons.isNotEmpty())
    }

    @Test fun profilesByKind() {
        val dotnet = shipped.match("tool.exe", PeInfo(PeKind.EXE, isDotNet = true))
        assertTrue(dotnet.any { it.id == "dotnet" })
        assertTrue("dotnet" in shipped.apply(program(), dotnet).components)
        val ddraw = shipped.match("game.exe", PeInfo(PeKind.EXE, imports = listOf("DDRAW.dll")))
        assertEquals(GraphicsMode.LITE, shipped.apply(program(), ddraw).graphicsMode)
        assertTrue(shipped.match("x.exe", PeInfo(PeKind.EXE)).isEmpty())
        assertNull(shipped.apply(program(), emptyList()).profileId)
    }

    @Test fun profileRulesOnCustomJson() {
        val c = CompatProfiles("""{"profiles":[{"id":"a","match":{"files":["setup*.exe"]},"settings":{"maximizeWindow":false,"keyButtons":["Esc"]}},
            {"id":"b","match":{"words":["ספרייה"]},"settings":{"screenSize":"1024x768"}}]}""")
        assertEquals(listOf("a"), c.match("SETUP_v2.exe", PeInfo(PeKind.EXE)).map { it.id })
        assertEquals(listOf("b"), c.match("x.exe", PeInfo(PeKind.EXE, productName = "ספרייה תורנית")).map { it.id })
        assertEquals(false, c.apply(program(), c.match("setup.exe", PeInfo(PeKind.EXE))).maximizeWindow)
    }
}
