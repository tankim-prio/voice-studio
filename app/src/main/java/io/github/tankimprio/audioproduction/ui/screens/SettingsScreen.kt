package io.github.tankimprio.audioproduction.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.MicMode
import io.github.tankimprio.audioproduction.data.RecordingSettings
import io.github.tankimprio.audioproduction.domain.audio.GapRules
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.StudioChip
import io.github.tankimprio.audioproduction.ui.screens.record.MicTestSheet
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import io.github.tankimprio.audioproduction.ui.screens.record.micName
import io.github.tankimprio.audioproduction.ui.screens.record.MicChooserSheet
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.tankimprio.audioproduction.BuildConfig
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.data.AppLanguageController
import io.github.tankimprio.audioproduction.data.AppSettings
import io.github.tankimprio.audioproduction.domain.settings.AppLanguage
import io.github.tankimprio.audioproduction.domain.settings.TextSize
import io.github.tankimprio.audioproduction.ui.components.SegmentedChoice
import io.github.tankimprio.audioproduction.domain.settings.ThemeMode
import io.github.tankimprio.audioproduction.ui.components.SectionTitle
import io.github.tankimprio.audioproduction.ui.components.SettingsRow
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons


/** Settings (blueprint Part 16): language, text size, theme, about. More settings arrive with later steps. */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    night: Boolean,
    languageController: AppLanguageController,
    onSetTheme: (ThemeMode) -> Unit,
    onSetTextScale: (Int) -> Unit,
    onOpenBackup: () -> Unit,
    onOpenHelp: () -> Unit,
) {
    var showAbout by rememberSaveable { mutableStateOf(false) }
    val currentLanguage = remember { languageController.current() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionTitle(stringResource(R.string.settings_section_appearance))
        // Language and text size change with one tap, no sheet (owner's decision).
        StudioCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.bodyLarge)
            val languages = listOf(AppLanguage.SYSTEM, AppLanguage.ENGLISH, AppLanguage.BANGLA)
            SegmentedChoice(
                options = languages.map { languageLabel(it) },
                selected = languages.indexOf(currentLanguage),
                // AppCompat stores the choice and redraws the app in the new language.
                onSelect = { i -> if (languages[i] != currentLanguage) languageController.set(languages[i]) },
                modifier = Modifier.padding(top = 8.dp),
            )
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Text(stringResource(R.string.settings_text_size), style = MaterialTheme.typography.bodyLarge)
            SegmentedChoice(
                options = TextSize.entries.map { stringResource(textSizeLabel(it)) },
                selected = TextSize.fromPercent(settings.textScalePercent).ordinal,
                onSelect = { i -> onSetTextScale(TextSize.entries[i].percent) },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        ThemeCard(night = night, onSetTheme = onSetTheme)

        SectionTitle(stringResource(R.string.settings_section_recording), Modifier.padding(top = 8.dp))
        RecordingSettingsCard()

        SectionTitle(stringResource(R.string.settings_section_app), Modifier.padding(top = 8.dp))
        SettingsRow(
            icon = StudioIcons.Save,
            title = stringResource(R.string.settings_backup),
            value = null,
            onClick = onOpenBackup,
        )
        SettingsRow(
            icon = StudioIcons.Dialogue,
            title = stringResource(R.string.settings_help),
            value = null,
            onClick = onOpenHelp,
        )
        SettingsRow(
            icon = StudioIcons.Info,
            title = stringResource(R.string.settings_about),
            value = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
            onClick = { showAbout = true },
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text(stringResource(R.string.app_name)) },
            text = {
                // Privacy statement and licence notices (Play Store policy, LGPL notice for LAME).
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME))
                    Text(stringResource(R.string.about_offline))
                    Text(stringResource(R.string.about_privacy))
                    Text(stringResource(R.string.about_licenses))
                    Text(stringResource(R.string.about_lame))
                }
            },
            confirmButton = {
                TextButton(onClick = { showAbout = false }) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
}

@Composable
private fun languageLabel(language: AppLanguage): String = when (language) {
    AppLanguage.ENGLISH -> stringResource(R.string.language_english)
    AppLanguage.BANGLA -> stringResource(R.string.language_bangla)
    AppLanguage.SYSTEM -> stringResource(R.string.language_default)
}

