package io.github.tankimprio.audioproduction.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tankimprio.audioproduction.domain.settings.ThemeMode

// Material "primary" is used for text, icons and selection marks, so on navy it is a lighter blue
// that stays readable. Filled action buttons always use ActionBlue (see StudioColors.action).
private val DayColors = lightColorScheme(
    primary = DayActionBlack,
    onPrimary = Color.White,
    primaryContainer = DaySelected,
    onPrimaryContainer = DayText,
    secondary = DaySecondaryText,
    secondaryContainer = DaySelected,
    onSecondaryContainer = DayText,
    error = DayRedText,
    onError = Color.White,
    background = DayBackground,
    onBackground = DayText,
    surface = DayCard,
    onSurface = DayText,
    surfaceVariant = DayCard,
    onSurfaceVariant = DaySecondaryText,
    surfaceContainer = DayCard,
    surfaceContainerLow = DayCard,
    surfaceContainerHigh = DayCard,
    surfaceContainerHighest = DayCard,
    outline = DayOutlineStrong,
    outlineVariant = DayOutline,
)

private val NightColors = darkColorScheme(
    primary = NightAccent,
    onPrimary = NightBackground,
    primaryContainer = NightSelected,
    onPrimaryContainer = NightText,
    secondary = NightSecondaryText,
    secondaryContainer = NightSelected,
    onSecondaryContainer = NightText,
    error = NightRedText,
    onError = NightBackground,
    background = NightBackground,
    onBackground = NightText,
    surface = NightCard,
    onSurface = NightText,
    surfaceVariant = NightCard,
    onSurfaceVariant = NightSecondaryText,
    surfaceContainer = NightCard,
    surfaceContainerLow = NightCard,
    surfaceContainerHigh = NightCard,
    surfaceContainerHighest = NightCard,
    outline = NightOutlineStrong,
    outlineVariant = NightOutline,
)

/** Colours outside the Material scheme: action and record buttons, and status meanings. */
@Immutable
data class StudioColors(
    val action: Color,
    val onAction: Color,
    val record: Color,
    val onRecord: Color,
    /** The scene screen's Start recording button (owner's decision): black by day, yellow at night. */
    val startRecord: Color,
    val onStartRecord: Color,
    val successText: Color,
    val warningText: Color,
    val dangerText: Color,
    val neutral: Color,
    /** Accent for selections, playhead and waveforms (blue at night, black by day). */
    val accent: Color,
)

private val DayStudioColors = StudioColors(
    action = DayActionBlack,
    onAction = Color.White,
    record = RecordRed,
    onRecord = Color.White,
    startRecord = DayActionBlack,
    onStartRecord = Color.White,
    successText = DayGreenText,
    warningText = DayGoldText,
    dangerText = DayRedText,
    neutral = NeutralGrey,
    accent = ActionBlue,
)

private val NightStudioColors = StudioColors(
    action = NightAccent,
    onAction = NightBackground,
    record = RecordRed,
    onRecord = Color.White,
    startRecord = NightAccent,
    onStartRecord = NightBackground,
    successText = NightGreenText,
    warningText = NightGoldText,
    dangerText = NightRedText,
    neutral = NeutralGrey,
    accent = NightAccent,
)

private val LocalStudioColors = staticCompositionLocalOf { DayStudioColors }

object StudioTheme {
    val colors: StudioColors
        @Composable @ReadOnlyComposable get() = LocalStudioColors.current
}

private val StudioShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

private val BaseTypography = Typography()

private val StudioTypography = BaseTypography.copy(
    headlineSmall = BaseTypography.headlineSmall.copy(fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = BaseTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

/** Resolves the saved theme into day (false) or night (true). */
@Composable
fun ThemeMode.isNight(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DAY -> false
    ThemeMode.NIGHT -> true
}

@Composable
fun VoiceStudioTheme(
    night: Boolean,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalStudioColors provides if (night) NightStudioColors else DayStudioColors) {
        MaterialTheme(
            colorScheme = if (night) NightColors else DayColors,
            typography = StudioTypography,
            shapes = StudioShapes,
            content = content,
        )
    }
}
