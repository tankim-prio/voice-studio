package io.github.tankimprio.audioproduction.domain.edit

import io.github.tankimprio.audioproduction.domain.audio.FlacEncoder
import io.github.tankimprio.audioproduction.domain.dsp.EffectSpec
import io.github.tankimprio.audioproduction.domain.dsp.EffectType
import io.github.tankimprio.audioproduction.domain.dsp.Region
import io.github.tankimprio.audioproduction.domain.dsp.readAll
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.sin

private fun project(vararg clips: EditClip): EditProject {
    val src = EditSource("s", "s.wav", 1, 480_000, "Voice")
    return EditProject("p", "Edit", 0, 0, sources = listOf(src), tracks = listOf(EditTrack("t1", "Track 1", 0, clips.toList())))
}

private fun clip(id: String, position: Long, srcStart: Long, length: Long) = EditClip(id, "s", id, position, srcStart, length)

class EditOpsTest {
    @Test
    fun `split keeps the audio continuous`() {
        val p = project(clip("a", 1000, 500, 10_000))
        val out = EditOps.split(p, "a", 4000)
        val clips = out.tracks[0].clips
        assertEquals(2, clips.size)
        assertEquals(1000L, clips[0].position); assertEquals(3000L, clips[0].length); assertEquals(500L, clips[0].sourceStart)
        assertEquals(4000L, clips[1].position); assertEquals(3500L, clips[1].sourceStart); assertEquals(7000L, clips[1].length)
        assertEquals(p.duration, out.duration)
    }

    @Test
    fun `delete range with ripple closes the gap, without ripple leaves silence`() {
        val p = project(clip("a", 0, 0, 10_000), clip("b", 12_000, 20_000, 1_000))
        val rippled = EditOps.deleteRange(p, 2_000, 4_000, null, ripple = true)
        assertEquals(11_000L, rippled.duration)
        assertEquals(10_000L, rippled.tracks[0].clips.last().position)
        val gap = EditOps.deleteRange(p, 2_000, 4_000, null, ripple = false)
        assertEquals(13_000L, gap.duration)
        assertEquals(3, gap.tracks[0].clips.size)
    }

    @Test
    fun `insert silence moves later audio right and keep range trims the rest`() {
        val p = project(clip("a", 0, 0, 10_000))
        val ins = EditOps.insertSilence(p, 5_000, 2_000, null)
        assertEquals(12_000L, ins.duration)
        val kept = EditOps.keepRange(p, 2_000, 6_000, null)
        assertEquals(4_000L, kept.duration)
        assertEquals(2_000L, kept.tracks[0].clips[0].sourceStart)
        assertEquals(0L, kept.tracks[0].clips[0].position)
    }

    @Test
    fun `trim edges and join back`() {
        val p = project(clip("a", 1_000, 1_000, 10_000))
        val t1 = EditOps.trimStart(p, "a", 3_000, 480_000)
        val c1 = t1.clip("a")!!
        assertEquals(3_000L, c1.position); assertEquals(3_000L, c1.sourceStart); assertEquals(8_000L, c1.length)
        val t2 = EditOps.trimEnd(t1, "a", 6_000, 480_000)
        assertEquals(3_000L, t2.clip("a")!!.length)
        val split = EditOps.split(p, "a", 5_000)
        val joined = EditOps.join(split, split.tracks[0].clips.map { it.id })
        assertNotNull(joined)
        assertEquals(p.tracks[0].clips[0].copy(id = joined!!.tracks[0].clips[0].id), joined.tracks[0].clips[0])
        assertNull(EditOps.join(project(clip("a", 0, 0, 100), clip("b", 200, 500, 100)), listOf("a", "b")))
    }

    @Test
    fun `crossfade overlaps two clips with matching fades`() {
        val p = project(clip("a", 0, 0, 10_000), clip("b", 10_000, 20_000, 10_000))
        val out = EditOps.crossfade(p, "b", 2_000)
        val b = out.clip("b")!!
        assertEquals(8_000L, b.position); assertEquals(2_000L, b.fadeIn); assertEquals(2_000L, out.clip("a")!!.fadeOut)
    }

    @Test
    fun `truncate silence shortens long pauses`() {
        val p = project(clip("a", 0, 0, 100_000))
        val out = EditOps.truncateSilences(p, listOf(Region(10_000, 40_000)), 5_000, null)
        assertEquals(75_000L, out.duration)
    }

