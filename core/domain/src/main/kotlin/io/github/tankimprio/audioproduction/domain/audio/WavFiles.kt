package io.github.tankimprio.audioproduction.domain.audio

import java.io.Closeable
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Writes a WAV file that stays playable even if the app is killed: the header sizes are refreshed with
 * [syncHeader] while recording, and an unfinished file can still be recovered from its length.
 */
class WavFileWriter(
    file: File,
    private val sampleRate: Int,
    private val channels: Int,
    private val format: SampleFormat,
    private val dither: Boolean = format == SampleFormat.PCM_16,
) : Closeable {
    private val raf = RandomAccessFile(file, "rw")
    private val converter = SampleConverter()
    private val fields = WavCodec.sizeFields(format)
    private var buffer = ByteBuffer.allocate(16_384).order(ByteOrder.LITTLE_ENDIAN)
    private var dataBytes = 0L
    private var closed = false

    /** Samples clipped while converting (only possible for integer formats). */
    var clippedSamples = 0L
        private set

    val framesWritten: Long get() = dataBytes / (channels * format.bytesPerSample)

    init {
        raf.setLength(0)
        raf.write(WavCodec.header(sampleRate, channels, format, 0))
    }

    /** Writes [count] samples (interleaved when stereo). */
    fun write(samples: FloatArray, count: Int) {
        val bytes = count * format.bytesPerSample
        if (buffer.capacity() < bytes) buffer = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.clear()
        clippedSamples += converter.encode(samples, count, format, buffer, dither)
        raf.write(buffer.array(), 0, buffer.position())
        dataBytes += bytes
    }

    /** Updates the sizes in the header and flushes to storage. */
    fun syncHeader() {
        val end = raf.filePointer
        writeIntAt(fields.riffSizeAt.toLong(), WavCodec.headerSize(format) - 8 + dataBytes)
        writeIntAt(fields.dataSizeAt.toLong(), dataBytes)
        fields.factFramesAt?.let { writeIntAt(it.toLong(), framesWritten) }
        raf.seek(end)
        raf.fd.sync()
    }

    private fun writeIntAt(position: Long, value: Long) {
        raf.seek(position)
        val v = value.coerceIn(0L, 0xFFFFFFFFL)
        raf.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            syncHeader()
        } finally {
            raf.close()
        }
    }
}

/** Writes a WAV whose length is known in advance to any stream (for exports to a user-chosen location). */
class WavStreamWriter(
    private val out: OutputStream,
    sampleRate: Int,
    channels: Int,
    private val format: SampleFormat,
    totalFrames: Long,
    private val dither: Boolean = format == SampleFormat.PCM_16,
) {
    private val converter = SampleConverter()
    private var buffer = ByteBuffer.allocate(16_384).order(ByteOrder.LITTLE_ENDIAN)

    var clippedSamples = 0L
        private set

    init {
        out.write(WavCodec.header(sampleRate, channels, format, totalFrames * channels * format.bytesPerSample))
    }

    fun write(samples: FloatArray, count: Int) {
        val bytes = count * format.bytesPerSample
        if (buffer.capacity() < bytes) buffer = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.clear()
        clippedSamples += converter.encode(samples, count, format, buffer, dither)
        out.write(buffer.array(), 0, buffer.position())
    }
}

/**
 * Reads a WAV file as mono float samples from any position (several channels are averaged).
 * Each reader keeps its own file handle, so the mixer can read many takes at once.
 */
class WavFileReader private constructor(private val raf: RandomAccessFile, val info: WavInfo) : SampleSource, Closeable {
    private var bytes = ByteBuffer.allocate(0).order(ByteOrder.LITTLE_ENDIAN)
    private var frameTemp = FloatArray(0)

    override val length: Long get() = info.frames

    override fun read(position: Long, dest: FloatArray, count: Int): Int {
        if (position < 0 || position >= info.frames || count <= 0) return 0
        val frames = minOf(count.toLong(), info.frames - position).toInt()
        val byteCount = frames * info.frameBytes
        if (bytes.capacity() < byteCount) bytes = ByteBuffer.allocate(byteCount).order(ByteOrder.LITTLE_ENDIAN)
        bytes.clear()
        raf.seek(info.dataOffset + position * info.frameBytes)
        raf.readFully(bytes.array(), 0, byteCount)
        bytes.limit(byteCount)
        if (info.channels == 1) {
            SampleConverter.decode(bytes, info.format, dest, frames)
        } else {
            val samples = frames * info.channels
            if (frameTemp.size < samples) frameTemp = FloatArray(samples)
            SampleConverter.decode(bytes, info.format, frameTemp, samples)
            for (f in 0 until frames) {
                var sum = 0f
                for (c in 0 until info.channels) sum += frameTemp[f * info.channels + c]
                dest[f] = sum / info.channels
            }
        }
        return frames
    }

    override fun close() = raf.close()

    companion object {
        /** Opens [file], or returns null when it is missing or not a readable WAV. */
        fun open(file: File): WavFileReader? {
            if (!file.isFile) return null
            val raf = RandomAccessFile(file, "r")
            return try {
                val head = ByteArray(minOf(raf.length(), 65_536L).toInt())
                raf.readFully(head)
                val info = WavCodec.parse(head, raf.length())
                if (info == null) {
                    raf.close()
                    null
                } else {
                    WavFileReader(raf, info)
                }
            } catch (e: java.io.IOException) {
                raf.close()
                null
            }
        }
    }
}

/** Reads a whole take through [TakeAnalyzer] (used when importing or recovering a take). */
fun analyzeWav(reader: WavFileReader): TakeReport {
    val analyzer = TakeAnalyzer(reader.info.sampleRate)
    val buf = FloatArray(8192)
    var pos = 0L
    while (true) {
        val n = reader.read(pos, buf, buf.size)
        if (n <= 0) break
        analyzer.add(buf, 0, n)
        pos += n
    }
    return analyzer.result()
}
