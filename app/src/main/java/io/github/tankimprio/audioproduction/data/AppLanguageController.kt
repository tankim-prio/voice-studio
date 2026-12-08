package io.github.tankimprio.audioproduction.data

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import io.github.tankimprio.audioproduction.domain.settings.AppLanguage

/**
 * Switches the interface language using AndroidX per-app locales.
 * The choice is stored by AppCompat itself (and by Android 13+ in the phone's settings).
 */
class AppLanguageController {

    fun current(): AppLanguage {
        val locales = AppCompatDelegate.getApplicationLocales()
        return if (locales.isEmpty) AppLanguage.SYSTEM else AppLanguage.fromTag(locales[0]?.toLanguageTag())
    }

    fun set(language: AppLanguage) {
        val locales = language.tag
            ?.let { LocaleListCompat.forLanguageTags(it) }
            ?: LocaleListCompat.getEmptyLocaleList()
        AppCompatDelegate.setApplicationLocales(locales)
    }
}
