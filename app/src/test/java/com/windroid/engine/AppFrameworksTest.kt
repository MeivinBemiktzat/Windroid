package com.windroid.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppFrameworksTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun app(vararg files: String) = tmp.newFolder().also { d ->
        files.forEach { java.io.File(d, it).apply { parentFile.mkdirs(); writeText("x") } }
    }.let { java.io.File(it, "App.exe").apply { writeText("MZ") } }

    @Test fun electron() {
        val exe = app("resources/app.asar", "chrome_100_percent.pak", "icudtl.dat", "ffmpeg.dll")
        assertEquals(AppFrameworks.Framework.ELECTRON, AppFrameworks.detect(exe))
        val args = AppFrameworks.extraArguments(exe, "")
        assertTrue("--no-sandbox" in args && "--disable-gpu" in args)
    }

    @Test fun electronWithoutAsar() {
        // Antigravity's layout: resources/ with app files, the Chromium .pak/.dat files and ffmpeg.dll
        val exe = app("resources/app/package.json", "chrome_100_percent.pak", "icudtl.dat", "ffmpeg.dll", "v8_context_snapshot.bin")
        assertEquals(AppFrameworks.Framework.ELECTRON, AppFrameworks.detect(exe))
    }

    @Test fun userArgumentsWin() {
        val f = AppFrameworks.Framework.ELECTRON
        assertEquals("", AppFrameworks.extraArguments(AppFrameworks.Framework.QT, ""))
        val args = AppFrameworks.extraArguments(f, "--no-sandbox --enable-gpu")
        assertTrue("--no-sandbox" !in args && "--disable-gpu" !in args && "--no-first-run" in args)
    }

    @Test fun others() {
        assertEquals(AppFrameworks.Framework.CEF, AppFrameworks.detect(app("libcef.dll")))
        assertEquals(AppFrameworks.Framework.QT, AppFrameworks.detect(app("Qt5Core.dll")))
        assertEquals(AppFrameworks.Framework.UNITY, AppFrameworks.detect(app("UnityPlayer.dll")))
        assertEquals(AppFrameworks.Framework.NONE, AppFrameworks.detect(app("readme.txt")))
    }
}

class CompatProfilesAssetTest {
    @Test fun everyKeyButtonOfTheProfilesParses() {
        val json = java.io.File("src/main/assets/windroid/compat_profiles.json").readText()
        val profiles = org.json.JSONObject(json).getJSONArray("profiles")
        for (i in 0 until profiles.length()) {
            val keys = profiles.getJSONObject(i).getJSONObject("settings").optJSONArray("keyButtons") ?: continue
            for (k in 0 until keys.length()) {
                val text = keys.getString(k)
                assertTrue("$text", com.windroid.engine.input.KeyCombo.parse(text) != null)
            }
        }
    }
}