    @Test
    fun `processed clip length follows speed and repeat`() {
        val c = clip("a", 0, 0, 48_000).copy(process = ClipProcess(speed = 2.0, repeat = 1))
        assertEquals(48_000L, c.length)
        assertTrue(c.process.needsRender)
        assertFalse(ClipProcess().needsRender)
    }

    @Test
    fun `history undoes and redoes`() {
        val p = project(clip("a", 0, 0, 1000))
        val h = EditHistory(p)
        h.push("split", EditOps.split(p, "a", 500))
        h.push("delete", EditOps.removeClip(h.current, h.current.tracks[0].clips[1].id, false))
        assertEquals(1, h.current.tracks[0].clips.size)
        h.undo()
        assertEquals(2, h.current.tracks[0].clips.size)
        h.undo()
        assertEquals(p, h.current)
        h.redo()
        assertEquals("split", h.present.action)
        h.jumpTo(0)
        assertEquals(p, h.current)
    }

    @Test
    fun `voice preset replaces the previous preset only`() {
        val other = EffectSpec("mine", EffectType.REVERB)
        val robot = VoiceChanger.ROBOT.applyTo(ClipProcess(effects = listOf(other)))
        val deep = VoiceChanger.DEEP.applyTo(robot)
        assertTrue(deep.effects.any { it.id == "mine" })
        assertTrue(deep.effects.none { it.type == EffectType.VOCODER })
        assertEquals(-4.0, deep.pitchSemis, 0.0)
    }
}

class EditMixerTest {
    private val sr = 48_000

    private fun sine(n: Int, f: Double, a: Float) = FloatArray(n) { (sin(2 * Math.PI * f * it / sr) * a).toFloat() }

    @Test
    fun `mixer places clips on the timeline and lines up look-ahead effects`() {
        val data = FloatArray(48_000)
        data[24_000] = 0.5f // a single click in the middle of the source
        val audio = ArrayAudio(arrayOf(data))
        val c = EditClip("c", "s", "c", position = 1_000, sourceStart = 0, sourceLength = 48_000)
        val src = EditSource("s", "s.wav", 1, 48_000, "s")
        val track = EditTrack("t", "T", 0, listOf(c), effects = listOf(EffectSpec("l", EffectType.LIMITER)))
        val p = EditProject("p", "p", 0, 0, sources = listOf(src), tracks = listOf(track), master = MasterSettings(limiter = true))
        val mixer = EditMixer(p, { audio })
        val out = Array(2) { FloatArray(49_000) }
        var got = 0
        val block = Array(2) { FloatArray(1000) }
        while (true) {
            val n = mixer.readPlanar(block, 1000)
            if (n <= 0) break
            for (ch in 0..1) System.arraycopy(block[ch], 0, out[ch], got, n)
            got += n
        }
        assertEquals(49_000, got)
        val peakAt = out[0].indices.maxBy { abs(out[0][it]) }
        assertEquals(25_000, peakAt)
        mixer.seek(20_000)
        val after = Array(2) { FloatArray(10_000) }
        mixer.readPlanar(after, 10_000)
        assertEquals(5_000, after[0].indices.maxBy { abs(after[0][it]) })
    }

    @Test
    fun `mute solo and fades`() {
        val a = ArrayAudio(arrayOf(FloatArray(10_000) { 0.5f }))
        val c1 = EditClip("1", "s", "1", 0, 0, 10_000, fadeIn = 5_000, fadeCurve = FadeCurve.LINEAR)
        val c2 = EditClip("2", "s", "2", 0, 0, 10_000)
        val p = EditProject("p", "p", 0, 0, sources = listOf(EditSource("s", "s", 1, 10_000, "s")), tracks = listOf(
            EditTrack("t1", "1", 0, listOf(c1), solo = true),
            EditTrack("t2", "2", 1, listOf(c2)),
        ), master = MasterSettings(limiter = false))
        val m = EditMixer(p, { a })
        val out = Array(2) { FloatArray(10_000) }
        m.readPlanar(out, 10_000)
        assertEquals(0.25f, out[0][2_500], 0.01f) // half-way through a linear fade-in, only the solo track
        assertEquals(0.5f, out[0][8_000], 0.01f)
    }

