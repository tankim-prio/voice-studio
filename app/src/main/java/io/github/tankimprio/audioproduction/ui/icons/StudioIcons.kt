package io.github.tankimprio.audioproduction.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The app's own consistent outline icons (24 × 24 grid, 2 px stroke), as the blueprint asks.
 * Drawn in code so the app needs no icon library, which keeps the APK small.
 * The `Icon` composable tints them, so the stroke colour here does not matter.
 */
object StudioIcons {
    val Home by lazy {
        icon("home") {
            moveTo(3f, 10.5f); lineTo(12f, 3f); lineTo(21f, 10.5f)
            moveTo(5f, 9f); verticalLineTo(20f); horizontalLineTo(19f); verticalLineTo(9f)
            moveTo(10f, 20f); verticalLineTo(14f); horizontalLineTo(14f); verticalLineTo(20f)
        }
    }
    val Folder by lazy {
        icon("folder") { moveTo(3f, 6f); horizontalLineTo(9f); lineTo(11f, 8f); horizontalLineTo(21f); verticalLineTo(19f); horizontalLineTo(3f); close() }
    }
    val FolderPlus by lazy {
        icon("folder_plus") {
            moveTo(3f, 6f); horizontalLineTo(9f); lineTo(11f, 8f); horizontalLineTo(21f); verticalLineTo(19f); horizontalLineTo(3f); close()
            line(12f, 11f, 12f, 16f); line(9.5f, 13.5f, 14.5f, 13.5f)
        }
    }
    val Waveform by lazy {
        icon("waveform") { line(4f, 10f, 4f, 14f); line(8f, 7f, 8f, 17f); line(12f, 4f, 12f, 20f); line(16f, 7f, 16f, 17f); line(20f, 10f, 20f, 14f) }
    }
    val Settings by lazy {
        icon("settings") {
            circle(12f, 12f, 3f); circle(12f, 12f, 7f)
            line(12f, 2.5f, 12f, 5f); line(12f, 19f, 12f, 21.5f); line(2.5f, 12f, 5f, 12f); line(19f, 12f, 21.5f, 12f)
            line(5.3f, 5.3f, 7.05f, 7.05f); line(16.95f, 16.95f, 18.7f, 18.7f); line(5.3f, 18.7f, 7.05f, 16.95f); line(16.95f, 7.05f, 18.7f, 5.3f)
        }
    }
    val Sun by lazy {
        icon("sun") {
            circle(12f, 12f, 4f)
            line(12f, 2f, 12f, 4f); line(12f, 20f, 12f, 22f); line(2f, 12f, 4f, 12f); line(20f, 12f, 22f, 12f)
            line(4.9f, 4.9f, 6.3f, 6.3f); line(17.7f, 17.7f, 19.1f, 19.1f); line(4.9f, 19.1f, 6.3f, 17.7f); line(17.7f, 6.3f, 19.1f, 4.9f)
        }
    }
    val Moon by lazy {
        icon("moon") { moveTo(20f, 14.5f); arcTo(8.5f, 8.5f, 0f, true, true, 9.5f, 4f); arcTo(6.5f, 6.5f, 0f, false, false, 20f, 14.5f); close() }
    }
    val ChevronRight by lazy { icon("chevron_right") { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) } }
    val Check by lazy { icon("check") { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) } }
    val Plus by lazy { icon("plus") { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) } }
    val Minus by lazy { icon("minus") { line(5f, 12f, 19f, 12f) } }
    val Language by lazy {
        icon("language") {
            circle(12f, 12f, 9f)
            line(3f, 12f, 21f, 12f)
            moveTo(12f, 3f); curveTo(15f, 6f, 15f, 18f, 12f, 21f)
            moveTo(12f, 3f); curveTo(9f, 6f, 9f, 18f, 12f, 21f)
        }
    }
    val TextSize by lazy {
        icon("text_size") {
            moveTo(3f, 19f); lineTo(8f, 6f); lineTo(13f, 19f); line(5f, 14.5f, 11f, 14.5f)
            moveTo(14f, 19f); lineTo(17.5f, 11f); lineTo(21f, 19f); line(15.3f, 16f, 19.7f, 16f)
        }
    }
    val Palette by lazy {
        icon("palette") {
            moveTo(12f, 3f); arcTo(9f, 9f, 0f, true, false, 12f, 21f); curveTo(13.5f, 21f, 14f, 20f, 13.5f, 18.8f)
            curveTo(13f, 17.5f, 13.8f, 16f, 15.5f, 16f); horizontalLineTo(17f); arcTo(4f, 4f, 0f, false, false, 21f, 12f)
            arcTo(9f, 9f, 0f, false, false, 12f, 3f); close()
            circle(7.5f, 11f, 0.8f); circle(10f, 7.5f, 0.8f); circle(14.5f, 7.5f, 0.8f)
        }
    }
    val Info by lazy { icon("info") { circle(12f, 12f, 9f); line(12f, 11f, 12f, 16f); line(12f, 8f, 12f, 8.01f) } }
    val Mic by lazy {
        icon("mic") {
            moveTo(9f, 6f); arcToRelative(3f, 3f, 0f, false, true, 6f, 0f); verticalLineTo(11f)
            arcToRelative(3f, 3f, 0f, false, true, -6f, 0f); close()
            moveTo(5.5f, 11f); arcToRelative(6.5f, 6.5f, 0f, false, false, 13f, 0f)
            line(12f, 17.5f, 12f, 21f)
        }
    }
    val Import by lazy {
        icon("import") {
            line(12f, 3f, 12f, 15f); moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
            moveTo(4f, 15f); verticalLineTo(20f); horizontalLineTo(20f); verticalLineTo(15f)
        }
    }
    val Reset by lazy {
        icon("reset") { moveTo(4f, 12f); arcTo(8f, 8f, 0f, true, false, 6.5f, 6.2f); moveTo(4f, 4.5f); verticalLineTo(9f); horizontalLineTo(8.5f) }
    }

    val Back by lazy { icon("back") { line(19f, 12f, 5f, 12f); moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f) } }
    val More by lazy { icon("more") { circle(12f, 5f, 0.9f); circle(12f, 12f, 0.9f); circle(12f, 19f, 0.9f) } }
    val Edit by lazy {
        icon("edit") { moveTo(4f, 20f); lineTo(4.8f, 16f); lineTo(15.5f, 5.3f); lineTo(18.7f, 8.5f); lineTo(8f, 19.2f); close(); line(13.5f, 7.3f, 16.7f, 10.5f) }
    }
    val Trash by lazy {
        icon("trash") {
            line(4f, 7f, 20f, 7f); moveTo(9f, 7f); verticalLineTo(4f); horizontalLineTo(15f); verticalLineTo(7f)
            moveTo(6f, 7f); lineTo(7f, 20f); horizontalLineTo(17f); lineTo(18f, 7f); line(10f, 11f, 10f, 16f); line(14f, 11f, 14f, 16f)
        }
    }
    val ArrowUp by lazy { icon("arrow_up") { line(12f, 19f, 12f, 5f); moveTo(6f, 11f); lineTo(12f, 5f); lineTo(18f, 11f) } }
    val ArrowDown by lazy { icon("arrow_down") { line(12f, 5f, 12f, 19f); moveTo(6f, 13f); lineTo(12f, 19f); lineTo(18f, 13f) } }
    val Copy by lazy {
        icon("copy") {
            moveTo(8f, 8f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(8f); close()
            moveTo(16f, 8f); verticalLineTo(4f); horizontalLineTo(4f); verticalLineTo(16f); horizontalLineTo(8f)
        }
    }
    val Search by lazy { icon("search") { circle(11f, 11f, 6.5f); line(16f, 16f, 20.5f, 20.5f) } }
    val Users by lazy {
        icon("users") {
            circle(9f, 8f, 3.5f); moveTo(2.5f, 20f); curveTo(2.5f, 15.5f, 5.5f, 13.5f, 9f, 13.5f); curveTo(12.5f, 13.5f, 15.5f, 15.5f, 15.5f, 20f)
            moveTo(15.5f, 4.8f); arcTo(3.2f, 3.2f, 0f, false, true, 15.5f, 11.2f); moveTo(17.5f, 14f); curveTo(20f, 14.6f, 21.5f, 16.6f, 21.5f, 20f)
        }
    }
    val Scene by lazy {
        icon("scene") {
            moveTo(3f, 9f); horizontalLineTo(21f); verticalLineTo(20f); horizontalLineTo(3f); close()
            moveTo(3f, 9f); lineTo(4.5f, 4.5f); lineTo(20f, 4.5f); lineTo(21f, 9f); line(8.5f, 4.5f, 7f, 9f); line(14f, 4.5f, 12.5f, 9f)
        }
    }
    val Dialogue by lazy {
        icon("dialogue") {
            moveTo(4f, 5f); horizontalLineTo(20f); verticalLineTo(16f); horizontalLineTo(10f); lineTo(6f, 19.5f); verticalLineTo(16f); horizontalLineTo(4f); close()
            line(8f, 9f, 16f, 9f); line(8f, 12.5f, 13f, 12.5f)
        }
    }
    val Sort by lazy { icon("sort") { line(4f, 7f, 20f, 7f); line(7f, 12f, 17f, 12f); line(10f, 17f, 14f, 17f) } }
    val Warning by lazy { icon("warning") { moveTo(12f, 3.5f); lineTo(21.5f, 20f); horizontalLineTo(2.5f); close(); line(12f, 10f, 12f, 14f); line(12f, 17f, 12f, 17.01f) } }

    val Play by lazy { icon("play") { moveTo(8f, 5.5f); lineTo(18.5f, 12f); lineTo(8f, 18.5f); close() } }
    val Pause by lazy { icon("pause") { line(9f, 6f, 9f, 18f); line(15f, 6f, 15f, 18f) } }
    val Stop by lazy { icon("stop") { moveTo(7f, 7f); horizontalLineTo(17f); verticalLineTo(17f); horizontalLineTo(7f); close() } }
    val ChevronLeft by lazy { icon("chevron_left") { moveTo(15f, 6f); lineTo(9f, 12f); lineTo(15f, 18f) } }
    val ZoomIn by lazy { icon("zoom_in") { circle(11f, 11f, 6.5f); line(16f, 16f, 20.5f, 20.5f); line(8f, 11f, 14f, 11f); line(11f, 8f, 11f, 14f) } }
    val ZoomOut by lazy { icon("zoom_out") { circle(11f, 11f, 6.5f); line(16f, 16f, 20.5f, 20.5f); line(8f, 11f, 14f, 11f) } }
    val Export by lazy {
        icon("export") {
            line(12f, 15f, 12f, 3f); moveTo(7f, 8f); lineTo(12f, 3f); lineTo(17f, 8f)
            moveTo(4f, 15f); verticalLineTo(20f); horizontalLineTo(20f); verticalLineTo(15f)
        }
    }
    val Timeline by lazy {
        icon("timeline") { line(3f, 7f, 13f, 7f); line(8f, 12f, 21f, 12f); line(5f, 17f, 15f, 17f) }
    }
    val Photo by lazy {
        icon("photo") {
            moveTo(4f, 5f); horizontalLineTo(20f); verticalLineTo(19f); horizontalLineTo(4f); close()
            moveTo(4f, 16f); lineTo(9f, 11f); lineTo(14f, 16f); moveTo(13f, 14f); lineTo(16f, 11f); lineTo(20f, 15f)
            circle(15.5f, 8.5f, 1.2f)
        }
    }
    val Sliders by lazy {
        icon("sliders") {
            line(6f, 4f, 6f, 20f); line(12f, 4f, 12f, 20f); line(18f, 4f, 18f, 20f)
            line(4f, 14f, 8f, 14f); line(10f, 8f, 14f, 8f); line(16f, 16f, 20f, 16f)
        }
    }
    val Headphones by lazy {
        icon("headphones") {
            moveTo(4f, 18f); verticalLineTo(12f); arcToRelative(8f, 8f, 0f, false, true, 16f, 0f); verticalLineTo(18f)
            moveTo(4f, 14f); horizontalLineTo(7f); verticalLineTo(20f); horizontalLineTo(4f); close()
            moveTo(20f, 14f); horizontalLineTo(17f); verticalLineTo(20f); horizontalLineTo(20f); close()
        }
    }
    val Close by lazy { icon("close") { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) } }
    val Shield by lazy { icon("shield") { moveTo(12f, 3f); lineTo(19f, 6f); verticalLineTo(11f); curveTo(19f, 16f, 15.5f, 19.5f, 12f, 21f); curveTo(8.5f, 19.5f, 5f, 16f, 5f, 11f); verticalLineTo(6f); close() } }


    // ---- Edit Studio tools
    val History by lazy {
        icon("history") { moveTo(3.5f, 12f); arcTo(8.5f, 8.5f, 0f, true, false, 6f, 6f); line(3f, 4f, 3.5f, 8.5f); line(3.5f, 8.5f, 8f, 8f); line(12f, 7.5f, 12f, 12f); line(12f, 12f, 15f, 14f) }
    }
    val Undo by lazy { icon("undo") { moveTo(9f, 14f); lineTo(4f, 9f); lineTo(9f, 4f); moveTo(4f, 9f); horizontalLineTo(14.5f); arcTo(5.5f, 5.5f, 0f, false, true, 14.5f, 20f); horizontalLineTo(11f) } }
    val Redo by lazy { icon("redo") { moveTo(15f, 14f); lineTo(20f, 9f); lineTo(15f, 4f); moveTo(20f, 9f); horizontalLineTo(9.5f); arcTo(5.5f, 5.5f, 0f, false, false, 9.5f, 20f); horizontalLineTo(13f) } }
    val Split by lazy {
        icon("split") { circle(6f, 6f, 2.5f); circle(6f, 18f, 2.5f); line(8f, 7.5f, 20f, 17f); line(8f, 16.5f, 20f, 7f) }
    }
    val Trim by lazy { icon("trim") { line(5f, 4f, 5f, 20f); line(19f, 4f, 19f, 20f); line(8f, 12f, 16f, 12f); moveTo(10.5f, 9.5f); lineTo(8f, 12f); lineTo(10.5f, 14.5f); moveTo(13.5f, 9.5f); lineTo(16f, 12f); lineTo(13.5f, 14.5f) } }
    val Volume by lazy { icon("volume") { moveTo(4f, 9f); horizontalLineTo(8f); lineTo(13f, 5f); verticalLineTo(19f); lineTo(8f, 15f); horizontalLineTo(4f); close(); moveTo(16f, 9f); curveTo(17.5f, 10.5f, 17.5f, 13.5f, 16f, 15f); moveTo(18.5f, 6.5f); curveTo(21.5f, 9.5f, 21.5f, 14.5f, 18.5f, 17.5f) } }
    val Mute by lazy { icon("mute") { moveTo(4f, 9f); horizontalLineTo(8f); lineTo(13f, 5f); verticalLineTo(19f); lineTo(8f, 15f); horizontalLineTo(4f); close(); line(16f, 9.5f, 21f, 14.5f); line(21f, 9.5f, 16f, 14.5f) } }
    val Fade by lazy { icon("fade") { moveTo(3f, 19f); lineTo(10f, 6f); horizontalLineTo(14f); lineTo(21f, 19f); line(3f, 19f, 21f, 19f) } }
    val Speed by lazy { icon("speed") { moveTo(4f, 17f); arcTo(8f, 8f, 0f, true, true, 20f, 17f); line(12f, 15f, 16f, 9f); circle(12f, 15.5f, 1f) } }
    val Pitch by lazy { icon("pitch") { circle(8f, 17f, 3f); line(11f, 17f, 11f, 4f); moveTo(11f, 4f); curveTo(14f, 5f, 17f, 6f, 18f, 9f) } }
    val Voice by lazy { icon("voice") { circle(9f, 8f, 4f); moveTo(2.5f, 20f); curveTo(3.5f, 15.5f, 14.5f, 15.5f, 15.5f, 20f); moveTo(17.5f, 6f); curveTo(19f, 7.5f, 19f, 10.5f, 17.5f, 12f); moveTo(20f, 3.5f); curveTo(23f, 6.5f, 23f, 11.5f, 20f, 14.5f) } }
    val Clean by lazy { icon("clean") { moveTo(12f, 3f); lineTo(13.8f, 8.2f); lineTo(19f, 10f); lineTo(13.8f, 11.8f); lineTo(12f, 17f); lineTo(10.2f, 11.8f); lineTo(5f, 10f); lineTo(10.2f, 8.2f); close(); line(19f, 16f, 19f, 21f); line(16.5f, 18.5f, 21.5f, 18.5f) } }
    val Equalizer by lazy { icon("eq") { line(6f, 4f, 6f, 20f); line(12f, 4f, 12f, 20f); line(18f, 4f, 18f, 20f); line(4f, 15f, 8f, 15f); line(10f, 8f, 14f, 8f); line(16f, 13f, 20f, 13f) } }
    val Dynamics by lazy { icon("dynamics") { line(3f, 20f, 21f, 20f); moveTo(3f, 20f); lineTo(12f, 11f); lineTo(21f, 8f); line(3f, 4f, 21f, 4f) } }
    val Effects by lazy { icon("effects") { circle(12f, 12f, 3f); circle(12f, 12f, 6.5f); circle(12f, 12f, 10f) } }
    val Silence by lazy { icon("silence") { line(3f, 12f, 8f, 12f); line(16f, 12f, 21f, 12f); line(10f, 9f, 10f, 15f); line(14f, 9f, 14f, 15f) } }
    val Reverse by lazy { icon("reverse") { moveTo(20f, 8f); horizontalLineTo(5f); moveTo(8f, 4f); lineTo(4f, 8f); lineTo(8f, 12f); moveTo(4f, 16f); horizontalLineTo(19f); moveTo(16f, 12f); lineTo(20f, 16f); lineTo(16f, 20f) } }
    val Loop by lazy { icon("loop") { moveTo(4f, 11f); verticalLineTo(9f); arcTo(3f, 3f, 0f, false, true, 7f, 6f); horizontalLineTo(19f); moveTo(16f, 3f); lineTo(19f, 6f); lineTo(16f, 9f); moveTo(20f, 13f); verticalLineTo(15f); arcTo(3f, 3f, 0f, false, true, 17f, 18f); horizontalLineTo(5f); moveTo(8f, 21f); lineTo(5f, 18f); lineTo(8f, 15f) } }
    val SkipStart by lazy { icon("skip_start") { line(6f, 5f, 6f, 19f); moveTo(18f, 5f); lineTo(9f, 12f); lineTo(18f, 19f); close() } }
    val SkipEnd by lazy { icon("skip_end") { line(18f, 5f, 18f, 19f); moveTo(6f, 5f); lineTo(15f, 12f); lineTo(6f, 19f); close() } }
    val Label by lazy { icon("label") { moveTo(4f, 5f); horizontalLineTo(15f); lineTo(20f, 12f); lineTo(15f, 19f); horizontalLineTo(4f); close() } }
    val Spectrum by lazy { icon("spectrum") { line(3f, 20f, 21f, 20f); line(5f, 20f, 5f, 13f); line(9f, 20f, 9f, 6f); line(13f, 20f, 13f, 9f); line(17f, 20f, 17f, 14f); line(21f, 20f, 21f, 17f) } }
    val Analyze by lazy { icon("analyze") { circle(10.5f, 10.5f, 6.5f); line(15.5f, 15.5f, 21f, 21f); moveTo(7f, 11f); lineTo(9f, 8.5f); lineTo(11f, 12.5f); lineTo(13f, 10f) } }
    val Mixer by lazy { icon("mixer") { line(6f, 4f, 6f, 20f); line(12f, 4f, 12f, 20f); line(18f, 4f, 18f, 20f); moveTo(4f, 14f); horizontalLineTo(8f); moveTo(10f, 9f); horizontalLineTo(14f); moveTo(16f, 16f); horizontalLineTo(20f) } }
    val Tracks by lazy { icon("tracks") { line(3f, 6f, 21f, 6f); line(3f, 12f, 21f, 12f); line(3f, 18f, 21f, 18f); line(6f, 4f, 6f, 8f); line(14f, 10f, 14f, 14f); line(9f, 16f, 9f, 20f) } }
    val Generate by lazy { icon("generate") { moveTo(2f, 12f); curveTo(4f, 4f, 6f, 4f, 8f, 12f); curveTo(10f, 20f, 12f, 20f, 14f, 12f); curveTo(16f, 4f, 18f, 4f, 20f, 12f); line(20f, 12f, 22f, 12f) } }
    val Share by lazy { icon("share") { circle(18f, 5f, 2.5f); circle(6f, 12f, 2.5f); circle(18f, 19f, 2.5f); line(8.2f, 10.8f, 15.8f, 6.2f); line(8.2f, 13.2f, 15.8f, 17.8f) } }
    val Stereo by lazy { icon("stereo") { circle(8f, 12f, 5f); circle(16f, 12f, 5f) } }
    val Align by lazy { icon("align") { line(4f, 3f, 4f, 21f); line(4f, 7f, 14f, 7f); line(4f, 12f, 20f, 12f); line(4f, 17f, 11f, 17f) } }
    val Merge by lazy { icon("merge") { moveTo(4f, 5f); curveTo(10f, 5f, 10f, 12f, 14f, 12f); moveTo(4f, 19f); curveTo(10f, 19f, 10f, 12f, 14f, 12f); horizontalLineTo(20f); moveTo(17f, 9f); lineTo(20f, 12f); lineTo(17f, 15f) } }
    val Punch by lazy { icon("punch") { line(3f, 12f, 7f, 12f); line(17f, 12f, 21f, 12f); line(7f, 6f, 7f, 18f); line(17f, 6f, 17f, 18f); circle(12f, 12f, 2.5f) } }
    val Envelope by lazy { icon("envelope") { moveTo(3f, 17f); lineTo(8f, 8f); lineTo(14f, 14f); lineTo(21f, 6f); circle(8f, 8f, 1.2f); circle(14f, 14f, 1.2f) } }
    val Paste by lazy { icon("paste") { moveTo(9f, 4f); horizontalLineTo(6f); verticalLineTo(21f); horizontalLineTo(18f); verticalLineTo(4f); horizontalLineTo(15f); moveTo(9f, 3f); horizontalLineTo(15f); verticalLineTo(6f); horizontalLineTo(9f); close() } }
    val Batch by lazy { icon("batch") { moveTo(7f, 3f); horizontalLineTo(20f); verticalLineTo(16f); moveTo(4f, 6f); horizontalLineTo(17f); verticalLineTo(21f); horizontalLineTo(4f); close() } }
    val Wand by lazy { icon("wand") { line(4f, 20f, 15f, 9f); line(15f, 4f, 15f, 6f); line(19f, 8f, 21f, 8f); line(18f, 5f, 19.5f, 3.5f); line(11f, 5f, 12.5f, 6.5f) } }
    val Video by lazy { icon("video") { moveTo(3f, 6f); horizontalLineTo(15f); verticalLineTo(18f); horizontalLineTo(3f); close(); moveTo(15f, 10f); lineTo(21f, 7f); verticalLineTo(17f); lineTo(15f, 14f) } }
    val Download by lazy { icon("download") { line(12f, 4f, 12f, 15f); moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f); line(5f, 20f, 19f, 20f) } }
    val Save by lazy { icon("save") { moveTo(4f, 4f); horizontalLineTo(17f); lineTo(20f, 7f); verticalLineTo(20f); horizontalLineTo(4f); close(); moveTo(8f, 4f); verticalLineTo(9f); horizontalLineTo(15f); verticalLineTo(4f); moveTo(8f, 20f); verticalLineTo(14f); horizontalLineTo(16f); verticalLineTo(20f) } }
    val Snap by lazy { icon("snap") { moveTo(6f, 3f); verticalLineTo(11f); arcTo(6f, 6f, 0f, false, false, 18f, 11f); verticalLineTo(3f); line(6f, 7f, 10f, 7f); line(14f, 7f, 18f, 7f) } }
    val Ripple by lazy { icon("ripple") { moveTo(3f, 12f); horizontalLineTo(9f); moveTo(6f, 9f); lineTo(9f, 12f); lineTo(6f, 15f); line(12f, 6f, 12f, 18f); moveTo(15f, 12f); horizontalLineTo(21f); moveTo(18f, 9f); lineTo(21f, 12f); lineTo(18f, 15f) } }

    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = "studio.$name",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block,
            )
        }.build()

    private fun PathBuilder.line(x1: Float, y1: Float, x2: Float, y2: Float) {
        moveTo(x1, y1); lineTo(x2, y2)
    }

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcToRelative(r, r, 0f, true, true, 2 * r, 0f)
        arcToRelative(r, r, 0f, true, true, -2 * r, 0f)
        close()
    }
}
