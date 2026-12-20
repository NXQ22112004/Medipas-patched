package vn.medipass.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import vn.medipass.app.BuildConfig
import vn.medipass.app.security.DeviceIntegrityState
import vn.medipass.app.security.LifecycleLockPolicy
import androidx.compose.ui.graphics.toArgb
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import vn.medipass.app.data.DemoAppState
import vn.medipass.app.data.ShareSession
import vn.medipass.app.data.ShareStatus
import vn.medipass.app.data.timeLeft
import vn.medipass.app.ui.theme.MediPassTheme

private enum class UserRole(val apiRole: String, val title: String, val person: String) {
  PATIENT("PATIENT", "Bệnh nhân", "Minh Nguyễn"),
  DOCTOR("DOCTOR", "Bác sĩ", "BS. Trần Văn B"),
  ADMIN("ADMIN", "Admin", "Quản trị hệ thống")
}

private data class NavItem(val title: String, val glyph: String)

private val patientNav = listOf(
  NavItem("Tổng quan", "⌂"),
  NavItem("Hồ sơ", "▤"),
  NavItem("Chia sẻ", "⌗"),
  NavItem("Nhật ký", "◷"),
  NavItem("Cá nhân", "●")
)
private val doctorNav = listOf(
  NavItem("Tổng quan", "⌂"),
  NavItem("Quét QR", "⌗"),
  NavItem("Đang xem", "▤"),
  NavItem("Ghi chú", "✎")
)
private val adminNav = listOf(
  NavItem("Tổng quan", "⌂"),
  NavItem("Bác sĩ", "✚"),
  NavItem("Cảnh báo", "!"),
  NavItem("Toàn vẹn", "◈")
)

private val ink = Color(0xFF183A37)
private val mutedInk = Color(0xFF71817E)
private val canvas = Color(0xFFF4F8F7)
private val teal = Color(0xFF087F73)
private val softTeal = Color(0xFFE2F2EF)
private val amber = Color(0xFFB96B22)
private val softAmber = Color(0xFFFFF1DE)
private val red = Color(0xFFB33E42)
private val softRed = Color(0xFFFFE9E8)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediPassApp(
  onStepUp: (String, () -> Unit) -> Unit,
  onUnlock: (String, () -> Unit) -> Unit = onStepUp,
  deviceIntegrity: DeviceIntegrityState = DeviceIntegrityState(checked = true)
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val state = remember(context) { DemoAppState(context, coroutineScope) }
  val role = UserRole.entries.firstOrNull { it.apiRole == state.authRole } ?: UserRole.PATIENT
  var destination by rememberSaveable { mutableStateOf("Tổng quan") }
  var roleMenu by remember { mutableStateOf(false) }
  var appLocked by rememberSaveable { mutableStateOf(false) }
  var backgroundedAt by rememberSaveable { mutableLongStateOf(0L) }
  val snackbar = remember { SnackbarHostState() }
  var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }

  DisposableEffect(lifecycle, state.authenticated) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_STOP -> if (state.authenticated) backgroundedAt = System.currentTimeMillis()
        Lifecycle.Event.ON_START -> {
          val resumedAt = System.currentTimeMillis()
          if (state.authenticated && LifecycleLockPolicy.shouldLock(backgroundedAt, resumedAt)) {
            appLocked = true
            backgroundedAt = 0L
          }
        }
        else -> Unit
      }
    }
    lifecycle.addObserver(observer)
    onDispose { lifecycle.removeObserver(observer) }
  }
  LaunchedEffect(state.authenticated) {
    if (!state.authenticated) {
      appLocked = false
      backgroundedAt = 0L
    }
  }
  LaunchedEffect(appLocked) {
    if (appLocked) onUnlock("Mở khóa MediPass") { appLocked = false }
  }

  LaunchedEffect(Unit) {
    while (true) {
      delay(1_000)
      clock = System.currentTimeMillis()
      state.tick(clock)
    }
  }
  LaunchedEffect(state.toast) {
    state.toast?.let {
      snackbar.showSnackbar(it)
      state.resolveToast()
    }
  }

  val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
    result.contents?.let { code ->
      state.requestAccess(code.removePrefix("medipass:"))
    }
  }

  val navItems = when (role) {
    UserRole.PATIENT -> patientNav
    UserRole.DOCTOR -> doctorNav
    UserRole.ADMIN -> adminNav
  }

  Scaffold(
    containerColor = canvas,
    snackbarHost = { SnackbarHost(hostState = snackbar) },
    bottomBar = {
      if (state.authenticated && !appLocked) {
        NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
          navItems.forEach { item ->
            NavigationBarItem(
              selected = destination == item.title,
              onClick = { destination = item.title },
              icon = { Text(item.glyph, fontSize = 19.sp, fontWeight = FontWeight.SemiBold) },
              label = { Text(item.title, fontSize = 10.sp, maxLines = 1) }
            )
          }
        }
      }
    }
  ) { inner ->
    if (appLocked) {
      AppLockScreen {
        onUnlock("Mở khóa MediPass") { appLocked = false }
      }
    } else if (!state.authenticated) {
      LoginScreen(state, Modifier.fillMaxSize().padding(inner))
    } else {
      Column(
        modifier = Modifier.fillMaxSize().padding(inner)
      ) {
      Row(
        modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(teal),
            contentAlignment = Alignment.Center
          ) { Text("M", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp) }
          Spacer(Modifier.width(10.dp))
          Column {
            Text("MediPass", color = ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text("SỔ SỨC KHỎE CÁ NHÂN", color = mutedInk, fontSize = 8.sp, letterSpacing = 1.1.sp)
          }
        }
        Box {
          Surface(
            shape = RoundedCornerShape(24.dp),
            color = softTeal,
            modifier = Modifier.clickable { roleMenu = true }
          ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              Text(role.title, color = teal, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
              Spacer(Modifier.width(6.dp))
              Text("⌄", color = teal, fontSize = 14.sp)
            }
          }
          DropdownMenu(expanded = roleMenu, onDismissRequest = { roleMenu = false }) {
            DropdownMenuItem(
              text = { Text("Đăng xuất") },
              onClick = {
                state.signOut()
                destination = "Tổng quan"
                roleMenu = false
              }
            )
          }
        }
      }

      Text(
        if (state.authenticated) "API ĐÃ KẾT NỐI · ${state.userEmail}" else "CHƯA KẾT NỐI API · KHỞI ĐỘNG SPRING BOOT",
        modifier = Modifier.fillMaxWidth().background(Color(0xFFEAF2F0)).padding(vertical = 5.dp),
        color = mutedInk,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        letterSpacing = 1.sp
      )
      if (deviceIntegrity.checked && deviceIntegrity.compromised) {
        DeviceIntegrityBanner(deviceIntegrity)
      }
      val shareBlockMessage = when {
        !BuildConfig.DEBUG && !deviceIntegrity.checked -> "Đang kiểm tra tính toàn vẹn thiết bị. Tạm thời chưa thể tạo mã chia sẻ."
        !BuildConfig.DEBUG && deviceIntegrity.rooted -> "Thiết bị đã root. MediPass khóa việc tạo phiên chia sẻ trên bản release."
        !BuildConfig.DEBUG && deviceIntegrity.emulator -> "Môi trường giả lập không được phép tạo phiên chia sẻ trên bản release."
        else -> null
      }

      when (role) {
        UserRole.PATIENT -> PatientContent(
          destination, state, clock, shareBlockMessage,
          onDestination = { destination = it },
          onStepUp = onStepUp
        )
        UserRole.DOCTOR -> DoctorContent(
          destination, state, clock,
          onScan = {
            val options = ScanOptions()
              .setPrompt("Quét mã chia sẻ MediPass")
              .setBeepEnabled(false)
              .setOrientationLocked(false)
              .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            scanLauncher.launch(options)
          },
          onDestination = { destination = it }
        )
        UserRole.ADMIN -> AdminContent(destination, state, onStepUp)
      }
      }
    }
  }
}

