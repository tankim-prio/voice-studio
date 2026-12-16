package io.github.tankimprio.audioproduction.domain.edit

import io.github.tankimprio.audioproduction.domain.dsp.ChannelOp
import io.github.tankimprio.audioproduction.domain.dsp.EffectSpec
import io.github.tankimprio.audioproduction.domain.dsp.EffectType

/**
 * A very small JSON reader/writer (objects, arrays, strings, numbers, booleans, null), so edit files are
 * plain text that survives app updates and the code stays testable without Android.
 */
object MiniJson {
    fun write(value: Any?): String = StringBuilder().also { write(value, it) }.toString()

    private fun write(v: Any?, sb: StringBuilder) {
        when (v) {
            null -> sb.append("null")
            is String -> string(v, sb)
            is Boolean -> sb.append(v)
            is Int, is Long -> sb.append(v.toString())
            is Double -> if (v.isFinite()) {
                if (v == Math.rint(v) && kotlin.math.abs(v) < 1e15) sb.append(v.toLong()) else sb.append(v.toString())
            } else sb.append("0")
            is Float -> write(v.toDouble(), sb)
            is Number -> write(v.toDouble(), sb)
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, value) in v) {
                    if (!first) sb.append(',')
                    first = false
                    string(k.toString(), sb); sb.append(':'); write(value, sb)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (item in v) { if (!first) sb.append(','); first = false; write(item, sb) }
                sb.append(']')
            }
            else -> string(v.toString(), sb)
        }
    }

    private fun string(s: String, sb: StringBuilder) {
        sb.append('"')
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        sb.append('"')
    }

    /** Parses [text]; objects become Map<String, Any?>, arrays List<Any?>, numbers Double. */
    fun parse(text: String): Any? {
        val p = Parser(text)
        val v = p.value()
        p.skipWs()
        require(p.i == text.length) { "Unexpected text at ${p.i}" }
        return v
    }

    private class Parser(val s: String) {
        var i = 0

        fun skipWs() { while (i < s.length && s[i].isWhitespace()) i++ }

        fun value(): Any? {
            skipWs()
            require(i < s.length) { "Unexpected end" }
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw IllegalArgumentException("Bad JSON at $i")
            }
        }

        private fun literal(word: String, v: Any?): Any? {
            require(s.startsWith(word, i)) { "Bad JSON at $i" }
            i += word.length
            return v
        }

        private fun num(): Double {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            return s.substring(start, i).toDouble()
        }

        private fun str(): String {
            i++
            val sb = StringBuilder()
            while (true) {
                require(i < s.length) { "Unclosed string" }
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        when (val e = s[i++]) {
                            'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> sb.append(e)
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun arr(): List<Any?> {
            i++
            val out = ArrayList<Any?>()
            skipWs()
            if (s[i] == ']') { i++; return out }
            while (true) {
                out.add(value())
                skipWs()
                when (s[i++]) { ',' -> continue; ']' -> return out; else -> throw IllegalArgumentException("Bad array at $i") }
            }
        }

        private fun obj(): Map<String, Any?> {
            i++
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (s[i] == '}') { i++; return out }
            while (true) {
                skipWs()
                val k = str()
                skipWs()
                require(s[i++] == ':') { "Bad object at $i" }
                out[k] = value()
                skipWs()
                when (s[i++]) { ',' -> continue; '}' -> return out; else -> throw IllegalArgumentException("Bad object at $i") }
            }
        }
    }
}

/** Saves and loads an [EditProject] as JSON. Unknown or missing fields fall back to defaults. */
object EditCodec {
    const val VERSION = 1

    fun encode(p: EditProject): String = MiniJson.write(mapOf(
        "version" to VERSION,
        "id" to p.id, "name" to p.name, "createdAt" to p.createdAt, "updatedAt" to p.updatedAt, "sampleRate" to p.sampleRate,
        "sources" to p.sources.map { mapOf("id" to it.id, "file" to it.fileName, "channels" to it.channels, "frames" to it.frames, "name" to it.name) },
        "tracks" to p.tracks.map { t ->
            mapOf(
                "id" to t.id, "name" to t.name, "color" to t.colorIndex, "muted" to t.muted, "solo" to t.solo,
                "volumeDb" to t.volumeDb, "pan" to t.pan, "duck" to t.duck, "duckDb" to t.duckAmountDb,
                "effects" to t.effects.map(::effect),
                "clips" to t.clips.map(::clip),
            )
        },
        "labels" to p.labels.map { mapOf("id" to it.id, "start" to it.start, "end" to it.end, "text" to it.text) },
        "master" to mapOf(
            "effects" to p.master.effects.map(::effect), "loudness" to p.master.loudnessTarget,
            "appliedDb" to p.master.appliedGainDb, "limiter" to p.master.limiter, "ceiling" to p.master.ceilingDb,
        ),
    ))

    private fun effect(e: EffectSpec) = mapOf("id" to e.id, "type" to e.type.id, "on" to e.enabled, "params" to e.params, "data" to e.data)

    private fun clip(c: EditClip) = mapOf(
        "id" to c.id, "source" to c.sourceId, "name" to c.name, "pos" to c.position, "start" to c.sourceStart, "len" to c.sourceLength,
        "gainDb" to c.gainDb, "fadeIn" to c.fadeIn, "fadeOut" to c.fadeOut, "curve" to c.fadeCurve.name,
        "env" to c.envelope.flatMap { listOf(it.offset.toDouble(), it.gainDb) },
        "process" to c.process.let { p ->
            mapOf(
                "reverse" to p.reverse, "speed" to p.speed, "speedEnd" to p.speedEndOrNull, "tempo" to p.tempo, "pitch" to p.pitchSemis,
                "keepFormant" to p.keepFormant, "formant" to p.formantSemis, "stretch" to p.stretch, "repeat" to p.repeat,
                "channelOp" to p.channelOp.name, "effects" to p.effects.map(::effect),
            )
        },
    )

    /** Parses a saved edit; throws IllegalArgumentException when the text is not an edit file. */
    fun decode(text: String): EditProject {
        val root = MiniJson.parse(text) as? Map<*, *> ?: throw IllegalArgumentException("Not an edit file")
        val r = Obj(root)
        val master = r.obj("master")
        return EditProject(
            id = r.str("id"), name = r.str("name"), createdAt = r.long("createdAt"), updatedAt = r.long("updatedAt"),
            sampleRate = r.int("sampleRate", 48_000),
            sources = r.list("sources").map { Obj(it) }.map { EditSource(it.str("id"), it.str("file"), it.int("channels", 1), it.long("frames"), it.str("name")) },
            tracks = r.list("tracks").map { Obj(it) }.map { t ->
                EditTrack(
                    id = t.str("id"), name = t.str("name"), colorIndex = t.int("color", 0),
                    clips = t.list("clips").map { clipOf(Obj(it)) },
                    muted = t.bool("muted"), solo = t.bool("solo"), volumeDb = t.dbl("volumeDb"), pan = t.dbl("pan"),
                    effects = t.list("effects").mapNotNull { effectOf(Obj(it)) },
                    duck = t.bool("duck"), duckAmountDb = t.dbl("duckDb", 12.0),
                )
            },
            labels = r.list("labels").map { Obj(it) }.map { EditLabel(it.str("id"), it.long("start"), it.long("end"), it.str("text")) },
            master = MasterSettings(
                effects = master.list("effects").mapNotNull { effectOf(Obj(it)) },
                loudnessTarget = master.dblOrNull("loudness"), appliedGainDb = master.dbl("appliedDb"),
                limiter = master.bool("limiter", true), ceilingDb = master.dbl("ceiling", -1.0),
            ),
        )
    }

    private fun clipOf(c: Obj): EditClip {
        val p = c.obj("process")
        return EditClip(
            id = c.str("id"), sourceId = c.str("source"), name = c.str("name"), position = c.long("pos"),
            sourceStart = c.long("start"), sourceLength = c.long("len"), gainDb = c.dbl("gainDb"),
            fadeIn = c.long("fadeIn"), fadeOut = c.long("fadeOut"),
            fadeCurve = runCatching { FadeCurve.valueOf(c.str("curve")) }.getOrDefault(FadeCurve.SMOOTH),
            envelope = c.list("env").mapNotNull { (it as? Number)?.toDouble() }.chunked(2).filter { it.size == 2 }
                .map { EnvelopePoint(it[0].toLong(), it[1]) },
            process = ClipProcess(
                reverse = p.bool("reverse"), speed = p.dbl("speed", 1.0), speedEndOrNull = p.dblOrNull("speedEnd"),
                tempo = p.dbl("tempo", 1.0), pitchSemis = p.dbl("pitch"), keepFormant = p.bool("keepFormant", true),
                formantSemis = p.dbl("formant"), stretch = p.dbl("stretch", 1.0), repeat = p.int("repeat", 0),
                channelOp = runCatching { ChannelOp.valueOf(p.str("channelOp")) }.getOrDefault(ChannelOp.NONE),
                effects = p.list("effects").mapNotNull { effectOf(Obj(it)) },
            ),
        )
    }

    private fun effectOf(e: Obj): EffectSpec? {
        val type = EffectType.fromId(e.str("type")) ?: return null
        val params = e.obj("params").map.mapNotNull { (k, v) -> (v as? Number)?.let { k.toString() to it.toDouble() } }.toMap()
        return EffectSpec(
            id = e.str("id"), type = type, params = type.defaults() + params, enabled = e.bool("on", true),
            data = e.list("data").mapNotNull { (it as? Number)?.toDouble() },
        )
    }

    private class Obj(any: Any?) {
        val map: Map<*, *> = any as? Map<*, *> ?: emptyMap<String, Any?>()
        fun str(k: String) = map[k] as? String ?: ""
        fun dbl(k: String, d: Double = 0.0) = (map[k] as? Number)?.toDouble() ?: d
        fun dblOrNull(k: String) = (map[k] as? Number)?.toDouble()
        fun long(k: String) = (map[k] as? Number)?.toLong() ?: 0L
        fun int(k: String, d: Int) = (map[k] as? Number)?.toInt() ?: d
        fun bool(k: String, d: Boolean = false) = map[k] as? Boolean ?: d
        fun list(k: String): List<Any?> = map[k] as? List<*> ?: emptyList<Any?>()
        fun obj(k: String) = Obj(map[k])
    }
}
