package vn.medipass.app.ui.doctor

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.medipass.app.data.*
import vn.medipass.app.ui.components.*
import vn.medipass.app.ui.theme.*

@Composable
internal fun DoctorHome(state: DemoAppState, clock: Long, onDestination: (String) -> Unit) {
  val active = DoctorSessions.active(state.doctorSessions, clock)
  val waiting = DoctorSessions.waiting(state.doctorSessions)
  Page(
    "Chào bác sĩ",
    state.userName + " · " + (state.userOrganization ?: "Tài khoản bác sĩ"),
    hero = { if (state.doctorApproved) Pill("Tài khoản đã duyệt", color = Color.White, background = LocalRolePalette.current.raised, icon = MediIcons.Check) },
    overlap = {
      Card(
        onClick = { onDestination("Quét QR") },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = labColor, contentColor = ink)
      ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
          Icon(MediIcons.Qr, null, Modifier.size(64.dp))
          Column(Modifier.weight(1f)) {
            Text("Quét hoặc nhập mã chia sẻ", style = MaterialTheme.typography.headlineSmall)
            Text("Chỉ xem được khi bệnh nhân đồng ý.", fontSize = 14.sp)
          }
        }
      }
    }
  ) {
    if (waiting.isNotEmpty()) {
      SoftCard(color = softAmber) {
        SectionTitle("Đang chờ bệnh nhân xác nhận")
        waiting.forEach { session ->
          Text("Yêu cầu lúc " + formatTime(session.createdAt) + " · " + session.scopes.size + " mục", color = ink, fontSize = 14.sp)
        }
        Text("Tên bệnh nhân sẽ hiện sau khi họ đồng ý trên điện thoại của mình.", color = mutedInk, fontSize = 13.sp)
      }
    }
    if (active.isEmpty()) {
      SoftCard {
        SectionTitle("Chưa có bệnh nhân nào đang cấp quyền")
        Text("Quét mã QR của bệnh nhân. Bạn chỉ xem được dữ liệu sau khi bệnh nhân xác nhận.", color = mutedInk, fontSize = 14.sp)
      }
    } else {
      SoftCard(color = softBrand) {
        SectionTitle("Bệnh nhân đang cấp quyền (" + active.size + ")")
        active.forEach { session ->
          DoctorPatientRow(session, clock, selected = session.id == state.selectedShareId) {
            state.selectDoctorShare(session.id)
            onDestination("Đang xem")
          }
        }
      }
    }
    SoftCard {
      SectionTitle("Thông tin xác thực")
      SettingRow("Trạng thái tài khoản", if (state.doctorApproved) "Đã được admin duyệt" else "Chờ admin duyệt")
      SettingRow("Thiết bị", "Đăng nhập hiện tại")
    }
  }
}

