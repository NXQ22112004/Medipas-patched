package vn.medipass.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import vn.medipass.app.BuildConfig
import vn.medipass.app.data.*
import vn.medipass.app.security.DeviceIntegrityState
import vn.medipass.app.security.LifecycleLockPolicy
import vn.medipass.app.ui.admin.*
import vn.medipass.app.ui.components.*
import vn.medipass.app.ui.doctor.*
import vn.medipass.app.ui.patient.*
import vn.medipass.app.ui.theme.*

private enum class UserRole(val apiRole: String, val title: String) {
  PATIENT("PATIENT", "Bệnh nhân"),
  DOCTOR("DOCTOR", "Bác sĩ"),
  ADMIN("ADMIN", "Admin")
}

/** [title] is both the label and the name used to switch screens, so changing one changes the other. */
private data class NavItem(val title: String, val icon: ImageVector)

private val patientNav = listOf(
  NavItem("Tổng quan", MediIcons.Home),
  NavItem("Hồ sơ", MediIcons.Records),
  NavItem("Chia sẻ", MediIcons.Qr),
  NavItem("Nhật ký", MediIcons.Clock),
  NavItem("Cá nhân", MediIcons.Person)
)
private val doctorNav = listOf(
  NavItem("Tổng quan", MediIcons.Home),
  NavItem("Quét QR", MediIcons.Qr),
  NavItem("Đang xem", MediIcons.Records),
  NavItem("Ghi chú", MediIcons.Pencil)
)
private val adminNav = listOf(
  NavItem("Tổng quan", MediIcons.Home),
  NavItem("Bác sĩ", MediIcons.Stethoscope),
  NavItem("Cảnh báo", MediIcons.Alert),
  NavItem("Toàn vẹn", MediIcons.Shield)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediPassApp(
  onStepUp: (String, () -> Unit) -> Unit,
  onUnlock: (String, () -> Unit) -> Unit = onStepUp,
  deviceIntegrity: DeviceIntegrityState = DeviceIntegrityState(checked = true)
) {
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  // Held by a ViewModel so rotation does not wipe the session state (BS-03).
  val appViewModel: MediPassViewModel = viewModel()
  val state = appViewModel.state
  val role = UserRole.entries.firstOrNull { it.apiRole == state.authRole } ?: UserRole.PATIENT
  val palette = when (role) {
    UserRole.PATIENT -> PatientPalette
    UserRole.DOCTOR -> DoctorPalette
    UserRole.ADMIN -> AdminPalette
  }.takeIf { state.authenticated } ?: PatientPalette
  var recordFilter by rememberSaveable { mutableStateOf(ALL_RECORDS) }
  var destination by rememberSaveable { mutableStateOf("Tổng quan") }
  var roleMenu by remember { mutableStateOf(false) }
  var appLocked by rememberSaveable { mutableStateOf(false) }
  // A fresh start with a saved login (app closed or killed) is locked too, not only a long stay in the background (BS2-03).
  val locked = appLocked || (state.needsUnlock && state.authenticated)
  val unlocked = { appLocked = false; state.needsUnlock = false }
  // Only one scanner at a time: a fast double tap must not stack two camera screens (BS2-06).
  var scanning by rememberSaveable { mutableStateOf(false) }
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
  LaunchedEffect(locked) {
    if (locked) onUnlock("Mở khóa MediPass") { unlocked() }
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
    scanning = false
    result.contents?.let { code ->
      state.requestAccess(code)
    }
  }

  val navItems = when (role) {
    UserRole.PATIENT -> patientNav
    UserRole.DOCTOR -> doctorNav
    UserRole.ADMIN -> adminNav
  }

  // A tab of the previous role ("Hồ sơ" after an admin signs in) falls back to the home tab.
  val tab = destination.takeIf { wanted ->
    navItems.any { it.title == wanted } || (role == UserRole.PATIENT && wanted == EMERGENCY_CARD)
  } ?: "Tổng quan"
  // Keeps what was typed on each tab while the app is locked or another tab is open (BN2-14), per account.
  val tabStates = rememberSaveableStateHolder()
  var signedInAs by remember { mutableStateOf("") }
  LaunchedEffect(state.authenticated) {
    if (state.authenticated) signedInAs = state.userEmail else if (signedInAs.isNotEmpty()) {
      // Only on sign-out, never when the screen is torn down: Android reuses the saved state object on rotation, so
      // clearing it there would also wipe what the user was typing.
      (patientNav + doctorNav + adminNav).map { it.title }.plus(EMERGENCY_CARD).distinct().forEach { tabStates.removeState("$signedInAs|$it") }
      signedInAs = ""
      destination = "Tổng quan"
      recordFilter = ALL_RECORDS
    }
  }

  MediPassTheme(palette) {
  Scaffold(
    containerColor = canvas,
    snackbarHost = { SnackbarHost(hostState = snackbar) { Snackbar(it, shape = RoundedCornerShape(20.dp), containerColor = ink, contentColor = Color.White) } },
    bottomBar = {
      if (state.authenticated && !locked) {
        NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
          // Five labels share the width, so with the largest system fonts they stop growing instead of being cut.
          val labelSize = 12.sp * (1.1f / LocalDensity.current.fontScale).coerceAtMost(1f)
          val current = navItems.firstOrNull { it.title == tab } ?: navItems.first()
          navItems.forEach { item ->
            NavigationBarItem(
              selected = item == current,
              onClick = {
                if (item.title == "Hồ sơ") recordFilter = ALL_RECORDS
                destination = item.title
              },
              icon = { Icon(item.icon, null, Modifier.size(24.dp)) },
              label = { Text(item.title, style = MaterialTheme.typography.labelSmall, fontSize = labelSize, maxLines = 1) },
              colors = NavigationBarItemDefaults.colors(
                indicatorColor = palette.accent, selectedIconColor = ink, selectedTextColor = palette.deep,
                unselectedIconColor = mutedInk, unselectedTextColor = mutedInk
              )
            )
          }
        }
      }
    }
  ) { inner ->
    if (locked) {
      AppLockScreen(onSignOut = { state.signOut() }) {
        onUnlock("Mở khóa MediPass") { unlocked() }
      }
    } else if (!state.authenticated && state.reconnecting) {
      ReconnectScreen(state, Modifier.fillMaxSize())
    } else if (!state.authenticated) {
      LoginScreen(state, Modifier.fillMaxSize().background(palette.deep).padding(inner))
    } else {
      Column(
        modifier = Modifier.fillMaxSize().padding(bottom = inner.calculateBottomPadding())
      ) {
      Row(
        modifier = Modifier.fillMaxWidth().background(palette.deep).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Column(Modifier.weight(1f)) {
          Text("MediPass", color = Color.White, style = MaterialTheme.typography.titleLarge)
          Text(state.userEmail, color = palette.onDeepMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
          Surface(
            onClick = { roleMenu = true },
            shape = RoundedCornerShape(24.dp),
            color = palette.raised,
            contentColor = Color.White
          ) {
            Row(Modifier.padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(role.title, style = MaterialTheme.typography.labelMedium)
              Icon(MediIcons.Down, "Mở menu tài khoản", Modifier.size(16.dp))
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

      // Only a problem is worth a line here; while the server answers, the header stays calm.
      if (!state.online) {
        Text(
          "MẤT KẾT NỐI · " + (if (state.lastOnlineAt > 0) "dữ liệu cập nhật lúc " + formatTime(state.lastOnlineAt) + " · " else "") + "đang thử lại",
          modifier = Modifier.fillMaxWidth().background(labColor).padding(horizontal = 20.dp, vertical = 8.dp),
          color = ink,
          style = MaterialTheme.typography.labelMedium,
          textAlign = TextAlign.Center
        )
      }
      if (deviceIntegrity.checked && deviceIntegrity.compromised) {
        DeviceIntegrityBanner(deviceIntegrity)
      }
      val shareBlockMessage = when {
        !BuildConfig.DEBUG && !deviceIntegrity.checked -> "Đang kiểm tra tính toàn vẹn thiết bị. Tạm thời chưa thể tạo mã chia sẻ."
        !BuildConfig.DEBUG && deviceIntegrity.rooted -> "Thiết bị đã root. MediPass khóa việc tạo phiên chia sẻ trên bản release."
        !BuildConfig.DEBUG && deviceIntegrity.emulator -> "Môi trường giả lập không được phép tạo phiên chia sẻ trên bản release."
        else -> null
      }

      tabStates.SaveableStateProvider(state.userEmail + "|" + tab) { when (role) {
        UserRole.PATIENT -> PatientContent(
          tab, state, clock, shareBlockMessage, recordFilter,
          onRecordFilter = { recordFilter = it },
          onDestination = { destination = it },
          onStepUp = onStepUp
        )
        UserRole.DOCTOR -> DoctorContent(
          tab, state, clock,
          onScan = {
            val options = ScanOptions()
              .setPrompt("Quét mã chia sẻ MediPass")
              .setBeepEnabled(false)
              .setOrientationLocked(false)
              .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            if (!scanning) {
              scanning = true
              runCatching { scanLauncher.launch(options) }.onFailure {
                scanning = false
                state.showMessage("Không mở được camera · hãy nhập mã bằng tay ở ô bên dưới")
              }
            }
          },
          onDestination = { destination = it }
        )
        UserRole.ADMIN -> AdminContent(tab, state, onStepUp)
      } }
      }
    }
  }
  }
}

@Composable
private fun PatientContent(
  destination: String,
  state: DemoAppState,
  clock: Long,
  shareBlockMessage: String?,
  recordFilter: String,
  onRecordFilter: (String) -> Unit,
  onDestination: (String) -> Unit,
  onStepUp: (String, () -> Unit) -> Unit
) {
  when (destination) {
    "Hồ sơ" -> RecordsScreen(state, recordFilter, onRecordFilter)
    "Chia sẻ" -> {
      val current = state.share
      when (current?.status) {
        ShareStatus.QR_READY -> ShareQrScreen(current, clock, state, onDestination)
        ShareStatus.WAITING_FOR_PATIENT -> PendingApprovalScreen(current, state, onStepUp)
        ShareStatus.ACTIVE -> ActiveShareScreen(current, state, clock)
        ShareStatus.REVOKED, ShareStatus.EXPIRED, ShareStatus.QR_EXPIRED -> ShareClosedScreen(current, header = { OtherActiveSharesCard(state, clock) }) {
          state.startNewShare()
          onDestination("Chia sẻ")
        }
        null -> ShareSetupScreen(
          canCreateShare = shareBlockMessage == null,
          blockedMessage = shareBlockMessage,
          header = { OtherActiveSharesCard(state, clock) }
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
    EMERGENCY_CARD -> {
      BackHandler { onDestination("Tổng quan") }
      EmergencyCardScreen(state) { onDestination("Tổng quan") }
    }
    else -> PatientHome(state, clock, onDestination, onStepUp) { filter ->
      onRecordFilter(filter)
      onDestination("Hồ sơ")
    }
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
    "Ghi chú" -> DoctorNotesScreen(state, clock)
    else -> DoctorHome(state, clock, onDestination)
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
    "Cảnh báo" -> SecurityAlertsScreen(state, onStepUp)
    "Toàn vẹn" -> IntegrityScreen(state)
    else -> AdminHome(state, onStepUp)
  }
}
