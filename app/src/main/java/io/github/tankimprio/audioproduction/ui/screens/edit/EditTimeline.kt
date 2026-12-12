package io.github.tankimprio.audioproduction.ui.screens.edit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.tankimprio.audioproduction.R
import io.github.tankimprio.audioproduction.domain.edit.EditClip
import io.github.tankimprio.audioproduction.domain.edit.EditTrack
import io.github.tankimprio.audioproduction.domain.edit.EditJobs
import io.github.tankimprio.audioproduction.domain.edit.EditProject
import io.github.tankimprio.audioproduction.domain.edit.envelopeDb
import io.github.tankimprio.audioproduction.audio.Waveforms
import io.github.tankimprio.audioproduction.ui.theme.StudioTheme
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val RULER_H = 24.dp
private val LABELS_H = 20.dp
private val TRACK_H = 100.dp
private val HEADER_H = 20.dp
private val HANDLE_W = 18.dp

/**
 * The multi-track timeline. The playhead is fixed in the centre (CapCut-style): drag the timeline to move
 * through time, pinch to zoom, tap a clip to select it, drag a selected clip to move it (also to another
 * track), drag its edges to trim, drag on the ruler to select a time range. Waveforms are the real audio.
 */
@Composable
fun EditTimeline(
    project: EditProject,
    ui: EditorUi,
    night: Boolean,
    vm: EditorViewModel,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val accent = StudioTheme.colors.accent
    val onBg = MaterialTheme.colorScheme.onBackground
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val surface = MaterialTheme.colorScheme.surface
    val gold = StudioTheme.colors.warningText
    var scrollY by remember { mutableFloatStateOf(0f) }
    // True while a dragged clip is over the empty lane below the last track (drop there = new track).
    var overNewLane by remember { mutableStateOf(false) }
    val state by rememberUpdatedState(ui)
    val haptics = LocalHapticFeedback.current
    val proj by rememberUpdatedState(project)

    BoxWithConstraints(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val px = density.density
        val rulerPx = with(density) { RULER_H.toPx() }
        val labelsPx = if (project.labels.isNotEmpty()) with(density) { LABELS_H.toPx() } else 0f
        val trackPx = with(density) { TRACK_H.toPx() }
        val headerPx = with(density) { HEADER_H.toPx() }
        val handlePx = with(density) { HANDLE_W.toPx() }
        val topPx = rulerPx + labelsPx
        // One empty lane below the last track, so a clip can always be dragged onto a new track.
        val contentH = (project.tracks.size + 1) * trackPx
        val maxScroll = max(0f, contentH - (heightPx - topPx))
        if (scrollY > maxScroll) scrollY = maxScroll

        fun xOf(frame: Long, s: EditorUi = state): Float = widthPx / 2 + (frame - s.playhead) / s.framesPerDp * px
        fun frameAt(x: Float, s: EditorUi = state): Long = (s.playhead + (x - widthPx / 2) / px * s.framesPerDp).toLong()
        fun trackAt(y: Float): Int = ((y - topPx + scrollY) / trackPx).toInt()

        Canvas(
            Modifier
                .fillMaxSize()
                .semantics { contentDescription = "timeline" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val s0 = state
                        val p0 = proj
                        val startX = down.position.x
                        val startY = down.position.y
                        val onRuler = startY < rulerPx
                        val ti = trackAt(startY)
                        val track = if (!onRuler && startY >= topPx) p0.tracks.getOrNull(ti) else null
                        val f0 = frameAt(startX, s0)
                        val hitClip: EditClip? = track?.clips?.lastOrNull { f0 >= it.position && f0 < it.end }
                        // Edge handles of the selected clip (a little outside it too).
                        val sel = s0.selectedClipIds.singleOrNull()?.let { p0.clip(it) }
                        val selTrack = sel?.let { c -> p0.tracks.indexOfFirst { t -> t.clips.any { it.id == c.id } } }
                        val onSelRow = sel != null && selTrack == ti
                        val trimStart = onSelRow && abs(startX - xOf(sel!!.position, s0)) < handlePx
                        val trimEnd = onSelRow && !trimStart && abs(startX - xOf(sel!!.end, s0)) < handlePx
                        val moving = !trimStart && !trimEnd && hitClip != null && hitClip.id in s0.selectedClipIds
                        var dragged = false
                        var zooming = false
                        var lastX = startX
                        var totalDx = 0f
                        var totalDy = 0f
                        var wasPlaying = false
                        val clipStartPos = hitClip?.position ?: 0L
                        // Holding a clip still for a second starts selection mode (owner's request).
                        var held = false
                        val pressedAt = System.currentTimeMillis()
                        while (true) {
                            val canHold = hitClip != null && !dragged && !zooming && !held
                            val left = HOLD_MS - (System.currentTimeMillis() - pressedAt)
                            val event = if (canHold) {
                                withTimeoutOrNull(left.coerceAtLeast(1L)) { awaitPointerEvent(PointerEventPass.Main) }
                            } else {
                                awaitPointerEvent(PointerEventPass.Main)
                            }
                            if (event == null) {
                                held = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                vm.startMultiSelect(hitClip!!.id)
                                continue
                            }
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) {
                                val up = event.changes.firstOrNull()
                                if (held) {
                                    // The hold already selected the clip.
                                } else if (!dragged && !zooming) {
                                    // A tap (in selection mode it adds or removes the clip).
                                    when {
                                        onRuler -> vm.setRange(null)
                                        hitClip != null -> vm.selectClip(hitClip.id, add = s0.multiSelect)
                                        else -> {
                                            vm.selectClip(null)
                                            track?.let { vm.selectTrack(it.id) }
                                        }
                                    }
                                } else if (dragged && !zooming) {
                                    val x = up?.position?.x ?: lastX
                                    when {
                                        trimStart -> vm.trimClip(sel!!.id, frameAt(x), start = true, finished = true)
                                        trimEnd -> vm.trimClip(sel!!.id, frameAt(x), start = false, finished = true)
                                        moving -> {
                                            val targetIndex = trackAt(up?.position?.y ?: startY).coerceIn(0, p0.tracks.size)
                                            val delta = ((x - startX) / px * s0.framesPerDp).toLong()
                                            overNewLane = false
                                            if (targetIndex == p0.tracks.size) {
                                                vm.moveClipToNewTrack(hitClip!!.id, clipStartPos + delta)
                                            } else {
                                                vm.moveClip(hitClip!!.id, clipStartPos + delta, p0.tracks[targetIndex].id, finished = true)
                                            }
                                        }
                                    }
                                }
                                if (wasPlaying) vm.togglePlay()
                                overNewLane = false
                                break
                            }
                            if (pressed.size > 1) {
                                zooming = true
                                val zoom = event.calculateZoom()
                                if (zoom != 1f && event.calculateCentroidSize() > 0f) vm.setZoom(state.framesPerDp / zoom)
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            if (zooming) { event.changes.forEach { it.consume() }; continue }
                            val ch = pressed.first()
                            val x = ch.position.x
                            totalDx += ch.positionChange().x
                            totalDy += ch.positionChange().y
                            if (!dragged && (abs(totalDx) > viewConfiguration.touchSlop || abs(totalDy) > viewConfiguration.touchSlop)) {
                                dragged = true
                                if (!trimStart && !trimEnd && !moving && !onRuler && state.playing) { wasPlaying = true; vm.togglePlay() }
                            }
                            if (dragged) {
                                when {
                                    onRuler -> {
                                        val a = frameAt(startX, s0).coerceAtLeast(0)
                                        val b = frameAt(x).coerceAtLeast(0)
                                        vm.setRange(min(a, b)..max(a, b))
                                    }
                                    trimStart -> vm.trimClip(sel!!.id, frameAt(x), start = true, finished = false)
                                    trimEnd -> vm.trimClip(sel!!.id, frameAt(x), start = false, finished = false)
                                    moving -> {
                                        // Near the top or bottom edge the lanes scroll, so any track can be reached.
                                        val edge = trackPx * 0.4f
                                        if (ch.position.y > heightPx - edge) scrollY = (scrollY + 8 * px).coerceIn(0f, maxScroll)
                                        if (ch.position.y < topPx + edge) scrollY = (scrollY - 8 * px).coerceIn(0f, maxScroll)
                                        val targetIndex = trackAt(ch.position.y).coerceIn(0, p0.tracks.size)
                                        overNewLane = targetIndex == p0.tracks.size
                                        val delta = ((x - startX) / px * s0.framesPerDp).toLong()
                                        // Over the empty lane the clip stays on its own track until it is dropped.
                                        vm.moveClip(hitClip!!.id, clipStartPos + delta, p0.tracks.getOrNull(targetIndex)?.id, finished = false)
                                    }
                                    else -> {
                                        val dx = x - lastX
                                        if (dx != 0f) vm.seek(state.playhead - (dx / px * state.framesPerDp).toLong())
                                        scrollY = (scrollY - ch.positionChange().y).coerceIn(0f, maxScroll)
                                    }
                                }
                                ch.consume()
                            }
                            lastX = x
                        }
                    }
                },
        ) {
            val s = state
            val w = size.width
            // ---------------- ruler
            drawRect(surface, Offset.Zero, Size(w, rulerPx))
            val visibleFrames = w / px * s.framesPerDp
            val step = niceStep(visibleFrames / 6, project.sampleRate)
            val first = (frameAt(0f, s) / step) * step
            var t = max(0L, first)
            while (t < frameAt(w, s) + step) {
                val x = xOf(t, s)
                drawLine(muted, Offset(x, rulerPx * 0.55f), Offset(x, rulerPx), strokeWidth = 1f)
                drawLabel(measurer, formatTime(t, project.sampleRate, if (step < project.sampleRate) 1 else 0), Offset(x + 3, 2f), muted)
                t += step
            }
            s.range?.let { r ->
                val a = xOf(r.first, s); val b = xOf(r.last, s)
                drawRect(accent.copy(alpha = 0.25f), Offset(a, 0f), Size(b - a, size.height))
                drawRect(accent, Offset(a, rulerPx - 4f), Size(b - a, 4f))
            }
            // ---------------- labels lane
            if (labelsPx > 0) {
                for (l in project.labels) {
                    val a = xOf(l.start, s); val b = max(a + 6 * px, xOf(l.end, s))
                    if (b < 0 || a > w) continue
                    drawRoundRect(gold.copy(alpha = 0.35f), Offset(a, rulerPx + 2), Size(b - a, labelsPx - 4), CornerRadius(4f))
                    drawLabel(measurer, l.text, Offset(a + 4, rulerPx + 3), onBg)
                }
            }
            // ---------------- tracks
            clipRect(0f, topPx, w, size.height) {
                project.tracks.forEachIndexed { i, tr ->
                    val top = topPx + i * trackPx - scrollY
                    if (top > size.height || top + trackPx < topPx) return@forEachIndexed
                    // Every other lane is shaded, so tracks read apart without lines.
                    if (i % 2 == 1) drawRect(surface.copy(alpha = 0.5f), Offset(0f, top), Size(w, trackPx))
                    val color = trackColor(tr.colorIndex, night)
                    val dim = tr.muted || (project.tracks.any { it.solo } && !tr.solo)
                    for (c in tr.clips) {
                        val a = xOf(c.position, s); val b = xOf(c.end, s)
                        if (b < 0 || a > w) continue
                        val selected = c.id in s.selectedClipIds
                        val y = top + headerPx
                        val h = trackPx - headerPx - 4
                        val base = if (dim) color.copy(alpha = 0.35f) else color
                        val corner = CornerRadius(12 * px)
                        val strip = 18 * px
                        drawRoundRect(base.copy(alpha = 0.18f), Offset(a, y), Size(b - a, h), corner)
                        // Name strip along the top of the clip, in the track's colour.
                        clipRect(a, y, b, y + strip) { drawRoundRect(base.copy(alpha = 0.4f), Offset(a, y), Size(b - a, h), corner) }
                        drawWave(c, s, a, b, y + strip, h - strip, if (night) base else onBg)
                        drawRoundRect(if (selected) onBg else base, Offset(a, y), Size(b - a, h), corner, style = Stroke(if (selected) 3 * px else 1.2f * px))
                        if (c.fadeIn > 0) drawLine(onBg.copy(alpha = 0.7f), Offset(a, y + h), Offset(xOf(c.position + c.fadeIn, s), y), strokeWidth = 1.5f * px)
                        if (c.fadeOut > 0) drawLine(onBg.copy(alpha = 0.7f), Offset(xOf(c.end - c.fadeOut, s), y), Offset(b, y + h), strokeWidth = 1.5f * px)
                        if (c.envelope.isNotEmpty()) {
                            val path = Path()
                            var xx = max(a, 0f)
                            var firstPt = true
                            while (xx <= min(b, w)) {
                                val db = envelopeDb(c.envelope, frameAt(xx, s) - c.position)
                                val yy = y + h * (1 - ((db + 24) / 36).toFloat().coerceIn(0f, 1f))
                                if (firstPt) path.moveTo(xx, yy) else path.lineTo(xx, yy)
                                firstPt = false
                                xx += 4 * px
                            }
                            drawPath(path, gold, style = Stroke(2 * px))
                        }
                        if (b - a > 40 * px) drawLabel(measurer, c.name, Offset(max(a, 0f) + 6, y + 2), onBg, maxWidth = (b - max(a, 0f) - 12).toInt())
                        if (selected && s.selectedClipIds.size == 1) {
                            drawRoundRect(onBg, Offset(a - 3 * px, y + h / 2 - 14 * px), Size(6 * px, 28 * px), CornerRadius(3 * px))
                            drawRoundRect(onBg, Offset(b - 3 * px, y + h / 2 - 14 * px), Size(6 * px, 28 * px), CornerRadius(3 * px))
                        }
                    }
                }
                // The empty lane below the last track; highlighted while a clip is dragged over it.
                val laneTop = topPx + project.tracks.size * trackPx - scrollY
                if (project.tracks.size % 2 == 1) drawRect(surface.copy(alpha = 0.5f), Offset(0f, laneTop), Size(w, trackPx))
                if (overNewLane) drawRect(accent.copy(alpha = 0.15f), Offset(0f, laneTop), Size(w, trackPx))
                // Silences found by the Silence tool.
                for (r in s.silences) {
                    val a = xOf(r.start, s); val b = xOf(r.end, s)
                    if (b < 0 || a > w) continue
                    drawRect(gold.copy(alpha = 0.18f), Offset(a, topPx), Size(b - a, size.height - topPx))
                }
            }
            // ---------------- playhead (fixed in the centre)
            val cx = w / 2
            drawLine(onBg, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 2 * px)
            drawCircle(onBg, 5 * px, Offset(cx, 5 * px))
        }

        // Track headers: name, mute and solo (real buttons, so TalkBack can use them).
        project.tracks.forEachIndexed { i, tr ->
            val top = with(density) { (topPx + i * trackPx - scrollY).toDp() }
            if (topPx + i * trackPx - scrollY + headerPx < topPx || topPx + i * trackPx - scrollY > heightPx) return@forEachIndexed
            TrackPill(
                name = tr.name.ifBlank { stringResource(R.string.ed_track_n, i + 1) },
                track = tr,
                color = trackColor(tr.colorIndex, night),
                selected = tr.id == ui.selectedTrackId,
                vm = vm,
                modifier = Modifier.offset(x = 6.dp, y = top),
            )
        }
        // The next track's name on the empty lane, so it is clear a clip can be dropped there.
        val laneTop = topPx + project.tracks.size * trackPx - scrollY
        if (laneTop + headerPx >= topPx && laneTop <= heightPx) {
            Text(
                stringResource(R.string.ed_track_n, project.tracks.size + 1),
                style = MaterialTheme.typography.labelSmall,
                color = muted.copy(alpha = 0.6f),
                modifier = Modifier.offset(x = 6.dp, y = with(density) { laneTop.toDp() }).height(HEADER_H),
            )
        }
    }
}