/** Day / Night choice; the same switch as the sun/moon button in the top bar. */
@Composable
private fun ThemeCard(night: Boolean, onSetTheme: (ThemeMode) -> Unit) {
    StudioCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(StudioIcons.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
        }
        Row(
            modifier = Modifier
                .padding(top = 12.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ThemeOption(
                label = stringResource(R.string.theme_day),
                icon = StudioIcons.Sun,
                selected = !night,
                onClick = { onSetTheme(ThemeMode.DAY) },
                modifier = Modifier.weight(1f),
            )
            ThemeOption(
                label = stringResource(R.string.theme_night),
                icon = StudioIcons.Moon,
                selected = night,
                onClick = { onSetTheme(ThemeMode.NIGHT) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ThemeOption(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedText = stringResource(R.string.state_selected)
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { if (selected) stateDescription = selectedText },
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
            // A check mark as well as colour, so the choice is clear without relying on colour.
            if (selected) {
                Icon(StudioIcons.Check, contentDescription = null, modifier = Modifier.padding(start = 6.dp).size(18.dp))
            }
        }
    }
}

fun textSizeLabel(size: TextSize): Int = when (size) {
    TextSize.SMALL -> R.string.text_size_small
    TextSize.MEDIUM -> R.string.text_size_medium
    TextSize.LARGE -> R.string.text_size_large
}

/** Recording and timeline defaults (blueprint Part 16 "Additional settings") and the microphone test. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingSettingsCard() {
    val container = LocalAppContainer.current
    val prefs = container.userPreferences
    val recording by prefs.recording.collectAsStateWithLifecycle(RecordingSettings())
    var micTest by remember { mutableStateOf(false) }
    var micChooser by remember { mutableStateOf(false) }
    StudioCard(Modifier.fillMaxWidth()) {
        SwitchLine(
            title = stringResource(R.string.settings_countdown),
            checked = recording.countdown,
            onChange = { on -> container.appScope.launch { prefs.setCountdown(on) } },
        )
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
        // Set mic (owner's decision): every connected microphone by its own name; the choice is remembered.
        val chosenMic = remember(recording.mic, micChooser) { container.recorder.deviceFor(recording.mic) }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { micChooser = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.settings_set_mic), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                chosenMic?.let { micName(it) } ?: stringResource(R.string.mic_choose),
                style = MaterialTheme.typography.bodyMedium,
                color = StudioTheme.colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp).weight(1f, fill = false),
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
        // Normal is the default (owner's decision): the raw studio input is too quiet on many phones.
        Text(stringResource(R.string.settings_mic_mode), style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            MicMode.entries.forEach { mode ->
                StudioChip(
                    stringResource(if (mode == MicMode.NORMAL) R.string.settings_mic_normal else R.string.settings_mic_studio),
                    recording.micMode == mode,
                    { container.appScope.launch { prefs.setMicMode(mode) } },
                )
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SwitchLine(
            title = stringResource(R.string.settings_auto_level),
            checked = recording.autoLevel,
            onChange = { on -> container.appScope.launch { prefs.setAutoLevel(on) } },
        )
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text(stringResource(R.string.settings_default_gap), style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            GapRules.PRESETS_MS.forEach { ms ->
                StudioChip(GapRules.format(ms), recording.defaultGapMs == ms, { container.appScope.launch { prefs.setDefaultGap(ms) } })
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
        SwitchLine(
            title = stringResource(R.string.settings_trim_default),
            checked = recording.trimSilence,
            onChange = { on -> container.appScope.launch { prefs.setTrimSilence(on) } },
        )
        HorizontalDivider(Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
        QuietButton(
            text = stringResource(R.string.record_mic_test),
            icon = StudioIcons.Headphones,
            onClick = { micTest = true },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    if (micChooser) {
        MicChooserSheet(
            isSelected = { (it?.key ?: "") == recording.mic },
            onSelect = { device -> container.appScope.launch { prefs.setMic(device?.key.orEmpty()) } },
            onMicTest = { micChooser = false; micTest = true },
            onDismiss = { micChooser = false },
        )
    }
    if (micTest) MicTestSheet(deviceId = container.recorder.deviceFor(recording.mic)?.id, onDismiss = { micTest = false })
}

@Composable
private fun SwitchLine(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}
