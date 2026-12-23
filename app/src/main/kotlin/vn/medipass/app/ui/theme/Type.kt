package vn.medipass.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import vn.medipass.app.R

/** Headings: round and friendly, with full Vietnamese accents. License: docs/fonts/OFL-Baloo2.txt */
val HeadingFont = FontFamily(
  Font(R.font.baloo2_bold, FontWeight.Bold),
  Font(R.font.baloo2_extrabold, FontWeight.ExtraBold)
)

/** Body text, designed for Vietnamese. License: docs/fonts/OFL-BeVietnamPro.txt */
val BodyFont = FontFamily(
  Font(R.font.be_vietnam_pro_regular, FontWeight.Normal),
  Font(R.font.be_vietnam_pro_medium, FontWeight.Medium),
  Font(R.font.be_vietnam_pro_semibold, FontWeight.SemiBold),
  Font(R.font.be_vietnam_pro_bold, FontWeight.Bold)
)

private fun body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
  TextStyle(fontFamily = BodyFont, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private fun heading(size: Int, line: Int, weight: FontWeight = FontWeight.Bold) =
  TextStyle(fontFamily = HeadingFont, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

val Typography = Typography(
  headlineLarge = heading(34, 40, FontWeight.ExtraBold),
  headlineMedium = heading(28, 34, FontWeight.ExtraBold),
  headlineSmall = heading(24, 30),
  titleLarge = heading(20, 26),
  titleMedium = heading(18, 24),
  titleSmall = body(14, 20, FontWeight.SemiBold),
  bodyLarge = body(16, 23),
  bodyMedium = body(14, 20),
  bodySmall = body(13, 18),
  labelLarge = body(15, 20, FontWeight.SemiBold),
  labelMedium = body(13, 18, FontWeight.SemiBold),
  labelSmall = body(12, 16, FontWeight.SemiBold)
)
