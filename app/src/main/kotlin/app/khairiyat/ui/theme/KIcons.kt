package app.khairiyat.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The line icons from the design, drawn from the same SVG paths. Tinted by Icon(). */
object KIcons {
    private fun line(vararg paths: String): ImageVector = ImageVector.Builder(
        defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).apply {
        paths.forEach {
            addPath(
                pathData = PathParser().parsePathString(it).toNodes(),
                stroke = SolidColor(Color.Black), strokeLineWidth = 2.3f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    val Listen = line("M4 9v6h4l5 4V5L8 9H4z", "M16.5 9.5a3.5 3.5 0 0 1 0 5", "M19 7a7 7 0 0 1 0 10")
    val Eye = line("M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z", "M12 9a3 3 0 1 1 0 6a3 3 0 1 1 0-6")
    val Back = line("M15 5l-7 7 7 7")
    val Forward = line("M9 5l7 7-7 7")
    val ArrowRight = line("M5 12h14M13 6l6 6-6 6")
    val Send = line("M21 3l-7 18-4-7-7-4z", "M21 3L10 14")
    val Pin = line("M12 21s7-6.5 7-12a7 7 0 0 0-14 0c0 5.5 7 12 7 12z", "M12 6.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0-5")
    val Battery = line("M3 8h13a2 2 0 0 1 2 2v4a2 2 0 0 1-2 2H3a2 2 0 0 1-2-2v-4a2 2 0 0 1 2-2z", "M6 11v2M9 11v2", "M21 11v2")
    val Call = line("M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a1 1 0 0 1-1 1A15 15 0 0 1 4 5a1 1 0 0 1 1-1z")
    val Check = line("M5 12.5l4.5 4.5L19 7.5")
    val Sliders = line("M4 7h10M18 7h2M4 17h2M10 17h10", "M16 5a2 2 0 1 1 0 4a2 2 0 1 1 0-4", "M8 15a2 2 0 1 1 0 4a2 2 0 1 1 0-4")
    val Clock = line("M12 3a9 9 0 1 1 0 18a9 9 0 1 1 0-18", "M12 7v5l3 2")
    val Directions = line("M12 3l8 18-8-4-8 4z")
    val Warning = line("M12 3l10 18H2z", "M12 10v5M12 18v.5")
    val Pause = line("M9 5v14M15 5v14")
    val Plus = line("M12 5v14M5 12h14")
    val Close = line("M6 6l12 12M18 6L6 18")
    val Heart = line("M12 20s-8-5-8-11a4.5 4.5 0 0 1 8-2.8A4.5 4.5 0 0 1 20 9c0 6-8 11-8 11z")
    val Globe = line("M12 3a9 9 0 1 1 0 18a9 9 0 1 1 0-18", "M3 12h18M12 3c3.5 3.5 3.5 14.5 0 18M12 3c-3.5 3.5-3.5 14.5 0 18")
    val TextSize = line("M3 19L8 5l5 14M5 14h6M15 19l3-8 3 8M16 16.5h4")
    val Clinic = line("M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", "M12 8v8M8 12h8")
    val Wifi = line("M2 8.5a15 15 0 0 1 20 0", "M5 12a10 10 0 0 1 14 0", "M8.5 15.5a5 5 0 0 1 7 0", "M12 19h.01")
    val Sms = line("M4 5h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H9l-5 4V6a1 1 0 0 1 1-1z")
}