@Composable
private fun AppLockScreen(onUnlock: () -> Unit) {
  Box(
    Modifier.fillMaxSize().background(canvas).padding(24.dp),
    contentAlignment = Alignment.Center
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
      Text("MediPass", color = teal, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp)
      Text("Ứng dụng đã khóa sau khi rời nền.", color = ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center)
      Text("Xác thực bằng sinh trắc học hoặc mã khóa thiết bị để tiếp tục.", color = mutedInk, fontSize = 13.sp, textAlign = TextAlign.Center)
      PrimaryAction("Mở khóa", onClick = onUnlock)
    }
  }
}

@Composable
private fun DeviceIntegrityBanner(state: DeviceIntegrityState) {
  val reasons = buildList {
    if (state.rooted) add("phát hiện quyền root")
    if (state.emulator) add("phát hiện môi trường giả lập")
  }.joinToString(" và ")
  SoftCard(color = softAmber) {
    Text("KIỂM TRA TOÀN VẸN THIẾT BỊ", color = amber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    Text("MediPass đã ${reasons}. Bản release sẽ khóa tạo phiên chia sẻ trên thiết bị này.", color = ink, fontSize = 12.sp)
    if (BuildConfig.DEBUG) {
      Text("Bản debug vẫn cho phép thử nghiệm trên thiết bị này.", color = mutedInk, fontSize = 11.sp)
    }
  }
}

@Composable
private fun LoginScreen(state: DemoAppState, modifier: Modifier = Modifier) {
  var email by rememberSaveable { mutableStateOf("") }
  var password by rememberSaveable { mutableStateOf("") }
  var registering by rememberSaveable { mutableStateOf(false) }
  var displayName by rememberSaveable { mutableStateOf("") }
  var otp by rememberSaveable { mutableStateOf("") }
  var role by rememberSaveable { mutableStateOf("PATIENT") }
  var organization by rememberSaveable { mutableStateOf("") }
  var otpRequested by rememberSaveable { mutableStateOf(false) }
  Column(
    modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally
  ) {
    Spacer(Modifier.height(36.dp))
    Box(Modifier.size(68.dp).clip(RoundedCornerShape(22.dp)).background(teal), contentAlignment = Alignment.Center) {
      Text("M", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 34.sp)
    }
    Text("MediPass", color = ink, fontWeight = FontWeight.Bold, fontSize = 28.sp)
    Text("Đăng nhập bằng tài khoản được cấp. Máy chủ xác định vai trò và quyền truy cập.", color = mutedInk, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
    OutlinedTextField(value = email, onValueChange = { email = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true)
    OutlinedTextField(value = password, onValueChange = { password = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Mật khẩu") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
    PrimaryAction("Đăng nhập", enabled = email.isNotBlank() && password.isNotBlank() && !state.loading) {
      state.signIn(email, password)
    }
    TextButton(onClick = { registering = true }) { Text("Tạo tài khoản mới") }
    if (state.loading) Text("Đang xác thực với máy chủ…", color = mutedInk, fontSize = 12.sp)
    SoftCard(color = softTeal) {
      Text("Vai trò được lấy từ tài khoản Spring Boot.", color = ink, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
      Text("Nếu API chưa chạy, hãy khởi động backend local rồi thử lại.", color = mutedInk, fontSize = 11.sp)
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
          if (otpRequested) OutlinedTextField(value = otp, onValueChange = { otp = it.filter(Char::isDigit).take(6) }, label = { Text("Mã OTP email") }, singleLine = true)
          TextButton(onClick = { state.sendRegistrationOtp(email) { ok -> if (ok) otpRequested = true } }, enabled = email.contains("@")) { Text(if (otpRequested) "Gửi lại mã OTP" else "Gửi mã OTP") }
        }
      },
      confirmButton = {
        TextButton(onClick = {
          state.registerAccount(email, otp, displayName, password, role, organization) { ok -> if (ok) registering = false }
        }, enabled = otp.length == 6 && displayName.isNotBlank() && password.length >= 10) { Text("Đăng ký") }
      },
      dismissButton = { TextButton(onClick = { registering = false }) { Text("Hủy") } }
    )
  }
}

@Composable
private fun PatientContent(
  destination: String,
  state: DemoAppState,
  clock: Long,
  shareBlockMessage: String?,
  onDestination: (String) -> Unit,
  onStepUp: (String, () -> Unit) -> Unit
) {
  when (destination) {
    "Hồ sơ" -> RecordsScreen(state)
    "Chia sẻ" -> {
      val current = state.share
      when (current?.status) {
        ShareStatus.QR_READY -> ShareQrScreen(current, clock, state, onDestination)
        ShareStatus.WAITING_FOR_PATIENT -> PendingApprovalScreen(current, state, onStepUp)
        ShareStatus.ACTIVE -> ActiveShareScreen(current, state, clock)
        ShareStatus.REVOKED, ShareStatus.EXPIRED, ShareStatus.QR_EXPIRED -> ShareClosedScreen(current) {
          state.startNewShare()
          onDestination("Chia sẻ")
        }
        null -> ShareSetupScreen(
          canCreateShare = shareBlockMessage == null,
          blockedMessage = shareBlockMessage
        ) { scopes, minutes, allowNotes ->
          if (shareBlockMessage == null) {
            onStepUp("Xác nhận tạo mã QR") { state.createShare(scopes, minutes, allowNotes) }
          } else {
            state.notify(shareBlockMessage)
          }
        }
      }
    }
    "Nhật ký" -> AuditScreen(state)
    "Cá nhân" -> ProfileScreen(state, onStepUp)
    else -> PatientHome(state, onDestination, onStepUp)
  }
}

@Composable
private fun DoctorContent(
  destination: String,
  state: DemoAppState,
  clock: Long,
  onScan: () -> Unit,
  onDestination: (String) -> Unit
) {
  when (destination) {
    "Quét QR" -> DoctorScanScreen(state, onScan)
    "Đang xem" -> DoctorRecordScreen(state, clock)
    "Ghi chú" -> DoctorNotesScreen(state)
    else -> DoctorHome(state, onDestination, onScan)
  }
}

@Composable
private fun AdminContent(
  destination: String,
  state: DemoAppState,
  onStepUp: (String, () -> Unit) -> Unit
) {
  when (destination) {
    "Bác sĩ" -> DoctorReviewScreen(state, onStepUp)
    "Cảnh báo" -> SecurityAlertsScreen(state)
    "Toàn vẹn" -> IntegrityScreen(state)
    else -> AdminHome(state, onStepUp)
  }
}

@Composable
private fun Page(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    content = content
  )
}

@Composable
private fun PageTitle(eyebrow: String, title: String, subtitle: String? = null) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(eyebrow.uppercase(), color = teal, fontSize = 10.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.Bold)
    Text(title, color = ink, fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
    subtitle?.let { Text(it, color = mutedInk, fontSize = 13.sp, lineHeight = 19.sp) }
  }
}

@Composable
private fun SectionTitle(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
    Text(title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    if (action != null && onAction != null) {
      TextButton(onClick = onAction, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Text(action, color = teal, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

@Composable
private fun SoftCard(
  modifier: Modifier = Modifier,
  color: Color = Color.White,
  content: @Composable ColumnScope.() -> Unit
) {
  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(containerColor = color),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
  ) {
    Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
  }
}

@Composable
private fun PrimaryAction(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
  Button(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.fillMaxWidth().height(52.dp),
    shape = RoundedCornerShape(16.dp),
    colors = ButtonDefaults.buttonColors(containerColor = teal, disabledContainerColor = Color(0xFFB6C8C4))
  ) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
  }
}

@Composable
private fun SecondaryAction(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
  OutlinedButton(
    onClick = onClick,
    modifier = modifier.fillMaxWidth().height(48.dp),
    shape = RoundedCornerShape(15.dp)
  ) {
    Text(text, color = teal, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
  }
}

@Composable
private fun Pill(text: String, color: Color = teal, background: Color = softTeal) {
  Surface(shape = RoundedCornerShape(50), color = background) {
    Text(text, color = color, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 10.sp, fontWeight = FontWeight.Bold)
  }
}

@Composable
private fun PatientHome(
  state: DemoAppState,
  onDestination: (String) -> Unit,
  onStepUp: (String, () -> Unit) -> Unit
) {
  Page {
    PageTitle("TỔNG QUAN", "Chào ${state.userName}", "Sổ sức khỏe và quyền chia sẻ của bạn.")
    SoftCard(color = ink) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("HỒ SƠ SỨC KHỎE", color = Color(0xFF9ED7CB), fontSize = 10.sp, letterSpacing = 1.1.sp, fontWeight = FontWeight.Bold)
          Text(state.userName, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
          Text(
            state.patientRecords.firstOrNull()?.let { "Cập nhật · " + java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.forLanguageTag("vi")).format(java.util.Date(it.recordedAt)) }
              ?: "Chưa có hồ sơ lưu",
            color = Color(0xFFC3D5D1),
            fontSize = 11.sp
          )
        }
        Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF305752)), contentAlignment = Alignment.Center) {
          Text(state.userName.split(" ").takeLast(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString(""), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("${state.patientRecords.size} HỒ SƠ", color = Color(0xFFB4F0DF), background = Color(0xFF2C5D55))
        Pill(if (state.share?.status == ShareStatus.ACTIVE) "ĐANG CHIA SẺ" else "KHÔNG CHIA SẺ", color = Color(0xFFD1E8E2), background = Color(0xFF2C5D55))
      }
      PrimaryAction("＋  Chia sẻ hồ sơ an toàn") { onDestination("Chia sẻ") }
    }

    if (state.accessRequest) AccessRequestCard(state, onStepUp)
    state.pendingNote?.let { PendingNoteCard(it, state) }

    SectionTitle("Tình trạng lưu trữ", "Xem hồ sơ") { onDestination("Hồ sơ") }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      MetricCard("Hồ sơ", state.patientRecords.size.toString(), "▤", Modifier.weight(1f))
      MetricCard("Phiên chia sẻ", state.share?.status?.name ?: "Không có", "⌗", Modifier.weight(1f))
      MetricCard("Nhật ký", state.auditEntries.size.toString(), "◷", Modifier.weight(1f))
    }

    SectionTitle("Hồ sơ gần đây", "Tất cả") { onDestination("Hồ sơ") }
    if (state.patientRecords.isEmpty()) {
      SoftCard { Text("Chưa có hồ sơ. Thêm mục đầu tiên trong trang Hồ sơ.", color = mutedInk, fontSize = 12.sp) }
    } else {
      state.patientRecords.take(2).forEach { record ->
        VisitCard(
          record.title,
          java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.forLanguageTag("vi")).format(java.util.Date(record.recordedAt)),
          record.scope
        )
      }
    }
    SectionTitle("Quyền riêng tư")
    SoftCard {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("◈", color = teal, fontSize = 22.sp)
        Column(Modifier.weight(1f)) {
          Text("Bạn đang kiểm soát dữ liệu", color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
          Text("Chọn mục, thời hạn và có thể thu hồi bất cứ lúc nào.", color = mutedInk, fontSize = 11.sp, lineHeight = 16.sp)
        }
      }
      SecondaryAction("Xem nhật ký truy cập") { onDestination("Nhật ký") }
    }
  }
}

@Composable
private fun MetricCard(label: String, value: String, icon: String, modifier: Modifier = Modifier) {
  SoftCard(modifier = modifier, color = Color.White) {
    Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(softTeal), contentAlignment = Alignment.Center) {
      Text(icon, color = teal, fontWeight = FontWeight.Bold)
    }
    Text(label, color = mutedInk, fontSize = 10.sp)
    Text(value, color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
  }
}

@Composable
private fun VisitCard(place: String, detail: String, badge: String) {
  SoftCard {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(softTeal), contentAlignment = Alignment.Center) {
        Text("✚", color = teal, fontSize = 17.sp)
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(place, color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(detail, color = mutedInk, fontSize = 11.sp)
        Pill(badge, color = teal, background = softTeal)
      }
      Text("›", color = mutedInk, fontSize = 24.sp)
    }
  }
}

