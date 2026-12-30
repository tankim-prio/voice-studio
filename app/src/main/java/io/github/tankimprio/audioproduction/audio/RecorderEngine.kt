package io.github.tankimprio.audioproduction.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import io.github.tankimprio.audioproduction.data.MicMode
import io.github.tankimprio.audioproduction.data.StudioFiles
import io.github.tankimprio.audioproduction.domain.audio.BlockLevel
import io.github.tankimprio.audioproduction.domain.audio.Decibels
import io.github.tankimprio.audioproduction.domain.audio.Resampler
import io.github.tankimprio.audioproduction.domain.audio.SampleFormat
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import io.github.tankimprio.audioproduction.domain.audio.TakeAnalyzer
import io.github.tankimprio.audioproduction.domain.audio.TakeReport
import io.github.tankimprio.audioproduction.domain.audio.WavFileWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** A microphone the user can choose (blueprint Part 28: internal, wired, USB where the phone allows). */
data class InputDevice(val id: Int, val kind: Kind, val productName: String) {
    enum class Kind { BUILT_IN, WIRED, USB, BLUETOOTH, OTHER }

    /** Stable key for the saved choice: the system id changes every time a device is plugged in. */
    val key: String get() = "$kind:$productName"
}

/** Why a recording stopped by itself. The take recorded so far is always kept. */
enum class Interruption { FOCUS_LOST, HEADSET_UNPLUGGED, LOW_STORAGE, WRITE_FAILED, BACKGROUND }

/** What the screen shows while recording: level meter, clipping light, timer and a scrolling waveform. */
data class RecorderLive(
    val active: Boolean = false,
    val paused: Boolean = false,
    val elapsedSamples: Long = 0,
    /** Current peak, smoothed for display. */
    val peakDb: Double = Decibels.SILENCE_DB,
    /** Highest peak of this take. */
    val maxPeakDb: Double = Decibels.SILENCE_DB,
    /** True for about 1.5 s after a clipped sample. */
    val clipping: Boolean = false,
    /** Rough noise level: the quietest recent moments. */
    val noiseDb: Double = Decibels.SILENCE_DB,
    /** Recent peak values 0…1, newest last (for the live waveform). */
    val waveform: List<Float> = emptyList(),
    val interruption: Interruption? = null,
)

/** How the phone actually records: shown to the user so quality is never a guess. */
data class RecorderSetup(val source: String, val captureFormat: SampleFormat, val captureRate: Int) {
    val description: String get() = "$source · ${captureRate / 1000.0} kHz · ${if (captureFormat == SampleFormat.FLOAT_32) "32-bit float" else "16-bit"}"
}

sealed interface StartResult {
    data class Started(val setup: RecorderSetup) : StartResult
    data class Failed(val reason: Reason) : StartResult

    enum class Reason { NO_PERMISSION, NO_SPACE, MIC_UNAVAILABLE }
}

/** A finished recording. The file is a 48 kHz mono 32-bit float WAV (16-bit input is stored losslessly). */
data class Recording(val file: File?, val report: TakeReport, val setup: RecorderSetup, val interruption: Interruption?)

/**
 * High-quality voice recorder (CLAUDE.md §4): 48 kHz mono; 32-bit float capture where supported, else
 * 16-bit. The input depends on [micMode]: NORMAL (default) uses the phone's normal MIC input as other
 * recording apps do, louder on most phones; STUDIO uses UNPROCESSED where supported, else
 * VOICE_RECOGNITION, with the phone's noise suppression, automatic gain and echo cancelling switched off. The file header is refreshed every
 * second so an interrupted take survives. One recording at a time.
 *
 * Besides recording, the engine can *monitor*: the microphone is open and the live meter moves, but nothing
 * is written. The recording screen monitors while it is open so the level can be checked before a take;
 * starting a real recording replaces the monitor by itself.
 */
class RecorderEngine(private val context: Context, private val files: StudioFiles) {
    private val audioManager = context.getSystemService(AudioManager::class.java)

    /** Mirrors the microphone mode setting (kept up to date by the app container); read when the mic opens. */
    @Volatile
    var micMode: MicMode = MicMode.NORMAL

    private val _live = MutableStateFlow(RecorderLive())
    val live: StateFlow<RecorderLive> = _live.asStateFlow()

    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile private var interruption: Interruption? = null
    private var thread: Thread? = null
    private var record: AudioRecord? = null
    private var writer: WavFileWriter? = null
    private var analyzer: TakeAnalyzer? = null
    private var setup: RecorderSetup? = null
    private var outputFile: File? = null
    private var effects: List<AudioEffect> = emptyList()
    private var focusRequest: AudioFocusRequest? = null
    private var noisyRegistered = false
    private val lock = Mutex()

