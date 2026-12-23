package vn.medipass.app.ui.patient

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.medipass.app.data.*
import vn.medipass.app.ui.components.*
import vn.medipass.app.ui.theme.*

/** Everything at a glance: one colored folder per record type, then the two things done in a hurry. */
@Composable
internal fun PatientHome(
  state: DemoAppState,
  clock: Long,
  onDestination: (String) -> Unit,
  onStepUp: (String, () -> Unit) -> Unit,
  onOpenRecords: (String) -> Unit
) {
  val sharing = state.share?.status == ShareStatus.ACTIVE || state.patientActiveShares.isNotEmpty()
  Page(
    "Chào ${state.userName}",
    if (state.patientRecords.isEmpty()) "Chưa có hồ sơ. Thêm mục đầu tiên trong trang Hồ sơ." else "Sổ sức khỏe của bạn có ${state.patientRecords.size} hồ sơ",
    hero = {
      Pill(
        if (sharing) "Đang chia sẻ" else "Không chia sẻ",
        color = if (sharing) ink else Color.White,
        background = if (sharing) labColor else LocalRolePalette.current.raised,
        icon = if (sharing) MediIcons.Eye else MediIcons.Lock
      )
    },
    overlap = { FolderStack(state.patientRecords, onOpenRecords) }
  ) {
    if (state.accessRequest) AccessRequestCard(state, onStepUp)
    state.pendingNote?.let { PendingNoteCard(it, state) }
    OtherActiveSharesCard(state, clock)
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      ActionTile("Chia sẻ\ncho bác sĩ", MediIcons.Qr, ink, Color.White, visitColor, Modifier.weight(1f)) { onDestination("Chia sẻ") }
      ActionTile("Thẻ\nkhẩn cấp", MediIcons.Cross, softRed, red, red, Modifier.weight(1f)) { onDestination(EMERGENCY_CARD) }
    }
    Surface(onClick = { onDestination("Nhật ký") }, shape = RoundedCornerShape(24.dp), color = softBrand, contentColor = ink) {
      Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(MediIcons.Clock, null)
        Text("Xem ai đã mở hồ sơ của bạn", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Icon(MediIcons.Chevron, null, Modifier.size(20.dp))
      }
    }
  }
}

private val folderOverlap = 28.dp

@Composable
private fun FolderStack(records: List<PatientRecord>, onOpen: (String) -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(-folderOverlap)) {
    recordTypes.forEachIndexed { index, type ->
      val latest = records.filter { it.scope == type.scope }.maxByOrNull { it.visitDate ?: it.recordedAt }
      val last = index == recordTypes.lastIndex
      Surface(
        onClick = { onOpen(type.label) },
        shape = if (last) RoundedCornerShape(24.dp) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = type.color,
        contentColor = type.onColor
      ) {
        Row(
          Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 13.dp, bottom = 13.dp + if (last) 0.dp else folderOverlap),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
          Icon(type.icon, null, Modifier.size(28.dp))
          Column(Modifier.weight(1f)) {
            Text(type.label, style = MaterialTheme.typography.titleLarge)
            Text(latest?.title ?: "Chưa có mục nào", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          latest?.let { Text(formatDay(it.visitDate ?: it.recordedAt), style = MaterialTheme.typography.labelMedium) }
        }
      }
    }
  }
}

@Composable
private fun ActionTile(text: String, icon: ImageVector, background: Color, textColor: Color, iconColor: Color, modifier: Modifier, onClick: () -> Unit) {
  Surface(onClick = onClick, modifier = modifier.fillMaxHeight(), shape = RoundedCornerShape(24.dp), color = background) {
    Column(Modifier.heightIn(min = 124.dp).padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
      Icon(icon, null, Modifier.size(34.dp), tint = iconColor)
      Text(text, Modifier.padding(top = 12.dp), color = textColor, style = MaterialTheme.typography.titleLarge)
    }
  }
}
