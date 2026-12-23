package vn.medipass.app.ui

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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import vn.medipass.app.BuildConfig
import vn.medipass.app.data.*
import vn.medipass.app.security.DeviceIntegrityState
import vn.medipass.app.ui.components.*
import vn.medipass.app.ui.theme.*

@Composable
internal fun AppLockScreen(onSignOut: () -> Unit = {}, onUnlock: () -> Unit) {
  Box(
    Modifier.fillMaxSize().background(PatientPalette.deep).padding(24.dp),
    contentAlignment = Alignment.Center
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
      FolderMark()
      Text("MediPass", color = Color.White, style = MaterialTheme.typography.headlineLarge)
      Text("Ứng dụng đã khóa để bảo vệ hồ sơ.", color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
      Text("Xác thực bằng sinh trắc học hoặc mã khóa thiết bị để tiếp tục.", color = PatientPalette.onDeepMuted, fontSize = 15.sp, textAlign = TextAlign.Center)
      PrimaryAction("Mở khóa", icon = MediIcons.Lock, onDark = true, onClick = onUnlock)
      // Way out for a phone without screen lock or fingerprint: the password is asked again instead (CH-02).
      TextButton(onClick = onSignOut) { Text("Đăng nhập lại bằng mật khẩu", color = Color.White) }
    }
  }
}

@Composable
internal fun ReconnectScreen(state: DemoAppState, modifier: Modifier = Modifier) {
  Box(modifier.background(PatientPalette.deep).padding(24.dp), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
      FolderMark()
      Text("MediPass", color = Color.White, style = MaterialTheme.typography.headlineLarge)
      Text("Không kết nối được máy chủ", color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
      Text(
        "Bạn vẫn đang đăng nhập. MediPass sẽ tự vào lại khi có mạng, không cần gõ lại mật khẩu.",
        color = PatientPalette.onDeepMuted, fontSize = 15.sp, textAlign = TextAlign.Center
      )
      PrimaryAction(if (state.loading) "Đang kết nối…" else "Thử lại ngay", onDark = true, enabled = !state.loading) { state.retryConnection() }
      TextButton(onClick = { state.forgetSavedLogin() }) { Text("Đăng nhập tài khoản khác", color = Color.White) }
    }
  }
}

