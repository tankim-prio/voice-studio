package io.github.tankimprio.audioproduction.ui.theme

import androidx.compose.ui.graphics.Color

// Blueprint palette (Part 03 and Part 41). Fixed values — never wallpaper-based dynamic colour.
val NightBackground = Color(0xFF0B1425)
val NightCard = Color(0xFF152238)
val NightText = Color(0xFFEDF2FA)
val DayBackground = Color(0xFFEDE2CF)
val DayCard = Color(0xFFF4EBDD)
val DayText = Color(0xFF172338)

/** Create / Save / Continue / Confirm / Export buttons (white text: contrast 8.3 : 1). */
val ActionBlue = Color(0xFF254E87)

/** Owner decision: in day mode every filled button is black (white text: contrast 18 : 1). */
val DayActionBlack = Color(0xFF111418)

/** Record and destructive Delete (white text: contrast 4.5 : 1). */
val RecordRed = Color(0xFFDC3545)
val SuccessGreen = Color(0xFF288B62)
val WarningGold = Color(0xFFD1A04A)

/** Status colours used the same way on every screen (owner decision): working, done, problem. */
val StatusWorking = WarningGold // with black text (contrast 9 : 1)
val StatusDone = SuccessGreen // with white text (contrast 4.6 : 1)
val StatusProblem = RecordRed // with white text (contrast 4.5 : 1)

/** Decorative only (lines, inactive marks): too low contrast for text on either background. */
val NeutralGrey = Color(0xFF718096)

// Supporting tones chosen so text keeps at least 4.5 : 1 contrast (WCAG AA).
val DaySecondaryText = Color(0xFF4E5868)
val DayOutline = Color(0xFFCDBFA6)
val DayOutlineStrong = Color(0xFF8C8170)
val DaySelected = Color(0xFFE0D2B8)
val DayRedText = Color(0xFFB42A37)
val DayGreenText = Color(0xFF1F7A54)
val DayGoldText = Color(0xFF8A5F12)

val NightSecondaryText = Color(0xFFA9B5C8)
// Warm yellow accent at night (owner's decision): buttons, selections, playhead, links.
val NightAccent = Color(0xFFF2C14E)
val NightOutline = Color(0xFF263651)
val NightOutlineStrong = Color(0xFF55657F)
val NightSelected = Color(0xFF3B3424)
val NightRedText = Color(0xFFF2828D)
val NightGreenText = Color(0xFF5CC79A)
val NightGoldText = Color(0xFFD1A04A)

/**
 * One colour per character for the initials circle (owner's decision), muted enough for both themes and
 * always with dark initials. No purple (design rule).
 */
val CharacterColors = listOf(
    Color(0xFF5CC79A), // green
    Color(0xFFF2C14E), // yellow
    Color(0xFF7FB3F0), // sky
    Color(0xFFF2828D), // coral
    Color(0xFF4FC3C7), // teal
    Color(0xFFF39C5A), // orange
    Color(0xFFB5D67A), // lime
    Color(0xFFE9A6C9), // rose
)
val CharacterInitialsText = Color(0xFF0B1425)
