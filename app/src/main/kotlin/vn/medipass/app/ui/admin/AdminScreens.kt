package vn.medipass.app.ui.admin

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.medipass.app.data.*
import vn.medipass.app.ui.components.*
import vn.medipass.app.ui.theme.*

@Composable
internal fun AdminHome(state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  Page(
    "Trung tâm kiểm soát",
    "Quản lý tài khoản và kiểm tra hệ thống. Admin không thể đọc nội dung hồ sơ sức khỏe.",
    overlap = {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MetricCard("Chờ duyệt", state.pendingDoctors.size.toString(), MediIcons.Stethoscope, visitColor, ink, Modifier.weight(1f))
        MetricCard("Cảnh báo", state.securityAlerts.size.toString(), MediIcons.Alert, coral, ink, Modifier.weight(1f))
        MetricCard("HMAC", when (state.integrityResult) { true -> "Đạt"; false -> "Lỗi"; null -> "—" }, MediIcons.Shield, labColor, ink, Modifier.weight(1f))
      }
    }
  ) {
    SoftCard {
      SectionTitle("Tài khoản cần xử lý")
      val pendingDoctor = state.pendingDoctors.firstOrNull()
      if (pendingDoctor == null) {
        Text("Không có tài khoản bác sĩ chờ duyệt.", color = mutedInk, fontSize = 14.sp)
      } else {
        SettingRow(pendingDoctor.email, pendingDoctor.displayName)
        // Reject next to approve, so a fake doctor can be turned away from the home screen too (AD-06).
        DecisionRow(
          reject = "Từ chối", accept = "Duyệt tài khoản bác sĩ", enabled = state.busy == null,
          onReject = { onStepUp("Từ chối tài khoản bác sĩ") { state.approveDoctor(pendingDoctor.id, false) } },
          onAccept = { onStepUp("Xác thực thao tác quản trị") { state.approveDoctor(pendingDoctor.id, true) } }
        )
        if (state.pendingDoctors.size > 1) Text("Còn ${state.pendingDoctors.size - 1} tài khoản khác ở tab Bác sĩ.", color = mutedInk, fontSize = 13.sp)
      }
    }
    SoftCard(color = softAmber) {
      SectionTitle("Cảnh báo từ máy chủ")
      if (state.securityAlerts.isEmpty()) Text("Không có cảnh báo cần xem.", color = mutedInk, fontSize = 14.sp)
      state.securityAlerts.take(3).forEach { alert ->
        Text(alertTitle(alert) + (alert.accountEmail?.let { " · $it" } ?: ""), color = ink, fontSize = 14.sp)
      }
    }
    SoftCard {
      SectionTitle("Nhật ký HMAC")
      Text(if (state.integrityResult == true) "Chuỗi đang toàn vẹn" else "Cần kiểm tra toàn vẹn", color = mutedInk, fontSize = 14.sp)
      SecondaryAction("Kiểm tra ngay") { state.verifyIntegrity() }
    }
  }
}

@Composable
internal fun DoctorReviewScreen(state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  Page("Tài khoản bác sĩ", "Duyệt, từ chối, duyệt lại hoặc thu hồi. Quyết định được lưu ở máy chủ.") {
    if (state.doctorAccounts.isEmpty()) {
      SoftCard { Text("Chưa có tài khoản bác sĩ.", color = mutedInk, fontSize = 15.sp) }
    }
    // Pending first, then active, then disabled, so the work to do is on top (BS-09).
    val order = mapOf("PENDING" to 0, "APPROVED" to 1, "DISABLED" to 2)
    state.doctorAccounts.sortedBy { order[it.status] ?: 3 }.forEach { doctor ->
      val (label, color, background) = when (doctor.status) {
        "APPROVED" -> Triple("Đang hoạt động", PatientPalette.deep, visitColor)
        "DISABLED" -> Triple("Đã từ chối / thu hồi", red, softRed)
        else -> Triple("Chờ duyệt", ink, labColor)
      }
      SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Box(Modifier.size(44.dp).clip(CircleShape).background(softBrand), contentAlignment = Alignment.Center) {
            Text(doctor.displayName.take(2).uppercase(), color = brand, fontWeight = FontWeight.Bold)
          }
          Column {
            Text(doctor.displayName, color = ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(doctor.email, color = mutedInk, fontSize = 13.sp)
            Text(doctor.organization?.takeIf { it.isNotBlank() } ?: "Chưa khai báo cơ sở công tác", color = mutedInk, fontSize = 13.sp)
            Pill(label, color = color, background = background)
          }
        }
        when (doctor.status) {
          "APPROVED" -> SecondaryAction("Thu hồi quyền (đóng mọi phiên đang mở)", color = red) {
            onStepUp("Thu hồi quyền bác sĩ") { state.approveDoctor(doctor.id, false) }
          }
          "DISABLED" -> PrimaryAction("Duyệt lại") {
            onStepUp("Duyệt lại tài khoản bác sĩ") { state.approveDoctor(doctor.id, true) }
          }
          else -> DecisionRow(
            reject = "Từ chối", accept = "Duyệt",
            onReject = { onStepUp("Từ chối tài khoản bác sĩ") { state.approveDoctor(doctor.id, false) } },
            onAccept = { onStepUp("Duyệt tài khoản bác sĩ") { state.approveDoctor(doctor.id, true) } }
          )
        }
      }
    }
    Text("Tài khoản admin chỉ quản lý trạng thái bác sĩ, không có quyền xem hồ sơ bệnh nhân.", color = mutedInk, fontSize = 13.sp)
  }
}