@Composable
private fun AccessRequestCard(state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  SoftCard(color = softAmber) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
        Text("!", color = amber, fontWeight = FontWeight.Bold, fontSize = 17.sp)
      }
      Column {
        Text("Yêu cầu chia sẻ hồ sơ", color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(state.requestDoctor, color = mutedInk, fontSize = 11.sp)
      }
    }
    Text("Bác sĩ muốn xem các mục bạn đã chọn. Chỉ tiếp tục nếu bạn nhận ra người yêu cầu.", color = ink, fontSize = 12.sp, lineHeight = 18.sp)
    state.share?.scopes?.forEach { scope -> Pill(scope, color = amber, background = Color.White) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedButton(
        onClick = { state.declineAccess() },
        modifier = Modifier.weight(1f).height(48.dp),
        shape = RoundedCornerShape(14.dp)
      ) { Text("Từ chối", color = red) }
      Button(
        onClick = { onStepUp("Xác nhận chia sẻ") { state.approveAccess() } },
        modifier = Modifier.weight(1f).height(48.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = teal)
      ) { Text("Đồng ý", fontWeight = FontWeight.Bold) }
    }
  }
}

@Composable
private fun PendingNoteCard(note: String, state: DemoAppState) {
  SoftCard(color = softAmber) {
    Text("GHI CHÚ CHỜ BẠN DUYỆT", color = amber, fontSize = 10.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
    Text(note, color = ink, fontSize = 13.sp, lineHeight = 19.sp)
    Text(state.pendingNoteDoctor.ifBlank { "Bác sĩ" } + " · Chỉ lưu sau khi bạn đồng ý", color = mutedInk, fontSize = 11.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      OutlinedButton(onClick = { state.approveNote(false) }, modifier = Modifier.weight(1f)) { Text("Từ chối", color = red) }
      Button(onClick = { state.approveNote(true) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = teal)) { Text("Duyệt") }
    }
  }
}

@Composable
private fun ShareSetupScreen(
  canCreateShare: Boolean = true,
  blockedMessage: String? = null,
  onCreate: (List<String>, Int, Boolean) -> Unit
) {
  val options = listOf(
    "Dị ứng" to true,
    "Thuốc đang dùng" to true,
    "Bệnh nền" to false,
    "Xét nghiệm 3 tháng gần nhất" to true,
    "Lần khám gần đây" to false
  )
  val selected = remember { mutableStateListOf("Dị ứng", "Thuốc đang dùng", "Xét nghiệm 3 tháng gần nhất") }
  var duration by rememberSaveable { mutableStateOf(30) }
  var allowNotes by rememberSaveable { mutableStateOf(false) }

  Page {
    PageTitle("CHIA SẺ CÓ KIỂM SOÁT", "Bạn muốn chia sẻ gì?", "Bác sĩ chỉ nhận được đúng những mục bạn chọn.")
    SoftCard {
      SectionTitle("Chọn nội dung hồ sơ")
      options.forEach { (label, _) ->
        Row(
          modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
            if (label in selected) selected.remove(label) else selected.add(label)
          }.padding(vertical = 3.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Checkbox(checked = label in selected, onCheckedChange = { checked ->
            if (checked && label !in selected) selected.add(label)
            if (!checked) selected.remove(label)
          })
          Text(label, color = ink, fontSize = 13.sp)
        }
      }
    }
    SoftCard {
      SectionTitle("Thời hạn truy cập")
      Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        listOf(15, 30, 120, 1440).forEach { mins ->
          val label = when (mins) { 120 -> "2 giờ"; 1440 -> "1 ngày"; else -> mins.toString() + " phút" }
          FilterChip(
            selected = duration == mins,
            onClick = { duration = mins },
            label = { Text(label, fontSize = 11.sp) }
          )
        }
      }
      Text("Mã QR chưa được quét sẽ tự hết hạn sau 5 phút.", color = mutedInk, fontSize = 11.sp)
    }
    SoftCard {
      SectionTitle("Quyền của bác sĩ")
      Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = allowNotes, onCheckedChange = { allowNotes = it })
        Column {
          Text("Cho phép gửi ghi chú / đơn thuốc", color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
          Text("Mọi nội dung mới vẫn cần bạn duyệt.", color = mutedInk, fontSize = 11.sp)
        }
      }
    }
    SoftCard(color = softTeal) {
      Text("BẢO VỆ QUYỀN RIÊNG TƯ", color = teal, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
      Text("Tạo QR yêu cầu xác thực sinh trắc học. Bạn có thể thu hồi quyền xem ngay lập tức.", color = ink, fontSize = 12.sp, lineHeight = 18.sp)
    }
    if (blockedMessage != null) {
      SoftCard(color = softAmber) { Text(blockedMessage, color = amber, fontSize = 12.sp) }
    }
    PrimaryAction("Tiếp tục xác thực", enabled = selected.isNotEmpty() && canCreateShare) {
      onCreate(selected.toList(), duration, allowNotes)
    }
  }
}

