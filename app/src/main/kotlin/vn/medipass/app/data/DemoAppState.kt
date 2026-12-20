package vn.medipass.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import retrofit2.HttpException
import vn.medipass.app.data.api.ApiProvider
import vn.medipass.app.data.api.AuditDto
import vn.medipass.app.data.api.CreateRecordBody
import vn.medipass.app.data.api.CreateShareBody
import vn.medipass.app.data.api.DecisionBody
import vn.medipass.app.data.api.DoctorReviewDto
import vn.medipass.app.data.api.HealthRecordDto
import vn.medipass.app.data.api.LoginBody
import vn.medipass.app.data.api.RegisterBody
import vn.medipass.app.data.api.SendOtpBody
import vn.medipass.app.data.api.NoteBody
import vn.medipass.app.data.api.NoteReviewBody
import vn.medipass.app.data.api.SecurityAlertDto
import vn.medipass.app.data.api.ShareDto
import vn.medipass.app.data.api.TokenBody
import vn.medipass.app.data.api.TokenStore

data class ShareSession(
  val id: String,
  val token: String?,
  val scopes: List<String>,
  val durationMinutes: Int,
  val allowNotes: Boolean,
  val createdAt: Long,
  val qrExpiresAt: Long,
  val expiresAt: Long? = null,
  val status: ShareStatus = ShareStatus.QR_READY,
  val patientName: String = "",
  val doctorName: String = "",
  val doctorOrganization: String = ""
)

enum class ShareStatus { QR_READY, WAITING_FOR_PATIENT, ACTIVE, REVOKED, EXPIRED, QR_EXPIRED }

data class AuditEntry(
  val actor: String,
  val action: String,
  val detail: String,
  val timestamp: Long = System.currentTimeMillis(),
  val hash: String = "",
  val device: String = "",
  val resourceId: String = "",
  val deviceInfo: String = "unknown"
)

data class PatientRecord(
  val id: String,
  val scope: String,
  val title: String,
  val content: String,
  val recordedAt: Long,
  val facility: String? = null,
  val clinician: String? = null,
  val diagnosis: String? = null,
  val visitDate: Long? = null
)

class DemoAppState(context: Context, private val scope: CoroutineScope) {
  private val api = ApiProvider.get(context)
  private val tokenStore = TokenStore(context)

  var authRole by mutableStateOf("PATIENT")
    private set
  var userName by mutableStateOf("Minh Nguyễn")
    private set
  var userEmail by mutableStateOf("")
    private set
  var userOrganization by mutableStateOf<String?>(null)
    private set
  var authenticated by mutableStateOf(false)
    private set
  var loading by mutableStateOf(false)
    private set
  var share by mutableStateOf<ShareSession?>(null)
    private set
  var accessRequest by mutableStateOf(false)
    private set
  var requestDoctor by mutableStateOf("")
    private set
  var activeDoctor by mutableStateOf("")
    private set
  var pendingNote by mutableStateOf<String?>(null)
    private set
  var doctorNoteStatus by mutableStateOf<String?>(null)
    private set
  private var pendingNoteId by mutableStateOf<String?>(null)
  var pendingNoteDoctor by mutableStateOf("")
    private set
  var doctorApproved by mutableStateOf(false)
    private set
  var integrityResult by mutableStateOf<Boolean?>(null)
    private set
  var integritySummary by mutableStateOf("")
    private set
  var toast by mutableStateOf<String?>(null)
    private set
  var auditEntries by mutableStateOf<List<AuditEntry>>(emptyList())
    private set
  var patientRecords by mutableStateOf<List<PatientRecord>>(emptyList())
    private set
  var doctorRecords by mutableStateOf<List<PatientRecord>>(emptyList())
    private set
  var pendingDoctors by mutableStateOf<List<DoctorReviewDto>>(emptyList())
    private set
  var securityAlerts by mutableStateOf<List<SecurityAlertDto>>(emptyList())
    private set
  private var lastSyncAt = 0L
  private var forceDoctorRecords = false
  private var syncRunning = false

