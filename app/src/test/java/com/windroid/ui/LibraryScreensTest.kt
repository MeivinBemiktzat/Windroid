package com.windroid.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import com.windroid.core.DeviceInfo
import com.windroid.engine.RuntimeInstaller
import com.windroid.programs.Library
import com.windroid.programs.LibraryPrefs
import com.windroid.programs.PeArch
import com.windroid.programs.Program
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode as RoboGraphics
import java.io.File

/** The library features of the home screen and the storage screen, rendered in Hebrew (RTL). */
@RunWith(RobolectricTestRunner::class)
@RoboGraphics(RoboGraphics.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w411dp-h891dp-xxhdpi")
class LibraryScreensTest {
    @get:Rule val compose = createComposeRule()
    private val out = "build/outputs/roborazzi"
    private val now = 1_800_000_000_000L
    private val minute = 60_000L

    private val device = DeviceInfo(
        abis = listOf("arm64-v8a"), sdkInt = 34, totalRamBytes = 6L * DeviceInfo.GB, availRamBytes = 3L * DeviceInfo.GB,
        lowRamDevice = false, cpuCores = 8, vulkanLevel = 1, glEsVersion = 0x30002,
    )

    private fun program(id: String, name: String, last: Long = 0, count: Int = 0, added: Long = now - 30L * 24 * 60 * minute, setup: Boolean = false) = Program(
        id = id, name = name, windowsPath = "C:\\Programs\\$name\\$name.exe", unixPath = "/nonexistent", originalName = "$name.exe",
        arch = PeArch.X64, isDotNet = false, isConsole = false, containerId = id.last().code, addedAt = added,
        lastLaunchedAt = last, launchCount = count, publisher = "Example Ltd", setupPending = setup,
    )

    private val programs = listOf(
        program("0123456789a1", "פנקס רשימות", last = now - 5 * minute, count = 3),
        program("0123456789a2", "Chess Titans", last = now - 26 * 60 * minute, count = 12),
        program("0123456789a3", "7-Zip", last = now - 3 * 24 * 60 * minute, count = 1),
        program("0123456789a4", "מילון עברי", added = now - 60 * minute),
        program("0123456789a5", "Setup Wizard", setup = true, added = now - 10 * minute),
        program("0123456789a6", "Paint", last = now - 120 * minute, count = 2),
    )

    @Composable
    private fun Frame(content: @Composable () -> Unit) {
        WindroidTheme(ThemeChoice.LIGHT) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } }
    }

    @Test fun favoritesSearchAndBadges() {
        val library = LibraryPrefs.Snapshot(
            entries = mapOf("0123456789a2" to LibraryPrefs.Entry(favorite = true, note = "שמירות בתיקיית המסמכים")),
            sort = Library.SortOrder.RECENT,
        )
        var favored: Program? = null
        compose.setContent {
            Frame {
                HomeScreen(
                    programs = programs, runtime = RuntimeInstaller.State.READY, running = null, device = device,
                    iconFile = { File("/nonexistent") }, onRun = {}, onDetails = {}, onPickExe = {}, onPickFolder = {}, onPickZip = {},
                    onExplorer = {}, onSettings = {}, onInstallRuntime = {}, onReturnToRunning = {},
                    library = library, missing = setOf("0123456789a6"), now = now,
                    actions = LibraryActions(onFavorite = { favored = it }),
                )
            }
        }
        assertEquals(2, compose.onAllNodesWithText("מועדפים").fetchSemanticsNodes().size) // filter chip + section
        compose.onNodeWithText("שמירות בתיקיית המסמכים").assertExists()
        compose.onAllNodesWithText("לפני 5 דקות").fetchSemanticsNodes().let { assertEquals(true, it.isNotEmpty()) }
        compose.onRoot().captureRoboImage("$out/library-home.png")

        compose.onNodeWithText("חיפוש תוכנה").performTextInput("paint")
        compose.onNodeWithText("קובץ חסר").assertExists()
        compose.onNodeWithText("paint").performTextClearance()
        compose.onNodeWithText("חיפוש תוכנה").performTextInput("מילונ")
        compose.onNodeWithText("תוצאות (1)").assertIsDisplayed()
        compose.onNodeWithText("חדש").assertExists()
        compose.onRoot().captureRoboImage("$out/library-search.png")
        compose.onNodeWithContentDescription("פעולות עבור מילון עברי").performClick()
        compose.onNodeWithText("שינוי שם").assertExists()
        compose.onNodeWithText("ייצוא כחבילה").assertExists()
        com.github.takahirom.roborazzi.captureScreenRoboImage("$out/library-menu.png")
        compose.onNodeWithText("הוספה למועדפים").performClick()
        assertEquals("0123456789a4", favored?.id)
    }

    @Test fun gridView() {
        compose.setContent {
            Frame {
                HomeScreen(
                    programs = programs, runtime = RuntimeInstaller.State.READY, running = null, device = device,
                    iconFile = { File("/nonexistent") }, onRun = {}, onDetails = {}, onPickExe = {}, onPickFolder = {}, onPickZip = {},
                    onExplorer = {}, onSettings = {}, onInstallRuntime = {}, onReturnToRunning = {},
                    library = LibraryPrefs.Snapshot(view = Library.ViewMode.GRID, dismissedHints = setOf("long_press", "widget")), now = now,
                )
            }
        }
        compose.onRoot().captureRoboImage("$out/library-grid.png")
        compose.onNodeWithContentDescription("אפשרויות נוספות").performClick()
        compose.onNodeWithText("תצוגת רשימה").assertExists()
    }

    @Test fun emptyLibraryTips() {
        compose.setContent {
            Frame {
                HomeScreen(
                    programs = emptyList(), runtime = RuntimeInstaller.State.READY, running = null, device = device,
                    iconFile = { File("/nonexistent") }, onRun = {}, onDetails = {}, onPickExe = {}, onPickFolder = {}, onPickZip = {},
                    onExplorer = {}, onSettings = {}, onInstallRuntime = {}, onReturnToRunning = {},
                )
            }
        }
        compose.onNodeWithText("איך מתחילים?").assertExists()
        compose.onRoot().captureRoboImage("$out/library-empty.png")
    }

    @Test fun storageScreen() {
        val usage = com.windroid.programs.StorageCleaner.Usage(total = 850L * 1024 * 1024, cleanable = 120L * 1024 * 1024, items = emptyList())
        compose.setContent {
            Frame {
                StorageScreen(
                    programs = programs.take(3), storage = programs.take(3).associate { it.id to usage }, running = null,
                    iconFile = { File("/nonexistent") }, appCacheSize = { 5L * 1024 * 1024 }, onMeasure = { it() },
                    onClean = { _, _ -> 0L }, onBack = {},
                )
            }
        }
        compose.onNodeWithText("ניקוי הכל").assertExists()
        compose.onRoot().captureRoboImage("$out/library-storage.png")
    }
}