/** Track name in a pill of the track's colour; a tap selects the track and opens Mute / Solo (owner's decision). */
@Composable
private fun TrackPill(name: String, track: EditTrack, color: Color, selected: Boolean, vm: EditorViewModel, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    val flags = listOfNotNull("M".takeIf { track.muted }, "S".takeIf { track.solo }).joinToString(" ")
    Box(modifier) {
        Text(
            if (flags.isEmpty()) name else "$name · $flags",
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .height(HEADER_H)
                .background(color.copy(alpha = if (selected) 0.35f else 0.18f), RoundedCornerShape(50))
                .then(if (selected) Modifier.border(1.dp, color, RoundedCornerShape(50)) else Modifier)
                .clickable { vm.selectTrack(track.id); menu = true }
                .padding(horizontal = 10.dp, vertical = 2.dp),
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ed_mute_track) + if (track.muted) "  ✓" else "") },
                onClick = { menu = false; vm.updateTrack(track.id) { it.copy(muted = !it.muted) } },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.ed_solo_track) + if (track.solo) "  ✓" else "") },
                onClick = { menu = false; vm.updateTrack(track.id) { it.copy(solo = !it.solo) } },
            )
        }
    }
}

/** Ruler spacing: 0.1 s … 10 min, about [target] frames apart. */
private fun niceStep(target: Float, sr: Int): Long {
    val steps = longArrayOf(sr / 10L, sr / 5L, sr / 2L, sr.toLong(), 2L * sr, 5L * sr, 10L * sr, 15L * sr, 30L * sr, 60L * sr, 120L * sr, 300L * sr, 600L * sr)
    return steps.firstOrNull { it >= target } ?: steps.last()
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLabel(m: TextMeasurer, text: String, at: Offset, color: Color, maxWidth: Int = 400) {
    if (text.isEmpty() || maxWidth <= 8) return
    val layout = m.measure(
        text,
        TextStyle(fontSize = 10.sp, color = color),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxWidth),
    )
    drawText(layout, topLeft = at)
}

