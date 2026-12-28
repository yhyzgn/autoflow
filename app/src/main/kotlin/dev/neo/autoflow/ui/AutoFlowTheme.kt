package dev.neo.autoflow.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

enum class ThemeMode(val label: String) {
    FOLLOW_SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
}

enum class ThemePalette(
    val label: String,
    val subtitle: String,
    val previewPrimary: Color,
    val previewContainer: Color,
) {
    SLATE_BLUE("晴空靛蓝", "清爽通透", Color(0xFF2563EB), Color(0xFFDBEAFE)),
    PINE_TEAL("青松黛绿", "沉静自然", Color(0xFF0F766E), Color(0xFFCCFBF1)),
    WARM_AMBER("暖陶琥珀", "温润舒展", Color(0xFFB45309), Color(0xFFFEF3C7)),
    INDIGO_MIST("暮霭星紫", "柔和克制", Color(0xFF5B4BC4), Color(0xFFEDE9FE)),
}

data class AppearanceSettings(
    val mode: ThemeMode = ThemeMode.FOLLOW_SYSTEM,
    val palette: ThemePalette = ThemePalette.SLATE_BLUE,
)

internal object AutoFlowThemeStore {
    private const val PREF_NAME = "autoflow_appearance"
    private const val KEY_MODE = "theme_mode"
    private const val KEY_PALETTE = "theme_palette"

    fun load(context: Context): AppearanceSettings {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val mode = prefs.getString(KEY_MODE, null)?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.FOLLOW_SYSTEM
        val palette = prefs.getString(KEY_PALETTE, null)?.let { runCatching { ThemePalette.valueOf(it) }.getOrNull() }
            ?: ThemePalette.SLATE_BLUE
        return AppearanceSettings(mode, palette)
    }

    fun save(context: Context, settings: AppearanceSettings) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, settings.mode.name)
            .putString(KEY_PALETTE, settings.palette.name)
            .apply()
    }
}

private val SlateBlueLight = lightColorScheme(
    primary = Color(0xFF2563EB), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDBEAFE), onPrimaryContainer = Color(0xFF172554),
    secondary = Color(0xFF475569), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8EEF6), onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF0F766E), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD1FAE5), onTertiaryContainer = Color(0xFF064E3B),
    background = Color(0xFFF6F8FB), onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE6ECF4), onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF2F5FA),
    surfaceContainer = Color(0xFFECEFF6), surfaceContainerHigh = Color(0xFFE4E9F2),
    surfaceContainerHighest = Color(0xFFDCE3EE),
    outline = Color(0xFF64748B), outlineVariant = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2), onErrorContainer = Color(0xFF7F1D1D),
    surfaceTint = Color(0xFF2563EB), inversePrimary = Color(0xFF93C5FD),
    inverseSurface = Color(0xFF1E293B), inverseOnSurface = Color(0xFFF8FAFC),
)

private val SlateBlueDark = darkColorScheme(
    primary = Color(0xFF7AB3FF), onPrimary = Color(0xFF0B254D),
    primaryContainer = Color(0xFF1B3A6B), onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF94A3B8), onSecondary = Color(0xFF1E293B),
    secondaryContainer = Color(0xFF222D3D), onSecondaryContainer = Color(0xFFE2E8F0),
    tertiary = Color(0xFF5EEAD4), onTertiary = Color(0xFF042F2E),
    tertiaryContainer = Color(0xFF13403B), onTertiaryContainer = Color(0xFFCCFBF1),
    background = Color(0xFF0D1117), onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF131922), onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF232C3B), onSurfaceVariant = Color(0xFF9FB0C3),
    surfaceContainerLowest = Color(0xFF151C26), surfaceContainerLow = Color(0xFF1A2230),
    surfaceContainer = Color(0xFF202938), surfaceContainerHigh = Color(0xFF283244),
    surfaceContainerHighest = Color(0xFF313D52),
    outline = Color(0xFF6E7F96), outlineVariant = Color(0xFF334155),
    error = Color(0xFFFCA5A5), onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF5C1919), onErrorContainer = Color(0xFFFEE2E2),
    surfaceTint = Color(0xFF7AB3FF), inversePrimary = Color(0xFF2563EB),
    inverseSurface = Color(0xFFE6EDF3), inverseOnSurface = Color(0xFF0F172A),
)

