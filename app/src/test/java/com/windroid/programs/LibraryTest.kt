package com.windroid.programs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LibraryTest {
    private fun p(
        id: String, name: String, last: Long = 0, count: Int = 0, added: Long = 1, publisher: String? = null,
        path: String = "C:\\Programs\\X\\x.exe", setup: Boolean = false, dos: Boolean = false, dotnet: Boolean = false, console: Boolean = false,
    ) = Program(
        id = id, name = name, windowsPath = path, unixPath = "/x", originalName = path.substringAfterLast('\\'),
        arch = PeArch.X86, isDotNet = dotnet, isConsole = console, containerId = 1, addedAt = added,
        lastLaunchedAt = last, launchCount = count, publisher = publisher, setupPending = setup, isDos = dos,
    )

    @Test fun detectsCategories() {
        assertEquals(Library.Category.INSTALLER, Library.detect(p("1", "Setup", setup = true)))
        assertEquals(Library.Category.DOS, Library.detect(p("1", "Prince", dos = true)))
        assertEquals(Library.Category.GAME, Library.detect(p("1", "Something"), listOf("kernel32.dll", "d3d9.dll", "dinput8.dll")))
        assertEquals(Library.Category.GAME, Library.detect(p("1", "Chess Titans")))
        assertEquals(Library.Category.OFFICE, Library.detect(p("1", "Notepad2")))
        assertEquals(Library.Category.OFFICE, Library.detect(p("1", "ספר תורה", path = "C:\\Programs\\Sefer\\s.exe")))
        assertEquals(Library.Category.TOOLS, Library.detect(p("1", "7-Zip File Manager", path = "C:\\Programs\\7-Zip\\7zFM.exe")))
        assertEquals(Library.Category.DOTNET, Library.detect(p("1", "Qwerty", dotnet = true)))
        assertEquals(Library.Category.OTHER, Library.detect(p("1", "Qwerty")))
    }

    @Test fun searchMatchesNamePublisherAndNote() {
        val prog = p("1", "פנקס רשימות", publisher = "Florian Balmer")
        assertTrue(Library.matches(prog, ""))
        assertTrue(Library.matches(prog, "פנקס"))
        assertTrue(Library.matches(prog, "balmer"))
        assertTrue(Library.matches(prog, "רשימות פנקס"))
        assertFalse(Library.matches(prog, "word"))
        assertTrue(Library.matches(prog, "license", note = "License key in the drawer"))
        // Hebrew final letters match their regular forms.
        assertTrue(Library.matches(p("2", "מילון"), "מילונ"))
        assertTrue(Library.matches(p("3", "Notepad2"), "x.exe"))
    }

    @Test fun sortsByEveryOrder() {
        val a = p("a", "Beta", last = 10, count = 1, added = 5)
        val b = p("b", "alpha", last = 30, count = 9, added = 1)
        val c = p("c", "Gamma", last = 0, count = 0, added = 9)
        val list = listOf(a, b, c)
        assertEquals(listOf("b", "a", "c"), Library.sort(list, Library.SortOrder.NAME).map { it.id })
        assertEquals(listOf("b", "a", "c"), Library.sort(list, Library.SortOrder.RECENT).map { it.id })
        assertEquals(listOf("b", "a", "c"), Library.sort(list, Library.SortOrder.MOST_USED).map { it.id })
        assertEquals(listOf("c", "a", "b"), Library.sort(list, Library.SortOrder.ADDED).map { it.id })
        assertEquals(listOf("a", "c", "b"), Library.sort(list, Library.SortOrder.SIZE, mapOf("a" to 50L, "b" to 1L, "c" to 20L)).map { it.id })
        assertEquals(listOf("b", "a"), Library.recent(list, 4).map { it.id })
    }

    @Test fun relativeTime() {
        val now = 1_000_000_000_000L
        val min = 60_000L
        assertEquals(Library.Ago.Never, Library.ago(0, now))
        assertEquals(Library.Ago.JustNow, Library.ago(now - 10_000, now))
        assertEquals(Library.Ago.Minutes(5), Library.ago(now - 5 * min, now))
        assertEquals(Library.Ago.Hours(2), Library.ago(now - 125 * min, now))
        assertEquals(Library.Ago.Yesterday, Library.ago(now - 30 * 60 * min, now))
        assertEquals(Library.Ago.Days(3), Library.ago(now - 3 * 24 * 60 * min, now))
        assertEquals(Library.Ago.Weeks(2), Library.ago(now - 15 * 24 * 60 * min, now))
        assertEquals(Library.Ago.Months(2), Library.ago(now - 61 * 24 * 60 * min, now))
        assertEquals(Library.Ago.LongAgo, Library.ago(now - 400L * 24 * 60 * min, now))
        // A clock that moved back never shows a negative time.
        assertEquals(Library.Ago.JustNow, Library.ago(now + 5 * min, now))
    }

    @Test fun newBadgeForThreeDaysUntilFirstRun() {
        val now = 10L * 24 * 3600 * 1000
        assertTrue(Library.isNew(p("1", "x", added = now - 3600_000), now))
        assertFalse(Library.isNew(p("1", "x", added = now - 4L * 24 * 3600 * 1000), now))
        assertFalse(Library.isNew(p("1", "x", added = now - 3600_000, count = 1), now))
    }

    @Test fun nameValidation() {
        val others = listOf(p("1", "Notepad"), p("2", "Paint"))
        assertEquals(Library.NameProblem.EMPTY, Library.checkName("   ", others))
        assertEquals(Library.NameProblem.TOO_LONG, Library.checkName("x".repeat(61), others))
        assertEquals(Library.NameProblem.TAKEN, Library.checkName(" notepad ", others, "2"))
        assertNull(Library.checkName("Notepad", others, "1"))
        assertNull(Library.checkName("Word", others))
    }

    @Test fun copyNames() {
        assertEquals("Notepad (2)", Library.copyName("Notepad", listOf("Notepad")))
        assertEquals("Notepad (3)", Library.copyName("Notepad (2)", listOf("Notepad", "Notepad (2)")))
        val long = "y".repeat(60)
        assertEquals(60, Library.copyName(long, listOf(long)).length)
    }

    @Test fun prefsRoundTripAndCategoryOverride() {
        val dir = Files.createTempDirectory("lib").toFile()
        try {
            val prefs = LibraryPrefs(dir)
            val prog = p("0123456789ab", "Qwerty")
            prefs.updateEntry(prog.id) { it.copy(favorite = true, note = "hello", detected = Library.Category.GAME) }
            prefs.update { it.copy(sort = Library.SortOrder.RECENT, view = Library.ViewMode.GRID, dismissedHints = setOf("long_press")) }
            val s = LibraryPrefs(dir).load()
            assertTrue(s.entry(prog.id).favorite)
            assertEquals("hello", s.entry(prog.id).note)
            assertEquals(Library.SortOrder.RECENT, s.sort)
            assertEquals(Library.ViewMode.GRID, s.view)
            assertEquals(setOf("long_press"), s.dismissedHints)
            assertEquals(Library.Category.GAME, s.category(prog))
            prefs.updateEntry(prog.id) { it.copy(category = Library.Category.OFFICE) }
            assertEquals(Library.Category.OFFICE, prefs.load().category(prog))
            // An installer entry is always in "installers" until its setup is done.
            assertEquals(Library.Category.INSTALLER, LibraryPrefs.Snapshot().category(prog.copy(setupPending = true)))
            prefs.remove(prog.id)
            assertFalse(prefs.load().entry(prog.id).favorite)
            // A damaged file falls back to defaults.
            File(dir, "library.json").writeText("{not json")
            assertEquals(Library.SortOrder.NAME, LibraryPrefs(dir).load().sort)
        } finally {
            dir.deleteRecursively()
        }
    }
}
