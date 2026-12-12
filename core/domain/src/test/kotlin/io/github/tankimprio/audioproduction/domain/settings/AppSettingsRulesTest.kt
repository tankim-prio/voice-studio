package io.github.tankimprio.audioproduction.domain.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeTest {
    @Test
    fun toggleGoesToTheOppositeOfWhatIsShown() {
        assertEquals(ThemeMode.DAY, ThemeMode.NIGHT.toggled(currentlyNight = true))
        assertEquals(ThemeMode.NIGHT, ThemeMode.DAY.toggled(currentlyNight = false))
        // First launch follows the phone; the toggle then stores an explicit choice.
        assertEquals(ThemeMode.DAY, ThemeMode.SYSTEM.toggled(currentlyNight = true))
        assertEquals(ThemeMode.NIGHT, ThemeMode.SYSTEM.toggled(currentlyNight = false))
    }

    @Test
    fun unknownStoredValueFallsBackToSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored("PURPLE"))
        assertEquals(ThemeMode.NIGHT, ThemeMode.fromStored("NIGHT"))
    }
}

class AppLanguageTest {
    @Test
    fun parsesLanguageTagsWithRegions() {
        assertEquals(AppLanguage.BANGLA, AppLanguage.fromTag("bn-BD"))
        assertEquals(AppLanguage.BANGLA, AppLanguage.fromTag("bn_IN"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en-US"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("EN"))
    }

    @Test
    fun emptyOrUnsupportedMeansFollowThePhone() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("fr-FR"))
    }
}

class TextScaleTest {
    @Test
    fun defaultIsOneHundredPercent() {
        assertEquals(100, TextScale.fromStored(null))
        assertEquals(1.0f, TextScale.factor(TextScale.DEFAULT_PERCENT), 0.0001f)
    }

    @Test
    fun valuesStayWithinEightyFiveToOneHundredForty() {
        assertEquals(85, TextScale.fromStored(10))
        assertEquals(140, TextScale.fromStored(500))
        assertEquals(140, TextScale.increase(140))
        assertEquals(85, TextScale.decrease(85))
    }

    @Test
    fun stepsAreFivePercentAndSnapToTheGrid() {
        assertEquals(105, TextScale.increase(100))
        assertEquals(95, TextScale.decrease(100))
        assertEquals(110, TextScale.increase(107))
        assertEquals(100, TextScale.decrease(107))
    }

    @Test
    fun buttonsAreDisabledAtTheLimits() {
        assertFalse(TextScale.canIncrease(140))
        assertFalse(TextScale.canDecrease(85))
        assertTrue(TextScale.canIncrease(100))
        assertTrue(TextScale.canDecrease(100))
    }
}

class TextSizeTest {
    @org.junit.Test
    fun `three sizes and old saved values map to the nearest`() {
        org.junit.Assert.assertEquals(TextSize.MEDIUM, TextSize.fromPercent(null))
        org.junit.Assert.assertEquals(TextSize.SMALL, TextSize.fromPercent(85))
        org.junit.Assert.assertEquals(TextSize.MEDIUM, TextSize.fromPercent(105))
        org.junit.Assert.assertEquals(TextSize.LARGE, TextSize.fromPercent(140))
        TextSize.entries.forEach { org.junit.Assert.assertEquals(it.percent, TextScale.coerce(it.percent)) }
    }
}
