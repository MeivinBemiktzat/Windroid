package com.windroid.engine

import android.view.KeyEvent
import com.windroid.engine.input.GestureLogic
import com.winlator.xserver.XKeycode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SessionLogicTest {
    @Test fun sessionOptionsRoundTrip() {
        val o = SessionOptions(backAction = SessionOptions.BackAction.ESC, keepScreenOn = false, runInBackground = true,
            volumeKeys = SessionOptions.VolumeKeys.WHEEL, touchMode = SessionOptions.TouchMode.TOUCHPAD, pointerSpeed = 1.5f,
            showCursor = false, touchCircles = true, toolsHidden = true, keyboardHebrew = true, handleX = 0f, handleY = 0.8f, lastLoadMs = 4200)
        assertEquals(o, SessionOptions.fromJson(o.toJson().toString()))
    }

    @Test fun sessionOptionsDefaultsAndClamping() {
        assertEquals(SessionOptions(), SessionOptions.fromJson(null))
        assertEquals(SessionOptions(), SessionOptions.fromJson("not json"))
        val o = SessionOptions.fromJson("""{"pointerSpeed": 40, "handleX": -3, "handleY": 7, "volumeKeys": "SOMETHING", "lastLoadMs": -5}""")
        assertEquals(SessionOptions.MAX_SPEED, o.pointerSpeed)
        assertEquals(0f, o.handleX)
        assertEquals(1f, o.handleY)
        assertEquals(SessionOptions.VolumeKeys.NONE, o.volumeKeys)
        assertEquals(0L, o.lastLoadMs)
        assertTrue(SessionOptions().keepScreenOn)
        assertFalse(SessionOptions().runInBackground)
        assertEquals(SessionOptions.BackAction.ASK, SessionOptions().backAction)
    }

    private fun rec(id: String, start: Long, dur: Long, name: String = id) = UsageLog.Record(id, name, start, dur)

    @Test fun usageLogJson() {
        val list = listOf(UsageLog.Record("a", "Notepad++", 1000, 60_000, 3500, 0xC0000005L, UsageLog.Outcome.CRASHED), rec("b", 500, 10))
        assertEquals(list, UsageLog.fromJson(UsageLog.toJson(list)))
        assertTrue(UsageLog.fromJson("garbage").isEmpty())
        assertTrue(UsageLog.fromJson("""[{"name":"no id"}, 5]""").isEmpty())
        assertNull(UsageLog.fromJson(UsageLog.toJson(listOf(rec("x", 1, 1))))[0].exitCode)
    }

    @Test fun usageLogAppendKeepsNewestFirstAndCaps() {
        var list = emptyList<UsageLog.Record>()
        for (i in 1..(UsageLog.MAX_RECORDS + 10)) list = UsageLog.appended(list, rec("p", i.toLong(), 1))
        assertEquals(UsageLog.MAX_RECORDS, list.size)
        assertEquals((UsageLog.MAX_RECORDS + 10).toLong(), list.first().start)
        assertEquals(11L, list.last().start)
    }

    @Test fun usageLogTotals() {
        val totals = UsageLog.totals(listOf(rec("a", 1, 100, "Old name"), rec("b", 2, 500), rec("a", 3, 100, "New name")))
        assertEquals(listOf("b", "a"), totals.map { it.programId })
        val a = totals[1]
        assertEquals(200L, a.totalMs)
        assertEquals(2, a.sessions)
        assertEquals("New name", a.name)
        assertEquals(3L, a.lastStart)
    }

    @Test fun outcomes() {
        assertEquals(UsageLog.Outcome.NORMAL, UsageLog.outcomeOf(null, false))
        assertEquals(UsageLog.Outcome.NORMAL, UsageLog.outcomeOf(0, false))
        assertEquals(UsageLog.Outcome.ERROR, UsageLog.outcomeOf(1, false))
        assertEquals(UsageLog.Outcome.ERROR, UsageLog.outcomeOf(null, true))
        assertEquals(UsageLog.Outcome.CRASHED, UsageLog.outcomeOf(0xC0000005L, false))
        assertEquals(UsageLog.Outcome.CRASHED, UsageLog.outcomeOf(0x80000003L, false))
    }

    @Test fun durations() {
        assertEquals(Triple(1L, 2L, 3L), UsageLog.parts(3_723_000))
        assertEquals(Triple(0L, 0L, 1L), UsageLog.parts(600))
        assertEquals("1:02:03", UsageLog.clock(3_723_000))
        assertEquals("5:09", UsageLog.clock(309_000))
        assertEquals("0:00", UsageLog.clock(-50))
        assertEquals("3.4", UsageLog.seconds(3_400))
        assertEquals("12", UsageLog.seconds(12_400))
    }

    @Test fun newestDocument() {
        val root = Files.createTempDirectory("wdusers").toFile()
        try {
            val docs = File(root, "xuser/Documents").apply { mkdirs() }
            val appData = File(root, "xuser/AppData/Roaming").apply { mkdirs() }
            File(docs, "old.txt").apply { writeText("x"); setLastModified(1_000_000) }
            File(docs, "report.docx").apply { writeText("x"); setLastModified(5_000_000) }
            File(docs, "~\$report.docx").apply { writeText("x"); setLastModified(9_000_000) }
            File(docs, "scratch.tmp").apply { writeText("x"); setLastModified(9_000_000) }
            File(appData, "settings.xml").apply { writeText("x"); setLastModified(9_000_000) }
            File(docs, "empty.txt").apply { createNewFile(); setLastModified(9_000_000) }
            assertEquals("report.docx", SessionFiles.newestDocument(root, 2_000_000)?.name)
            assertNull(SessionFiles.newestDocument(root, 6_000_000))
            assertNull(SessionFiles.newestDocument(File(root, "missing"), 0))
        } finally { root.deleteRecursively() }
    }

    @Test fun fileNames() {
        assertEquals("a_b_c.txt", SessionFiles.safeName("a:b?c.txt"))
        assertEquals("file", SessionFiles.safeName("  ..."))
        val dir = Files.createTempDirectory("wdinbox").toFile()
        try {
            assertEquals("a.txt", SessionFiles.uniqueFile(dir, "a.txt").name)
            File(dir, "a.txt").writeText("1")
            File(dir, "a (2).txt").writeText("2")
            assertEquals("a (3).txt", SessionFiles.uniqueFile(dir, "a.txt").name)
            File(dir, "README").writeText("1")
            assertEquals("README (2)", SessionFiles.uniqueFile(dir, "README").name)
        } finally { dir.deleteRecursively() }
        val shot = SessionScreenshot.fileName("My/App", 0)
        assertTrue(shot, shot.startsWith("My_App ") && shot.endsWith(".png"))
    }

    @Test fun doubleTapDetection() {
        assertTrue(GestureLogic.isSecondTap(1000, 10f, 10f, 1200, 20f, 15f, 30f))
        assertFalse(GestureLogic.isSecondTap(1000, 10f, 10f, 1400, 10f, 10f, 30f))   // too late
        assertFalse(GestureLogic.isSecondTap(1000, 10f, 10f, 1100, 100f, 10f, 30f))  // too far
        assertFalse(GestureLogic.isSecondTap(0, 10f, 10f, 100, 10f, 10f, 30f))       // no first tap
    }

    @Test fun volumeKeys() {
        assertNull(GestureLogic.volumeAction(SessionOptions.VolumeKeys.NONE, KeyEvent.KEYCODE_VOLUME_UP))
        assertNull(GestureLogic.volumeAction(SessionOptions.VolumeKeys.PAGE, KeyEvent.KEYCODE_A))
        assertEquals(GestureLogic.VolumeAction.Key(XKeycode.KEY_PRIOR), GestureLogic.volumeAction(SessionOptions.VolumeKeys.PAGE, KeyEvent.KEYCODE_VOLUME_UP))
        assertEquals(GestureLogic.VolumeAction.Key(XKeycode.KEY_DOWN), GestureLogic.volumeAction(SessionOptions.VolumeKeys.ARROWS, KeyEvent.KEYCODE_VOLUME_DOWN))
        assertEquals(GestureLogic.VolumeAction.Wheel(false), GestureLogic.volumeAction(SessionOptions.VolumeKeys.WHEEL, KeyEvent.KEYCODE_VOLUME_DOWN))
    }

    @Test fun repeatingKeys() {
        assertTrue(GestureLogic.repeats(XKeycode.KEY_BKSP))
        assertTrue(GestureLogic.repeats(XKeycode.KEY_A))
        assertTrue(GestureLogic.repeats(XKeycode.KEY_7))
        assertFalse(GestureLogic.repeats(XKeycode.KEY_ESC))
        assertFalse(GestureLogic.repeats(XKeycode.KEY_ENTER))
        assertFalse(GestureLogic.repeats(XKeycode.KEY_CTRL_L))
        assertFalse(GestureLogic.repeats(XKeycode.KEY_F5))
    }

    @Test fun meterHistory() {
        val h = ResourceMeterView.History(3)
        assertTrue(h.values().isEmpty())
        h.add(1f); h.add(2f)
        assertEquals(listOf(1f, 2f), h.values())
        h.add(3f); h.add(4f)
        assertEquals(listOf(2f, 3f, 4f), h.values())
    }

    @Test fun pointerSpeedSteps() {
        assertEquals(3, SessionSettingsDialog.speedIndex(1f))
        assertEquals(0, SessionSettingsDialog.speedIndex(0.1f))
        assertEquals(SessionSettingsDialog.SPEEDS.size - 1, SessionSettingsDialog.speedIndex(9f))
    }
}
