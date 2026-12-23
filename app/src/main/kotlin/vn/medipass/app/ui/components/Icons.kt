package vn.medipass.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The line icons of the app, all on a 24 x 24 grid with the same round 2 px stroke. */
object MediIcons {
  private fun line(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
      pathData = addPathNodes(path),
      stroke = SolidColor(Color.Black),
      strokeLineWidth = 2f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round
    ).build()

  val Home = line("Home", "M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-7H9v7H4a1 1 0 0 1-1-1z")
  val Records = line("Records", "M5 3h14v18H5zM9 3v18M12 8h4M12 12h4")
  val Qr = line("Qr", "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2v2h-2zM18 18h2v2h-2zM18 14h2M14 20h2")
  val Clock = line("Clock", "M12 7v5l3 2M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0")
  val Person = line("Person", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0-8 0M4 21c0-4.5 3.5-7 8-7s8 2.5 8 7")
  val Pencil = line("Pencil", "M4 20l1-5L16 4l4 4L9 19zM14 6l4 4")
  val Alert = line("Alert", "M12 3L2 20h20zM12 10v4M12 17v.2")
  val Shield = line("Shield", "M12 3l8 3v6c0 5-3.5 8-8 9c-4.5-1-8-4-8-9V6zM8.5 12l2.5 2.5 4.5-5")
  val Lock = line("Lock", "M6 11V8a6 6 0 0 1 12 0v3M5 11h14v10H5z")
  val Eye = line("Eye", "M2 12c3-5 6-7 10-7s7 2 10 7c-3 5-6 7-10 7s-7-2-10-7M9 12a3 3 0 1 0 6 0a3 3 0 1 0-6 0")
  val Check = line("Check", "M4 12.5l5 5L20 6.5")
  val Plus = line("Plus", "M12 5v14M5 12h14")
  val Chevron = line("Chevron", "M9 5l7 7-7 7")
  val Down = line("Down", "M6 9l6 6 6-6")
  val Back = line("Back", "M15 5l-7 7 7 7")
  val Phone = line("Phone", "M5 3h4l2 5-2.5 2a12 12 0 0 0 5.5 5.5l2-2.5 5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 5a2 2 0 0 1 2-2z")
  val Cross = line("Cross", "M9 3h6v6h6v6h-6v6H9v-6H3V9h6z")
  val Stethoscope = line("Stethoscope", "M6 3v6a5 5 0 0 0 10 0V3M11 14v2a5 5 0 0 0 10 0v-3M19 11a2 2 0 1 0 4 0a2 2 0 1 0-4 0")
  val Flask = line("Flask", "M9 3h6M10 3v6L4.5 18.5A1.7 1.7 0 0 0 6 21h12a1.7 1.7 0 0 0 1.5-2.5L14 9V3M7.5 15h9")
  val Pill = line("Pill", "M10.5 20.5a5 5 0 0 1-7-7l10-10a5 5 0 0 1 7 7zM8.5 8.5l7 7")
  val Heart = line("Heart", "M12 20.5C5 15.5 2.5 12 2.5 8.5A5 5 0 0 1 12 6.5a5 5 0 0 1 9.5 2c0 3.5-2.5 7-9.5 12zM3 12h5l2-3 3 6 2-3h6")
}
