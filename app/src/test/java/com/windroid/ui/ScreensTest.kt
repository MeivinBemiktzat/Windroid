package com.windroid.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.windroid.core.DeviceInfo
import com.windroid.engine.EngineSession
import com.windroid.engine.RuntimeInstaller
import com.windroid.programs.GraphicsMode
import com.windroid.programs.PeArch
import com.windroid.programs.Program
import com.windroid.programs.ProgramManager
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode as RoboGraphics
import java.io.File

/**
 * Renders Windroid's real Compose screens (Hebrew, RTL) on the JVM with Robolectric, checks key
 * elements and saves screenshots to app/build/outputs/roborazzi/ for review.
 */
@RunWith(RobolectricTestRunner::class)
@RoboGraphics(RoboGraphics.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w411dp-h891dp-xxhdpi")
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val out = "build/outputs/roborazzi"

    private val device = DeviceInfo(
        abis = listOf("arm64-v8a"), sdkInt = 34, totalRamBytes = 6L * DeviceInfo.GB, availRamBytes = (2.4 * DeviceInfo.GB).toLong(),
        lowRamDevice = false, cpuCores = 8, vulkanLevel = 1, glEsVersion = 0x30002,
    )

    private fun program(id: String, name: String, path: String, last: Long = 0) = Program(
        id = id, name = name, windowsPath = path, unixPath = "/nonexistent", originalName = path.substringAfterLast('\\'),
        arch = PeArch.X64, isDotNet = false, isConsole = false, containerId = 1, addedAt = 1, lastLaunchedAt = last,
        graphicsMode = GraphicsMode.AUTO, publisher = "Windroid Project", version = "1.2.3.4",
    )

    private val programs = listOf(
        program("0123456789ab", "פנקס רשימות", "C:\\Programs\\Notepad2\\Notepad2.exe", 3),
        program("0123456789ac", "Windroid GUI Test", "C:\\Programs\\wdgui\\wdgui.exe", 2),
        program("0123456789ad", "7-Zip", "C:\\Programs\\7-Zip\\7zFM.exe"),
        program("0123456789ae", "מחשבון", "C:\\Programs\\Calc\\calc.exe", 1),
    )

    @Composable
    private fun Frame(content: @Composable () -> Unit) {
        WindroidTheme(ThemeChoice.LIGHT) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } }
    }

    @Test fun homeWithPrograms() {
        compose.setContent {
            Frame {
                HomeScreen(
                    programs = programs, runtime = RuntimeInstaller.State.READY,
                    running = EngineSession.Running("0123456789ac", "Windroid GUI Test", 1), device = device,
                    iconFile = { File("/nonexistent") }, onRun = {}, onDetails = {}, onPickExe = {}, onPickFolder = {}, onPickZip = {},
                    onExplorer = {}, onSettings = {}, onInstallRuntime = {}, onReturnToRunning = {},
                )
            }
        }
        compose.onNodeWithText("המנוע מוכן").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/home.png")
        compose.onNodeWithText("הוספת תוכנה", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("הוספת תוכנה", useUnmergedTree = true).performClick()
        compose.onNodeWithText("בחירת תיקיית תוכנה").assertExists()
        com.github.takahirom.roborazzi.captureScreenRoboImage("$out/home-add-menu.png")
    }

    @Test fun homeEmptyWeakDevice() {
        val weak = device.copy(totalRamBytes = 2L * DeviceInfo.GB, availRamBytes = DeviceInfo.GB / 2, vulkanLevel = null)
        compose.setContent {
            Frame {
                HomeScreen(
                    programs = emptyList(), runtime = RuntimeInstaller.State.READY, running = null, device = weak,
                    iconFile = { File("/nonexistent") }, onRun = {}, onDetails = {}, onPickExe = {}, onPickFolder = {}, onPickZip = {},
                    onExplorer = {}, onSettings = {}, onInstallRuntime = {}, onReturnToRunning = {},
                )
            }
        }
        compose.onNodeWithText("עדיין אין תוכנות").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/home-empty-weak-device.png")
    }

    @Test fun setup() {
        compose.setContent { Frame { SetupScreen(device) {} } }
        compose.onNodeWithText("ברוכים הבאים ל-Windroid").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/setup.png")
    }

    @Test fun addProgramAnalysesRealExe() {
        val exe = listOf(File("../tests/exe/out/x64/wdgui.exe"), File("tests/exe/out/x64/wdgui.exe")).firstOrNull { it.isFile }
        assumeTrue("test programs not built", exe != null)
        val manager = ProgramManager(context)
        compose.setContent {
            Frame { AddProgramScreen(PendingAdd.localFile(exe!!), manager, onChoose = {}, onBack = {}, onAdded = { _, _, _ -> }) }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithTextExists("x64 (64-bit)") }
        compose.onNodeWithText("Windroid Project").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/add-program.png")
    }

    @Test fun chooseExecutableInFolder() {
        val dir = File(context.cacheDir, "portable").apply { mkdirs() }
        listOf("App.exe", "uninstall.exe", "tools/helper.exe").forEach { File(dir, it).apply { parentFile?.mkdirs(); writeText("x") } }
        compose.setContent { Frame { AddProgramScreen(PendingAdd.localFolder(dir), ProgramManager(context), onChoose = {}, onBack = {}, onAdded = { _, _, _ -> }) } }
        compose.onNodeWithText("בחרו את קובץ ההפעלה של התוכנה").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/add-choose-exe.png")
    }

    @Test fun programDetails() {
        compose.setContent {
            Frame {
                ProgramDetailsScreen(
                    program = programs[0], manager = ProgramManager(context), inAppList = true,
                    onBack = {}, onRun = {}, onSave = {}, onAddToAppList = {}, onRemoveFromAppList = {}, onPinShortcut = {}, onOpenFiles = {}, onDelete = {},
                )
            }
        }
        compose.onNodeWithText("הגדרות התוכנה").assertExists()
        compose.onRoot().captureRoboImage("$out/program-details.png")
    }

    @Test fun installerDetails() {
        val installer = programs[0].copy(name = "אגרון - התקנה", setupPending = true, launchCount = 1)
        compose.setContent {
            Frame {
                ProgramDetailsScreen(
                    program = installer, manager = ProgramManager(context), inAppList = false,
                    onBack = {}, onRun = {}, onSave = {}, onAddToAppList = {}, onRemoveFromAppList = {}, onPinShortcut = {}, onOpenFiles = {}, onDelete = {},
                )
            }
        }
        compose.onNodeWithText("זו תוכנת התקנה").assertIsDisplayed()
        compose.onNodeWithText("בחירת התוכנה שהותקנה").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/installer-details.png")
    }

    @Test fun settings() {
        compose.setContent { Frame { SettingsScreen(ThemeChoice.LIGHT, true, device, {}, {}, {}, {}, {}) } }
        compose.onNodeWithText("עברית").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/settings.png")
    }

    @Test fun fileExplorerRoots() {
        compose.setContent {
            Frame {
                com.windroid.ui.explorer.FileExplorerScreen(
                    programs = programs, environmentDrive = { File(context.filesDir, it.id) }, grantedTrees = emptyList(), startAt = null,
                    onGrantFolder = {}, onRevoke = {}, onAction = {}, onBack = {},
                )
            }
        }
        compose.onNodeWithText("הוספת גישה לתיקייה").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/explorer-roots.png")
    }

    @Test fun fileExplorerFolder() {
        val dir = File(context.filesDir, "drive_c").apply { mkdirs() }
        listOf("Programs/", "windows/", "game.exe", "data.zip", "helper.dll", "readme.txt").forEach {
            val f = File(dir, it.trimEnd('/')); if (it.endsWith("/")) f.mkdirs() else f.writeText("x".repeat(2048))
        }
        compose.setContent {
            Frame {
                com.windroid.ui.explorer.FileExplorerScreen(
                    programs = programs, environmentDrive = { null }, grantedTrees = emptyList(), startAt = dir,
                    onGrantFolder = {}, onRevoke = {}, onAction = {}, onBack = {},
                )
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTextExists("game.exe") }
        compose.onRoot().captureRoboImage("$out/explorer-folder.png")
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextExists(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
}

/** The icon extracted from a real EXE must decode with Android's BitmapFactory (as on a device). */
@RunWith(RobolectricTestRunner::class)
@RoboGraphics(RoboGraphics.Mode.NATIVE)
@Config(sdk = [34])
class IconDecodeTest {
    @Test fun icoFromExeDecodes() {
        val exe = listOf(File("../tests/exe/out/x64/wdgui.exe"), File("tests/exe/out/x64/wdgui.exe")).firstOrNull { it.isFile }
        assumeTrue(exe != null)
        val info = com.windroid.programs.PeAnalyzer.analyze(exe!!)
        val bmp = android.graphics.BitmapFactory.decodeByteArray(info.iconIco, 0, info.iconIco!!.size)
        org.junit.Assert.assertNotNull("BitmapFactory could not decode the extracted icon", bmp)
        org.junit.Assert.assertEquals(64, bmp.width)
    }
}
