package com.victronapp.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Eigen iconen (zelfde tekeningen als in de RESS-repo, map iconen/). ESS en Laadpaal in eigen kleuren: tint Color.Unspecified. */
object AppIcons {
    private fun ImageVector.Builder.fill(d: String, c: Long) = addPath(addPathNodes(d), fill = SolidColor(Color(c)))
    private fun rect(x: Float, y: Float, w: Float, h: Float) = "M$x ${y}h${w}v${h}h${-w}z"
    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    /** Hoogspanningsmast (lijnen; kleur via tint). */
    val Mast: ImageVector by lazy {
        ImageVector.Builder("Mast", 24.dp, 24.dp, 24f, 24f).apply {
            listOf(
                "M12 2L7 22M12 2L17 22", "M4 7H20M6 11.5H18", "M4 7v1.6M20 7v1.6M6 11.5v1.6M18 11.5v1.6",
                "M9.4 12L15.3 16.5M14.6 12L8.7 16.5M8.7 16.5L16.2 21M15.3 16.5L7.8 21",
            ).forEach {
                addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }.build()
    }

    /** Omvormer (ESS): blauwe kast, grijze hoekstukken, oranje streep, display. */
    val Omvormer: ImageVector by lazy {
        ImageVector.Builder("Omvormer", 14.dp, 24.dp, 14f, 24f).apply {
            fill("M2.3 1.5h9.4q.8 0 .8.8v19.4q0 .8-.8.8H2.3q-.8 0-.8-.8V2.3q0-.8.8-.8z", 0xFF3A8FE0)
            listOf(
                "M.8 1.6Q.8.8 1.6.8H5.2V2.4H2.4V5.4H.8Z", "M13.2 1.6Q13.2.8 12.4.8H8.8V2.4H11.6V5.4H13.2Z",
                "M.8 18.6V22.4Q.8 23.2 1.6 23.2H5.2V20.6H.8Z", "M13.2 18.6V22.4Q13.2 23.2 12.4 23.2H8.8V20.6H13.2Z",
            ).forEach { fill(it, 0xFF5A616D) }
            fill(rect(5.2f, 21.2f, 3.6f, 1.6f), 0xFF3A8FE0)
            fill(rect(2.4f, 8.4f, 9.2f, 1.5f), 0xFFF26B3A)
            fill(rect(5.6f, 15f, 2.8f, 3.2f), 0xFF1B1F24)
        }.build()
    }

    /** Laadpaal: blauwe kast met zijvleugels, oranje streep, display, stopcontact met lichtring. */
    val Laadpaal: ImageVector by lazy {
        ImageVector.Builder("Laadpaal", 18.dp, 24.dp, 18f, 24f).apply {
            fill("M1 3.2L3.4 1.6V22.4L1 21.2ZM17 3.2L14.6 1.6V22.4L17 21.2Z", 0xFF2E74C0)
            fill("M4.1 1h9.8q.9 0 .9.9v20.2q0 .9-.9.9H4.1q-.9 0-.9-.9V1.9q0-.9.9-.9z", 0xFF3A8FE0)
            fill(rect(4.4f, 3.2f, 9.2f, 1.1f), 0xFFF26B3A)
            fill(rect(5.6f, 5.4f, 6.8f, 4.4f), 0xFF2A5E99)
            fill(rect(6.2f, 5.9f, 5.6f, 3.4f), 0xFFDDE6F0)
            fill(circle(9f, 15.6f, 4.3f), 0xFFE9F2EA)
            fill(circle(9f, 15.6f, 3.2f), 0xFF22262B)
            listOf(9f to 11.6f, 9f to 19.6f, 5.5f to 13.6f, 12.5f to 13.6f, 5.5f to 17.6f, 12.5f to 17.6f)
                .forEach { (x, y) -> fill(circle(x, y, .75f), 0xFF4CD36A) }
        }.build()
    }
}
