package io.github.tankimprio.audioproduction.ui.screens.record

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tankimprio.audioproduction.audio.StartResult
import io.github.tankimprio.audioproduction.data.AppContainer
import io.github.tankimprio.audioproduction.data.SceneRoomTone
import io.github.tankimprio.audioproduction.domain.audio.RoomTone
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.audio.WavFileReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Records a scene's room tone: a short "get ready" countdown, then [RoomTone.CAPTURE_SECONDS] seconds of the
 * room with nobody speaking. Only a complete recording is kept; an interrupted one is thrown away and the
 * user starts again. The scene's previous room tone (if any) stays until the new one is complete.
 */
class RoomToneViewModel(private val container: AppContainer, private val sceneId: String) : ViewModel() {
    enum class Phase { WAITING, GET_READY, LISTENING, SAVING, DONE, FAILED }

    enum class Problem { NO_PERMISSION, NO_SPACE, MIC_UNAVAILABLE, INTERRUPTED, SAVE_FAILED }

    data class State(
        val phase: Phase = Phase.WAITING,
        val countdown: Int = 0,
        val problem: Problem? = null,
        /** The saved room tone, once [Phase.DONE]. */
        val result: SceneRoomTone? = null,
    ) {
        val busy: Boolean get() = phase == Phase.GET_READY || phase == Phase.LISTENING || phase == Phase.SAVING
    }

    private val recorder = container.recorder
    private val roomTones = container.roomTones
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    val live = recorder.live

    private var job: Job? = null

    /** Starts (or starts again) the countdown and the recording. */
    fun start() {
        val previous = job
        previous?.cancel()
        job = viewModelScope.launch {
            // The previous attempt closes the microphone and removes its file first.
            previous?.join()
            capture()
        }
    }

    /** The app went to the background: Android does not allow recording there, so the capture is dropped. */
    fun stopForBackground() {
        if (_state.value.busy && _state.value.phase != Phase.SAVING) {
            job?.cancel()
            _state.value = State(Phase.FAILED, problem = Problem.INTERRUPTED)
        }
    }

    /** Goes on without a new room tone; [then] runs once the choice is stored. */
    fun skip(then: () -> Unit) {
        job?.cancel()
        container.appScope.launch {
            job?.join()
            roomTones.skip(sceneId)
            then()
        }
    }

    private suspend fun capture() {
        var part: File? = null
        var recording = false
        try {
            _state.value = State(Phase.GET_READY, countdown = COUNTDOWN)
            // The meter already moves during the countdown, so the user sees the room is being heard.
            recorder.startMonitor(null)
            for (second in COUNTDOWN downTo 1) {
                _state.value = State(Phase.GET_READY, countdown = second)
                delay(1_000)
            }
            val file = roomTones.captureFile(sceneId) ?: return fail(Problem.SAVE_FAILED)
            part = file
            when (val started = recorder.start(file, null)) {
                is StartResult.Failed -> {
                    roomTones.discard(file)
                    return fail(
                        when (started.reason) {
                            StartResult.Reason.NO_PERMISSION -> Problem.NO_PERMISSION
                            StartResult.Reason.NO_SPACE -> Problem.NO_SPACE
                            StartResult.Reason.MIC_UNAVAILABLE -> Problem.MIC_UNAVAILABLE
                        },
                    )
                }
                is StartResult.Started -> recording = true
            }
            _state.value = State(Phase.LISTENING)
            recorder.live.first { (it.interruption != null && !it.active) || it.elapsedSamples >= TARGET_SAMPLES }
            val finished = recorder.stop()
            recording = false
            if (finished == null || finished.report.lengthSamples < TARGET_SAMPLES) {
                roomTones.discard(file)
                return fail(Problem.INTERRUPTED)
            }
            _state.value = State(Phase.SAVING)
            val noiseDb = withContext(Dispatchers.IO) { levelOf(file) }
            if (noiseDb == null || !roomTones.save(sceneId, file, finished.report.lengthSamples, noiseDb)) {
                roomTones.discard(file)
                return fail(Problem.SAVE_FAILED)
            }
            _state.value = State(Phase.DONE, result = roomTones.get(sceneId))
        } finally {
            // Cancelled (Start again, Skip, leaving): close the microphone and drop the unfinished file.
            withContext(NonCancellable) {
                if (recording) recorder.stop()
                recorder.stopMonitor()
                if (_state.value.phase != Phase.DONE) part?.let { roomTones.discard(it) }
            }
        }
    }

    private fun fail(problem: Problem) {
        _state.value = State(Phase.FAILED, problem = problem)
    }

    private fun levelOf(file: File): Double? = WavFileReader.open(file)?.use { reader ->
        val n = reader.length.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val samples = FloatArray(n)
        reader.read(0, samples, n)
        RoomTone.levelDb(samples, StudioAudio.SAMPLE_RATE)
    }

    override fun onCleared() {
        job?.cancel()
    }

    companion object {
        private const val COUNTDOWN = 3
        val TARGET_SAMPLES = RoomTone.CAPTURE_SECONDS.toLong() * StudioAudio.SAMPLE_RATE
    }
}