@Composable
internal fun DeviceIntegrityBanner(state: DeviceIntegrityState) {
  val reasons = buildList {
    if (state.rooted) add("phát hiện quyền root")
    if (state.emulator) add("phát hiện môi trường giả lập")
  }.joinToString(" và ")
  Row(
    Modifier.fillMaxWidth().background(softAmber).padding(horizontal = 20.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Icon(MediIcons.Alert, null, Modifier.size(20.dp), tint = amber)
    Text(
      "MediPass đã ${reasons}. Bản release sẽ khóa tạo phiên chia sẻ trên thiết bị này." +
        if (BuildConfig.DEBUG) " Bản debug vẫn cho phép thử nghiệm." else "",
      color = ink, style = MaterialTheme.typography.bodySmall
    )
  }
}

@Composable
internal fun LoginScreen(state: DemoAppState, modifier: Modifier = Modifier) {
  var email by rememberSaveable { mutableStateOf("") }
  var password by rememberSaveable { mutableStateOf("") }
  var registering by rememberSaveable { mutableStateOf(false) }
  var displayName by rememberSaveable { mutableStateOf("") }
  var otp by rememberSaveable { mutableStateOf("") }
  var role by rememberSaveable { mutableStateOf("PATIENT") }
  var organization by rememberSaveable { mutableStateOf("") }
  var otpRequested by rememberSaveable { mutableStateOf(false) }
  var otpSending by remember { mutableStateOf(false) }
  var otpCooldownUntil by rememberSaveable { mutableStateOf(0L) }
  var now by remember { mutableStateOf(System.currentTimeMillis()) }
  LaunchedEffect(otpCooldownUntil) {
    now = System.currentTimeMillis()
    while (now < otpCooldownUntil) {
      delay(1_000)
      now = System.currentTimeMillis()
    }
  }
  Column(modifier.background(Color.White).verticalScroll(rememberScrollState())) {
    Column(Modifier.fillMaxWidth().background(PatientPalette.deep).padding(start = 24.dp, end = 24.dp, top = 28.dp)) {
      Text("MediPass", color = Color.White, style = MaterialTheme.typography.headlineLarge, fontSize = 44.sp, lineHeight = 52.sp)
      Text("Sổ sức khỏe cá nhân, bạn giữ chìa khóa.", color = PatientPalette.onDeepMuted)
      Spacer(Modifier.height(24.dp))
      FolderTabs()
    }
    Column(
      Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 22.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      Text("Đăng nhập bằng tài khoản được cấp. Máy chủ xác định vai trò và quyền truy cập.", color = mutedInk, fontSize = 15.sp, textAlign = TextAlign.Center)
      OutlinedTextField(value = email, onValueChange = { email = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true)
      OutlinedTextField(value = password, onValueChange = { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Mật khẩu") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
      PrimaryAction("Đăng nhập", enabled = email.isNotBlank() && password.isNotBlank() && !state.loading) {
        state.signIn(email, password)
      }
      TextButton(onClick = { registering = true }) { Text("Tạo tài khoản mới") }
      if (state.loading) Text("Đang xác thực với máy chủ…", color = mutedInk, fontSize = 14.sp)
      SoftCard(color = softBrand) {
        Text("Vai trò được lấy từ tài khoản Spring Boot.", color = ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Text("Nếu API chưa chạy, hãy khởi động backend local rồi thử lại.", color = mutedInk, fontSize = 13.sp)
      }
    }
  }
  if (registering) {
    AlertDialog(
      onDismissRequest = { registering = false },
      title = { Text("Đăng ký MediPass") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text("Họ và tên") }, singleLine = true)
          OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true)
          OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Mật khẩu (ít nhất 10 ký tự)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = role == "PATIENT", onClick = { role = "PATIENT" }, label = { Text("Bệnh nhân") })
            FilterChip(selected = role == "DOCTOR", onClick = { role = "DOCTOR" }, label = { Text("Bác sĩ") })
          }
          if (role == "DOCTOR") OutlinedTextField(value = organization, onValueChange = { organization = it }, label = { Text("Cơ sở công tác") }, singleLine = true)
          // OTP field is always visible (OTP-01): users must not depend on a slow mail server before they can see where the code goes.
          OutlinedTextField(value = otp, onValueChange = { otp = it.filter(Char::isDigit).take(6) }, label = { Text("Mã OTP email (6 số)") }, singleLine = true)
          val secondsLeft = ((otpCooldownUntil - now) / 1000).coerceAtLeast(0)
          TextButton(
            onClick = {
              otpSending = true
              otpRequested = true
              state.sendRegistrationOtp(email) { result ->
                otpSending = false
                if (result != OtpSendResult.FAILED) otpCooldownUntil = System.currentTimeMillis() + 60_000L
              }
            },
            enabled = email.contains("@") && !otpSending && secondsLeft == 0L
          ) {
            Text(
              when {
                otpSending -> "Đang gửi mã OTP…"
                secondsLeft > 0 -> "Gửi lại mã sau ${secondsLeft}s"
                otpRequested -> "Gửi lại mã OTP"
                else -> "Gửi mã OTP"
              }
            )
          }
          // The snackbar is behind this dialog, so the answer of the server is shown here as well (BN2-15).
          state.toast?.let { Text(it, color = amber, fontSize = 14.sp) }
          if (otpRequested) Text("Mã được gửi tới email trên, thường trong vài giây; nếu chưa thấy hãy xem cả mục Spam/Quảng cáo. Mã dùng được 10 phút.", color = mutedInk, fontSize = 13.sp)
        }
      },
      confirmButton = {
        TextButton(onClick = {
          state.registerAccount(email, otp, displayName, password, role, organization) { ok ->
            if (ok) {
              registering = false; otp = ""; otpRequested = false; otpCooldownUntil = 0L
            }
          }
        }, enabled = state.busy == null && otp.length == 6 && displayName.isNotBlank() && password.length >= 10) { Text("Đăng ký") }
      },
      dismissButton = { TextButton(onClick = { registering = false }) { Text("Hủy") } }
    )
  }
}

/** The five record folders seen from the front, as the picture on the sign-in screen. */
@Composable
private fun FolderTabs() {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    recordTypes.forEachIndexed { index, type ->
      Box(
        Modifier.weight(1f).height((76 + index * 18).dp).clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(type.color).padding(top = 18.dp),
        contentAlignment = Alignment.TopCenter
      ) { Icon(type.icon, null, Modifier.size(30.dp), tint = type.onColor) }
    }
  }
}

/** A small stack of folders used as the logo on the locked and offline screens. */
@Composable
private fun FolderMark() {
  Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) {
    recordTypes.forEach { type -> IconDisc(type.icon, type.color, type.onColor, 56.dp) }
  }
}