@Composable
internal fun DoctorPatientRow(session: ShareSession, clock: Long, selected: Boolean, onOpen: () -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
      .background(if (selected) Color.White else Color.Transparent)
      .clickable(onClick = onOpen).padding(8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    IconDisc(MediIcons.Person, LocalRolePalette.current.accent, ink)
    Column(Modifier.weight(1f)) {
      Text(DoctorSessions.patientLabel(session), color = ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
      Text(
        session.scopes.size.toString() + " mục · " + (if (session.allowNotes) "được gửi ghi chú" else "chỉ xem") + " · còn " + timeLeft(session.expiresAt),
        color = mutedInk, fontSize = 13.sp
      )
    }
    Text(if (selected) "Đang mở" else "Mở ›", color = brand, fontSize = 13.sp, fontWeight = FontWeight.Bold)
  }
}

@Composable
internal fun DoctorScanScreen(state: DemoAppState, onScan: () -> Unit) {
  var manualCode by rememberSaveable { mutableStateOf("") }
  val waiting = DoctorSessions.waiting(state.doctorSessions)
  Page("Quét mã bệnh nhân", "Chỉ mã hợp lệ, chưa dùng và còn hạn mới được nhận.") {
    SoftCard(color = softBrand) {
      Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(MediIcons.Qr, null, Modifier.size(112.dp), tint = brand)
        Text("Đưa mã QR vào khung quét", color = ink, style = MaterialTheme.typography.titleMedium)
      }
      PrimaryAction("Mở camera quét QR", enabled = !state.claiming, onClick = onScan)
      Text("Mã được dùng một lần. Máy bệnh nhân sẽ hiển thị tên bác sĩ trước khi cấp quyền.", color = mutedInk, fontSize = 13.sp)
    }
    SoftCard {
      SectionTitle("Nhập mã thủ công")
      Text("Dùng khi camera không quét được (ví dụ trên máy ảo). Dán mã bệnh nhân đã sao chép.", color = mutedInk, fontSize = 13.sp)
      OutlinedTextField(
        value = manualCode,
        onValueChange = { manualCode = it.take(120) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Mã chia sẻ") },
        singleLine = true
      )
      PrimaryAction(
        if (state.claiming) "Đang gửi…" else "Gửi mã",
        enabled = !state.claiming && DoctorSessions.normalizeToken(manualCode) != null
      ) {
        state.requestAccess(manualCode) { sent -> if (sent) manualCode = "" }
      }
    }
    if (waiting.isNotEmpty()) Pill("Đang chờ " + waiting.size + " bệnh nhân xác nhận", color = amber, background = softAmber, icon = MediIcons.Clock)
  }
}

@Composable
internal fun DoctorRecordScreen(state: DemoAppState, clock: Long) {
  val active = DoctorSessions.active(state.doctorSessions, clock)
  val session = active.firstOrNull { it.id == state.selectedShareId }
  Page(
    session?.let { DoctorSessions.patientLabel(it) } ?: "Chọn bệnh nhân",
    "Dữ liệu tải từ máy chủ trong phạm vi phiên đang có hiệu lực."
  ) {
    if (active.isEmpty()) {
      SoftCard(color = softAmber) {
        Text("Chưa có phiên nào còn hiệu lực", color = ink, fontWeight = FontWeight.Bold)
        Text("Khi bệnh nhân đồng ý, tên họ sẽ hiện ở đây. Phiên đã hết giờ hoặc bị thu hồi thì không xem được nữa.", color = mutedInk, fontSize = 14.sp)
      }
      state.doctorSessions.firstOrNull { it.status != ShareStatus.WAITING_FOR_PATIENT }?.let { last ->
        SoftCard { SettingRow("Phiên gần nhất", DoctorSessions.patientLabel(last) + " · " + DoctorSessions.statusLabel(last)) }
      }
      return@Page
    }
    if (active.size > 1 || session == null) {
      SoftCard(color = softBrand) {
        SectionTitle(if (session == null) "Chọn bệnh nhân để xem" else "Đổi bệnh nhân")
        active.forEach { item ->
          DoctorPatientRow(item, clock, selected = item.id == state.selectedShareId) { state.selectDoctorShare(item.id) }
        }
      }
    }
    if (session == null) return@Page
    SoftCard(color = cardGround) {
      Pill("Bản xem của " + state.activeDoctor + " · " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(clock)))
      Text("Phiên " + session.id.take(8).uppercase(), color = mutedInk, fontSize = 12.sp)
      Text("Quyền còn " + timeLeft(session.expiresAt), color = ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
      Text("Phạm vi: " + session.scopes.joinToString(", "), color = mutedInk, fontSize = 13.sp)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      TextButton(onClick = { state.refreshDoctorRecords() }) { Text("Tải lại hồ sơ") }
      Text("để thấy mục bệnh nhân vừa thêm", color = mutedInk, fontSize = 13.sp)
    }
    val records = if (state.recordsShareId == session.id) state.doctorRecords else emptyList()
    if (state.recordsShareId != session.id) {
      SoftCard { Text("Đang tải hồ sơ…", color = mutedInk, fontSize = 14.sp) }
    } else if (records.isEmpty()) {
      SoftCard { Text("Không có hồ sơ thuộc phạm vi đã cấp quyền.", color = mutedInk, fontSize = 14.sp) }
    }
    records.forEach { record ->
      SoftCard(color = recordTypeOf(record.scope).tint) {
        ScopePill(record.scope)
        Text(record.title, color = ink, style = MaterialTheme.typography.titleLarge)
        record.diagnosis?.takeIf { it.isNotBlank() }?.let {
          Text("Chẩn đoán: $it", color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(record.content, color = ink, fontSize = 14.sp)
        record.facility?.takeIf { it.isNotBlank() }?.let { Text("Cơ sở: $it", color = mutedInk, fontSize = 13.sp) }
        record.clinician?.takeIf { it.isNotBlank() }?.let { Text("Bác sĩ: $it", color = mutedInk, fontSize = 13.sp) }
        record.visitDate?.let { Text("Ngày khám: " + formatDay(it), color = mutedInk, fontSize = 13.sp) }
        Text("Ghi nhận: " + formatDay(record.recordedAt), color = mutedInk, fontSize = 12.sp)
      }
    }
    if (!session.allowNotes) Pill("Chỉ xem · không thể thêm ghi chú", color = amber, background = softAmber, icon = MediIcons.Eye)
  }
}

@Composable
internal fun DoctorNotesScreen(state: DemoAppState, clock: Long) {
  var note by rememberSaveable { mutableStateOf("") }
  var targetId by rememberSaveable { mutableStateOf<String?>(null) }
  val writable = DoctorSessions.active(state.doctorSessions, clock).filter { it.allowNotes }
  // Never guess the recipient when several patients are open: the doctor picks one (BS-01).
  val target = writable.firstOrNull { it.id == targetId }
    ?: writable.firstOrNull { it.id == state.selectedShareId }
    ?: writable.singleOrNull()
  val problem = DoctorSessions.noteProblem(note, target, clock)
  Page("Gửi nội dung cho bệnh nhân", "Ghi chú chỉ vào hồ sơ sau khi bệnh nhân duyệt.") {
    SoftCard {
      if (writable.isEmpty()) {
        Text("Không có bệnh nhân nào cho phép gửi ghi chú lúc này.", color = mutedInk, fontSize = 14.sp)
      } else {
        Text("Gửi cho", color = mutedInk, fontSize = 13.sp)
        writable.forEach { session ->
          FilterChip(
            selected = session.id == target?.id,
            onClick = { targetId = session.id },
            label = { Text(DoctorSessions.patientLabel(session) + " · còn " + timeLeft(session.expiresAt), fontSize = 13.sp) }
          )
        }
      }
      OutlinedTextField(
        value = note,
        onValueChange = { note = it.take(DoctorSessions.NOTE_MAX_LENGTH) },
        modifier = Modifier.fillMaxWidth().height(140.dp),
        enabled = !state.noteSending,
        label = { Text("Ghi chú hoặc đơn thuốc") },
        supportingText = { Text(note.length.toString() + "/" + DoctorSessions.NOTE_MAX_LENGTH) }
      )
      PrimaryAction(
        when {
          state.noteSending -> "Đang gửi…"
          target != null -> "Gửi cho " + DoctorSessions.patientLabel(target)
          else -> "Gửi để bệnh nhân duyệt"
        },
        enabled = problem == null && !state.noteSending
      ) {
        state.addDoctorNote(target?.id, note) { note = "" }
      }
      if (problem != null && note.isNotEmpty()) Text(problem, color = amber, fontSize = 13.sp)
    }
    if (state.myNotes.isNotEmpty()) {
      SectionTitle("Ghi chú đã gửi")
      state.myNotes.take(20).forEach { item ->
        SoftCard(color = when (item.status) { "APPROVED" -> softBrand; "REJECTED" -> softRed; else -> softAmber }) {
          Text(DoctorSessions.noteStatusLabel(item.status), color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
          Text((item.patientName.ifBlank { "Bệnh nhân" }) + " · " + formatTime(item.createdAt), color = mutedInk, fontSize = 13.sp)
          Text(item.content, color = ink, fontSize = 14.sp, maxLines = 4)
        }
      }
    }
  }
}