private val PineTealLight = lightColorScheme(
    primary = Color(0xFF0F766E), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCFBF1), onPrimaryContainer = Color(0xFF0F3D39),
    secondary = Color(0xFF4B635E), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4EFEC), onSecondaryContainer = Color(0xFF1B302C),
    tertiary = Color(0xFF1D4ED8), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCEAFE), onTertiaryContainer = Color(0xFF1E3A8A),
    background = Color(0xFFF5F8F7), onBackground = Color(0xFF111C1A),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF111C1A),
    surfaceVariant = Color(0xFFE3ECEA), onSurfaceVariant = Color(0xFF465955),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF0F5F3),
    surfaceContainer = Color(0xFFE9F0EE), surfaceContainerHigh = Color(0xFFE0EAE7),
    surfaceContainerHighest = Color(0xFFD7E3DF),
    outline = Color(0xFF647A75), outlineVariant = Color(0xFFC5D5D0),
    error = Color(0xFFDC2626), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2), onErrorContainer = Color(0xFF7F1D1D),
    surfaceTint = Color(0xFF0F766E), inversePrimary = Color(0xFF5EEAD4),
    inverseSurface = Color(0xFF1D2B28), inverseOnSurface = Color(0xFFF4F8F7),
)

private val PineTealDark = darkColorScheme(
    primary = Color(0xFF5EEAD4), onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF114B46), onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = Color(0xFF9FB8B2), onSecondary = Color(0xFF172B27),
    secondaryContainer = Color(0xFF20332F), onSecondaryContainer = Color(0xFFDCECE8),
    tertiary = Color(0xFF93C5FD), onTertiary = Color(0xFF0F274D),
    tertiaryContainer = Color(0xFF1B3A6B), onTertiaryContainer = Color(0xFFDBEAFE),
    background = Color(0xFF0D1413), onBackground = Color(0xFFE3ECEA),
    surface = Color(0xFF131D1B), onSurface = Color(0xFFE3ECEA),
    surfaceVariant = Color(0xFF21302D), onSurfaceVariant = Color(0xFF9CB4AE),
    surfaceContainerLowest = Color(0xFF141F1D), surfaceContainerLow = Color(0xFF192624),
    surfaceContainer = Color(0xFF1F2E2B), surfaceContainerHigh = Color(0xFF273835),
    surfaceContainerHighest = Color(0xFF314440),
    outline = Color(0xFF6D857F), outlineVariant = Color(0xFF334945),
    error = Color(0xFFFCA5A5), onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF5C1919), onErrorContainer = Color(0xFFFEE2E2),
    surfaceTint = Color(0xFF5EEAD4), inversePrimary = Color(0xFF0F766E),
    inverseSurface = Color(0xFFE3ECEA), inverseOnSurface = Color(0xFF111C1A),
)

private val WarmAmberLight = lightColorScheme(
    primary = Color(0xFFB45309), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFEF3C7), onPrimaryContainer = Color(0xFF5C2804),
    secondary = Color(0xFF6B5B4E), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF3ECE4), onSecondaryContainer = Color(0xFF2E241C),
    tertiary = Color(0xFF15803D), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCFCE7), onTertiaryContainer = Color(0xFF14532D),
    background = Color(0xFFFAF7F2), onBackground = Color(0xFF1F1A17),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1F1A17),
    surfaceVariant = Color(0xFFEFE9E1), onSurfaceVariant = Color(0xFF5E534A),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF6F2EC),
    surfaceContainer = Color(0xFFF0EAE1), surfaceContainerHigh = Color(0xFFE9E1D6),
    surfaceContainerHighest = Color(0xFFE1D8CA),
    outline = Color(0xFF837569), outlineVariant = Color(0xFFD6CBC0),
    error = Color(0xFFDC2626), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2), onErrorContainer = Color(0xFF7F1D1D),
    surfaceTint = Color(0xFFB45309), inversePrimary = Color(0xFFFBBF24),
    inverseSurface = Color(0xFF2E2722), inverseOnSurface = Color(0xFFFAF7F2),
)

private val WarmAmberDark = darkColorScheme(
    primary = Color(0xFFFBBF24), onPrimary = Color(0xFF422006),
    primaryContainer = Color(0xFF5C3409), onPrimaryContainer = Color(0xFFFEF3C7),
    secondary = Color(0xFFC9B9AA), onSecondary = Color(0xFF2C221A),
    secondaryContainer = Color(0xFF332A23), onSecondaryContainer = Color(0xFFEFE6DC),
    tertiary = Color(0xFF6EE7B7), onTertiary = Color(0xFF064E3B),
    tertiaryContainer = Color(0xFF144230), onTertiaryContainer = Color(0xFFD1FAE5),
    background = Color(0xFF151210), onBackground = Color(0xFFEFE9E3),
    surface = Color(0xFF1C1815), onSurface = Color(0xFFEFE9E3),
    surfaceVariant = Color(0xFF2F2823), onSurfaceVariant = Color(0xFFBAAEA3),
    surfaceContainerLowest = Color(0xFF1E1A17), surfaceContainerLow = Color(0xFF25201C),
    surfaceContainer = Color(0xFF2C2621), surfaceContainerHigh = Color(0xFF352E28),
    surfaceContainerHighest = Color(0xFF403831),
    outline = Color(0xFF877A6F), outlineVariant = Color(0xFF493F37),
    error = Color(0xFFFCA5A5), onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF5C1919), onErrorContainer = Color(0xFFFEE2E2),
    surfaceTint = Color(0xFFFBBF24), inversePrimary = Color(0xFFB45309),
    inverseSurface = Color(0xFFEFE9E3), inverseOnSurface = Color(0xFF1F1A17),
)

