package app.genshinteams.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun icon(name: String, path: String, autoMirror: Boolean = false) =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = autoMirror).addPath(
        addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

object AppIcons {
    /** One party of four. */
    val Teams = icon("Teams", "M4,6V18 M9.3,6V18 M14.7,6V18 M20,6V18")
    /** Two parties. */
    val Abyss = icon("Abyss", "M4,4V9.5 M9.3,4V9.5 M14.7,4V9.5 M20,4V9.5 M4,14.5V20 M9.3,14.5V20 M14.7,14.5V20 M20,14.5V20")
    val Upgrades = icon("Upgrades", "M12,20V5 M6,11L12,5L18,11")
    val Account = icon("Account", "M12,4A4,4 0 1,1 12,12A4,4 0 1,1 12,4 M4.5,20C5,16.5 8,15 12,15C16,15 19,16.5 19.5,20")
    val Back = icon("Back", "M20,12H5 M11,6L5,12L11,18", autoMirror = true)
}
