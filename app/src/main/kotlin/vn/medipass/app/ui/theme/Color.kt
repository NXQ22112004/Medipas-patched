package vn.medipass.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Every color of the app lives in this file; screens never write a hex value themselves.

val ink = Color(0xFF0F2E2B)
val mutedInk = Color(0xFF526460)
val canvas = Color.White
val cardGround = Color(0xFFF3F7F6)
val hairline = Color(0xFFDCE7E4)
val disabledInk = Color(0xFFB6C8C4)

val amber = Color(0xFF8A5200)
val softAmber = Color(0xFFFFF1C7)
val red = Color(0xFFB3261A)
val softRed = Color(0xFFFFE3DD)
val coral = Color(0xFFFF7F6B)
val coralGround = Color(0xFFFF9C8B)

// One color per record type, the same on every screen.
val visitColor = Color(0xFF7BE0C3)
val visitTint = Color(0xFFDDF7EF)
val labColor = Color(0xFFFFCB3D)
val labTint = Color(0xFFFFF1C7)
val medicineColor = Color(0xFF2F6BE0)
val medicineTint = Color(0xFFDFE9FF)
val conditionColor = Color(0xFF7B4BC4)
val conditionTint = Color(0xFFEADFFA)
val allergyColor = coral
val allergyTint = softRed

/**
 * The colors that change with the signed-in role: [deep] for headers and main buttons, [raised] for surfaces on top
 * of it, [accent] for highlights on dark ground, [soft] for light cards and [onDeepMuted] for secondary header text.
 */
data class RolePalette(val deep: Color, val raised: Color, val accent: Color, val soft: Color, val onDeepMuted: Color)

val PatientPalette = RolePalette(Color(0xFF075048), Color(0xFF0C665C), Color(0xFF7BE0C3), Color(0xFFDDF7EF), Color(0xFFCDEAE3))
val DoctorPalette = RolePalette(Color(0xFF163A8C), Color(0xFF2450B0), Color(0xFF9DBDFF), Color(0xFFDFE9FF), Color(0xFFD3DFFB))
val AdminPalette = RolePalette(Color(0xFF44246F), Color(0xFF5D3791), Color(0xFFCBB0F5), Color(0xFFEADFFA), Color(0xFFE2D6F5))

val LocalRolePalette = staticCompositionLocalOf { PatientPalette }

val brand: Color @Composable get() = LocalRolePalette.current.deep
val softBrand: Color @Composable get() = LocalRolePalette.current.soft