    /** True while the microphone is open (recording, mic test or monitoring). */
    val isRecording: Boolean get() = running

    /** True while the microphone is open only for the live meter (nothing is written). */
    val isMonitoring: Boolean get() = running && thread != null && outputFile == null

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun inputDevices(): List<InputDevice> =
        audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).mapNotNull { d ->
            val kind = when (d.type) {
                AudioDeviceInfo.TYPE_BUILTIN_MIC -> InputDevice.Kind.BUILT_IN
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> InputDevice.Kind.WIRED
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> InputDevice.Kind.USB
                // Bluetooth microphones use a narrow phone-call channel (8–16 kHz): offered, marked low quality.
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO, TYPE_BLE_HEADSET -> InputDevice.Kind.BLUETOOTH
                // Phone-internal sources are not microphones.
                AudioDeviceInfo.TYPE_TELEPHONY, AudioDeviceInfo.TYPE_FM_TUNER, AudioDeviceInfo.TYPE_TV_TUNER,
                AudioDeviceInfo.TYPE_REMOTE_SUBMIX, AudioDeviceInfo.TYPE_BUS, AudioDeviceInfo.TYPE_IP, TYPE_ECHO_REFERENCE,
                -> return@mapNotNull null
                // Any other input the phone reports (line-in, digital, dock, unknown USB audio…) is shown by its name.
                else -> InputDevice.Kind.OTHER
            }
            InputDevice(d.id, kind, d.productName?.toString().orEmpty())
        }.distinctBy { it.kind to it.productName }

    /** The connected device for a saved choice ([InputDevice.key]), or null for the phone's default microphone. */
    fun deviceFor(key: String): InputDevice? = if (key.isEmpty()) null else inputDevices().firstOrNull { it.key == key }

    /**
     * Opens the microphone for the live meter only. Does nothing without the microphone permission or
     * while anything else is using the recorder.
     */
    suspend fun startMonitor(deviceId: Int?) {
        if (!hasPermission()) return
        lock.withLock {
            if (thread == null) startLocked(null, deviceId)
        }
    }

    /** Closes the microphone if it is open only for the live meter; a real recording is never stopped here. */
    suspend fun stopMonitor() {
        lock.withLock {
            if (thread != null && outputFile == null) stopLocked()
        }
    }

    /**
     * Starts recording into [file]. A running monitor is closed first. Must not be called while a recording
     * (or the microphone test) is already running.
     */
    suspend fun start(file: File?, deviceId: Int?): StartResult = lock.withLock {
        if (thread != null && outputFile == null) stopLocked()
        startLocked(file, deviceId)
    }

    @SuppressLint("MissingPermission") // checked by hasPermission() first
    private suspend fun startLocked(file: File?, deviceId: Int?): StartResult = withContext(Dispatchers.IO) {
        check(thread == null) { "Already recording" }
        if (!hasPermission()) return@withContext StartResult.Failed(StartResult.Reason.NO_PERMISSION)
        if (file != null && files.freeBytes() < StudioFiles.MIN_FREE_TO_START) {
            return@withContext StartResult.Failed(StartResult.Reason.NO_SPACE)
        }
        val opened = openRecord() ?: return@withContext StartResult.Failed(StartResult.Reason.MIC_UNAVAILABLE)
        val (audioRecord, chosenSetup) = opened
        deviceId?.let { id ->
            audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.id == id }?.let { device ->
                if (device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || device.type == TYPE_BLE_HEADSET) startBluetooth()
                audioRecord.preferredDevice = device
            }
        }
        activeDeviceId = deviceId
        // NORMAL leaves the phone's own processing as the phone sets it, like other recording apps.
        effects = if (micMode == MicMode.STUDIO) disablePlatformEffects(audioRecord.audioSessionId) else emptyList()
        try {
            writer = file?.let { WavFileWriter(it, StudioAudio.SAMPLE_RATE, 1, SampleFormat.FLOAT_32) }
            audioRecord.startRecording()
        } catch (e: Exception) {
            writer?.close()
            writer = null
            releaseRecord(audioRecord)
            return@withContext StartResult.Failed(StartResult.Reason.MIC_UNAVAILABLE)
        }
        if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            writer?.close()
            writer = null
            releaseRecord(audioRecord)
            return@withContext StartResult.Failed(StartResult.Reason.MIC_UNAVAILABLE)
        }
        record = audioRecord
        setup = chosenSetup
        outputFile = file
        analyzer = TakeAnalyzer()
        interruption = null
        paused = false
        running = true
        _live.value = RecorderLive(active = true)
        // Only a recording claims audio focus and listens for unplugged headphones: the monitor is silent
        // and must not pause another app's music.
        if (file != null) {
            requestFocus()
            registerNoisy()
            audioManager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        }
        thread = Thread({ loop(audioRecord, chosenSetup) }, "voice-recorder").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
        StartResult.Started(chosenSetup)
    }

    fun pause() {
        if (running) {
            paused = true
            _live.update { it.copy(paused = true) }
        }
    }

    fun resume() {
        if (running) {
            paused = false
            _live.update { it.copy(paused = false) }
        }
    }

    /** Stops because the app went to the background (Android does not allow recording there without a notification). */
    fun interrupt(reason: Interruption) {
        if (running && interruption == null) {
            interruption = reason
            running = false
        }
    }

    /** Stops and finishes the file. Returns null when nothing was recording. */
    suspend fun stop(): Recording? = lock.withLock { stopLocked() }

    private suspend fun stopLocked(): Recording? = withContext(Dispatchers.IO) {
        val activeThread = thread ?: return@withContext null
        running = false
        activeThread.join(3_000)
        thread = null
        record?.let { releaseRecord(it) }
        record = null
        val finishedFile = outputFile
        outputFile = null
        val report = analyzer?.result()
        runCatching { writer?.close() }
        writer = null
        abandonFocus()
        unregisterNoisy()
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        stopBluetooth()
        activeDeviceId = null
        val finished = Recording(finishedFile, report ?: return@withContext null, setup ?: return@withContext null, interruption)
        _live.value = RecorderLive(interruption = interruption)
        finished
    }

    private fun loop(audioRecord: AudioRecord, recordSetup: RecorderSetup) {
        val frames = 1024
        val isFloat = recordSetup.captureFormat == SampleFormat.FLOAT_32
        val floatBuf = FloatArray(frames)
        val shortBuf = if (isFloat) null else ShortArray(frames)
        val resampler = if (recordSetup.captureRate != StudioAudio.SAMPLE_RATE) Resampler(recordSetup.captureRate, StudioAudio.SAMPLE_RATE) else null
        val wave = ArrayDeque<Float>()
        var displayPeak = Decibels.SILENCE_DB
        var lastClip = 0L
        var lastSync = 0L
        var lastSpaceCheck = 0L
        var elapsed = 0L
        var quietest = Decibels.SILENCE_DB
        val recentRms = ArrayDeque<Double>()
        var maxPeak = Decibels.SILENCE_DB
        while (running) {
            val n = if (isFloat) {
                audioRecord.read(floatBuf, 0, frames, AudioRecord.READ_BLOCKING)
            } else {
                val r = audioRecord.read(shortBuf!!, 0, frames)
                for (i in 0 until r.coerceAtLeast(0)) floatBuf[i] = shortBuf[i] / 32768f
                r
            }
            if (n < 0) {
                interruption = Interruption.WRITE_FAILED
                break
            }
            if (n == 0) continue
            val level = BlockLevel.of(floatBuf, 0, n)
            val now = System.currentTimeMillis()
            if (level.clippedSamples > 0) lastClip = now
            // Meter: instant attack, smooth fall (about 20 dB per second).
            displayPeak = maxOf(level.peakDb, displayPeak - 0.45)
            recentRms.addLast(level.rmsDb)
            if (recentRms.size > 150) recentRms.removeFirst()
            quietest = recentRms.minOrNull() ?: Decibels.SILENCE_DB
            if (!paused) {
                if (level.peakDb > maxPeak) maxPeak = level.peakDb
                val consume: (FloatArray, Int) -> Unit = { buf, count ->
                    try {
                        writer?.write(buf, count)
                    } catch (e: IOException) {
                        interruption = Interruption.WRITE_FAILED
                        running = false
                    }
                    analyzer?.add(buf, 0, count)
                    elapsed += count
                }
                if (resampler == null) consume(floatBuf, n) else resampler.process(floatBuf, n, consume)
                wave.addLast(Decibels.meterFraction(level.peakDb))
                if (wave.size > WAVE_POINTS) wave.removeFirst()
                if (now - lastSync > 1_000) {
                    lastSync = now
                    runCatching { writer?.syncHeader() }
                }
                if (writer != null && now - lastSpaceCheck > 5_000) {
                    lastSpaceCheck = now
                    if (files.freeBytes() < StudioFiles.MIN_FREE_WHILE_RECORDING) {
                        interruption = Interruption.LOW_STORAGE
                        running = false
                    }
                }
            }
            _live.value = RecorderLive(
                active = true,
                paused = paused,
                elapsedSamples = elapsed,
                peakDb = displayPeak,
                maxPeakDb = maxPeak,
                clipping = now - lastClip < 1_500,
                noiseDb = quietest,
                waveform = wave.toList(),
                interruption = interruption,
            )
        }
        resampler?.flush { buf, count ->
            runCatching { writer?.write(buf, count) }
            analyzer?.add(buf, 0, count)
        }
        if (interruption != null) _live.update { it.copy(interruption = interruption, active = false) }
    }

    @SuppressLint("MissingPermission")
    private fun openRecord(): Pair<AudioRecord, RecorderSetup>? {
        val unprocessed = audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val sources = when (micMode) {
            MicMode.NORMAL -> listOf(
                MediaRecorder.AudioSource.MIC to "mic",
                MediaRecorder.AudioSource.VOICE_RECOGNITION to "voice_recognition",
            )
            MicMode.STUDIO -> buildList {
                if (unprocessed) add(MediaRecorder.AudioSource.UNPROCESSED to "unprocessed")
                add(MediaRecorder.AudioSource.VOICE_RECOGNITION to "voice_recognition")
                add(MediaRecorder.AudioSource.MIC to "mic")
            }
        }
        for ((source, name) in sources) {
            for (rate in listOf(StudioAudio.SAMPLE_RATE, 44_100)) {
                for (format in listOf(SampleFormat.FLOAT_32, SampleFormat.PCM_16)) {
                    val encoding = if (format == SampleFormat.FLOAT_32) AudioFormat.ENCODING_PCM_FLOAT else AudioFormat.ENCODING_PCM_16BIT
                    val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, encoding)
                    if (min <= 0) continue
                    val created = try {
                        AudioRecord.Builder()
                            .setAudioSource(source)
                            .setAudioFormat(
                                AudioFormat.Builder().setSampleRate(rate).setEncoding(encoding)
                                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build(),
                            )
                            .setBufferSizeInBytes(maxOf(min * 4, rate / 2 * format.bytesPerSample))
                            .build()
                    } catch (e: Exception) {
                        null
                    }
                    if (created == null) continue
                    if (created.state == AudioRecord.STATE_INITIALIZED) {
                        return created to RecorderSetup(name, format, created.sampleRate)
                    }
                    created.release()
                }
            }
        }
        return null
    }

    /** Switches off noise suppression, automatic gain and echo cancelling if the phone applied them. */
    private fun disablePlatformEffects(session: Int): List<AudioEffect> = buildList {
        if (NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(session) }.getOrNull()?.let { it.enabled = false; add(it) }
        if (AutomaticGainControl.isAvailable()) runCatching { AutomaticGainControl.create(session) }.getOrNull()?.let { it.enabled = false; add(it) }
        if (AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(session) }.getOrNull()?.let { it.enabled = false; add(it) }
    }

    private fun releaseRecord(audioRecord: AudioRecord) {
        runCatching { audioRecord.stop() }
        audioRecord.release()
        effects.forEach { runCatching { it.release() } }
        effects = emptyList()
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            interrupt(Interruption.FOCUS_LOST)
        }
    }

    private fun requestFocus() {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        focusRequest = request
        audioManager.requestAudioFocus(request)
    }

    private fun abandonFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) interrupt(Interruption.HEADSET_UNPLUGGED)
        }
    }

    /** The chosen microphone was unplugged or switched off: stop and keep the take (like unplugged headphones). */
    private var activeDeviceId: Int? = null
    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            val id = activeDeviceId ?: return
            if (removed.any { it.id == id }) interrupt(Interruption.HEADSET_UNPLUGGED)
        }
    }

    // A Bluetooth microphone only sends sound while the phone-call audio link is open.
    private var bluetoothOn = false

    private fun startBluetooth() {
        bluetoothOn = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val device = audioManager.availableCommunicationDevices
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == TYPE_BLE_HEADSET }
                device != null && audioManager.setCommunicationDevice(device)
            } else {
                @Suppress("DEPRECATION")
                audioManager.startBluetoothSco()
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = true
                true
            }
        }.getOrDefault(false)
    }

    private fun stopBluetooth() {
        if (!bluetoothOn) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = false
                @Suppress("DEPRECATION")
                audioManager.stopBluetoothSco()
            }
        }
        bluetoothOn = false
    }

    private fun registerNoisy() {
        // A system broadcast: delivered even though the receiver is not exported to other apps.
        ContextCompat.registerReceiver(
            context,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        noisyRegistered = true
    }

    private fun unregisterNoisy() {
        if (noisyRegistered) runCatching { context.unregisterReceiver(noisyReceiver) }
        noisyRegistered = false
    }

    companion object {
        /** AudioDeviceInfo.TYPE_BLE_HEADSET (Android 12+), as a number so older phones compile the same code. */
        private const val TYPE_BLE_HEADSET = 26

        /** AudioDeviceInfo.TYPE_ECHO_REFERENCE (Android 12+): an internal source, never a microphone. */
        private const val TYPE_ECHO_REFERENCE = 28
        const val WAVE_POINTS = 160
    }
}
