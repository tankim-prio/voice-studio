package io.github.tankimprio.audioproduction.ui.screens.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.SceneAudio
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.domain.audio.VoicePreset
import io.github.tankimprio.audioproduction.domain.audio.VoiceProfile
import io.github.tankimprio.audioproduction.domain.project.NameRules
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.PhotoAvatar
import io.github.tankimprio.audioproduction.ui.components.PlannedNotice
import io.github.tankimprio.audioproduction.ui.components.PlayButton
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.SectionHeader
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.StudioChip
import io.github.tankimprio.audioproduction.ui.components.ValueSlider
import io.github.tankimprio.audioproduction.ui.components.signedDb
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.label
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun VoicePreset.label(): String = stringResource(
    when (this) {
        VoicePreset.NATURAL -> R.string.preset_natural
        VoicePreset.WARM -> R.string.preset_warm
        VoicePreset.DEEP -> R.string.preset_deep
        VoicePreset.SOFT -> R.string.preset_soft
        VoicePreset.BRIGHT -> R.string.preset_bright
        VoicePreset.CUSTOM -> R.string.preset_custom
    },
)

/**
 * A character's voice settings (blueprint Part 06): a tone preset or custom bass / mid / treble and level,
 * with an A/B preview on one of the character's own takes. The takes themselves are never changed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceProfileScreen(projectId: String, characterId: String, onGone: () -> Unit) {
    val container = LocalAppContainer.current
    val player = container.player
    val characters = rememberLoaded(projectId) { container.projects.characters(projectId) }
    val saved = rememberLoaded(characterId) { container.takes.voiceProfile(characterId) }
    val playerState by player.state.collectAsStateWithLifecycle()
    val preview by produceState<File?>(null, characterId) { value = container.takes.previewTake(characterId) }
    var edited by remember { mutableStateOf<VoiceProfile?>(null) }
    var justSaved by remember { mutableStateOf(false) }

    DisposableEffect(Unit) { onDispose { player.stop() } }

    if (characters == null || saved == null) return
    val character = characters.value.firstOrNull { it.id == characterId }
    if (character == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    val profile = edited ?: saved.value
    val dirty = edited != null && edited != saved.value
    fun change(p: VoiceProfile) {
        edited = p
        justSaved = false
        // The preview is rebuilt with the new settings the next time Play is pressed.
        if (player.state.value.key == "voice:b") player.stop()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StudioCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PhotoAvatar(character.photo, NameRules.initials(character.name), size = 52, colorIndex = character.order)
                Column(Modifier.weight(1f)) {
                    Text(character.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    Text(
                        "${character.role.label()} · ${character.gender.label()} · ${character.ageGroup.label()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        StudioCard(Modifier.fillMaxWidth()) {
            SectionHeader(stringResource(R.string.voice_presets))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                VoicePreset.entries.filter { it != VoicePreset.CUSTOM }.forEach { preset ->
                    StudioChip(preset.label(), profile.preset == preset, { change(preset.profile()) })
                }
                if (profile.preset == VoicePreset.CUSTOM) StudioChip(VoicePreset.CUSTOM.label(), true, {})
            }
            Text(
                stringResource(R.string.voice_presets_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        StudioCard(Modifier.fillMaxWidth()) {
            SectionHeader(stringResource(R.string.voice_tone))
            val step = VoiceProfile.STEP_DB
            ValueSlider(stringResource(R.string.voice_bass), profile.bassDb, VoiceProfile.EQ_RANGE, step, signedDb(profile.bassDb), { change(profile.edited(bass = it)) })
            ValueSlider(stringResource(R.string.voice_mid), profile.midDb, VoiceProfile.EQ_RANGE, step, signedDb(profile.midDb), { change(profile.edited(mid = it)) })
            ValueSlider(stringResource(R.string.voice_treble), profile.trebleDb, VoiceProfile.EQ_RANGE, step, signedDb(profile.trebleDb), { change(profile.edited(treble = it)) })
            ValueSlider(stringResource(R.string.voice_level), profile.gainDb, VoiceProfile.GAIN_RANGE, step, signedDb(profile.gainDb), { change(profile.edited(gain = it)) })
        }

        StudioCard(Modifier.fillMaxWidth()) {
            SectionHeader(stringResource(R.string.voice_preview))
            val file = preview
            if (file == null) {
                Text(
                    stringResource(R.string.voice_preview_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            } else {
                PreviewRow(
                    label = stringResource(R.string.voice_preview_original),
                    playing = playerState.key == "voice:a" && playerState.playing,
                    onClick = { player.toggle("voice:a") { SceneAudio.openFile(file) ?: error("Missing take file") } },
                )
                PreviewRow(
                    label = stringResource(R.string.voice_preview_with),
                    playing = playerState.key == "voice:b" && playerState.playing,
                    onClick = { player.toggle("voice:b") { SceneAudio.openFile(file, profile) ?: error("Missing take file") } },
                )
            }
        }

        PlannedNotice(
            title = stringResource(R.string.voice_more_title),
            body = stringResource(R.string.voice_more_body),
        )

        if (justSaved) {
            Text(stringResource(R.string.voice_saved), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Text(
            stringResource(R.string.voice_save_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(
                text = stringResource(R.string.action_reset),
                icon = StudioIcons.Reset,
                onClick = { change(VoicePreset.NATURAL.profile()) },
                enabled = !profile.isNeutral,
                modifier = Modifier.weight(1f),
            )
            ActionButton(
                text = stringResource(R.string.action_save),
                enabled = dirty,
                onClick = {
                    val toSave = profile
                    container.appScope.launch {
                        container.takes.saveVoiceProfile(characterId, toSave)
                        edited = null
                        justSaved = true
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PreviewRow(label: String, playing: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        PlayButton(
            playing = playing,
            onClick = onClick,
            contentDescription = stringResource(if (playing) R.string.cd_pause_item else R.string.cd_play_item, label),
        )
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