  init {
    restoreSession()
  }

  fun signIn(email: String, password: String) {
    scope.launch {
      loading = true
      try {
        val response = api.login(LoginBody(email.trim(), password))
        tokenStore.save(response.accessToken, response.refreshToken)
        applyUser(response.user)
        authenticated = true
        loadRemoteData(quiet = false)
        toast = "Đã đăng nhập · vai trò do máy chủ xác định"
      } catch (error: Exception) {
        tokenStore.clear()
        toast = if ((error as? HttpException)?.code() == 401) "Email hoặc mật khẩu không đúng"
          else errorMessage(error, "Không thể đăng nhập vào MediPass API")
      } finally {
        loading = false
      }
    }
  }

  fun sendRegistrationOtp(email: String, onResult: (Boolean) -> Unit = {}) {
    scope.launch {
      try {
        val response = api.sendRegistrationOtp(SendOtpBody(email.trim()))
        if (!response.isSuccessful) throw HttpException(response)
        toast = "Mã OTP đã được gửi nếu email hợp lệ"
        onResult(true)
      } catch (error: Exception) {
        toast = errorMessage(error, "Không gửi được OTP · kiểm tra cấu hình SMTP")
        onResult(false)
      }
    }
  }

  fun registerAccount(email: String, code: String, displayName: String, password: String, role: String, organization: String?, onResult: (Boolean) -> Unit = {}) {
    scope.launch {
      try {
        api.register(RegisterBody(email.trim(), code.trim(), displayName.trim(), password, role, organization?.trim()?.ifBlank { null }))
        toast = if (role == "DOCTOR") "Đăng ký thành công · chờ admin duyệt trước khi đăng nhập" else "Đăng ký thành công · hãy đăng nhập"
        onResult(true)
      } catch (error: Exception) {
        toast = errorMessage(error, "Không đăng ký được tài khoản")
        onResult(false)
      }
    }
  }

  fun signOut() {
    scope.launch {
      try {
        if (authenticated) api.logout()
      } catch (_: Exception) {
        // Clear the local session even when the server cannot be reached.
      } finally {
        tokenStore.clear()
        authenticated = false
        authRole = "PATIENT"
        userName = ""
        userEmail = ""
        userOrganization = null
        doctorApproved = false
        pendingNote = null
        pendingNoteId = null
        doctorNoteStatus = null
        requestDoctor = ""
        activeDoctor = ""
        share = null
        accessRequest = false
        auditEntries = emptyList()
        patientRecords = emptyList()
        doctorRecords = emptyList()
        pendingDoctors = emptyList()
        securityAlerts = emptyList()
        integrityResult = null
        integritySummary = ""
        lastSyncAt = 0L
      }
    }
  }

  private fun restoreSession() {
    if (tokenStore.read() == null) return
    scope.launch {
      loading = true
      try {
        applyUser(api.me())
        authenticated = true
        loadRemoteData(quiet = true)
      } catch (_: Exception) {
        tokenStore.clear()
        toast = "Phiên đăng nhập đã hết hạn · hãy đăng nhập lại"
      } finally {
        loading = false
      }
    }
  }

  private fun applyUser(user: vn.medipass.app.data.api.UserDto) {
    authRole = user.role
    userName = user.displayName
    userEmail = user.email
    userOrganization = user.organization
    doctorApproved = user.doctorApproved
  }

  fun createShare(scopes: List<String>, durationMinutes: Int, allowNotes: Boolean) {
    scope.launch {
      try {
        requireRole("PATIENT")
        val created = api.createShare(CreateShareBody(scopes, durationMinutes, allowNotes))
        share = created.toSession()
        accessRequest = false
        toast = "Mã chia sẻ đã được máy chủ tạo · token chỉ trả một lần"
        loadRemoteData(quiet = true)
      } catch (error: Exception) {
        toast = errorMessage(error, "Không tạo được phiên chia sẻ")
      }
    }
  }

