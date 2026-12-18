package vn.medipass.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MediPassColors = lightColorScheme(
  primary = Color(0xFF087F73),
  onPrimary = Color.White,
  primaryContainer = Color(0xFFD8EEE9),
  onPrimaryContainer = Color(0xFF103B36),
  secondary = Color(0xFF55736F),
  tertiary = Color(0xFF9A622F),
  background = Color(0xFFF4F8F7),
  onBackground = Color(0xFF183A37),
  surface = Color.White,
  onSurface = Color(0xFF183A37),
  surfaceVariant = Color(0xFFE8EFED),
  onSurfaceVariant = Color(0xFF526460),
  outline = Color(0xFF83928F)
)

@Composable
fun MediPassTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = MediPassColors,
    typography = Typography,
    content = content
  )
}