@Composable
private fun ShareQrScreen(session: ShareSession, clock: Long, state: DemoAppState, onDestination: (String) -> Unit) {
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
  Page {
    PageTitle("MÃ CHIA SẺ", "Sẵn sàng chia sẻ", "Đưa mã này cho bác sĩ. Bạn vẫn cần xác nhận trên điện thoại.")
    SoftCard {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Pill("CHƯA ĐƯỢC QUÉT", color = amber, background = softAmber)
        Pill("HẾT HẠN SAU " + timeLeft(session.qrExpiresAt), color = red, background = softRed)
      }
      Image(
        bitmap = qrBitmap.asImageBitmap(),
        contentDescription = "Mã QR chia sẻ MediPass",
        modifier = Modifier.size(228.dp).align(Alignment.CenterHorizontally).padding(8.dp)
      )
      Text("Mã chỉ dùng một lần", modifier = Modifier.fillMaxWidth(), color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
      Text("Sau khi quét, tên bác sĩ sẽ hiện tại đây để bạn xác nhận.", modifier = Modifier.fillMaxWidth(), color = mutedInk, fontSize = 11.sp, textAlign = TextAlign.Center)
    }
    SoftCard {
      SectionTitle("Nội dung được chọn")
      session.scopes.forEach { Pill(it) }
      Text("Thời hạn sau khi bạn chấp thuận: " + durationLabel(session.durationMinutes), color = ink, fontSize = 12.sp)
      Text(if (session.allowNotes) "Bác sĩ có thể gửi ghi chú để bạn duyệt." else "Chỉ xem, không thêm ghi chú.", color = mutedInk, fontSize = 11.sp)
    }
    SecondaryAction("Hủy mã QR") { state.revokeShare(); onDestination("Chia sẻ") }
  }
}

