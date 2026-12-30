package io.github.tankimprio.audioproduction.audio

import android.net.Uri
import io.github.tankimprio.audioproduction.data.TakeRepository
import io.github.tankimprio.audioproduction.data.TakeSource
import io.github.tankimprio.audioproduction.data.TakeTarget
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.audio.TakeFinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One take being recorded or imported. Lives in the app container (not in a screen), so a take is always
 * finished and saved, even if the screen is closed or recreated in the middle (blueprint Part 17 "Autosave").
 */
class RecordingSession(
    private val scope: CoroutineScope,
    private val recorder: RecorderEngine,
    private val importer: AudioImporter,
    private val takes: TakeRepository,
) {
    enum class Phase { IDLE, STARTING, RECORDING, SAVING, IMPORTING }

    /** What happened to the last take, shown once on the recording screen. */
    sealed interface Outcome {
        data class Saved(val dialogueId: String, val characterId: String, val number: Int, val findings: List<TakeFinding>, val interruption: Interruption?) : Outcome
        data class TooShort(val interruption: Interruption?) : Outcome
        data object SaveFailed : Outcome
        data class StartFailed(val reason: StartResult.Reason) : Outcome
        data class ImportFailed(val reason: AudioImporter.Reason) : Outcome
    }

    data class State(
        val phase: Phase = Phase.IDLE,
        val sceneId: String? = null,
        val dialogueId: String? = null,
        val characterId: String? = null,
        val setup: RecorderSetup? = null,
        val importProgress: Float = 0f,
        val outcome: Outcome? = null,
    ) {
        val busy: Boolean get() = phase != Phase.IDLE
        fun isFor(dialogueId: String, characterId: String) = this.dialogueId == dialogueId && this.characterId == characterId
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var target: TakeTarget? = null
    private var watcher: Job? = null

    /** Starts recording a new take for one speaker of one dialogue. */
    fun start(sceneId: String, dialogueId: String, characterId: String, deviceId: Int?) {
        if (_state.value.busy) return
        _state.value = State(Phase.STARTING, sceneId, dialogueId, characterId)
        scope.launch {
            // An unexpected error must never leave the recorder stuck in "starting" (Record would do nothing).
            try {
                startTake(sceneId, dialogueId, characterId, deviceId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_state.value.phase == Phase.STARTING) {
                    _state.value = State(outcome = Outcome.StartFailed(StartResult.Reason.MIC_UNAVAILABLE))
                }
            }
        }
    }

    private suspend fun startTake(sceneId: String, dialogueId: String, characterId: String, deviceId: Int?) {
        run {
            val newTarget = takes.newTarget(sceneId, dialogueId, characterId)
            if (newTarget == null) {
                _state.value = State()
                return
            }
            when (val result = recorder.start(newTarget.partFile, deviceId)) {
                is StartResult.Failed -> {
                    takes.discard(newTarget)
                    _state.value = State(outcome = Outcome.StartFailed(result.reason))
                }
                is StartResult.Started -> {
                    target = newTarget
                    // Written first, so a crash during the take still leaves a recoverable file.
                    takes.writeMeta(newTarget, SampleFormat.FLOAT_32, result.setup.source, TakeSource.RECORDED)
                    _state.update { it.copy(phase = Phase.RECORDING, setup = result.setup) }
                    // A call, unplugged headphones or a full disk ends the take; it is saved like a normal stop.
                    watcher = scope.launch {
                        recorder.live.first { it.interruption != null && !it.active }
                        finish()
                    }
                }
            }
        }
    }

    fun pause() = recorder.pause()

    fun resume() = recorder.resume()

    /** Stops and saves the take (or discards it if it is shorter than a quarter of a second). */
    fun stop() {
        if (_state.value.phase != Phase.RECORDING) return
        watcher?.cancel()
        watcher = null
        scope.launch { finish() }
    }

    /** The app is leaving the screen: Android does not allow recording in the background without a notification. */
    fun stopForBackground() {
        if (_state.value.phase == Phase.RECORDING) recorder.interrupt(Interruption.BACKGROUND)
    }

    private suspend fun finish() {
        if (_state.value.phase != Phase.RECORDING) return
        _state.update { it.copy(phase = Phase.SAVING) }
        watcher?.cancel()
        watcher = null
        val current = target
        target = null
        // An unexpected error while stopping still ends in "save failed", never in a stuck "saving".
        val recording = try {
            recorder.stop()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (current == null) {
            _state.value = State()
            return
        }
        val outcome = when {
            recording == null -> {
                takes.discard(current)
                Outcome.SaveFailed
            }
            recording.report.lengthSamples < MIN_LENGTH -> {
                takes.discard(current)
                Outcome.TooShort(recording.interruption)
            }
            takes.saveTake(current, recording.report, SampleFormat.FLOAT_32, recording.setup.source, TakeSource.RECORDED) ->
                Outcome.Saved(current.dialogueId, current.characterId, current.number, recording.report.findings, recording.interruption)
            else -> Outcome.SaveFailed
        }
        _state.value = State(sceneId = current.sceneId, dialogueId = current.dialogueId, characterId = current.characterId, outcome = outcome)
    }

    /** Imports an audio file as a new take (blueprint Part 09 "Import Take"). The file is decoded to 48 kHz WAV. */
    fun import(sceneId: String, dialogueId: String, characterId: String, uri: Uri) {
        if (_state.value.busy) return
        _state.value = State(Phase.IMPORTING, sceneId, dialogueId, characterId)
        scope.launch {
            val newTarget = takes.newTarget(sceneId, dialogueId, characterId)
            if (newTarget == null) {
                _state.value = State()
                return@launch
            }
            val result = importer.import(uri, newTarget.partFile) { p -> _state.update { it.copy(importProgress = p) } }
            val outcome = when (result) {
                is AudioImporter.Result.Failed -> {
                    takes.discard(newTarget)
                    Outcome.ImportFailed(result.reason)
                }
                is AudioImporter.Result.Imported ->
                    if (takes.saveTake(newTarget, result.report, SampleFormat.FLOAT_32, "import", TakeSource.IMPORTED)) {
                        Outcome.Saved(dialogueId, characterId, newTarget.number, result.report.findings, null)
                    } else {
                        takes.discard(newTarget)
                        Outcome.SaveFailed
                    }
            }
            _state.value = State(sceneId = sceneId, dialogueId = dialogueId, characterId = characterId, outcome = outcome)
        }
    }

    fun clearOutcome() = _state.update { it.copy(outcome = null) }

    companion object {
        /** Takes shorter than this are treated as an accidental tap and not kept. */
        const val MIN_LENGTH = StudioAudio.SAMPLE_RATE / 4L

        /** Seconds counted down (2, 1) before a recording starts (owner's choice). */
        const val COUNTDOWN_SECONDS = 2
    }
}
