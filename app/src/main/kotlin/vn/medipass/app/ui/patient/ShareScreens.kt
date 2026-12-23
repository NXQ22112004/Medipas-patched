package vn.medipass.app.ui.patient

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import vn.medipass.app.BuildConfig
import vn.medipass.app.data.*
import vn.medipass.app.ui.components.*
import vn.medipass.app.ui.theme.*

@Composable
internal fun AccessRequestCard(state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  val requestId = state.share?.id
  SoftCard(color = softAmber) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      IconDisc(MediIcons.Stethoscope, labColor, ink)
      Column {
        Text("Yêu cầu chia sẻ hồ sơ", color = ink, style = MaterialTheme.typography.titleLarge)
        Text(state.requestDoctor, color = mutedInk, fontSize = 13.sp)
      }
    }
    Text("Bác sĩ muốn xem các mục bạn đã chọn. Chỉ tiếp tục nếu bạn nhận ra người yêu cầu.", color = ink, fontSize = 14.sp)
    state.share?.scopes?.forEach { scope -> ScopePill(scope) }
    DecisionRow(
      reject = "Từ chối", accept = "Đồng ý", enabled = state.busy == null,
      onReject = { state.declineAccess() },
      onAccept = { onStepUp("Xác nhận chia sẻ") { state.approveAccess(requestId) } }
    )
  }
}

@Composable
internal fun PendingNoteCard(note: String, state: DemoAppState) {
  SoftCard(color = softAmber) {
    Text("GHI CHÚ CHỜ BẠN DUYỆT", color = amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    Text(note, color = ink, fontSize = 15.sp)
    Text(state.pendingNoteDoctor.ifBlank { "Bác sĩ" } + " · Chỉ lưu sau khi bạn đồng ý", color = mutedInk, fontSize = 13.sp)
    DecisionRow("Từ chối", "Duyệt", state.busy == null, { state.approveNote(false) }, { state.approveNote(true) })
  }
}

@Composable
internal fun ShareSetupScreen(
  canCreateShare: Boolean = true,
  blockedMessage: String? = null,
  header: @Composable ColumnScope.() -> Unit = {},
  onCreate: (List<String>, Int, Boolean) -> Unit
) {
  // Saved across rotation, so a changed selection is not silently reset before the QR is made.
  val selected = rememberSaveable(
    saver = androidx.compose.runtime.saveable.listSaver(save = { it.toList() }, restore = { it.toMutableStateList() })
  ) { mutableStateListOf("Dị ứng", "Thuốc đang dùng", "Xét nghiệm 3 tháng gần nhất") }
  var duration by rememberSaveable { mutableStateOf(30) }
  var allowNotes by rememberSaveable { mutableStateOf(false) }

  Page("Bạn muốn chia sẻ gì?", "Bác sĩ chỉ nhận được đúng những mục bạn chọn.") {
    header()
    SoftCard {
      SectionTitle("Chọn nội dung hồ sơ")
      recordTypes.forEach { type ->
        val label = type.scope
        val on = label in selected
        Row(
          modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (on) type.tint else Color.White).clickable {
            if (label in selected) selected.remove(label) else selected.add(label)
          }.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          IconDisc(type.icon, type.color, type.onColor, 40.dp)
          Text(label, Modifier.weight(1f), color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
          Checkbox(checked = on, onCheckedChange = { checked ->
            if (checked && label !in selected) selected.add(label)
            if (!checked) selected.remove(label)
          })
        }
      }
    }
    SoftCard {
      SectionTitle("Thời hạn truy cập")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(15, 30, 120, 1440).forEach { mins ->
          val label = when (mins) { 120 -> "2 giờ"; 1440 -> "1 ngày"; else -> mins.toString() + " phút" }
          FilterChip(
            selected = duration == mins,
            onClick = { duration = mins },
            label = { Text(label, fontSize = 13.sp) }
          )
        }
      }
      Text("Mã QR chưa được quét sẽ tự hết hạn sau 5 phút.", color = mutedInk, fontSize = 13.sp)
    }
    SoftCard {
      SectionTitle("Quyền của bác sĩ")
      // The whole row toggles, not only the small box, like the content choices above.
      Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { allowNotes = !allowNotes },
        verticalAlignment = Alignment.CenterVertically
      ) {
        Checkbox(checked = allowNotes, onCheckedChange = { allowNotes = it })
        Column {
          Text("Cho phép gửi ghi chú / đơn thuốc", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
          Text("Mọi nội dung mới vẫn cần bạn duyệt.", color = mutedInk, fontSize = 13.sp)
        }
      }
    }
    SoftCard(color = softBrand) {
      Text("Bảo vệ quyền riêng tư", color = brand, style = MaterialTheme.typography.titleMedium)
      Text("Tạo QR yêu cầu xác thực sinh trắc học. Bạn có thể thu hồi quyền xem ngay lập tức.", color = ink, fontSize = 14.sp)
    }
    if (blockedMessage != null) {
      SoftCard(color = softAmber) { Text(blockedMessage, color = amber, fontSize = 14.sp) }
    }
    PrimaryAction("Tiếp tục xác thực", icon = MediIcons.Lock, enabled = selected.isNotEmpty() && canCreateShare) {
      onCreate(selected.toList(), duration, allowNotes)
    }
  }
}

