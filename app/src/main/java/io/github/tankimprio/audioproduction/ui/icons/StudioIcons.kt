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