@Composable
private fun PendingApprovalScreen(session: ShareSession, state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  Page {
    PageTitle("XÁC NHẬN TRUY CẬP", "Kiểm tra người yêu cầu", "Hồ sơ chưa được mở. Chọn từ chối nếu bạn không nhận ra bác sĩ.")
    AccessRequestCard(state, onStepUp)
    SoftCard {
      Text("Mỗi mã QR chỉ dùng một lần. Quyền xem sẽ bắt đầu sau khi bạn xác nhận và tự hết hạn.", color = mutedInk, fontSize = 12.sp, lineHeight = 18.sp)
      Text("Thời hạn sau xác nhận: " + durationLabel(session.durationMinutes), color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
  }
}

@Composable
private fun ActiveShareScreen(session: ShareSession, state: DemoAppState, clock: Long) {
  Page {
    PageTitle("ĐANG CHIA SẺ", "Quyền truy cập đang mở", "Bạn có thể kết thúc phiên bất cứ lúc nào.")
    SoftCard(color = softTeal) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
          Text(session.doctorName.ifBlank { state.requestDoctor.ifBlank { "Bác sĩ" } }, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
          Text("Phiên có hiệu lực đến khi hết giờ hoặc bị thu hồi.", color = mutedInk, fontSize = 11.sp)
        }
        Pill("CÒN " + timeLeft(session.expiresAt))
      }
    }
    SoftCard {
      SectionTitle("Bác sĩ được xem")
      session.scopes.forEach { Pill(it) }
      Text(if (session.allowNotes) "Có thể gửi ghi chú, cần bạn duyệt." else "Quyền chỉ xem.", color = mutedInk, fontSize = 12.sp)
    }
    SoftCard(color = Color(0xFFFFF1EE)) {
      Text("Bạn vẫn toàn quyền kiểm soát", color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
      Text("Thu hồi sẽ khóa các yêu cầu tiếp theo ngay lập tức.", color = mutedInk, fontSize = 12.sp)
      Button(
        onClick = { state.revokeShare() },
        modifier = Modifier.fillMaxWidth().height(50.dp),
        shape = RoundedCornerShape(15.dp),
        colors = ButtonDefaults.buttonColors(containerColor = red)
      ) { Text("Thu hồi quyền truy cập", fontWeight = FontWeight.Bold) }
    }
  }
}

@Composable
private fun ShareClosedScreen(session: ShareSession, onNewSession: () -> Unit) {
  val title = when (session.status) {
    ShareStatus.REVOKED -> "Bạn đã đóng phiên"
    ShareStatus.EXPIRED -> "Phiên đã hết hạn"
    else -> "Mã QR đã hết hạn"
  }
  Page {
    PageTitle("PHIÊN ĐÃ ĐÓNG", title, "Bác sĩ không thể tiếp tục truy cập qua mã này.")
    SoftCard(color = softTeal) {
      Text("✓", color = teal, fontSize = 30.sp, fontWeight = FontWeight.Bold)
      Text("Quyền xem đã được gỡ khỏi phiên chia sẻ.", color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
    PrimaryAction("Tạo phiên chia sẻ mới", onClick = onNewSession)
  }
}

private fun durationLabel(minutes: Int): String = when (minutes) {
  120 -> "2 giờ"
  1440 -> "1 ngày"
  else -> minutes.toString() + " phút"
}

@Composable
private fun RecordsScreen(state: DemoAppState) {
  var filter by rememberSaveable { mutableStateOf("Tất cả") }
  var addDialog by remember { mutableStateOf(false) }
  var newTitle by rememberSaveable { mutableStateOf("") }
  var newContent by rememberSaveable { mutableStateOf("") }
  var facility by rememberSaveable { mutableStateOf("") }
  var clinician by rememberSaveable { mutableStateOf("") }
  var diagnosis by rememberSaveable { mutableStateOf("") }
  var newScope by rememberSaveable { mutableStateOf("Lần khám gần đây") }
  val records = state.patientRecords

  Page {
    PageTitle("HỒ SƠ CỦA BẠN", "Giấy tờ khám bệnh", "Hồ sơ được tải từ máy chủ và mã hóa khi lưu.")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      listOf("Tất cả", "Đơn thuốc", "Xét nghiệm", "Khám bệnh").forEach { label ->
        FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label, fontSize = 10.sp) })
      }
    }
    PrimaryAction("＋  Thêm hồ sơ") { addDialog = true }
    val filteredRecords = records.filter { record ->
      when (filter) {
        "Tất cả" -> true
        "Đơn thuốc" -> record.scope.contains("Thuốc", ignoreCase = true)
        "Xét nghiệm" -> record.scope.contains("Xét nghiệm", ignoreCase = true)
        else -> record.scope.contains("khám", ignoreCase = true) || record.scope.contains("bệnh", ignoreCase = true)
      }
    }
    if (filteredRecords.isEmpty()) {
      SoftCard {
        Text(if (records.isEmpty()) "Chưa có hồ sơ lưu trên máy chủ" else "Không có hồ sơ thuộc bộ lọc này", color = ink, fontWeight = FontWeight.SemiBold)
        Text("Bạn có thể tạo hồ sơ mới; nội dung sẽ được mã hóa trước khi lưu.", color = mutedInk, fontSize = 12.sp)
      }
    }
    filteredRecords.forEach { record ->
      SoftCard {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(softTeal), contentAlignment = Alignment.Center) {
            Text(if (record.scope.contains("Thuốc")) "Rx" else "▤", color = teal, fontWeight = FontWeight.Bold)
          }
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(record.title, color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(record.scope + " · " + java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.forLanguageTag("vi")).format(java.util.Date(record.recordedAt)), color = mutedInk, fontSize = 11.sp)
            Text(record.content, color = ink, fontSize = 12.sp, lineHeight = 17.sp)
            record.facility?.takeIf { it.isNotBlank() }?.let { Text("Cơ sở: $it", color = mutedInk, fontSize = 11.sp) }
            record.clinician?.takeIf { it.isNotBlank() }?.let { Text("Bác sĩ: $it", color = mutedInk, fontSize = 11.sp) }
            record.diagnosis?.takeIf { it.isNotBlank() }?.let { Text("Chẩn đoán: $it", color = mutedInk, fontSize = 11.sp) }
          }
        }
      }
    }
  }
  if (addDialog) {
    AlertDialog(
      onDismissRequest = { addDialog = false },
      title = { Text("Thêm hồ sơ sức khỏe") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Nội dung sẽ lưu vào cơ sở dữ liệu mã hóa của MediPass.", color = mutedInk, fontSize = 12.sp)
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf("Dị ứng", "Thuốc đang dùng", "Bệnh nền", "Xét nghiệm 3 tháng gần nhất", "Lần khám gần đây")
              .chunked(2)
              .forEach { scopes ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                  scopes.forEach { scopeName ->
                    FilterChip(selected = newScope == scopeName, onClick = { newScope = scopeName }, label = { Text(scopeName, fontSize = 9.sp) })
                  }
                }
              }
          }
          OutlinedTextField(value = newTitle, onValueChange = { newTitle = it }, label = { Text("Tên hồ sơ") }, singleLine = true)
          OutlinedTextField(value = facility, onValueChange = { facility = it }, label = { Text("Cơ sở y tế (tùy chọn)") }, singleLine = true)
          OutlinedTextField(value = clinician, onValueChange = { clinician = it }, label = { Text("Bác sĩ (tùy chọn)") }, singleLine = true)
          OutlinedTextField(value = diagnosis, onValueChange = { diagnosis = it }, label = { Text("Chẩn đoán (tùy chọn)") }, minLines = 2)
          OutlinedTextField(value = newContent, onValueChange = { newContent = it }, label = { Text("Ghi chú / nội dung") }, minLines = 3)
        }
      },
      confirmButton = {
        TextButton(onClick = {
          if (newTitle.isNotBlank() && newContent.isNotBlank()) {
            state.createPatientRecord(newScope, newTitle, newContent, facility, clinician, diagnosis)
            newTitle = ""
            newContent = ""
            facility = ""
            clinician = ""
            diagnosis = ""
            addDialog = false
          }
        }) { Text("Lưu") }
      },
      dismissButton = { TextButton(onClick = { addDialog = false }) { Text("Hủy") } }
    )
  }
}

