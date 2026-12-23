package vn.medipass.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import vn.medipass.app.ui.theme.*

/**
 * How one kind of record looks. [scope] is the name stored on the server and must match its allowed list exactly;
 * [label] is the short name shown on folders and filters.
 */
data class RecordType(
  val scope: String,
  val label: String,
  val color: Color,
  val onColor: Color,
  val tint: Color,
  val icon: ImageVector
)

val recordTypes = listOf(
  RecordType("Lần khám gần đây", "Khám bệnh", visitColor, ink, visitTint, MediIcons.Stethoscope),
  RecordType("Xét nghiệm 3 tháng gần nhất", "Xét nghiệm", labColor, ink, labTint, MediIcons.Flask),
  RecordType("Thuốc đang dùng", "Thuốc", medicineColor, Color.White, medicineTint, MediIcons.Pill),
  RecordType("Bệnh nền", "Bệnh nền", conditionColor, Color.White, conditionTint, MediIcons.Heart),
  RecordType("Dị ứng", "Dị ứng", allergyColor, ink, allergyTint, MediIcons.Alert)
)

fun recordTypeOf(scope: String): RecordType = recordTypes.firstOrNull { it.scope == scope } ?: recordTypes.first()
