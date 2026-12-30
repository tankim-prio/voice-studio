package io.github.tankimprio.audioproduction.ui.screens.record

import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.media.AudioDeviceCallback
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import io.github.tankimprio.audioproduction.audio.RecordingService
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.audio.InputDevice
import io.github.tankimprio.audioproduction.audio.RecordingSession
import io.github.tankimprio.audioproduction.audio.SceneAudio
import io.github.tankimprio.audioproduction.data.LocalAppContainer
import io.github.tankimprio.audioproduction.data.RecordingSettings
import io.github.tankimprio.audioproduction.data.SpeakerSlot
import io.github.tankimprio.audioproduction.data.Take
import io.github.tankimprio.audioproduction.domain.audio.TakeFinding
import io.github.tankimprio.audioproduction.ui.components.ActionButton
import io.github.tankimprio.audioproduction.ui.components.ChoiceRow
import io.github.tankimprio.audioproduction.ui.components.ConfirmDeleteDialog
import io.github.tankimprio.audioproduction.ui.components.FormSheet
import io.github.tankimprio.audioproduction.ui.components.QuietButton
import io.github.tankimprio.audioproduction.ui.components.StudioCard
import io.github.tankimprio.audioproduction.ui.components.WorkProgress
import io.github.tankimprio.audioproduction.ui.dialogueNumber
import io.github.tankimprio.audioproduction.ui.icons.StudioIcons
import io.github.tankimprio.audioproduction.ui.rememberLoaded
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Recording Studio (blueprint Part 09): one speaker of one dialogue at a time, on one screen without
 * scrolling: the script, a live meter that works before recording starts, the recorder with a listen row,
 * and ‹ Pause Record Mic test ›. Takes are never overwritten; the round-arrow button lists them in a sheet.
 */