private val IndigoMistLight = lightColorScheme(
    primary = Color(0xFF5B4BC4), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDE9FE), onPrimaryContainer = Color(0xFF2E1F7A),
    secondary = Color(0xFF5A5673), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFECEBF5), onSecondaryContainer = Color(0xFF232038),
    tertiary = Color(0xFF0F766E), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCCFBF1), onTertiaryContainer = Color(0xFF115E59),
    background = Color(0xFFF7F6FB), onBackground = Color(0xFF161423),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF161423),
    surfaceVariant = Color(0xFFE9E7F4), onSurfaceVariant = Color(0xFF524E69),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF3F1FA),
    surfaceContainer = Color(0xFFECEAF5), surfaceContainerHigh = Color(0xFFE4E1F0),
    surfaceContainerHighest = Color(0xFFDCD8EA),
    outline = Color(0xFF74708C), outlineVariant = Color(0xFFCCC8DF),
    error = Color(0xFFDC2626), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFEE2E2), onErrorContainer = Color(0xFF7F1D1D),
    surfaceTint = Color(0xFF5B4BC4), inversePrimary = Color(0xFFC4B5FD),
    inverseSurface = Color(0xFF242136), inverseOnSurface = Color(0xFFF7F6FB),
)

private val IndigoMistDark = darkColorScheme(
    primary = Color(0xFFB4A8FF), onPrimary = Color(0xFF231766),
    primaryContainer = Color(0xFF332775), onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = Color(0xFFB6B1CF), onSecondary = Color(0xFF221F36),
    secondaryContainer = Color(0xFF29263D), onSecondaryContainer = Color(0xFFE8E6F5),
    tertiary = Color(0xFF5EEAD4), onTertiary = Color(0xFF042F2E),
    tertiaryContainer = Color(0xFF13403B), onTertiaryContainer = Color(0xFFCCFBF1),
    background = Color(0xFF100F17), onBackground = Color(0xFFEAE8F5),
    surface = Color(0xFF171522), onSurface = Color(0xFFEAE8F5),
    surfaceVariant = Color(0xFF28253A), onSurfaceVariant = Color(0xFFAFAAC7),
    surfaceContainerLowest = Color(0xFF181624), surfaceContainerLow = Color(0xFF1F1C2D),
    surfaceContainer = Color(0xFF252236), surfaceContainerHigh = Color(0xFF2E2A42),
    surfaceContainerHighest = Color(0xFF38344F),
    outline = Color(0xFF7D7898), outlineVariant = Color(0xFF413D59),
    error = Color(0xFFFCA5A5), onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF5C1919), onErrorContainer = Color(0xFFFEE2E2),
    surfaceTint = Color(0xFFB4A8FF), inversePrimary = Color(0xFF5B4BC4),
    inverseSurface = Color(0xFFEAE8F5), inverseOnSurface = Color(0xFF161423),
)

private fun colorSchemeFor(palette: ThemePalette, dark: Boolean): ColorScheme = when (palette) {
    ThemePalette.SLATE_BLUE -> if (dark) SlateBlueDark else SlateBlueLight
    ThemePalette.PINE_TEAL -> if (dark) PineTealDark else PineTealLight
    ThemePalette.WARM_AMBER -> if (dark) WarmAmberDark else WarmAmberLight
    ThemePalette.INDIGO_MIST -> if (dark) IndigoMistDark else IndigoMistLight
}

private val AutoFlowTypography = Typography(
    headlineLarge = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.35).sp),
    headlineMedium = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 13.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
)

private val AutoFlowShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun AutoFlowTheme(
    appearance: AppearanceSettings = AppearanceSettings(),
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (appearance.mode) {
        ThemeMode.FOLLOW_SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            view.context.findActivity()?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(
        colorScheme = colorSchemeFor(appearance.palette, dark),
        typography = AutoFlowTypography,
        shapes = AutoFlowShapes,
        content = content,
    )
}