@Composable
internal fun ShareQrScreen(session: ShareSession, clock: Long, state: DemoAppState, onDestination: (String) -> Unit) {
  val qrBitmap = remember(session.token) {
    val matrix = QRCodeWriter().encode(
      "medipass:" + session.token.orEmpty(),
      BarcodeFormat.QR_CODE,
      640,
      640,
      mapOf(EncodeHintType.MARGIN to 1)
    )
    Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply {
      for (x in 0 until 640) for (y in 0 until 640) {
        setPixel(x, y, if (matrix[x, y]) Color.Black.toArgb() else Color.White.toArgb())
      }
    }
  }
  Page(
    "Sẵn sàng chia sẻ",
    "Đưa mã này cho bác sĩ. Bạn vẫn cần xác nhận trên điện thoại.",
    overlap = {
      // Black on plain white with nothing drawn over it, so every camera can read the code.
      Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White, contentColor = ink),
        border = BorderStroke(2.dp, LocalRolePalette.current.accent)
      ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = "Mã QR chia sẻ MediPass", modifier = Modifier.size(248.dp))
          Text("Mã chỉ dùng một lần", style = MaterialTheme.typography.titleLarge)
          Text("Sau khi quét, tên bác sĩ sẽ hiện tại đây để bạn xác nhận.", color = mutedInk, fontSize = 14.sp, textAlign = TextAlign.Center)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill("Chưa được quét", color = amber, background = softAmber)
            Pill("Hết hạn sau " + timeLeft(session.qrExpiresAt), color = red, background = softRed, icon = MediIcons.Clock)
          }
        }
      }
    }
  ) {
    SoftCard {
      SectionTitle("Nội dung được chọn")
      session.scopes.forEach { ScopePill(it) }
      Text("Thời hạn sau khi bạn chấp thuận: " + durationLabel(session.durationMinutes), color = ink, fontSize = 14.sp)
      Text(if (session.allowNotes) "Bác sĩ có thể gửi ghi chú để bạn duyệt." else "Chỉ xem, không thêm ghi chú.", color = mutedInk, fontSize = 13.sp)
    }
    if (BuildConfig.DEBUG) {
      // Debug builds only: lets a demo run on an emulator or a single phone, where the camera cannot scan (BS-02).
      val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
      SecondaryAction("Sao chép mã (bản debug)") {
        clipboard.setText(androidx.compose.ui.text.AnnotatedString(session.token.orEmpty()))
        state.notify("Đã sao chép mã · bác sĩ dán vào ô “Nhập mã thủ công”")
      }
    }
    OtherActiveSharesCard(state, clock)
    SecondaryAction("Hủy mã QR", color = red, enabled = state.busy == null) { state.cancelQr(); onDestination("Chia sẻ") }
  }
}

