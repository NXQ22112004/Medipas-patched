package vn.medipass.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

private fun colorsFor(palette: RolePalette) = lightColorScheme(
  primary = palette.deep,
  onPrimary = Color.White,
  primaryContainer = palette.soft,
  onPrimaryContainer = ink,
  secondary = palette.raised,
  secondaryContainer = palette.accent,
  onSecondaryContainer = ink,
  background = canvas,
  onBackground = ink,
  surface = Color.White,
  onSurface = ink,
  surfaceVariant = palette.soft,
  onSurfaceVariant = mutedInk,
  surfaceContainerHigh = Color.White,
  outline = Color(0xFF83928F),
  outlineVariant = hairline,
  error = red
)

@Composable
fun MediPassTheme(palette: RolePalette = PatientPalette, content: @Composable () -> Unit) {
  CompositionLocalProvider(LocalRolePalette provides palette) {
    MaterialTheme(colorScheme = colorsFor(palette), typography = Typography, content = content)
  }
}