    @Test
    fun `clip renderer outputs exactly the clip length`() {
        val a = ArrayAudio(arrayOf(sine(48_000, 300.0, 0.5f)))
        val c = EditClip("c", "s", "c", 0, 0, 48_000, process = ClipProcess(tempo = 1.25, pitchSemis = 3.0, reverse = true,
            effects = listOf(EffectSpec("r", EffectType.REVERB))))
        val out = ClipRenderer.pipeline(c, a, sr, 1).readAll()
        assertEquals(c.length.toInt(), out[0].size)
        assertTrue(out[0].any { abs(it) > 0.05f })
    }
}

/** Decodes the FLAC subset [FlacEncoder] writes, to prove the files are lossless and well-formed. */
private object TestFlacDecoder {
    class Bits(val d: ByteArray, var pos: Long) {
        fun read(n: Int): Int { var v = 0; repeat(n) { v = (v shl 1) or ((d[(pos / 8).toInt()].toInt() shr (7 - (pos % 8).toInt())) and 1); pos++ }; return v }
        fun readLong(n: Int): Long { var v = 0L; repeat(n) { v = (v shl 1) or read(1).toLong() }; return v }
        fun signed(n: Int): Int { val v = read(n); return if (v and (1 shl (n - 1)) != 0) v - (1 shl n) else v }
        fun unary(): Int { var z = 0; while (read(1) == 0) z++; return z }
        fun align() { if (pos % 8 != 0L) pos += 8 - pos % 8 }
    }

    fun decode(data: ByteArray): Triple<Int, Long, List<IntArray>> {
        assertEquals("fLaC", String(data, 0, 4))
        val b = Bits(data, 32)
        var last = 0
        var channels = 0; var bits = 0; var total = 0L
        while (last == 0) {
            last = b.read(1); val type = b.read(7); val len = b.read(24)
            val start = b.pos
            if (type == 0) {
                b.read(16); b.read(16); b.read(24); b.read(24); b.read(20)
                channels = b.read(3) + 1; bits = b.read(5) + 1; total = b.readLong(36)
            }
            b.pos = start + len * 8L
        }
        val out = List(channels) { ArrayList<Int>() }
        while (b.pos / 8 < data.size) {
            val frameStart = (b.pos / 8).toInt()
            assertEquals(0x3FFE, b.read(14)); b.read(2)
            assertEquals(0b0111, b.read(4)); b.read(4); b.read(4); b.read(3); b.read(1)
            var first = b.read(8)
            var extra = 0
            while (first and 0x80 != 0) { first = (first shl 1) and 0xFF; extra++ }
            repeat(maxOf(0, extra - 1)) { b.read(8) }
            val n = b.read(16) + 1
            val crc8 = FlacEncoder.crc8(data, (b.pos / 8).toInt() - frameStart + frameStart).let { FlacEncoder.crc8(data.copyOfRange(frameStart, (b.pos / 8).toInt()), (b.pos / 8).toInt() - frameStart) }
            assertEquals(crc8, b.read(8))
            for (c in 0 until channels) {
                b.read(1); val type = b.read(6); b.read(1)
                val x = IntArray(n)
                when {
                    type == 0 -> { val v = b.signed(bits); x.fill(v) }
                    type == 1 -> for (i in 0 until n) x[i] = b.signed(bits)
                    type and 0b111000 == 0b001000 -> {
                        val order = type and 7
                        for (i in 0 until order) x[i] = b.signed(bits)
                        assertEquals(0, b.read(2))
                        val po = b.read(4)
                        val parts = 1 shl po
                        var idx = order
                        for (p in 0 until parts) {
                            val k = b.read(4)
                            val end = (p + 1) * (n shr po)
                            while (idx < end) {
                                val u = (b.unary() shl k) or (if (k > 0) b.read(k) else 0)
                                val r = (u ushr 1) xor -(u and 1)
                                x[idx] = r + when (order) {
                                    0 -> 0
                                    1 -> x[idx - 1]
                                    2 -> 2 * x[idx - 1] - x[idx - 2]
                                    3 -> 3 * x[idx - 1] - 3 * x[idx - 2] + x[idx - 3]
                                    else -> 4 * x[idx - 1] - 6 * x[idx - 2] + 4 * x[idx - 3] - x[idx - 4]
                                }
                                idx++
                            }
                        }
                    }
                    else -> error("unexpected subframe $type")
                }
                out[c].addAll(x.toList())
            }
            b.align()
            val crc16 = FlacEncoder.crc16(data.copyOfRange(frameStart, (b.pos / 8).toInt()), (b.pos / 8).toInt() - frameStart)
            assertEquals(crc16, b.read(16))
        }
        return Triple(bits, total, out.map { it.toIntArray() })
    }
}

