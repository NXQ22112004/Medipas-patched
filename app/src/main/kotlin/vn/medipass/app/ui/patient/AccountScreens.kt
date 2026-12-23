package vn.medipass.app.ui.patient

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.medipass.app.data.*
import vn.medipass.app.ui.components.*
import vn.medipass.app.ui.theme.*

@Composable
internal fun AuditScreen(state: DemoAppState) {
  Page("Ai đã xem hồ sơ?", "Mỗi lượt chia sẻ và thao tác nhạy cảm được ghi nhận.") {
    SoftCard(color = softBrand) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IconDisc(MediIcons.Shield, brand, Color.White)
        Column {
          Text("Nhật ký kiểm tra được ở máy chủ", color = ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
          Text("Số sự kiện đã tải: ${state.auditEntries.size}", color = mutedInk, fontSize = 13.sp)
        }
      }
    }
    state.auditEntries.forEach { entry ->
      SoftCard {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          if (entry.actor == "Bạn" || entry.actor == state.userName) IconDisc(MediIcons.Person, LocalRolePalette.current.accent, ink, 40.dp)
          else IconDisc(MediIcons.Eye, conditionColor, Color.White, 40.dp)
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(auditActionLabel(entry.action), color = ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(entry.actor, color = brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(entry.detail, color = mutedInk, fontSize = 13.sp)
            // Record ids and install ids mean nothing to a patient (BN-07): show the record title and the phone model.
            state.patientRecords.firstOrNull { it.id == entry.resourceId }?.let {
              Text("Hồ sơ: ${it.title}", color = mutedInk, fontSize = 12.sp)
            }
            if (entry.deviceInfo.isNotBlank() && entry.deviceInfo != "unknown") Text("Thiết bị: ${entry.deviceInfo}", color = mutedInk, fontSize = 12.sp)
            Text(formatTime(entry.timestamp), color = mutedInk, fontSize = 12.sp)
          }
        }
      }
    }
  }
}

@Composable
internal fun ProfileScreen(state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  Page(state.userName, state.userEmail) {
    SoftCard {
      SectionTitle("Bảo mật thiết bị")
      SettingRow("Khóa ứng dụng", "Sinh trắc học + Android Keystore")
      SettingRow("Vai trò", roleLabel(state.authRole))
      SettingRow("Quyền bác sĩ", if (state.authRole != "DOCTOR") "Không áp dụng" else if (state.doctorApproved) "Đã được admin duyệt" else "Chờ admin duyệt")
      SettingRow("Kho hồ sơ", "Mã hóa AES-GCM trong cơ sở dữ liệu máy chủ")
    }
    SoftCard {
      SectionTitle("Phiên chia sẻ")
      SettingRow("Trạng thái", shareStatusLabel(state.share?.status))
      SecondaryAction(
        "Thu hồi phiên trên máy chủ",
        color = red,
        enabled = state.share?.status == ShareStatus.ACTIVE || state.share?.status == ShareStatus.WAITING_FOR_PATIENT || state.share?.status == ShareStatus.QR_READY
      ) {
        val shareId = state.share?.id
        onStepUp("Xác nhận thu hồi quyền truy cập") { state.revokeShare(shareId) }
      }
    }
    SoftCard(color = softAmber) {
      Text("Tài khoản máy chủ", color = ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
      Text("Phiên đăng nhập và vai trò được xác thực ở Spring Boot. Dữ liệu nhạy cảm được mã hóa trước khi ghi vào cơ sở dữ liệu.", color = mutedInk, fontSize = 13.sp)
    }
  }
}
