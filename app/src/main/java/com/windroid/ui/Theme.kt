package com.windroid.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private val Blue = Color(0xFF1565C0)

private val LightColors = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF001A41),
    secondary = Color(0xFF2E7D32),
    secondaryContainer = Color(0xFFD7F0D8),
    onSecondaryContainer = Color(0xFF0A2E0C),
    tertiary = Color(0xFF6A4FA3),
    background = Color(0xFFF7F8FC),
    surface = Color(0xFFF7F8FC),
    surfaceVariant = Color(0xFFE3E7EF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F3F9),
    surfaceContainer = Color(0xFFEBEEF5),
    surfaceContainerHigh = Color(0xFFE5E8F0),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFF9DEDC),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA8C7FF),
    onPrimary = Color(0xFF002F67),
    primaryContainer = Color(0xFF0D4A9A),
    secondary = Color(0xFF8BD68F),
    secondaryContainer = Color(0xFF1E5221),
    background = Color(0xFF111318),
    surface = Color(0xFF111318),
)

enum class ThemeChoice { LIGHT, DARK, SYSTEM }

/** Main colour of the app. Each has a light-theme and a dark-theme variant with readable contrast. */
enum class AccentColor(
    val light: Long, val lightContainer: Long, val onLightContainer: Long,
    val dark: Long, val onDark: Long, val darkContainer: Long,
) {
    BLUE(0xFF1565C0, 0xFFD6E4FF, 0xFF001A41, 0xFFA8C7FF, 0xFF002F67, 0xFF0D4A9A),
    TEAL(0xFF00696B, 0xFFB2EFEF, 0xFF002020, 0xFF7FD5D6, 0xFF003738, 0xFF004F51),
    GREEN(0xFF2E7D32, 0xFFC8E6C9, 0xFF0A2E0C, 0xFF8BD68F, 0xFF0A3910, 0xFF1E5221),
    PURPLE(0xFF6A4FA3, 0xFFE9DDFF, 0xFF22005D, 0xFFD0BCFF, 0xFF381E72, 0xFF4F378B),
    ORANGE(0xFFA04100, 0xFFFFDBCA, 0xFF341100, 0xFFFFB68F, 0xFF552000, 0xFF7A3000),
    ROSE(0xFFA3305A, 0xFFFFD9E2, 0xFF3E001B, 0xFFFFB1C8, 0xFF5E1133, 0xFF7F1A44),
}

/** Text size steps (multiplies the phone's own font scale). */
enum class TextSize(val scale: Float) { NORMAL(1f), LARGE(1.15f), LARGER(1.3f) }

/** Look-and-feel choices besides light/dark, applied to every screen immediately. */
data class Appearance(
    val accent: AccentColor = AccentColor.BLUE,
    val pureBlack: Boolean = false,
    val textSize: TextSize = TextSize.NORMAL,
    /** Simple mode: everything (buttons, spacing, text) is drawn larger. */
    val largeTouch: Boolean = false,
    val highContrast: Boolean = false,
)

object AppearanceStore {
    private const val KEY_ACCENT = "windroid_accent"
    private const val KEY_BLACK = "windroid_pure_black"
    private const val KEY_TEXT = "windroid_text_size"
    private const val KEY_TOUCH = "windroid_large_touch"
    private const val KEY_CONTRAST = "windroid_high_contrast"
    private var flow: MutableStateFlow<Appearance>? = null

    @Synchronized
    fun state(context: Context): StateFlow<Appearance> = flow ?: MutableStateFlow(load(context)).also { flow = it }

    fun load(context: Context): Appearance {
        val p = PreferenceManager.getDefaultSharedPreferences(context)
        return Appearance(
            accent = runCatching { AccentColor.valueOf(p.getString(KEY_ACCENT, null) ?: "") }.getOrDefault(AccentColor.BLUE),
            pureBlack = p.getBoolean(KEY_BLACK, false),
            textSize = runCatching { TextSize.valueOf(p.getString(KEY_TEXT, null) ?: "") }.getOrDefault(TextSize.NORMAL),
            largeTouch = p.getBoolean(KEY_TOUCH, false),
            highContrast = p.getBoolean(KEY_CONTRAST, false),
        )
    }

    fun update(context: Context, change: (Appearance) -> Appearance) {
        val next = change(state(context).value)
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString(KEY_ACCENT, next.accent.name).putBoolean(KEY_BLACK, next.pureBlack)
            .putString(KEY_TEXT, next.textSize.name).putBoolean(KEY_TOUCH, next.largeTouch)
            .putBoolean(KEY_CONTRAST, next.highContrast).apply()
        (state(context) as MutableStateFlow).value = next
    }
}

private fun colorScheme(dark: Boolean, a: Appearance): ColorScheme {
    val c = a.accent
    var scheme = if (dark) DarkColors.copy(
        primary = Color(c.dark), onPrimary = Color(c.onDark), primaryContainer = Color(c.darkContainer), onPrimaryContainer = Color(0xFFFFFFFF),
    ) else LightColors.copy(
        primary = Color(c.light), primaryContainer = Color(c.lightContainer), onPrimaryContainer = Color(c.onLightContainer),
    )
    if (dark && a.pureBlack) scheme = scheme.copy(
        background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF0B0B0D), surfaceContainer = Color(0xFF121215), surfaceContainerHigh = Color(0xFF1A1A1E),
        surfaceContainerHighest = Color(0xFF222226),
    )
    if (a.highContrast) scheme = if (dark) scheme.copy(
        onSurface = Color.White, onBackground = Color.White, onSurfaceVariant = Color(0xFFE6E6EA),
        outline = Color(0xFFC0C0C8), outlineVariant = Color(0xFF8E8E96),
    ) else scheme.copy(
        onSurface = Color.Black, onBackground = Color.Black, onSurfaceVariant = Color(0xFF26282E),
        outline = Color(0xFF3C3F46), outlineVariant = Color(0xFF6B6E76),
    )
    return scheme
}

@Composable
fun WindroidTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val appearance by remember { AppearanceStore.state(context) }.collectAsState()
    val dark = when (choice) {
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
    }
    val density = LocalDensity.current
    val scaled = remember(density, appearance.textSize, appearance.largeTouch) {
        val touch = if (appearance.largeTouch) 1.12f else 1f
        Density(density.density * touch, density.fontScale * appearance.textSize.scale)
    }
    CompositionLocalProvider(LocalDensity provides scaled) {
        MaterialTheme(
            colorScheme = colorScheme(dark, appearance),
            shapes = Shapes(
                small = RoundedCornerShape(8.dp),
                medium = RoundedCornerShape(14.dp),
                large = RoundedCornerShape(20.dp),
            ),
            content = content,
        )
    }
}
