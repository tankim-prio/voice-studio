package io.github.tankimprio.audioproduction.domain.audio

import io.github.tankimprio.audioproduction.domain.project.RecordingQueue
import io.github.tankimprio.audioproduction.domain.project.TakeNumbering
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

private const val SR = StudioAudio.SAMPLE_RATE
private fun sec(s: Double) = StudioAudio.secondsToSamples(s)

class AutoArrangerTest {
    /** Blueprint reference: Rafi 0–3, Tuhin 3–5, Kuddus 5–9, Mim 9–11 + Rafi 9–12 → 12 s. */
    @Test
    fun blueprintReferenceScene() {
        val result = AutoArranger.arrange(
            listOf(
                listOf(AutoArranger.ClipInput("rafi1", sec(3.0))),
                listOf(AutoArranger.ClipInput("tuhin", sec(2.0))),
                listOf(AutoArranger.ClipInput("kuddus", sec(4.0))),
                listOf(AutoArranger.ClipInput("mim", sec(2.0)), AutoArranger.ClipInput("rafi2", sec(3.0))),
            ),
            gapSamples = 0,
        )
        assertEquals(sec(12.0), result.totalSamples)
        assertEquals(0L, result.clip("rafi1")!!.start)
        assertEquals(sec(3.0), result.clip("tuhin")!!.start)
        assertEquals(sec(5.0), result.clip("kuddus")!!.start)
        assertEquals(sec(9.0), result.clip("mim")!!.start)
        assertEquals(sec(11.0), result.clip("mim")!!.end)
        assertEquals(sec(9.0), result.clip("rafi2")!!.start)
        assertEquals(sec(12.0), result.clip("rafi2")!!.end)
    }

    @Test
    fun gapIsAddedBetweenGroupsOnly() {
        val result = AutoArranger.arrange(
            listOf(listOf(AutoArranger.ClipInput("a", 100)), listOf(AutoArranger.ClipInput("b", 50))),
            gapSamples = 10,
        )
        assertEquals(0L, result.clip("a")!!.start)
        assertEquals(110L, result.clip("b")!!.start)
        assertEquals(160L, result.totalSamples)
    }

    @Test
    fun missingDialoguesAreSkippedWithoutGap() {
        val result = AutoArranger.arrange(
            listOf(listOf(AutoArranger.ClipInput("a", 100)), emptyList(), listOf(AutoArranger.ClipInput("c", 20))),
            gapSamples = 5,
        )
        assertEquals(105L, result.clip("c")!!.start)
        assertEquals(2, result.groups.size)
    }

    @Test
    fun offsetDelaysOneSimultaneousClipAndExtendsTheGroup() {
        val result = AutoArranger.arrange(
            listOf(
                listOf(AutoArranger.ClipInput("a", 100), AutoArranger.ClipInput("b", 100, offsetSamples = 30)),
                listOf(AutoArranger.ClipInput("c", 10)),
            ),
            gapSamples = 0,
        )
        assertEquals(30L, result.clip("b")!!.start)
        assertEquals(130L, result.clip("c")!!.start)
    }

    @Test
    fun emptySceneHasZeroLength() {
        assertEquals(0L, AutoArranger.arrange(emptyList(), 0).totalSamples)
    }

    @Test
    fun gapAndTimeText() {
        assertEquals("0.00 s", GapRules.format(0))
        assertEquals("0.20 s", GapRules.format(200))
        assertEquals(GapRules.MAX_MS, GapRules.clamp(99_999))
        assertEquals("0:12.0", TimeText.of(sec(12.0)))
        assertEquals("1:05.5", TimeText.of(sec(65.5)))
        assertEquals("1:05", TimeText.of(sec(65.0), tenths = false))
    }
}

class LevelsTest {
    @Test
    fun decibels() {
        assertEquals(0.0, Decibels.fromAmplitude(1.0), 1e-9)
        assertEquals(-6.02, Decibels.fromAmplitude(0.5), 0.01)
        assertEquals(Decibels.SILENCE_DB, Decibels.fromAmplitude(0.0), 0.0)
        assertEquals(0.5, Decibels.toGain(-6.0206), 1e-4)
        assertEquals(0.5f, Decibels.meterFraction(-30.0), 1e-6f)
    }

