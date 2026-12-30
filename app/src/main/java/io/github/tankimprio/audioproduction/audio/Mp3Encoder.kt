package io.github.tankimprio.audioproduction.audio

import java.io.Closeable

/** MP3 encoding through the bundled LAME library (LGPL). Planar float input, −1…1. */
class Mp3Encoder(sampleRate: Int, private val channels: Int, bitrateKbps: Int, tags: Map<String, String>) : Closeable {
    private var handle: Long = if (available) nativeInit(sampleRate, channels, bitrateKbps, tags["title"], tags["artist"], tags["album"]) else 0L

    init {
        check(handle != 0L) { "MP3 encoder could not start" }
    }

    fun encode(left: FloatArray, right: FloatArray, frames: Int): ByteArray = nativeEncode(handle, left, right, frames)

    fun flush(): ByteArray = nativeFlush(handle)

    override fun close() {
        if (handle != 0L) nativeClose(handle)
        handle = 0
    }

    companion object {
        /** False if the native library is missing (e.g. an unsupported processor). */
        val available: Boolean by lazy {
            runCatching { System.loadLibrary("vsmp3"); true }.getOrDefault(false)
        }

        @JvmStatic private external fun nativeInit(sampleRate: Int, channels: Int, bitrate: Int, title: String?, artist: String?, album: String?): Long
        @JvmStatic private external fun nativeEncode(handle: Long, left: FloatArray, right: FloatArray, frames: Int): ByteArray
        @JvmStatic private external fun nativeFlush(handle: Long): ByteArray
        @JvmStatic private external fun nativeClose(handle: Long)
    }
}