@Composable
fun RecordingStudioScreen(
    sceneId: String,
    startDialogueId: String?,
    startCharacterId: String?,
    onOpenTimeline: () -> Unit,
    onRoomTone: () -> Unit,
    onGone: () -> Unit,
) {
    val container = LocalAppContainer.current
    val session = container.session
    val player = container.player
    val loaded = rememberLoaded(sceneId) { container.takes.timeline(sceneId) }
    val sessionState by session.state.collectAsStateWithLifecycle()
    val live by container.recorder.live.collectAsStateWithLifecycle()
    val playerState by player.state.collectAsStateWithLifecycle()
    val settings by container.userPreferences.recording.collectAsStateWithLifecycle(RecordingSettings())

    var dialogueId by rememberSaveable { mutableStateOf(startDialogueId) }
    var characterId by rememberSaveable { mutableStateOf(startCharacterId) }
    var deviceId by rememberSaveable { mutableStateOf<Int?>(null) }
    var countdown by remember { mutableIntStateOf(0) }
    var showMics by remember { mutableStateOf(false) }
    var showMicTest by remember { mutableStateOf(false) }
    var showTakes by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Take?>(null) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    // The microphone chosen in Settings › Set mic, when it is connected (null = the phone's default).
    LaunchedEffect(settings.mic) { deviceId = container.recorder.deviceFor(settings.mic)?.id }
    // The chosen microphone was unplugged: ask whether to use the phone's microphone (owner's decision).
    var micLost by remember { mutableStateOf(false) }
    DisposableEffect(deviceId) {
        val id = deviceId
        val audio = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                if (id != null && removed.any { it.id == id }) micLost = true
            }
        }
        if (id != null) audio.registerAudioDeviceCallback(callback, null)
        onDispose { audio.unregisterAudioDeviceCallback(callback) }
    }

    // Leaving the app keeps the take recording inside a visible foreground service (RecordingService) with a
    // Stop button in the notification. Only if Android refuses it is the take ended and saved, as before.
    // Leaving the screen ends and saves the take.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                countdown = 0
                if (!RecordingService.active) session.stopForBackground()
                player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            session.stop()
            player.stop()
        }
    }

    // The live meter runs only while a take is being recorded (owner's decision); Mic test checks the level before.
    if (loaded == null) return
    val timeline = loaded.value
    if (timeline == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    val slots = timeline.slots
    if (slots.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            StudioCard(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.record_nothing_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.record_nothing_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        return
    }

    // The slot being recorded: the requested one, else the first without a take, else the first.
    val index = slots.indexOfFirst { it.dialogueId == dialogueId && it.character.id == characterId }
        .takeIf { it >= 0 }
        ?: slots.indexOfFirst { it.selected == null }.takeIf { it >= 0 }
        ?: 0
    val slot = slots[index]
    val dialogue = timeline.dialogues.first { it.id == slot.dialogueId }
    fun goTo(target: SpeakerSlot) {
        if (sessionState.busy) return
        player.stop()
        session.clearOutcome()
        dialogueId = target.dialogueId
        characterId = target.character.id
    }

    // The recording notification needs Android 13's notification permission. It is asked once per app run, just
    // before a take starts; recording works without it (the notification is then hidden by Android).
    fun startCountdown() {
        countdown = if (settings.countdown) RecordingSession.COUNTDOWN_SECONDS else -1
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { startCountdown() }
    fun beginTake() {
        val ask = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !container.notificationsAsked &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (ask) {
            container.notificationsAsked = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            startCountdown()
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionDenied = !granted
        if (granted) beginTake()
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) session.import(sceneId, slot.dialogueId, slot.character.id, uri)
    }

    // Countdown: 2, 1, then recording starts (−1 = start at once).
    LaunchedEffect(countdown) {
        when {
            countdown > 0 -> {
                delay(1_000)
                countdown -= 1
                if (countdown == 0) countdown = -1
            }
            countdown == -1 -> {
                countdown = 0
                session.start(sceneId, slot.dialogueId, slot.character.id, deviceId)
            }
        }
    }

    val recordingHere = sessionState.isFor(slot.dialogueId, slot.character.id)
    val recording = sessionState.phase == RecordingSession.Phase.RECORDING && recordingHere
    val idle = !sessionState.busy && countdown == 0

    fun onRecordPressed() {
        when {
            recording -> session.stop()
            countdown != 0 -> countdown = 0
            sessionState.busy -> Unit
            !container.recorder.hasPermission() -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            else -> {
                player.stop()
                session.clearOutcome()
                beginTake()
            }
        }
    }

    val outcome = sessionState.outcome?.takeIf { recordingHere }
    // A good take is announced in the recorder's status line; only problems need a card of their own.
    val savedCleanly = outcome is RecordingSession.Outcome.Saved &&
        outcome.interruption == null && outcome.findings.all { it == TakeFinding.GOOD_LEVEL }
    val chosen = slot.selected
    // The next speaker without a take: after this one first, then from the start.
    val nextOpen = (slots.drop(index + 1) + slots.take(index)).firstOrNull { it.takes.isEmpty() }
    val chosenKey = chosen?.let(::takeKey)

    // One screen, no page scrolling (owner's decision): only the script scrolls inside itself when long.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SceneLine(timeline = timeline, index = index, onTimeline = onOpenTimeline.takeIf { timeline.isComplete && idle })
        SpeakerCard(
            slot = slot,
            mode = dialogue.mode,
            number = dialogueNumber(dialogue.position),
            script = dialogue.script,
            together = dialogue.speakers.filter { it !== slot }.map { it.character.name },
            modifier = Modifier.weight(1f),
            scriptFills = true,
        )
        RecorderCard(
            live = live,
            status = if (savedCleanly && idle && outcome is RecordingSession.Outcome.Saved) {
                "✓ " + stringResource(R.string.take_saved, takeNumber(outcome.number))
            } else {
                recorderStatus(countdown, sessionState, recording, live.paused)
            },
            recording = recording,
            countdown = countdown,
            nextTake = (slot.takes.maxOfOrNull { it.number } ?: 0) + 1,
            setup = sessionState.setup.takeIf { recording },
            roomTone = timeline.roomTone,
            idle = idle,
            saved = savedCleanly && idle,
            playback = TakePlayback(
                take = chosen,
                playing = chosenKey != null && playerState.key == chosenKey && playerState.playing,
                positionSamples = if (chosenKey != null && playerState.key == chosenKey) playerState.positionSamples else 0L,
                takeCount = slot.takes.size,
                onPlay = {
                    if (chosen != null && !sessionState.busy) {
                        player.toggle(takeKey(chosen)) { SceneAudio.openTake(chosen) ?: error("Missing take file") }
                    }
                },
                onTakes = {
                    player.stop()
                    showTakes = true
                },
            ),
            onRoomTone = onRoomTone,
            onMicOptions = { showMics = true },
        )

        // --- What needs the user's attention now (one at a time) ---
        when {
            permissionDenied -> PermissionCard(context)
            sessionState.phase == RecordingSession.Phase.IMPORTING && recordingHere ->
                StudioCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                    WorkProgress(stringResource(R.string.import_working), sessionState.importProgress)
                }
            outcome != null && !savedCleanly -> OutcomeStrip(outcome)
        }

        RecorderControls(
            recording = recording,
            paused = live.paused,
            countdown = countdown,
            busy = sessionState.busy,
            canGoBack = index > 0 && idle,
            // Next opens only once this speaker has a take (owner's rule). It goes to the next speaker still
            // without a take; once every speaker is recorded it goes straight to the timeline (owner's decision).
            canGoOn = idle && slot.takes.isNotEmpty() && (nextOpen != null || timeline.isComplete),
            nextIsTimeline = nextOpen == null && timeline.isComplete,
            onPrevious = { goTo(slots[index - 1]) },
            onPause = { if (live.paused) session.resume() else session.pause() },
            onRecord = ::onRecordPressed,
            onMicTest = { showMicTest = true },
            onNext = { nextOpen?.let(::goTo) ?: onOpenTimeline() },
        )
    }

    if (showTakes) {
        TakesSheet(
            slot = slot,
            busy = sessionState.busy,
            playingKey = playerState.key.takeIf { playerState.playing },
            loadedKey = playerState.key,
            progressOf = { playerState.positionSamples.toFloat() / playerState.totalSamples.coerceAtLeast(1) },
            onPlay = { take ->
                if (!sessionState.busy) player.toggle(takeKey(take)) { SceneAudio.openTake(take) ?: error("Missing take file") }
            },
            onChoose = { take -> container.appScope.launch { container.takes.selectTake(sceneId, take) } },
            onDelete = { deleting = it },
            onImport = {
                showTakes = false
                importLauncher.launch(arrayOf("audio/*"))
            },
            onDismiss = {
                showTakes = false
                player.stop()
            },
        )
    }
    if (showMics) {
        MicChooserSheet(
            isSelected = { it?.id == deviceId },
            onSelect = { deviceId = it?.id },
            onMicTest = {
                showMics = false
                showMicTest = true
            },
            onDismiss = { showMics = false },
        )
    }
    if (showMicTest) {
        MicTestSheet(deviceId = deviceId, onDismiss = { showMicTest = false })
    }
    if (micLost) {
        AlertDialog(
            onDismissRequest = { micLost = false },
            title = { Text(stringResource(R.string.mic_lost_title)) },
            text = { Text(stringResource(R.string.mic_lost_body)) },
            confirmButton = { TextButton(onClick = { micLost = false; deviceId = null }) { Text(stringResource(R.string.action_yes)) } },
            dismissButton = { TextButton(onClick = { micLost = false }) { Text(stringResource(R.string.action_no)) } },
        )
    }
    deleting?.let { take ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.take_delete_title, takeNumber(take.number)),
            message = stringResource(if (take.selected) R.string.take_delete_body_chosen else R.string.take_delete_body),
            onConfirm = {
                deleting = null
                if (playerState.key == takeKey(take)) player.stop()
                container.appScope.launch { container.takes.deleteTake(sceneId, take) }
            },
            onDismiss = { deleting = null },
        )
    }
}