    @Test
    fun zonesFollowTheTarget() {
        assertEquals(LevelZone.GOOD, LevelZone.of(-9.0))
        assertEquals(LevelZone.GOOD, LevelZone.of(-12.0))
        assertEquals(LevelZone.LOUD, LevelZone.of(-3.0))
        assertEquals(LevelZone.CLIPPING, LevelZone.of(0.0))
        assertEquals(LevelZone.LOW, LevelZone.of(-18.0))
        assertEquals(LevelZone.TOO_QUIET, LevelZone.of(-40.0))
        assertEquals(LevelZone.SILENT, LevelZone.of(-90.0))
    }

    @Test
    fun blockLevelCountsClipping() {
        val level = BlockLevel.of(floatArrayOf(0.5f, -1f, 0.25f, 1f))
        assertEquals(1f, level.peak)
        assertEquals(2, level.clippedSamples)
    }
}

class TakeAnalyzerTest {
    private fun noise(n: Int, amp: Float, seed: Int = 7): FloatArray {
        val r = java.util.Random(seed.toLong())
        return FloatArray(n) { (r.nextFloat() * 2 - 1) * amp }
    }

    @Test
    fun findsSpeechBetweenSilenceAndEstimatesNoise() {
        val quiet = noise(SR, 0.001f) // ≈ −60 dBFS noise, 1 s
        val tone = FloatArray(SR) { (0.4 * sin(2 * PI * 220 * it / SR)).toFloat() }
        val take = quiet + tone + quiet
        val analyzer = TakeAnalyzer()
        analyzer.add(take)
        val report = analyzer.result()
        assertEquals(take.size.toLong(), report.lengthSamples)
        assertTrue("noise ${report.noiseFloorDb}", report.noiseFloorDb < -55)
        assertEquals(-7.96, report.peakDb, 0.1)
        // Speech starts at 1 s, minus the 120 ms safety pad; ends at 2 s plus 200 ms.
        assertEquals((SR - SR * 120 / 1000).toDouble(), report.speechStart.toDouble(), SR * 0.03)
        assertEquals((2 * SR + SR * 200 / 1000).toDouble(), report.speechEnd.toDouble(), SR * 0.03)
        assertEquals(listOf(TakeFinding.GOOD_LEVEL), report.findings)
    }

    @Test
    fun silentTakeKeepsEverything() {
        val analyzer = TakeAnalyzer()
        analyzer.add(FloatArray(SR))
        val report = analyzer.result()
        assertEquals(0L, report.speechStart)
        assertEquals(SR.toLong(), report.speechEnd)
    }

    @Test
    fun clippedAndNoisyTakesAreReported() {
        val analyzer = TakeAnalyzer()
        analyzer.add(noise(SR, 0.02f) + FloatArray(100) { 1f })
        val findings = analyzer.result().findings
        assertTrue(TakeFinding.CLIPPED in findings)
        assertTrue(TakeFinding.NOISY in findings)
    }

    @Test
    fun micCheck() {
        val ok = MicCheck.evaluate(-65.0, -9.0, clipped = false)
        assertEquals(MicCheck.Room.QUIET, ok.room)
        assertEquals(MicCheck.Level.GOOD, ok.level)
        assertEquals(MicCheck.Room.NOISY, MicCheck.evaluate(-40.0, -9.0, false).room)
        assertEquals(MicCheck.Level.TOO_LOUD, MicCheck.evaluate(-65.0, -9.0, true).level)
        assertEquals(MicCheck.Level.TOO_QUIET, MicCheck.evaluate(-65.0, -30.0, false).level)
    }
}

class WavCodecTest {
    @Test
    fun floatHeaderRoundTrip() {
        val header = WavCodec.header(48_000, 1, SampleFormat.FLOAT_32, dataBytes = 4_000)
        assertEquals(58, header.size)
        val info = WavCodec.parse(header, fileLength = 58L + 4_000)!!
        assertEquals(48_000, info.sampleRate)
        assertEquals(SampleFormat.FLOAT_32, info.format)
        assertEquals(58L, info.dataOffset)
        assertEquals(1_000L, info.frames)
        val fields = WavCodec.sizeFields(SampleFormat.FLOAT_32)
        val b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(4_000, b.getInt(fields.dataSizeAt))
        assertEquals(1_000, b.getInt(fields.factFramesAt!!))
        assertEquals(58 - 8 + 4_000, b.getInt(fields.riffSizeAt))
    }

