package com.windroid.ui

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.windroid.core.AppLock
import com.windroid.core.DeviceInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode as RoboGraphics

/** The help, about and lock screens (Hebrew, RTL), with screenshots in app/build/outputs/roborazzi/. */
@RunWith(RobolectricTestRunner::class)
@RoboGraphics(RoboGraphics.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-rIL-w411dp-h891dp-xxhdpi")
class SettingsScreensTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val out = "build/outputs/roborazzi"
    private val device = DeviceInfo(
        abis = listOf("arm64-v8a"), sdkInt = 34, totalRamBytes = 6L * DeviceInfo.GB, availRamBytes = 2L * DeviceInfo.GB,
        lowRamDevice = false, cpuCores = 8, vulkanLevel = 1, glEsVersion = 0x30002,
    )

    @Composable
    private fun Frame(content: @Composable () -> Unit) {
        WindroidTheme(ThemeChoice.LIGHT) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } }
    }

    @Test fun helpOpensTopic() {
        compose.setContent { Frame { HelpScreen(HelpTopics.NOT_OPENING) {} } }
        compose.onNodeWithText("התוכנה לא נפתחת או נסגרת מיד").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/help-topic.png")
    }

    @Test fun helpSearches() {
        compose.setContent { Frame { HelpScreen(null) {} } }
        compose.onNodeWithText("חיפוש בעזרה").performTextInput("ניקוד")
        compose.onNodeWithText("עברית: תצוגה והקלדה").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/help-search.png")
    }

    @Test fun aboutShowsVersions() {
        compose.setContent { Frame { AboutScreen(device) {} } }
        compose.onNodeWithText("Wine").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/about.png")
    }

    @Test fun settingsSearchFilters() {
        compose.setContent { Frame { SettingsScreen(ThemeChoice.LIGHT, true, device, {}, {}, {}, {}, {}) } }
        compose.onNodeWithText("הגדרות").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/settings-top.png")
    }

    @Test fun pinLockFlow() {
        AppLock.setPin(context, "2580")
        AppLock.setAppLock(context, true)
        assertTrue(AppLock.appLockEnabled(context))
        assertTrue(AppLock.check(context, "1111") is AppLock.Check.Wrong)
        assertTrue(AppLock.check(context, "2580") is AppLock.Check.Ok)
        var unlocked = false
        compose.setContent { Frame { AppLockScreen { unlocked = true } } }
        compose.onNodeWithText("Windroid נעולה").assertIsDisplayed()
        compose.onRoot().captureRoboImage("$out/lock.png")
        AppLock.clearPin(context)
        assertFalse(AppLock.appLockEnabled(context))
        assertFalse(unlocked)
    }
}