private fun takeKey(take: Take) = "take:${take.id}"

/** Every take of one speaker, newest first, with Import. Choosing or deleting a take happens here. */
@Composable
private fun TakesSheet(
    slot: SpeakerSlot,
    busy: Boolean,
    playingKey: String?,
    loadedKey: String?,
    progressOf: () -> Float,
    onPlay: (Take) -> Unit,
    onChoose: (Take) -> Unit,
    onDelete: (Take) -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    FormSheet(title = stringResource(R.string.takes_sheet_title, slot.character.name, slot.takes.size), onDismiss = onDismiss) {
        Text(
            stringResource(if (slot.takes.isEmpty()) R.string.takes_empty else R.string.takes_keep_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        slot.takes.sortedByDescending { it.number }.forEachIndexed { i, take ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val key = takeKey(take)
            TakeRow(
                take = take,
                playing = playingKey == key,
                progress = if (loadedKey == key) progressOf() else null,
                onPlay = { onPlay(take) },
                onChoose = { onChoose(take) },
                onDelete = { onDelete(take) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuietButton(
                text = stringResource(R.string.take_import),
                icon = StudioIcons.Import,
                enabled = !busy,
                onClick = onImport,
                modifier = Modifier.weight(1f),
            )
            ActionButton(stringResource(R.string.action_done), onDismiss, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PermissionCard(context: Context) {
    val activity = context.findActivity()
    val permanentlyDenied = activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
    StudioCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.mic_permission_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.mic_permission_needed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (permanentlyDenied) {
            QuietButton(
                text = stringResource(R.string.mic_open_settings),
                icon = StudioIcons.Settings,
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

@Composable
fun sourceLabel(source: String): String = stringResource(
    when (source) {
        "unprocessed" -> R.string.source_unprocessed
        "voice_recognition" -> R.string.source_voice_recognition
        else -> R.string.source_mic
    },
)

/** A microphone's name as the device reports it (owner's decision); Bluetooth is marked low quality. */
@Composable
internal fun micName(device: InputDevice): String {
    val name = device.productName.trim()
    return when (device.kind) {
        InputDevice.Kind.BUILT_IN -> stringResource(R.string.mic_built_in) + if (name.isEmpty()) "" else " · $name"
        InputDevice.Kind.WIRED -> name.ifEmpty { stringResource(R.string.mic_wired) }
        InputDevice.Kind.USB -> name.ifEmpty { stringResource(R.string.mic_usb_plain) }
        InputDevice.Kind.BLUETOOTH -> stringResource(R.string.mic_bluetooth) + (if (name.isEmpty()) "" else " · $name") + " · " + stringResource(R.string.mic_low_quality)
        InputDevice.Kind.OTHER -> name.ifEmpty { stringResource(R.string.mic_external) }
    }
}

/** Choose any connected microphone: built-in, wired, USB or Bluetooth. */
@Composable
internal fun MicChooserSheet(
    isSelected: (InputDevice?) -> Boolean,
    onSelect: (InputDevice?) -> Unit,
    onMicTest: () -> Unit,
    onDismiss: () -> Unit,
) {
    val recorder = LocalAppContainer.current.recorder
    val context = LocalContext.current
    // The list follows plugging in and unplugging while it is open.
    var devices by remember { mutableStateOf(recorder.inputDevices()) }
    DisposableEffect(recorder) {
        val audio = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { devices = recorder.inputDevices() }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) { devices = recorder.inputDevices() }
        }
        audio.registerAudioDeviceCallback(callback, null)
        onDispose { audio.unregisterAudioDeviceCallback(callback) }
    }
    FormSheet(title = stringResource(R.string.mic_choose_title), onDismiss = onDismiss) {
        ChoiceRow(stringResource(R.string.mic_automatic), isSelected(null), { onSelect(null) })
        devices.forEach { device -> ChoiceRow(micName(device), isSelected(device), { onSelect(device) }) }
        QuietButton(
            text = stringResource(R.string.record_mic_test),
            icon = StudioIcons.Headphones,
            onClick = onMicTest,
            modifier = Modifier.fillMaxWidth(),
        )
        ActionButton(stringResource(R.string.action_done), onDismiss, Modifier.fillMaxWidth())
    }
}