private fun alertTitle(alert: vn.medipass.app.data.api.SecurityAlertDto): String =
  alert.label?.takeIf { it.isNotBlank() && it != alert.action } ?: auditActionLabel(alert.action)

@Composable
internal fun SecurityAlertsScreen(state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit = { _, run -> run() }) {
  Page("Cảnh báo bảo mật", "Sự kiện do backend ghi nhận và chỉ admin được xem.") {
    if (state.securityAlerts.isEmpty()) {
      SoftCard { Text("Chưa có cảnh báo bảo mật.", color = mutedInk, fontSize = 15.sp) }
    }
    state.securityAlerts.forEach { alert ->
      SoftCard(color = softAmber) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          IconDisc(MediIcons.Alert, coral, ink)
          Text(alertTitle(alert), Modifier.weight(1f), color = ink, style = MaterialTheme.typography.titleLarge)
        }
        // Who and where, so the admin knows which account is being attacked (AD-04).
        Text("Tài khoản: " + (alert.accountName?.let { "$it · " } ?: "") + (alert.accountEmail ?: "không rõ (email không tồn tại)"), color = ink, fontSize = 14.sp)
        alert.device?.takeIf { it.isNotBlank() && it != "unknown" }?.let { Text("Thiết bị: $it", color = mutedInk, fontSize = 13.sp) }
        Text(alert.detail, color = mutedInk, fontSize = 13.sp)
        Text(java.text.SimpleDateFormat("dd/MM/yyyy · HH:mm", java.util.Locale.forLanguageTag("vi")).format(java.util.Date(alert.occurredAtEpochMs)), color = mutedInk, fontSize = 12.sp)
      }
    }
    AccountsCard(state, onStepUp)
  }
}

/** Every account with its status; a locked one can be unlocked after the owner proved who they are (AD-05). */
@Composable
internal fun AccountsCard(state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  SoftCard {
    SectionTitle("Tài khoản người dùng")
    if (state.accounts.isEmpty()) Text("Chưa tải được danh sách tài khoản.", color = mutedInk, fontSize = 14.sp)
    state.accounts.forEach { account ->
      Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(account.displayName.ifBlank { account.email }, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Text(account.email + " · " + roleLabel(account.role) + " · " + accountStatusLabel(account.status), color = mutedInk, fontSize = 13.sp)
        if (account.status == "LOCKED") {
          SecondaryAction("Mở khóa tài khoản", enabled = state.busy == null) { onStepUp("Mở khóa tài khoản") { state.unlockAccount(account.id) } }
        }
      }
    }
  }
}

@Composable
internal fun IntegrityScreen(state: DemoAppState) {
  Page("Toàn vẹn nhật ký", "HMAC được xác minh trên backend; khóa ký không được lưu cùng chuỗi sự kiện.") {
    SoftCard(color = if (state.integrityResult == false) softRed else softBrand) {
      Text(
        when (state.integrityResult) {
          true -> "Chuỗi nhật ký toàn vẹn"
          false -> "Phát hiện chuỗi bị sửa"
          null -> "Chưa chạy kiểm tra"
        },
        color = ink,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold
      )
      Text(state.integritySummary.ifBlank { "Chạy kiểm tra để xác minh các bản ghi đã lưu." }, color = mutedInk, fontSize = 14.sp)
      PrimaryAction("Chạy kiểm tra toàn vẹn") { state.verifyIntegrity() }
    }
    state.auditEntries.take(6).forEach { entry ->
      SoftCard {
        Text(auditActionLabel(entry.action), color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(entry.actor + " · " + entry.detail, color = mutedInk, fontSize = 13.sp)
      }
    }
  }
}