    @Test
    fun pcmHeaderRoundTripStereo24() {
        val header = WavCodec.header(44_100, 2, SampleFormat.PCM_24, dataBytes = 600)
        assertEquals(44, header.size)
        val info = WavCodec.parse(header, 644)!!
        assertEquals(2, info.channels)
        assertEquals(SampleFormat.PCM_24, info.format)
        assertEquals(100L, info.frames)
    }

    @Test
    fun interruptedRecordingIsRecoveredFromFileLength() {
        val header = WavCodec.header(48_000, 1, SampleFormat.PCM_16, dataBytes = 0)
        val info = WavCodec.parse(header, fileLength = 44L + 2_001)!!
        assertEquals(2_000L, info.dataBytes) // incomplete last sample dropped
    }

    @Test
    fun notAWav() {
        assertNull(WavCodec.parse("hello world, not audio".toByteArray(), 22))
    }

    @Test
    fun sampleConversionRoundTrip() {
        val src = floatArrayOf(0f, 0.5f, -0.5f, 0.999f, -1f, 1.5f)
        for (format in listOf(SampleFormat.PCM_16, SampleFormat.PCM_24, SampleFormat.FLOAT_32)) {
            val buf = ByteBuffer.allocate(src.size * format.bytesPerSample).order(ByteOrder.LITTLE_ENDIAN)
            val clipped = SampleConverter().encode(src, src.size, format, buf, dither = false)
            assertEquals(1, clipped)
            buf.flip()
            val back = FloatArray(src.size)
            SampleConverter.decode(buf, format, back, src.size)
            for (i in 0 until 5) assertEquals("$format #$i", src[i], back[i], 1f / 16_000)
            assertEquals(1f, back[5], 1f / 16_000)
        }
    }

    @Test
    fun ditherStaysWithinOneStep() {
        val src = FloatArray(1000) { 0.25f }
        val buf = ByteBuffer.allocate(2000).order(ByteOrder.LITTLE_ENDIAN)
        SampleConverter().encode(src, src.size, SampleFormat.PCM_16, buf, dither = true)
        buf.flip()
        repeat(1000) { assertTrue(abs(buf.short - 8192) <= 2) }
    }
}

class ResamplerTest {
    private fun resample(input: FloatArray, from: Int, to: Int, block: Int = 1000): FloatArray {
        val out = ArrayList<Float>()
        val r = Resampler(from, to)
        var i = 0
        while (i < input.size) {
            val n = minOf(block, input.size - i)
            r.process(input.copyOfRange(i, i + n), n) { buf, c -> for (k in 0 until c) out += buf[k] }
            i += n
        }
        r.flush { buf, c -> for (k in 0 until c) out += buf[k] }
        return out.toFloatArray()
    }

    private fun rms(a: FloatArray, from: Int, to: Int): Double = sqrt((from until to).sumOf { a[it].toDouble() * a[it] } / (to - from))

    @Test
    fun upsampling441To48KeepsDurationAndLevel() {
        val input = FloatArray(44_100) { (0.5 * sin(2 * PI * 1000 * it / 44_100)).toFloat() }
        val out = resample(input, 44_100, 48_000)
        assertEquals(48_000, out.size)
        assertEquals(0.5 / sqrt(2.0), rms(out, 2_000, 46_000), 0.005)
        // The 1 kHz sine is still 1 kHz: compare with an ideal 48 kHz sine.
        var err = 0.0
        for (k in 2_000 until 46_000) err += abs(out[k] - 0.5 * sin(2 * PI * 1000 * k / 48_000))
        assertTrue("error ${err / 44_000}", err / 44_000 < 0.002)
    }

    @Test
    fun downsamplingRemovesContentAboveNewNyquist() {
        // 23 kHz exists at 48 kHz but cannot exist at 44.1 kHz (limit 22.05 kHz): it must be filtered out.
        val input = FloatArray(48_000) { (0.5 * sin(2 * PI * 23_000 * it / 48_000)).toFloat() }
        val out = resample(input, 48_000, 44_100)
        assertEquals(44_100, out.size)
        assertTrue("leak ${rms(out, 2_000, 42_000)}", rms(out, 2_000, 42_000) < 0.005)
    }

