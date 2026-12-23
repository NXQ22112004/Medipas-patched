package vn.medipass.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.medipass.app.ui.theme.*

/**
 * A scrolling screen: a header in the role's color with [title] and [hero], an optional [overlap] that sits half on
 * the header and half on the page, then the [content].
 */
@Composable
internal fun Page(
  title: String,
  subtitle: String? = null,
  hero: @Composable ColumnScope.() -> Unit = {},
  overlap: (@Composable () -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit
) {
  val palette = LocalRolePalette.current
  Column(Modifier.fillMaxSize().background(canvas).verticalScroll(rememberScrollState())) {
    Column(
      Modifier.fillMaxWidth().background(palette.deep).padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Text(title, color = Color.White, style = MaterialTheme.typography.headlineLarge)
      subtitle?.let { Text(it, color = palette.onDeepMuted, style = MaterialTheme.typography.bodyMedium) }
      hero()
    }
    if (overlap != null) {
      Box(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(96.dp).background(palette.deep))
        Box(Modifier.padding(horizontal = 20.dp)) { overlap() }
      }
    }
    Column(
      Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
      content = content
    )
  }
}

@Composable
internal fun SectionTitle(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
    Text(title, Modifier.weight(1f, fill = false), color = ink, style = MaterialTheme.typography.titleLarge)
    if (action != null && onAction != null) {
      TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) { Text(action, color = brand) }
    }
  }
}

@Composable
internal fun SoftCard(
  modifier: Modifier = Modifier,
  color: Color = cardGround,
  content: @Composable ColumnScope.() -> Unit
) {
  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.cardColors(containerColor = color, contentColor = ink),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
  ) {
    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
  }
}

/** The main button of a screen. [onDark] is for buttons placed on a dark card or header. */
@Composable
internal fun PrimaryAction(
  text: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  icon: ImageVector? = null,
  onDark: Boolean = false,
  container: Color = if (onDark) LocalRolePalette.current.accent else brand,
  onClick: () -> Unit
) {
  Button(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.fillMaxWidth().heightIn(min = 54.dp),
    shape = RoundedCornerShape(27.dp),
    colors = ButtonDefaults.buttonColors(
      containerColor = container,
      contentColor = if (onDark) ink else Color.White,
      disabledContainerColor = disabledInk,
      disabledContentColor = ink
    )
  ) {
    icon?.let { Icon(it, null, Modifier.padding(end = 10.dp).size(22.dp)) }
    Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
  }
}

@Composable
internal fun SecondaryAction(
  text: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  color: Color = brand,
  onClick: () -> Unit
) {
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.fillMaxWidth().heightIn(min = 50.dp),
    shape = RoundedCornerShape(25.dp),
    border = BorderStroke(1.5.dp, if (enabled) color else disabledInk),
    colors = ButtonDefaults.outlinedButtonColors(contentColor = color)
  ) {
    Text(text, textAlign = TextAlign.Center)
  }
}

/** "No" and "yes" next to each other, used for every approve or reject choice. */
@Composable
internal fun DecisionRow(
  reject: String,
  accept: String,
  enabled: Boolean = true,
  onReject: () -> Unit,
  onAccept: () -> Unit
) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    SecondaryAction(reject, Modifier.weight(1f), enabled, red, onReject)
    Button(
      onClick = onAccept,
      enabled = enabled,
      modifier = Modifier.weight(1f).heightIn(min = 50.dp),
      shape = RoundedCornerShape(25.dp),
      colors = ButtonDefaults.buttonColors(containerColor = brand)
    ) { Text(accept, textAlign = TextAlign.Center) }
  }
}

@Composable
internal fun Pill(text: String, color: Color = brand, background: Color = softBrand, icon: ImageVector? = null) {
  Surface(shape = RoundedCornerShape(50), color = background) {
    Row(
      Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      icon?.let { Icon(it, null, Modifier.size(16.dp), tint = color) }
      Text(text, color = color, style = MaterialTheme.typography.labelMedium)
    }
  }
}

/** A pill in the color of the record type, so a scope looks the same in the QR, approval and doctor screens. */
@Composable
internal fun ScopePill(scope: String) {
  val type = recordTypeOf(scope)
  Pill(scope, color = type.onColor, background = type.color, icon = type.icon)
}

@Composable
internal fun IconDisc(icon: ImageVector, background: Color, tint: Color, size: Dp = 44.dp) {
  Box(Modifier.size(size).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
    Icon(icon, null, Modifier.size(size * 0.54f), tint = tint)
  }
}

@Composable
internal fun MetricCard(label: String, value: String, icon: ImageVector, color: Color, onColor: Color, modifier: Modifier = Modifier) {
  Card(
    modifier = modifier,
    shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.cardColors(containerColor = color, contentColor = onColor)
  ) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Icon(icon, null, Modifier.size(26.dp))
      Text(value, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
  }
}

@Composable
internal fun SettingRow(title: String, detail: String) {
  Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
    Text(title, color = mutedInk, style = MaterialTheme.typography.bodySmall)
    Text(detail, color = ink, style = MaterialTheme.typography.titleSmall)
  }
}

private val vietnamese = java.util.Locale.forLanguageTag("vi")

internal fun formatDay(epochMs: Long): String =
  java.text.SimpleDateFormat("dd/MM/yyyy", vietnamese).format(java.util.Date(epochMs))

internal fun formatTime(epochMs: Long): String =
  java.text.SimpleDateFormat("HH:mm · dd/MM", vietnamese).format(java.util.Date(epochMs))

internal fun durationLabel(minutes: Int): String = when (minutes) {
  120 -> "2 giờ"
  1440 -> "1 ngày"
  else -> minutes.toString() + " phút"
}