class FlacTest {
    @Test
    fun `flac round trip is lossless for 24-bit stereo and 16-bit mono`() {
        for ((bits, ch) in listOf(24 to 2, 16 to 1)) {
            val frames = 10_000
            val planar = Array(ch) { c -> FloatArray(frames) { i -> (sin(i * 0.03 + c) * 0.6 + if (i in 4000..4100) 0.0 else sin(i * 0.7) * 0.05).toFloat() } }
            for (i in 6000 until 6500) for (c in 0 until ch) planar[c][i] = 0f // a constant block piece
            val bytes = ByteArrayOutputStream()
            val enc = FlacEncoder(bytes, 48_000, ch, bits, frames.toLong(), mapOf("title" to "Test"))
            enc.write(planar, 3000); enc.write(Array(ch) { planar[it].copyOfRange(3000, frames) }, frames - 3000)
            enc.finish()
            val (b, total, decoded) = TestFlacDecoder.decode(bytes.toByteArray())
            assertEquals(bits, b)
            assertEquals(frames.toLong(), total)
            if (bits == 24) {
                for (c in 0 until ch) {
                    val expected = IntArray(frames) { Math.round(planar[c][it] * 8388607f) }
                    assertArrayEquals(expected, decoded[c])
                }
            } else {
                // 16-bit uses dither: within one step of the exact value.
                for (i in 0 until frames) assertTrue(abs(decoded[0][i] - planar[0][i] * 32767f) <= 1.6f)
            }
            assertTrue(bytes.size() < frames * ch * bits / 8)
        }
    }
}

class EditCodecTest {
    @Test
    fun `edit project survives a save and load`() {
        val clip = EditClip("c", "s", "Voice \"1\"\n", 100, 20, 48_000, gainDb = -3.5, fadeIn = 10, fadeOut = 20, fadeCurve = FadeCurve.FAST,
            envelope = listOf(EnvelopePoint(0, -2.0), EnvelopePoint(1000, 1.5)),
            process = ClipProcess(reverse = true, speed = 1.5, speedEndOrNull = 0.75, tempo = 1.1, pitchSemis = -2.0, keepFormant = false,
                formantSemis = 1.0, stretch = 2.0, repeat = 2, channelOp = io.github.tankimprio.audioproduction.domain.dsp.ChannelOp.SWAP,
                effects = listOf(EffectSpec("e", EffectType.ECHO).with("delay", 321.0).copy(enabled = false, data = listOf(1.0, 2.5)))))
        val p = EditProject("p", "বাংলা edit", 5, 9, sources = listOf(EditSource("s", "s.wav", 2, 123_456, "Song")),
            tracks = listOf(EditTrack("t", "Music", 3, listOf(clip), muted = true, solo = false, volumeDb = -6.0, pan = 0.25,
                effects = listOf(EffectSpec("x", EffectType.COMPRESSOR)), duck = true, duckAmountDb = 9.0)),
            labels = listOf(EditLabel("l", 5, 10, "Intro")),
            master = MasterSettings(listOf(EffectSpec("m", EffectType.GRAPHIC_EQ)), -16.0, 2.25, false, -1.5))
        val text = EditCodec.encode(p)
        assertEquals(p, EditCodec.decode(text))
        assertEquals(EditJobs.renderKey(clip), EditJobs.renderKey(clip.copy(position = 9_999, gainDb = 4.0)))
        assertFalse(EditJobs.renderKey(clip) == EditJobs.renderKey(clip.copy(process = clip.process.copy(tempo = 1.2))))
    }

    @Test
    fun `planar wav reader returns each channel`() {
        val f = java.io.File.createTempFile("planar", ".wav")
        try {
            val w = io.github.tankimprio.audioproduction.domain.audio.WavFileWriter(f, 48_000, 2, io.github.tankimprio.audioproduction.domain.audio.SampleFormat.FLOAT_32)
            w.write(FloatArray(2000) { if (it % 2 == 0) 0.25f else -0.5f }, 2000)
            w.close()
            val r = PlanarWavReader.open(f)!!
            assertEquals(1000L, r.length); assertEquals(2, r.channels)
            val d = Array(2) { FloatArray(10) }
            assertEquals(10, r.read(995, d, 10).let { it + 5 })
            assertEquals(0.25f, d[0][0], 0f); assertEquals(-0.5f, d[1][4], 0f)
            r.close()
        } finally { f.delete() }
    }
}