    @Test
    fun blockSizeDoesNotChangeTheResult() {
        val input = FloatArray(10_000) { (sin(it * 0.05) * 0.3).toFloat() }
        val a = resample(input, 22_050, 48_000, block = 7)
        val b = resample(input, 22_050, 48_000, block = 4096)
        assertEquals(a.size, b.size)
        for (i in a.indices) assertEquals(a[i], b[i], 1e-6f)
    }

    @Test
    fun sameRatePassesThrough() {
        val input = floatArrayOf(0.1f, 0.2f, 0.3f)
        assertTrue(resample(input, 48_000, 48_000).contentEquals(input))
    }
}

class MixerAndVoiceTest {
    @Test
    fun simultaneousClipsAddUpAndPanWorks() {
        val a = ArraySource(FloatArray(1000) { 0.25f })
        val b = ArraySource(FloatArray(1000) { 0.25f })
        val mixer = SceneMixer(
            listOf(MixClip(a, 0, 0, 1000), MixClip(b, 0, 0, 1000, pan = 1.0)),
            channels = 2,
            totalSamples = 1000,
        )
        val out = FloatArray(2000)
        assertEquals(1000, mixer.read(out, 1000))
        // Middle of the clip (no edge fades): centre clip 0.25 on both sides, hard-right clip only on the right.
        assertEquals(0.25f, out[1000], 1e-4f)
        assertEquals(0.25f + 0.25f * sqrt(2.0).toFloat(), out[1001], 1e-4f)
        assertEquals(0, mixer.read(out, 1000))
    }

    @Test
    fun clipsPlayAtTheirTimelinePositionWithTrim() {
        val source = ArraySource(FloatArray(2000) { it.toFloat() / 2000 })
        val mixer = SceneMixer(listOf(MixClip(source, timelineStart = 500, sourceStart = 1000, length = 800)), 1, 1500)
        val out = FloatArray(1500)
        mixer.read(out, 1500)
        assertEquals(0f, out[499], 0f)
        assertEquals((1000 + 400) / 2000f, out[900], 1e-5f) // middle of the clip, after the fade-in
        assertEquals(0f, out[1400], 0f)
    }

    @Test
    fun volumeAndSafetyGain() {
        val mixer = SceneMixer(listOf(MixClip(ArraySource(FloatArray(1000) { 0.5f }), 0, 0, 1000, volumeDb = -6.0206)), 1, 1000)
        val out = FloatArray(1000)
        mixer.read(out, 1000)
        assertEquals(0.25f, out[500], 1e-4f)
        assertEquals(1f, SafetyGain.forPeak(-3.0))
        assertEquals(Decibels.toGain(-2.0).toFloat(), SafetyGain.forPeak(1.0), 1e-6f)
    }

    @Test
    fun neutralVoiceChangesNothingAndBassBoostRaisesLowTones() {
        val low = FloatArray(SR) { (0.1 * sin(2 * PI * 60 * it / SR)).toFloat() }
        val copy = low.copyOf()
        VoiceProcessor(VoiceProfile()).process(copy, copy.size)
        assertTrue(copy.contentEquals(low))
        VoiceProcessor(VoicePreset.DEEP.profile()).process(copy, copy.size)
        val gain = Decibels.fromAmplitude(copy.drop(SR / 2).maxOf { abs(it) }.toDouble()) - Decibels.fromAmplitude(0.1)
        assertEquals(5.0, gain, 0.7)
    }

    @Test
    fun editingSlidersBecomesCustomUnlessItMatchesAPreset() {
        val warm = VoicePreset.WARM.profile()
        assertEquals(VoicePreset.CUSTOM, warm.edited(treble = 1.0).preset)
        assertEquals(VoicePreset.NATURAL, warm.edited(bass = 0.0, treble = 0.0).preset)
        assertEquals(12.0, VoiceProfile().edited(bass = 40.0).bassDb, 0.0)
        assertEquals(VoicePreset.DEEP, VoicePreset.fromStorageId("deep"))
        assertEquals(VoicePreset.NATURAL, VoicePreset.fromStorageId("unknown"))
    }
}