  fun requestAccess(rawToken: String?) {
    val token = rawToken?.removePrefix("medipass:")?.trim()
    if (token.isNullOrBlank()) {
      toast = "Mã QR trống hoặc không hợp lệ"
      return
    }
    scope.launch {
      try {
        requireRole("DOCTOR")
        val result = api.claim(TokenBody(token))
        share = api.share(result.shareId).toSession()
        accessRequest = true
        toast = "Yêu cầu đã được máy chủ ghi nhận; chờ bệnh nhân xác nhận"
      } catch (error: Exception) {
        toast = errorMessage(error, "Máy chủ từ chối mã QR")
      }
    }
  }

  fun approveAccess() {
    val current = share ?: return
    scope.launch {
      try {
        requireRole("PATIENT")
        api.decideShare(current.id, DecisionBody(true))
        accessRequest = false
        toast = "Máy chủ đã cấp quyền trong phạm vi và thời hạn đã chọn"
        loadRemoteData(quiet = true)
      } catch (error: Exception) {
        toast = errorMessage(error, "Không thể xác nhận yêu cầu")
      }
    }
  }

  fun declineAccess() {
    val current = share ?: return
    scope.launch {
      try {
        api.decideShare(current.id, DecisionBody(false))
        accessRequest = false
        share = current.copy(status = ShareStatus.REVOKED)
        toast = "Máy chủ đã ghi nhận từ chối"
        loadRemoteData(quiet = true)
      } catch (error: Exception) {
        toast = errorMessage(error, "Không thể từ chối yêu cầu")
      }
    }
  }

  fun revokeShare() {
    val current = share ?: return
    scope.launch {
      try {
        api.revokeShare(current.id)
        accessRequest = false
        share = current.copy(status = ShareStatus.REVOKED)
        toast = "Quyền truy cập đã bị thu hồi trên máy chủ"
        loadRemoteData(quiet = true)
      } catch (error: Exception) {
        toast = errorMessage(error, "Không thể thu hồi phiên")
      }
    }
  }

  fun addDoctorNote(note: String) {
    val current = share
    if (current == null || current.status != ShareStatus.ACTIVE || !current.allowNotes) {
      toast = "Phiên hiện tại chỉ cho phép xem hoặc đã đóng"
      return
    }
    scope.launch {
      try {
        val created = api.submitNote(current.id, NoteBody(note.trim()))
        doctorNoteStatus = created.status
        toast = "Ghi chú đã được lưu trên máy chủ, chờ bệnh nhân duyệt"
      } catch (error: Exception) {
        toast = errorMessage(error, "Không gửi được ghi chú")
      }
    }
  }

  fun approveNote(approved: Boolean) {
    val noteId = pendingNoteId ?: return
    scope.launch {
      try {
        api.reviewNote(noteId, NoteReviewBody(approved))
        pendingNote = null
        pendingNoteId = null
        doctorNoteStatus = null
        toast = if (approved) "Ghi chú đã được duyệt và lưu vào hồ sơ" else "Đã từ chối ghi chú"
        loadRemoteData(quiet = true)
      } catch (error: Exception) {
        toast = errorMessage(error, "Không xử lý được ghi chú")
      }
    }
  }

  fun approveDoctor(doctorId: String, approved: Boolean) {
    scope.launch {
      try {
        api.decideDoctor(doctorId, DecisionBody(approved))
        toast = if (approved) "Máy chủ đã duyệt tài khoản bác sĩ" else "Máy chủ đã từ chối tài khoản bác sĩ"
        loadRemoteData(quiet = true)
      } catch (error: Exception) {
        toast = errorMessage(error, "Không thể cập nhật tài khoản bác sĩ")
      }
    }
  }