@Composable
private fun AuditScreen(state: DemoAppState) {
  Page {
    PageTitle("NHẬT KÝ TRUY CẬP", "Ai đã xem hồ sơ?", "Mỗi lượt chia sẻ và thao tác nhạy cảm được ghi nhận.")
    SoftCard(color = softTeal) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("◈", color = teal, fontSize = 24.sp)
        Column {
          Text("Nhật ký kiểm tra được ở máy chủ", color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
          Text("Số sự kiện đã tải: ${state.auditEntries.size}", color = mutedInk, fontSize = 11.sp)
        }
      }
    }
    state.auditEntries.forEach { entry ->
      SoftCard {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Box(Modifier.size(36.dp).clip(CircleShape).background(softTeal), contentAlignment = Alignment.Center) {
            Text(if (entry.actor == "Bạn") "●" else "✓", color = teal, fontSize = 13.sp)
          }
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.action, color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(entry.actor, color = teal, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(entry.detail, color = mutedInk, fontSize = 11.sp)
            if (entry.resourceId.isNotBlank()) Text("Hồ sơ: ${entry.resourceId}", color = mutedInk, fontSize = 10.sp)
            Text("Thiết bị: ${entry.deviceInfo}", color = mutedInk, fontSize = 10.sp)
            Text("Mã cài đặt app: ${entry.device}", color = mutedInk, fontSize = 10.sp)
            Text(java.text.SimpleDateFormat("HH:mm · dd/MM", java.util.Locale.forLanguageTag("vi")).format(java.util.Date(entry.timestamp)), color = mutedInk, fontSize = 10.sp)
          }
        }
      }
    }
  }
}