class RecordingQueueTest {
    private val dialogues = listOf(
        RecordingQueue.DialogueSpeakers("d1", listOf("rafi")),
        RecordingQueue.DialogueSpeakers("d2", listOf("mim", "rafi")),
        RecordingQueue.DialogueSpeakers("d3", listOf("tuhin")),
    )

    @Test
    fun simultaneousSpeakersEachGetASlotInOrder() {
        val slots = RecordingQueue.slots(dialogues)
        assertEquals(listOf("d1/rafi", "d2/mim", "d2/rafi", "d3/tuhin"), slots.map { "${it.dialogueId}/${it.characterId}" })
        assertEquals(2, RecordingQueue.indexOf(slots, "d2", "rafi"))
        assertEquals(0, RecordingQueue.indexOf(slots, "gone", "x"))
    }

    @Test
    fun nextMissingWrapsAroundAndStopsWhenDone() {
        val slots = RecordingQueue.slots(dialogues)
        val done = setOf("d1" to "rafi", "d2" to "rafi")
        assertEquals(1, RecordingQueue.firstMissing(slots, done))
        assertEquals(3, RecordingQueue.nextMissing(slots, done, 1))
        assertEquals(1, RecordingQueue.nextMissing(slots, done, 3))
        val all = slots.map { it.dialogueId to it.characterId }.toSet()
        assertNull(RecordingQueue.nextMissing(slots, all, 0))
        assertNull(RecordingQueue.firstMissing(slots, all))
        assertNotNull(RecordingQueue.firstMissing(slots, emptySet()))
    }

    @Test
    fun takeNumbersAreNeverReused() {
        assertEquals(1, TakeNumbering.next(emptyList()))
        assertEquals(4, TakeNumbering.next(listOf(1, 3)))
    }
}

class WavFilesTest {
    @Test
    fun writeThenReadFloatAndRecoverUnfinishedFile() {
        val dir = java.nio.file.Files.createTempDirectory("wav").toFile()
        try {
            val file = java.io.File(dir, "take.wav")
            val samples = FloatArray(10_000) { (0.3 * sin(it * 0.01)).toFloat() }
            WavFileWriter(file, SR, 1, SampleFormat.FLOAT_32).use { w ->
                w.write(samples, 6_000)
                w.syncHeader()
                w.write(samples.copyOfRange(6_000, 10_000), 4_000)
            }
            WavFileReader.open(file)!!.use { r ->
                assertEquals(10_000L, r.length)
                val back = FloatArray(100)
                assertEquals(100, r.read(5_950, back, 100))
                for (i in 0 until 100) assertEquals(samples[5_950 + i], back[i], 0f)
                assertEquals(0, r.read(10_000, back, 100))
                assertEquals(-10.46, analyzeWav(r).peakDb, 0.05)
            }
            // A recording killed before the header was finished is still readable from the file length.
            val raw = file.readBytes()
            val broken = java.io.File(dir, "broken.wav")
            broken.writeBytes(WavCodec.header(SR, 1, SampleFormat.FLOAT_32, 0) + raw.copyOfRange(58, raw.size))
            WavFileReader.open(broken)!!.use { assertEquals(10_000L, it.length) }
            assertNull(WavFileReader.open(java.io.File(dir, "missing.wav")))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun stereoPcm16IsReadAsMono() {
        val out = java.io.ByteArrayOutputStream()
        val w = WavStreamWriter(out, 44_100, 2, SampleFormat.PCM_16, totalFrames = 2, dither = false)
        w.write(floatArrayOf(0.5f, 0.25f, -0.5f, 0.5f), 4)
        val dir = java.nio.file.Files.createTempDirectory("wav").toFile()
        try {
            val file = java.io.File(dir, "s.wav").apply { writeBytes(out.toByteArray()) }
            WavFileReader.open(file)!!.use { r ->
                assertEquals(2L, r.length)
                assertEquals(44_100, r.info.sampleRate)
                val back = FloatArray(2)
                r.read(0, back, 2)
                assertEquals(0.375f, back[0], 1e-4f)
                assertEquals(0f, back[1], 1e-4f)
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