  fun verifyIntegrity() {
    scope.launch {
      try {
        val result = api.verifyAudit()
        integrityResult = result.valid
        integritySummary = result.summary + " · " + result.checkedEvents + " bản ghi"
        toast = result.summary
        if (authRole != "ADMIN") {
          auditEntries = api.myAudit().map { it.toAuditEntry() }
        }
      } catch (error: Exception) {
        toast = errorMessage(error, "Không kiểm tra được chuỗi HMAC")
      }
    }
  }

  fun createPatientRecord(scopeName: String, title: String, content: String, facility: String? = null, clinician: String? = null, diagnosis: String? = null, visitDateEpochMs: Long? = null) {
    scope.launch {
      try {
        requireRole("PATIENT")
        api.createPatientRecord(CreateRecordBody(scopeName, title.trim(), content.trim(), facility, clinician, diagnosis, visitDateEpochMs))
        toast = "Hồ sơ đã được lưu mã hóa trên máy chủ"
        patientRecords = api.patientRecords().map { it.toPatientRecord() }
      } catch (error: Exception) {
        toast = errorMessage(error, "Không lưu được hồ sơ")
      }
    }
  }

  fun refreshDoctorRecords() {
    forceDoctorRecords = true
    scope.launch { loadRemoteData(quiet = false) }
  }

  fun resolveToast() { toast = null }
  fun notify(message: String) { toast = message }

  fun startNewShare() {
    share = null
    accessRequest = false
  }

  fun tick(now: Long = System.currentTimeMillis()) {
    if (!authenticated || syncRunning || now - lastSyncAt < 15_000L) return
    lastSyncAt = now
    scope.launch { loadRemoteData(quiet = true) }
  }

  private suspend fun loadRemoteData(quiet: Boolean) {
    if (!authenticated || syncRunning) return
    syncRunning = true
    try {
      when (authRole) {
        "PATIENT" -> {
          val previous = share
          val sessions = api.myShares()
          val latest = sessions.firstOrNull()
          share = latest?.toSession(previous?.takeIf { it.id == latest.id }?.token)
          val pending = api.pendingShare()
          val pendingDto = if (pending.isSuccessful) pending.body() else null
          accessRequest = pendingDto != null
          if (pendingDto != null) {
            requestDoctor = listOf(pendingDto.doctorName, pendingDto.doctorOrganization)
              .filter { it.isNotBlank() }.joinToString(" · ")
            share = pendingDto.toSession(previous?.takeIf { it.id == pendingDto.id }?.token)
          }
          val note = api.pendingNotes().firstOrNull()
          pendingNote = note?.content
          pendingNoteId = note?.id
          pendingNoteDoctor = note?.doctorName.orEmpty()
          patientRecords = api.patientRecords().map { it.toPatientRecord() }
          if (authRole != "ADMIN") {
          auditEntries = api.myAudit().map { it.toAuditEntry() }
        }
        }
        "DOCTOR" -> {
          val previous = share
          val active = api.activeShares().firstOrNull()
          if (active != null) {
            share = active.toSession(previous?.takeIf { it.id == active.id }?.token)
            activeDoctor = userName
            accessRequest = false
            // Each read is audited per record on the server, so do not re-read on every 15 s poll.
            if (previous?.id != active.id || doctorRecords.isEmpty() || forceDoctorRecords) {
              doctorRecords = api.sharedRecords(active.id).map { it.toPatientRecord() }
              forceDoctorRecords = false
            }
          } else {
            doctorRecords = emptyList()
            val pending = previous?.takeIf { it.status == ShareStatus.WAITING_FOR_PATIENT }
            if (pending != null) {
              val refreshed = api.share(pending.id)
              share = refreshed.toSession()
              accessRequest = refreshed.status == "WAITING_FOR_PATIENT"
              if (refreshed.status != "WAITING_FOR_PATIENT") {
                toast = "Yêu cầu truy cập đã được bệnh nhân xử lý"
              }
            } else if (previous?.status == ShareStatus.ACTIVE) {
              share = previous.copy(status = ShareStatus.EXPIRED)
              accessRequest = false
            }
          }
          if (authRole != "ADMIN") {
          auditEntries = api.myAudit().map { it.toAuditEntry() }
        }
        }
        "ADMIN" -> {
          pendingDoctors = api.pendingDoctors()
          securityAlerts = api.alerts()
        }
      }
      if (!quiet) lastSyncAt = System.currentTimeMillis()
    } catch (error: Exception) {
      if (!quiet || (error as? HttpException)?.code() == 401) toast = errorMessage(error, "Không tải được dữ liệu máy chủ")
    } finally {
      syncRunning = false
    }
  }