/** Real waveform of a clip: the rendered audio for processed clips, else the source's part. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWave(
    c: EditClip,
    s: EditorUi,
    a: Float,
    b: Float,
    y: Float,
    h: Float,
    color: Color,
) {
    val rendered = c.process.needsRender
    val peaks = (if (rendered) s.peaks["r:" + EditJobs.renderKey(c)] else s.peaks["s:" + c.sourceId]) ?: return
    val per = Waveforms.SAMPLES_PER_PEAK
    val offset = if (rendered) 0L else c.sourceStart
    val mid = y + h / 2
    // Peak waveform (owner's sample): one line per pixel, so it reads as one smooth filled shape.
    val step = 1f
    var x = max(a, 0f)
    val end = min(b, size.width)
    val framesPerPx = s.framesPerDp / density
    while (x < end) {
        val f0 = ((x - a) * framesPerPx).toLong() + offset
        val f1 = f0 + max(1, (step * framesPerPx).roundToInt())
        var peak = 0f
        var i = (f0 / per).toInt()
        val iEnd = min(peaks.size - 1, (f1 / per).toInt())
        while (i <= iEnd) { if (i >= 0) peak = max(peak, peaks[i]); i++ }
        val half = peak * (h / 2 - 2)
        drawLine(color, Offset(x, mid - max(half, 0.5f)), Offset(x, mid + max(half, 0.5f)), strokeWidth = 1.2f)
        x += step
    }
}

/** How long a clip is held to start selection mode. */
private const val HOLD_MS = 1000L

/** Mint green of the clips' peak waveform (owner's sample). */