@Composable
internal fun PendingApprovalScreen(session: ShareSession, state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  Page("Kiểm tra người yêu cầu", "Hồ sơ chưa được mở. Chọn từ chối nếu bạn không nhận ra bác sĩ.") {
    AccessRequestCard(state, onStepUp)
    SoftCard {
      Text("Mỗi mã QR chỉ dùng một lần. Quyền xem sẽ bắt đầu sau khi bạn xác nhận và tự hết hạn.", color = mutedInk, fontSize = 14.sp)
      Text("Thời hạn sau xác nhận: " + durationLabel(session.durationMinutes), color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
  }
}

@Composable
internal fun ActiveShareScreen(session: ShareSession, state: DemoAppState, clock: Long) {
  Page("Quyền truy cập đang mở", "Bạn có thể kết thúc phiên bất cứ lúc nào.") {
    SoftCard(color = softBrand) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
          Text(session.doctorName.ifBlank { state.requestDoctor.ifBlank { "Bác sĩ" } }, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
          Text("Phiên có hiệu lực đến khi hết giờ hoặc bị thu hồi.", color = mutedInk, fontSize = 13.sp)
        }
        Pill("Còn " + timeLeft(session.expiresAt), color = Color.White, background = brand, icon = MediIcons.Clock)
      }
    }
    SoftCard {
      SectionTitle("Bác sĩ được xem")
      session.scopes.forEach { ScopePill(it) }
      Text(if (session.allowNotes) "Có thể gửi ghi chú, cần bạn duyệt." else "Quyền chỉ xem.", color = mutedInk, fontSize = 14.sp)
    }
    OtherActiveSharesCard(state, clock)
    SoftCard(color = softRed) {
      Text("Bạn vẫn toàn quyền kiểm soát", color = ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
      Text("Thu hồi sẽ khóa các yêu cầu tiếp theo ngay lập tức.", color = mutedInk, fontSize = 14.sp)
      PrimaryAction("Thu hồi quyền truy cập", container = red, enabled = state.busy == null) { state.revokeShare() }
    }
  }
}

/**
 * Patient: every doctor who can still read the records. Creating a new QR no longer cuts off a doctor who is
 * already reading (BS-04), so each open session must stay visible here with its own "Thu hồi" button.
 */
@Composable
internal fun OtherActiveSharesCard(state: DemoAppState, clock: Long) {
  val open = state.patientActiveShares.filter { (it.expiresAt ?: 0L) > clock }
  if (open.isEmpty()) return
  SoftCard(color = softRed) {
    SectionTitle("Bác sĩ khác đang xem hồ sơ của bạn")
    open.forEach { session ->
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text(session.doctorName.ifBlank { "Bác sĩ" }, color = ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
          Text(session.scopes.size.toString() + " mục · còn " + timeLeft(session.expiresAt), color = mutedInk, fontSize = 13.sp)
        }
        TextButton(onClick = { state.revokeShareById(session.id) }) { Text("Thu hồi", color = red) }
      }
    }
  }
}

@Composable
internal fun ShareClosedScreen(session: ShareSession, header: @Composable ColumnScope.() -> Unit = {}, onNewSession: () -> Unit) {
  val title = when (session.status) {
    ShareStatus.REVOKED -> when (session.closeReason) {
      "DOCTOR_DISABLED" -> "Phiên bị đóng vì tài khoản bác sĩ đã bị khóa"
      "DECLINED" -> "Bạn đã từ chối yêu cầu"
      else -> "Bạn đã đóng phiên"
    }
    ShareStatus.EXPIRED -> "Phiên đã hết hạn"
    else -> "Mã QR đã hết hạn"
  }
  Page(title, "Bác sĩ không thể tiếp tục truy cập qua mã này.") {
    header()
    SoftCard(color = softBrand) {
      IconDisc(MediIcons.Check, brand, Color.White)
      Text("Quyền xem đã được gỡ khỏi phiên chia sẻ.", color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
    PrimaryAction("Tạo phiên chia sẻ mới", onClick = onNewSession)
  }
}