  private fun requireRole(expected: String) {
    if (!authenticated || authRole != expected) {
      throw IllegalStateException("Đăng nhập bằng tài khoản " + expected + " để tiếp tục")
    }
  }

  private fun serverMessage(http: HttpException?): String? = runCatching {
    val raw = http?.response()?.errorBody()?.string().orEmpty()
    org.json.JSONObject(raw).optString("message").takeIf { it.isNotBlank() }
  }.getOrNull()

  private fun errorMessage(error: Exception, fallback: String): String {
    val http = error as? HttpException
    if (http?.code() == 401 && authenticated) {
      // Refresh already failed in ApiProvider; the server session is gone, so return to the login screen.
      signOut()
    }
    if (http != null && http.code() != 401) serverMessage(http)?.let { return it }
    return when (http?.code()) {
      401 -> "Phiên đăng nhập hết hạn · hãy đăng nhập lại"
      403 -> "Máy chủ từ chối thao tác theo quyền tài khoản"
      404 -> "Không tìm thấy dữ liệu trên máy chủ"
      409 -> "Dữ liệu đã thay đổi hoặc đã được xử lý"
      410 -> "Mã QR đã dùng hoặc hết hạn"
      429 -> "Thao tác quá nhanh · vui lòng chờ rồi thử lại"
      503 -> "Máy chủ tạm thời không gửi được email"
      423 -> "Tài khoản tạm khóa sau nhiều lần đăng nhập sai"
      else -> if (error is IllegalStateException) error.message ?: fallback else fallback + " (" + (http?.code() ?: "mạng") + ")"
    }
  }

  private fun ShareDto.toSession(retainedToken: String? = null): ShareSession {
    val mappedStatus = statusOf(status)
    val savedToken = token ?: retainedToken
    val visibleStatus = if (mappedStatus == ShareStatus.QR_READY && savedToken == null) ShareStatus.QR_EXPIRED else mappedStatus
    return ShareSession(
      id = id,
      token = savedToken,
      scopes = scopes,
      durationMinutes = durationMinutes,
      allowNotes = allowNotes,
      createdAt = createdAtEpochMs,
      qrExpiresAt = qrExpiresAtEpochMs,
      expiresAt = accessExpiresAtEpochMs,
      status = visibleStatus,
      patientName = patientName,
      doctorName = doctorName,
      doctorOrganization = doctorOrganization
    )
  }

  private fun statusOf(value: String): ShareStatus =
    runCatching { ShareStatus.valueOf(value) }.getOrDefault(ShareStatus.EXPIRED)

  private fun HealthRecordDto.toPatientRecord() =
    PatientRecord(id, scope, title, content, recordedAtEpochMs, facility, clinician, diagnosis, visitDateEpochMs)

  private fun AuditDto.toAuditEntry() =
    AuditEntry(actor, action, detail, occurredAtEpochMs, hash, device, resourceId, deviceInfo)
}

fun timeLeft(timestamp: Long?): String {
  val remaining = ((timestamp ?: 0L) - System.currentTimeMillis()).coerceAtLeast(0L) / 1_000L
  return "%02d:%02d".format(remaining / 60, remaining % 60)
}
