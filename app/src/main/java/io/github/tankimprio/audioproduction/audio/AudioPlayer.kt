package io.github.tankimprio.audioproduction.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.core.content.ContextCompat
import io.github.tankimprio.audioproduction.domain.audio.StudioAudio
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.Closeable

/** Something the player can play: a take, a scene mix or a whole project. 48 kHz float. */
interface PlaybackSource : Closeable {
    val channels: Int
    val totalSamples: Long
    fun seek(samples: Long)

    /** Fills [dest] with up to [frames] frames (interleaved when stereo); 0 at the end. */
    fun read(dest: FloatArray, frames: Int): Int
}

data class PlayerState(
    /** Which item is loaded (e.g. a take ID or "scene"); null when nothing is. */
    val key: String? = null,
    val playing: Boolean = false,
    val positionSamples: Long = 0,
    val totalSamples: Long = 0,
)

/**
 * Plays one [PlaybackSource] at a time through AudioTrack in 32-bit float, so nothing is reduced to 16-bit
 * on the way to the speaker. Pauses for calls and when headphones are unplugged.
 */
class AudioPlayer(private val context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val lock = Object()
    private var source: PlaybackSource? = null
    private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile private var playing = false
    @Volatile private var seekTo: Long = -1
    private var focusRequest: AudioFocusRequest? = null
    private var noisyRegistered = false

    /** Loads [newSource] under [key] and starts playing from [startAt]. Any previous item is stopped and closed. */
    fun play(key: String, newSource: PlaybackSource, startAt: Long = 0) {
        stop()
        synchronized(lock) {
            source = newSource
            newSource.seek(startAt.coerceIn(0, newSource.totalSamples))
            _state.value = PlayerState(key, false, startAt, newSource.totalSamples)
        }
        resume()
    }

    fun toggle(key: String, create: () -> PlaybackSource) {
        val current = _state.value
        when {
            current.key == key && current.playing -> pause()
            current.key == key && source != null -> resume()
            else -> play(key, create())
        }
    }

    fun resume() {
        val src = synchronized(lock) { source } ?: return
        if (playing) return
        if (_state.value.positionSamples >= src.totalSamples) {
            src.seek(0)
            _state.value = _state.value.copy(positionSamples = 0)
        }
        val audioTrack = buildTrack(src.channels)
        track = audioTrack
        playing = true
        requestFocus()
        registerNoisy()
        audioTrack.play()
        _state.value = _state.value.copy(playing = true)
        thread = Thread({ loop(src, audioTrack) }, "voice-player").apply { start() }
    }

    fun pause() {
        if (!playing) return
        playing = false
        thread?.join(1_000)
        thread = null
        releaseTrack()
        _state.value = _state.value.copy(playing = false)
    }

    fun seek(samples: Long) {
        val src = synchronized(lock) { source } ?: return
        val target = samples.coerceIn(0, src.totalSamples)
        if (playing) {
            seekTo = target
        } else {
            src.seek(target)
        }
        _state.value = _state.value.copy(positionSamples = target)
    }

    /** The loaded item changed length (an edit while playing). */
    fun refreshTotal(key: String) {
        val src = synchronized(lock) { source } ?: return
        if (_state.value.key == key) _state.value = _state.value.copy(totalSamples = src.totalSamples)
    }

    /** Stops and unloads. */
    fun stop() {
        pause()
        synchronized(lock) {
            runCatching { source?.close() }
            source = null
        }
        abandonFocus()
        unregisterNoisy()
        _state.value = PlayerState()
    }

    private fun loop(src: PlaybackSource, audioTrack: AudioTrack) {
        val frames = 2048
        val buffer = FloatArray(frames * src.channels)
        var position = _state.value.positionSamples
        var headBase = 0L
        var written = 0L
        while (playing) {
            val pendingSeek = seekTo
            if (pendingSeek >= 0) {
                seekTo = -1
                audioTrack.pause()
                audioTrack.flush()
                src.seek(pendingSeek)
                position = pendingSeek
                headBase = audioTrack.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                written = 0
                audioTrack.play()
            }
            val n = synchronized(lock) { src.read(buffer, frames) }
            if (n <= 0) {
                // Let the last buffer finish, then stop at the end.
                val end = written
                while (playing && seekTo < 0 && (audioTrack.playbackHeadPosition.toLong() and 0xFFFFFFFFL) - headBase < end) {
                    publish(position, audioTrack, headBase)
                    Thread.sleep(20)
                }
                if (seekTo >= 0) continue
                playing = false
                _state.value = _state.value.copy(playing = false, positionSamples = src.totalSamples)
                releaseTrackFromLoop(audioTrack)
                return
            }
            audioTrack.write(buffer, 0, n * src.channels, AudioTrack.WRITE_BLOCKING)
            written += n
            publish(position, audioTrack, headBase)
        }
    }

    private fun publish(start: Long, audioTrack: AudioTrack, headBase: Long) {
        val played = (audioTrack.playbackHeadPosition.toLong() and 0xFFFFFFFFL) - headBase
        _state.value = _state.value.copy(positionSamples = (start + played).coerceAtMost(_state.value.totalSamples))
    }

    private fun buildTrack(channels: Int): AudioTrack {
        val mask = if (channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val min = AudioTrack.getMinBufferSize(StudioAudio.SAMPLE_RATE, mask, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(StudioAudio.SAMPLE_RATE).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(mask).build(),
            )
            .setBufferSizeInBytes(maxOf(min, StudioAudio.SAMPLE_RATE / 10 * 4 * channels))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun releaseTrack() {
        track?.let {
            runCatching { it.pause(); it.flush(); it.stop() }
            it.release()
        }
        track = null
    }

    private fun releaseTrackFromLoop(audioTrack: AudioTrack) {
        runCatching { audioTrack.stop() }
        audioTrack.release()
        if (track === audioTrack) track = null
    }

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            Thread { pause() }.start()
        }
    }

    private fun requestFocus() {
        if (focusRequest != null) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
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
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) Thread { pause() }.start()
        }
    }

    private fun registerNoisy() {
        if (noisyRegistered) return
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
}