@Composable
private fun ProfileScreen(state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  Page {
    PageTitle("TÀI KHOẢN", state.userName, state.userEmail)
    SoftCard {
      SectionTitle("Bảo mật thiết bị")
      SettingRow("Khóa ứng dụng", "Sinh trắc học + Android Keystore")
      SettingRow("Vai trò", state.authRole)
      SettingRow("Quyền bác sĩ", if (state.authRole != "DOCTOR") "Không áp dụng" else if (state.doctorApproved) "Đã được admin duyệt" else "Chờ admin duyệt")
      SettingRow("Kho hồ sơ", "Mã hóa AES-GCM trong cơ sở dữ liệu máy chủ")
    }
    SoftCard {
      SectionTitle("Phiên chia sẻ")
      SettingRow("Trạng thái", state.share?.status?.name ?: "Không có phiên")
      OutlinedButton(
        onClick = { onStepUp("Xác nhận thu hồi quyền truy cập") { state.revokeShare() } },
        enabled = state.share?.status == ShareStatus.ACTIVE || state.share?.status == ShareStatus.WAITING_FOR_PATIENT || state.share?.status == ShareStatus.QR_READY,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(15.dp)
      ) { Text("Thu hồi phiên trên máy chủ", color = red) }
    }
    SoftCard(color = softAmber) {
      Text("Tài khoản máy chủ", color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
      Text("Phiên đăng nhập và vai trò được xác thực ở Spring Boot. Dữ liệu nhạy cảm được mã hóa trước khi ghi vào cơ sở dữ liệu.", color = mutedInk, fontSize = 11.sp, lineHeight = 16.sp)
    }
  }
}

@Composable
private fun SettingRow(title: String, detail: String) {
  Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
    Text(title, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    Text(detail, color = mutedInk, fontSize = 11.sp)
  }
}

@Composable
private fun DoctorHome(state: DemoAppState, onDestination: (String) -> Unit, onScan: () -> Unit) {
  Page {
    PageTitle("KHÔNG GIAN BÁC SĨ", "Chào bác sĩ", "Truy cập hồ sơ khi bệnh nhân cấp quyền.")
    SoftCard(color = ink) {
      Pill(if (state.doctorApproved) "TÀI KHOẢN ĐÃ DUYỆT" else "TÀI KHOẢN DEMO", color = Color(0xFFB4F0DF), background = Color(0xFF305752))
      Text(state.userName, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
      Text(state.userOrganization ?: "Tài khoản bác sĩ", color = Color(0xFFC3D5D1), fontSize = 12.sp)
      PrimaryAction("⌗  Quét mã chia sẻ") { onDestination("Quét QR") }
    }
    if (state.share?.status == ShareStatus.ACTIVE) {
      SoftCard(color = softTeal) {
        SectionTitle("Phiên được cấp quyền")
        Text((state.share?.patientName ?: "Bệnh nhân") + " · " + state.share?.scopes?.size + " phạm vi được chia sẻ", color = ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        SecondaryAction("Mở hồ sơ bệnh nhân") { onDestination("Đang xem") }
      }
    } else {
      SoftCard {
        SectionTitle("Chưa có phiên đang mở")
        Text("Quét mã QR của bệnh nhân. Bạn chỉ xem được dữ liệu sau khi bệnh nhân xác nhận.", color = mutedInk, fontSize = 12.sp, lineHeight = 18.sp)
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
private fun DoctorScanScreen(state: DemoAppState, onScan: () -> Unit) {
  Page {
    PageTitle("YÊU CẦU QUYỀN TRUY CẬP", "Quét mã bệnh nhân", "Chỉ mã hợp lệ, chưa dùng và còn hạn mới được nhận.")
    SoftCard(color = softTeal) {
      Box(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFFD5EAE5)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("⌗", color = teal, fontSize = 55.sp)
          Text("Đưa mã QR vào khung quét", color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
      }
      PrimaryAction("Mở camera quét QR", onClick = onScan)
      Text("Mã được dùng một lần. Máy bệnh nhân sẽ hiển thị tên bác sĩ trước khi cấp quyền.", color = mutedInk, fontSize = 11.sp, lineHeight = 16.sp)
    }
    SoftCard {
    }
    if (state.accessRequest) Pill("YÊU CẦU ĐÃ GỬI · CHỜ BỆNH NHÂN")
  }
}

@Composable
private fun DoctorRecordScreen(state: DemoAppState, clock: Long) {
  val session = state.share
  Page {
    PageTitle("HỒ SƠ ĐƯỢC CHIA SẺ", session?.patientName?.ifBlank { "Bệnh nhân" } ?: "Bệnh nhân", "Dữ liệu tải từ máy chủ trong phạm vi phiên đang có hiệu lực.")
    if (session?.status != ShareStatus.ACTIVE) {
      SoftCard(color = softAmber) {
        Text("Phiên không còn hiệu lực", color = ink, fontWeight = FontWeight.Bold)
        Text("Máy chủ không còn cho phép đọc hồ sơ trong phiên này.", color = mutedInk, fontSize = 12.sp)
      }
    } else {
      SoftCard(color = Color(0xFFF1F6F5)) {
        Pill("WATERMARK · " + state.activeDoctor + " · " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(clock)))
        Text("PHIÊN " + session.id.take(8).uppercase(), color = mutedInk, fontSize = 9.sp, letterSpacing = 1.sp)
        Text("Quyền còn " + timeLeft(session.expiresAt), color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
      }
      TextButton(onClick = { state.refreshDoctorRecords() }) { Text("Tải lại hồ sơ") }
      if (state.doctorRecords.isEmpty()) {
        SoftCard { Text("Không có hồ sơ thuộc phạm vi đã cấp quyền.", color = mutedInk, fontSize = 12.sp) }
      }
      state.doctorRecords.forEach { record ->
        SoftCard {
          Text(record.scope, color = teal, fontSize = 10.sp, fontWeight = FontWeight.Bold)
          Text(record.title, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
          Text(record.content, color = mutedInk, fontSize = 12.sp, lineHeight = 18.sp)
        }
      }
      if (!session.allowNotes) Pill("CHỈ XEM · KHÔNG THỂ THÊM GHI CHÚ", color = amber, background = softAmber)
    }
  }
}

@Composable
private fun DoctorNotesScreen(state: DemoAppState) {
  var note by rememberSaveable { mutableStateOf("") }
  Page {
    PageTitle("GHI CHÚ KHÁM", "Gửi nội dung cho bệnh nhân", "Ghi chú chỉ vào hồ sơ sau khi bệnh nhân duyệt.")
    SoftCard {
      OutlinedTextField(
        value = note,
        onValueChange = { note = it },
        modifier = Modifier.fillMaxWidth().height(140.dp),
        label = { Text("Ghi chú hoặc đơn thuốc") }
      )
      PrimaryAction("Gửi để bệnh nhân duyệt") { state.addDoctorNote(note) }
      Text("Chỉ hoạt động trong phiên có quyền “xem và thêm ghi chú”.", color = mutedInk, fontSize = 11.sp)
    }
    state.doctorNoteStatus?.let { status ->
      SoftCard(color = softTeal) {
        Text("Trạng thái ghi chú: $status", color = teal, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text("Trạng thái được trả về từ máy chủ. Bệnh nhân sẽ duyệt trước khi ghi vào hồ sơ.", color = mutedInk, fontSize = 11.sp)
      }
    }
  }
}

@Composable
private fun AdminHome(state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  Page {
    PageTitle("QUẢN TRỊ BẢO MẬT", "Trung tâm kiểm soát", "Quản lý tài khoản và kiểm tra hệ thống.")
    SoftCard(color = ink) {
      Pill("QUYỀN ADMIN", color = Color(0xFFB4F0DF), background = Color(0xFF305752))
      Text("Nhiệm vụ quản trị", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
      Text("Admin không thể đọc nội dung hồ sơ sức khỏe.", color = Color(0xFFC3D5D1), fontSize = 12.sp)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      MetricCard("Chờ duyệt", state.pendingDoctors.size.toString(), "◷", Modifier.weight(1f))
      MetricCard("Cảnh báo", state.securityAlerts.size.toString(), "!", Modifier.weight(1f))
      MetricCard("HMAC", when (state.integrityResult) { true -> "Đạt"; false -> "Lỗi"; null -> "—" }, "◈", Modifier.weight(1f))
    }
    SoftCard {
      SectionTitle("Tài khoản cần xử lý")
      val pendingDoctor = state.pendingDoctors.firstOrNull()
      if (pendingDoctor == null) {
        Text("Không có tài khoản bác sĩ chờ duyệt.", color = mutedInk, fontSize = 12.sp)
      } else {
        SettingRow(pendingDoctor.displayName, pendingDoctor.email)
        PrimaryAction("Duyệt tài khoản bác sĩ") {
          onStepUp("Xác thực thao tác quản trị") { state.approveDoctor(pendingDoctor.id, true) }
        }
      }
    }
    SoftCard(color = softAmber) {
      SectionTitle("Cảnh báo từ máy chủ")
      if (state.securityAlerts.isEmpty()) Text("Không có cảnh báo cần xem.", color = mutedInk, fontSize = 12.sp)
      state.securityAlerts.take(3).forEach { alert ->
        Text(alert.action + " · " + alert.detail, color = ink, fontSize = 12.sp)
      }
    }
    SoftCard {
      SectionTitle("Nhật ký HMAC")
      Text(if (state.integrityResult == true) "Chuỗi đang toàn vẹn" else "Cần kiểm tra toàn vẹn", color = mutedInk, fontSize = 12.sp)
      SecondaryAction("Kiểm tra ngay") { state.verifyIntegrity() }
    }
  }
}

@Composable
private fun DoctorReviewScreen(state: DemoAppState, onStepUp: (String, () -> Unit) -> Unit) {
  Page {
    PageTitle("XÁC MINH BÁC SĨ", "Tài khoản chờ duyệt", "Danh sách và quyết định duyệt được lưu ở máy chủ.")
    if (state.pendingDoctors.isEmpty()) {
      SoftCard { Text("Không có tài khoản bác sĩ chờ duyệt.", color = mutedInk, fontSize = 13.sp) }
    }
    state.pendingDoctors.forEach { doctor ->
      SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Box(Modifier.size(44.dp).clip(CircleShape).background(softTeal), contentAlignment = Alignment.Center) {
            Text(doctor.displayName.take(2).uppercase(), color = teal, fontWeight = FontWeight.Bold)
          }
          Column {
            Text(doctor.displayName, color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(doctor.email, color = mutedInk, fontSize = 11.sp)
            doctor.organization?.let { Text(it, color = mutedInk, fontSize = 11.sp) }
            Pill("CHỜ DUYỆT")
          }
        }
        Text("Tài khoản admin chỉ quản lý trạng thái bác sĩ, không có quyền xem hồ sơ bệnh nhân.", color = mutedInk, fontSize = 11.sp, lineHeight = 16.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedButton(
            onClick = { onStepUp("Từ chối tài khoản bác sĩ") { state.approveDoctor(doctor.id, false) } },
            modifier = Modifier.weight(1f).height(48.dp)
          ) { Text("Từ chối", color = red) }
          Button(
            onClick = { onStepUp("Duyệt tài khoản bác sĩ") { state.approveDoctor(doctor.id, true) } },
            modifier = Modifier.weight(1f).height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = teal)
          ) { Text("Duyệt") }
        }
      }
    }
  }
}

@Composable
private fun SecurityAlertsScreen(state: DemoAppState) {
  Page {
    PageTitle("GIÁM SÁT HỆ THỐNG", "Cảnh báo bảo mật", "Sự kiện do backend ghi nhận và chỉ admin được xem.")
    if (state.securityAlerts.isEmpty()) {
      SoftCard { Text("Chưa có cảnh báo bảo mật.", color = mutedInk, fontSize = 13.sp) }
    }
    state.securityAlerts.forEach { alert ->
      SoftCard(color = softAmber) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("!", color = amber, fontSize = 20.sp, fontWeight = FontWeight.Bold)
          Pill("MÁY CHỦ", color = amber, background = Color.White)
        }
        Text(alert.action, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(alert.detail, color = mutedInk, fontSize = 11.sp, lineHeight = 16.sp)
        Text(java.text.SimpleDateFormat("dd/MM/yyyy · HH:mm", java.util.Locale.forLanguageTag("vi")).format(java.util.Date(alert.occurredAtEpochMs)), color = mutedInk, fontSize = 10.sp)
      }
    }
  }
}

@Composable
private fun IntegrityScreen(state: DemoAppState) {
  Page {
    PageTitle("KIỂM TRA MÁY CHỦ", "Toàn vẹn nhật ký", "HMAC được xác minh trên backend; khóa ký không được lưu cùng chuỗi sự kiện.")
    SoftCard(color = if (state.integrityResult == false) softRed else softTeal) {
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
      Text(state.integritySummary.ifBlank { "Chạy kiểm tra để xác minh các bản ghi đã lưu." }, color = mutedInk, fontSize = 12.sp, lineHeight = 18.sp)
      PrimaryAction("Chạy kiểm tra toàn vẹn") { state.verifyIntegrity() }
    }
    state.auditEntries.take(6).forEach { entry ->
      SoftCard {
        Text(entry.action, color = ink, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Text(entry.actor + " · " + entry.detail, color = mutedInk, fontSize = 11.sp)
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun MediPassPreview() {
  MediPassTheme {
    Surface(color = canvas) {
      Page {
        PageTitle("THỨ BA, 16 THÁNG 12", "Chào Minh 👋", "Sức khỏe của bạn, luôn trong tầm kiểm soát.")
        SoftCard(color = ink) {
          Text("HỒ SƠ SỨC KHỎE", color = Color.White, fontSize = 12.sp)
          Text("Minh Nguyễn", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
          Text("Dị ứng · Penicillin", color = Color.White, fontSize = 13.sp)
        }
      }
    }
  }
}
