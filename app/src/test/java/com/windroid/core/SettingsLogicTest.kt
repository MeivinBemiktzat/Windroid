package com.windroid.core

import com.windroid.engine.EngineIntegrity
import com.windroid.ui.HelpTopics
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class SettingsLogicTest {
    // ---- PIN
    @Test fun pinValidation() {
        assertTrue(PinHash.isValidPin("1234"))
        assertTrue(PinHash.isValidPin("12345678"))
        assertFalse(PinHash.isValidPin("123"))
        assertFalse(PinHash.isValidPin("123456789"))
        assertFalse(PinHash.isValidPin("12a4"))
        assertFalse(PinHash.isValidPin("١٢٣٤")) // non-ASCII digits are rejected
    }

    @Test fun pinHashVerifies() {
        val encoded = PinHash.encode("2468", iterations = 1000)
        assertTrue(PinHash.verify("2468", encoded))
        assertFalse(PinHash.verify("2469", encoded))
        assertFalse(PinHash.verify("2468", null))
        assertFalse(PinHash.verify("2468", "garbage"))
        assertFalse(PinHash.verify("2468", "v1:5:AAAA:BBBB")) // too few iterations is refused
        assertFalse(encoded.contains("2468"))
    }

    @Test fun pinHashIsSalted() {
        val a = PinHash.encode("1111", iterations = 1000)
        val b = PinHash.encode("1111", iterations = 1000)
        assertNotEquals(a, b)
        assertTrue(PinHash.verify("1111", a) && PinHash.verify("1111", b))
    }

    @Test fun lockoutGrows() {
        assertEquals(0, PinHash.lockoutMillis(4))
        assertEquals(30_000, PinHash.lockoutMillis(5))
        assertEquals(60_000, PinHash.lockoutMillis(6))
        assertEquals(15 * 60_000L, PinHash.lockoutMillis(50))
    }

    // ---- time limits
    @Test fun remainingMinutes() {
        assertNull(TimeLimits.remaining(0, 999_999))
        assertEquals(60, TimeLimits.remaining(60, 0))
        assertEquals(30, TimeLimits.remaining(60, 30 * 60_000L))
        assertEquals(1, TimeLimits.remaining(60, 59 * 60_000L + 1)) // rounds up: a started minute counts as left
        assertEquals(0, TimeLimits.remaining(60, 60 * 60_000L))
        assertEquals(0, TimeLimits.remaining(60, 3 * 3_600_000L))
    }

    @Test fun usageStartsAgainEachDay() {
        val utc = TimeZone.getTimeZone("UTC")
        val day1 = 1_700_000_000_000L // 2023-11-14
        assertEquals("2023-11-14", TimeLimits.dayKey(day1, utc))
        val (d, ms) = TimeLimits.accumulate("2023-11-14", 10_000, 5_000, day1, utc)
        assertEquals("2023-11-14" to 15_000L, d to ms)
        val next = TimeLimits.accumulate("2023-11-14", 10_000, 5_000, day1 + 86_400_000L, utc)
        assertEquals("2023-11-15" to 5_000L, next)
        assertEquals(10_000L, TimeLimits.accumulate("2023-11-14", 10_000, -3, day1, utc).second)
    }

    @Test fun formatMinutes() {
        assertEquals("45", TimeLimits.formatMinutes(45))
        assertEquals("1:30", TimeLimits.formatMinutes(90))
        assertEquals("2:00", TimeLimits.formatMinutes(120))
    }

    // ---- per-program settings
    @Test fun envLines() {
        val (vars, bad) = ProgramPrefs.parseEnvLines("# comment\nDXVK_HUD=fps\n\nBAD LINE\n1X=2\nWINEPREFIX=/x\nA=b c\nMESA_GL_VERSION_OVERRIDE=\"4.5\"\nDXVK_HUD=full")
        assertEquals(listOf("DXVK_HUD" to "full", "MESA_GL_VERSION_OVERRIDE" to "4.5"), vars)
        assertEquals(listOf(4, 5, 6, 7), bad)
        assertEquals("A=1\nB=2", ProgramPrefs.formatEnvLines(listOf("A" to "1", "B" to "2")))
    }

    @Test fun dllOverrides() {
        assertEquals("d3d9", ProgramPrefs.normalizeDllName(" D3D9.DLL "))
        assertNull(ProgramPrefs.normalizeDllName("a b"))
        assertNull(ProgramPrefs.normalizeDllName(""))
        val list = listOf(DllOverride("d3d9", DllMode.NATIVE_THEN_BUILTIN), DllOverride("xinput1_3", DllMode.BUILTIN), DllOverride("foo", DllMode.DISABLED))
        val text = ProgramPrefs.wineDllOverrides(list)
        assertEquals("d3d9=n,b;xinput1_3=b;foo=d", text)
        assertEquals(list, ProgramPrefs.parseWineDllOverrides(text))
        assertEquals(listOf(DllOverride("bar", DllMode.DISABLED)), ProgramPrefs.parseWineDllOverrides("bar="))
        assertEquals("", ProgramPrefs.wineDllOverrides(emptyList()))
    }

    @Test fun cpuList() {
        assertNull(ProgramPrefs.cpuList(0, 8))
        assertNull(ProgramPrefs.cpuList(8, 8))
        assertNull(ProgramPrefs.cpuList(9, 8))
        assertEquals("7", ProgramPrefs.cpuList(1, 8))
        assertEquals("4,5,6,7", ProgramPrefs.cpuList(4, 8))
    }

    @Test fun windowsVersions() {
        assertEquals("", WindowsVersion.DEFAULT.wineValue)
        assertEquals("win7", WindowsVersion.WIN7.wineValue)
        assertEquals("win81", WindowsVersion.WIN81.wineValue)
        assertEquals("winxp64", WindowsVersion.XP.wineValue)
        assertEquals(WindowsVersion.DEFAULT, WindowsVersion.fromId("nonsense"))
        assertEquals(WindowsVersion.WIN10, WindowsVersion.fromId("WIN10"))
        assertEquals("STABILITY", Box64Choice.STABLE.presetId)
        assertEquals(Box64Choice.DEFAULT, Box64Choice.fromId(null))
    }

    @Test fun prefsJsonRoundTrip() {
        val p = ProgramPrefs(
            windowsVersion = WindowsVersion.WIN7, envVars = listOf("A" to "1"),
            dllOverrides = listOf(DllOverride("d3d9", DllMode.NATIVE)), cpuCores = 2, box64 = Box64Choice.STABLE,
            dailyLimitMinutes = 90, locked = true,
        )
        assertEquals(p, ProgramPrefs.fromJson(JSONObject(p.toJson().toString())))
        assertTrue(ProgramPrefs().isDefault)
        // Bad stored values are cleaned, never trusted.
        val bad = ProgramPrefs.fromJson(JSONObject("""{"dailyLimitMinutes":99999,"cpuCores":-3,"envVars":[["PATH","x"],["OK","y"]],"dllOverrides":[{"name":"a b","mode":"X"}]}"""))
        assertEquals(ProgramPrefs.MAX_LIMIT_MINUTES, bad.dailyLimitMinutes)
        assertEquals(0, bad.cpuCores)
        assertEquals(listOf("OK" to "y"), bad.envVars)
        assertTrue(bad.dllOverrides.isEmpty())
    }

    // ---- search and engine check
    @Test fun helpSearch() {
        assertTrue(HelpTopics.matches("", "t", "b"))
        assertTrue(HelpTopics.matches("hebrew KEYBOARD", "Hebrew", "the phone keyboard"))
        assertFalse(HelpTopics.matches("hebrew mouse", "Hebrew", "keyboard"))
        assertTrue(HelpTopics.matches("מקלדת", "עברית", "מקלדת הטלפון"))
    }

    @Test fun integrityScope() {
        assertTrue(EngineIntegrity.isChecked("opt/wine/bin/wine"))
        assertTrue(EngineIntegrity.isChecked("opt/wine/lib/wine/x86_64-windows/ntdll.dll"))
        assertTrue(EngineIntegrity.isChecked("opt/wine/share/wine/fonts/LiberationSans-Regular.ttf"))
        assertFalse(EngineIntegrity.isChecked("opt/wine/share/wine/fonts/tahoma.ttf")) // removed on purpose
        assertFalse(EngineIntegrity.isChecked("etc/hosts"))
        assertFalse(EngineIntegrity.isChecked("home/xuser-1/.wine/user.reg"))
    }
}
