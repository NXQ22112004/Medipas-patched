package vn.medipass.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
  val doctorOrganization: String = "",
  /** Why the session ended: DECLINED, REVOKED_BY_PATIENT, EXPIRED, QR_CANCELLED, DOCTOR_DISABLED. */
  val closeReason: String? = null
)

/** A note the doctor sent, with the patient's decision. */
data class DoctorNoteItem(
  val id: String,
  val shareId: String,
  val patientName: String,
  val content: String,
  val status: String,
  val createdAt: Long,
  val reviewedAt: Long?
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
  /** Doctor: sessions of the last 24 h (waiting, active, closed), newest first. Survives restarts via the server. */
  var doctorSessions by mutableStateOf<List<ShareSession>>(emptyList())
    private set
  /** Doctor: the patient whose records are on screen. Never switched automatically while still readable. */
  var selectedShareId by mutableStateOf<String?>(null)
    private set
  /** Doctor: which session [doctorRecords] belong to. */
  var recordsShareId by mutableStateOf<String?>(null)
    private set
  var myNotes by mutableStateOf<List<DoctorNoteItem>>(emptyList())
    private set
  var noteSending by mutableStateOf(false)
    private set
  var claiming by mutableStateOf(false)
    private set
  /** Patient: other sessions that a doctor can still read, so they can be revoked one by one. */
  var patientActiveShares by mutableStateOf<List<ShareSession>>(emptyList())
    private set
  /** Admin: every doctor account with its status. */
  var doctorAccounts by mutableStateOf<List<DoctorReviewDto>>(emptyList())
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
  /** False after a request failed because the server could not be reached (BS2-05). */
  var online by mutableStateOf(true)
    private set
  /** Last time the server answered, shown while offline. */
  var lastOnlineAt by mutableStateOf(0L)
    private set
  /** Started with a saved login but the server cannot be reached yet; the app keeps retrying (BS2-02). */
  var reconnecting by mutableStateOf(false)
    private set
  private var retryNow = false
  /**
   * True when this app process (or a fresh ViewModel after the app was closed) starts with a saved login.
   * The screen must then be locked until the user unlocks, as after a long time in the background (BS2-03).
   */
  var needsUnlock by mutableStateOf(false)
  private var doctorSessionsLoaded = false
  private var restoring = false
  private var pendingClaimToken: String? = null
  /** One sync or claim at a time, so a background sync cannot overwrite a claim that just finished (BS-13). */
  private val syncMutex = Mutex()

  init {
    needsUnlock = tokenStore.read() != null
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
        needsUnlock = false
        online = true
        authenticated = false
        authRole = "PATIENT"
        userName = ""
        userEmail = ""
        userOrganization = null
        doctorApproved = false
        pendingNote = null
        pendingNoteId = null
        requestDoctor = ""
        activeDoctor = ""
        doctorSessions = emptyList()
        doctorSessionsLoaded = false
        selectedShareId = null
        recordsShareId = null
        myNotes = emptyList()
        patientActiveShares = emptyList()
        doctorAccounts = emptyList()
        pendingClaimToken = null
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
    restoring = true
    scope.launch {
      loading = true
      try {
        while (true) {
          try {
            applyUser(api.me())
            authenticated = true
            markOnline()
            loadRemoteData(quiet = true)
            break
          } catch (error: Exception) {
            if (isNetworkError(error) && tokenStore.read() != null) {
              // No network is not an expired login: keep the saved login and try again (BS2-02).
              if (!reconnecting) toast = "Không kết nối được máy chủ · MediPass sẽ tự vào lại khi có mạng"
              reconnecting = true
              online = false
              loading = false
              retryNow = false
              for (i in 0 until 50) {
                if (retryNow || tokenStore.read() == null) break
                delay(100)
              }
              if (tokenStore.read() == null) break
              loading = true
              continue
            }
            tokenStore.clear()
            needsUnlock = false
            pendingClaimToken = null
            toast = "Phiên đăng nhập đã hết hạn · hãy đăng nhập lại"
            break
          }
        }
      } finally {
        loading = false
        restoring = false
        reconnecting = false
      }
      // A QR scanned while the session was still being restored (e.g. the screen was recreated) is sent now (BS-03).
      pendingClaimToken?.let { token ->
        pendingClaimToken = null
        if (authenticated) requestAccess(token)
      }
    }
  }

  /** "Thử lại ngay" on the reconnect screen. */
  fun retryConnection() {
    retryNow = true
  }

  /** "Đăng nhập tài khoản khác" on the reconnect screen: forget the saved login on this device. */
  fun forgetSavedLogin() {
    tokenStore.clear()
    needsUnlock = false
    pendingClaimToken = null
    retryNow = true
  }

  private fun markOnline() {
    online = true
    lastOnlineAt = System.currentTimeMillis()
  }

  private fun isNetworkError(error: Exception): Boolean =
    error is java.io.IOException || ((error as? HttpException)?.code() ?: 0) >= 500

  private fun applyUser(user: vn.medipass.app.data.api.UserDto) {
    authRole = user.role
    userName = user.displayName
    activeDoctor = user.displayName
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

  /** Doctor: sends a scanned or typed share code. Returns false when the code was not even sent. */
  fun requestAccess(rawToken: String?, onDone: (Boolean) -> Unit = {}) {
    val token = DoctorSessions.normalizeToken(rawToken)
    if (token == null) {
      toast = "Mã chia sẻ trống hoặc không hợp lệ"
      onDone(false)
      return
    }
    if (!authenticated && restoring) {
      pendingClaimToken = token
      toast = "Đang khôi phục phiên đăng nhập · mã sẽ được gửi ngay sau đó"
      onDone(false)
      return
    }
    if (claiming) return
    claiming = true
    scope.launch {
      var sent = false
      try {
        requireRole("DOCTOR")
        syncMutex.withLock {
          val result = api.claim(TokenBody(token))
          val claimed = api.share(result.shareId).toSession()
          doctorSessions = listOf(claimed) + doctorSessions.filter { it.id != claimed.id }
          doctorSessionsLoaded = true
        }
        sent = true
        markOnline()
        toast = "Đã gửi yêu cầu · chờ bệnh nhân xác nhận trên điện thoại của họ"
      } catch (error: Exception) {
        toast = if (isNetworkError(error)) {
          // The code never reached the server, so it is still valid (BS2-04).
          online = false
          "Không kết nối được máy chủ · mã vẫn dùng được, hãy bấm Gửi mã lại khi có mạng"
        } else {
          errorMessage(error, "Máy chủ từ chối mã chia sẻ")
        }
      } finally {
        claiming = false
        onDone(sent)
      }
    }
  }

  /** Doctor: chooses which patient's records are on screen. */
  fun selectDoctorShare(shareId: String) {
    if (selectedShareId == shareId && recordsShareId == shareId) return
    selectedShareId = shareId
    doctorRecords = emptyList()
    recordsShareId = null
    scope.launch { loadSelectedRecords() }
  }

  /** Doctor: (re)loads the records of the selected patient, waiting for a running sync instead of skipping. */
  private suspend fun loadSelectedRecords() {
    val shareId = selectedShareId ?: return
    try {
      syncMutex.withLock {
        val session = doctorSessions.firstOrNull { it.id == shareId }
        if (session == null || !DoctorSessions.isReadable(session, System.currentTimeMillis())) {
          doctorRecords = emptyList()
          recordsShareId = null
          return
        }
        doctorRecords = api.sharedRecords(shareId).map { it.toPatientRecord() }
        recordsShareId = shareId
      }
    } catch (error: Exception) {
      toast = errorMessage(error, "Không tải được hồ sơ bệnh nhân")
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

  /** Patient: ends one specific session (there can be several doctors at once). */
  fun revokeShareById(shareId: String) {
    scope.launch {
      try {
        requireRole("PATIENT")
        api.revokeShare(shareId)
        toast = "Đã thu hồi quyền xem của bác sĩ"
        loadRemoteData(quiet = true)
      } catch (error: Exception) {
        toast = errorMessage(error, "Không thể thu hồi phiên")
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

  /**
   * Doctor: sends a note to one chosen session. The button is locked while sending and [onSent] clears the
   * text box only after the server accepted it, so a slow network cannot create duplicates (BS-06).
   */
  fun addDoctorNote(shareId: String?, note: String, onSent: () -> Unit = {}) {
    if (noteSending) return
    val target = doctorSessions.firstOrNull { it.id == shareId }
    DoctorSessions.noteProblem(note, target, System.currentTimeMillis())?.let {
      toast = it
      return
    }
    noteSending = true
    scope.launch {
      try {
        api.submitNote(target!!.id, NoteBody(note.trim()))
        toast = "Đã gửi ghi chú cho " + DoctorSessions.patientLabel(target) + " · chờ bệnh nhân duyệt"
        onSent()
        myNotes = api.myNotes().map { it.toNoteItem() }
      } catch (error: Exception) {
        toast = errorMessage(error, "Không gửi được ghi chú")
      } finally {
        noteSending = false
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
    scope.launch { loadSelectedRecords() }
  }

  fun resolveToast() { toast = null }

  fun showMessage(message: String) { toast = message }
  fun notify(message: String) { toast = message }

  fun startNewShare() {
    share = null
    accessRequest = false
  }

  fun tick(now: Long = System.currentTimeMillis()) {
    // While offline, check again sooner so the doctor sees the network come back (BS2-05).
    val interval = if (online) 15_000L else 5_000L
    if (!authenticated || syncMutex.isLocked || now - lastSyncAt < interval) return
    lastSyncAt = now
    scope.launch { loadRemoteData(quiet = true) }
  }

  private suspend fun loadRemoteData(quiet: Boolean) {
    if (!authenticated || !syncMutex.tryLock()) return
    try {
      when (authRole) {
        "PATIENT" -> {
          val previous = share
          val sessions = api.myShares()
          val latest = sessions.firstOrNull()
          share = latest?.toSession(previous?.takeIf { it.id == latest.id }?.token)
          // With several doctors allowed at once, every readable session must stay visible and revocable.
          patientActiveShares = sessions.drop(1).filter { it.status == "ACTIVE" }.map { it.toSession() }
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
          // The server keeps the doctor's waiting/active/closed sessions, so nothing is lost on rotation or restart (BS-03).
          val sessions = api.doctorShares().map { it.toSession() }
          val changes = if (doctorSessionsLoaded) DoctorSessions.transitions(doctorSessions, sessions) else emptyList()
          doctorSessions = sessions
          doctorSessionsLoaded = true
          val now = System.currentTimeMillis()
          val selected = DoctorSessions.chooseSelected(selectedShareId, sessions, now)
          selectedShareId = selected
          if (selected == null) {
            doctorRecords = emptyList()
            recordsShareId = null
          } else if (recordsShareId != selected) {
            // Each read is audited per record on the server, so records are not re-read on every 15 s poll.
            doctorRecords = api.sharedRecords(selected).map { it.toPatientRecord() }
            recordsShareId = selected
          }
          myNotes = api.myNotes().map { it.toNoteItem() }
          if (changes.isNotEmpty()) toast = changes.joinToString("\n")
          if (authRole != "ADMIN") {
          auditEntries = api.myAudit().map { it.toAuditEntry() }
        }
        }
        "ADMIN" -> {
          doctorAccounts = api.allDoctors()
          pendingDoctors = doctorAccounts.filter { it.status == "PENDING" || (it.status.isBlank() && !it.doctorApproved) }
          securityAlerts = api.alerts()
        }
      }
      if (!quiet) lastSyncAt = System.currentTimeMillis()
      markOnline()
    } catch (error: Exception) {
      if (isNetworkError(error)) online = false
      if (!quiet || (error as? HttpException)?.code() == 401) toast = errorMessage(error, "Không tải được dữ liệu máy chủ")
    } finally {
      syncMutex.unlock()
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
    if (error is java.io.IOException) {
      online = false
      return "Không kết nối được máy chủ · kiểm tra wifi/4G rồi thử lại"
    }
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
      doctorOrganization = doctorOrganization,
      closeReason = closeReason
    )
  }

  private fun statusOf(value: String): ShareStatus =
    runCatching { ShareStatus.valueOf(value) }.getOrDefault(ShareStatus.EXPIRED)

  private fun HealthRecordDto.toPatientRecord() =
    PatientRecord(id, scope, title, content, recordedAtEpochMs, facility, clinician, diagnosis, visitDateEpochMs)

  private fun vn.medipass.app.data.api.NoteDto.toNoteItem() =
    DoctorNoteItem(id, shareId, patientName, content, status, createdAtEpochMs, reviewedAtEpochMs)

  private fun AuditDto.toAuditEntry() =
    AuditEntry(actor, action, detail, occurredAtEpochMs, hash, device, resourceId, deviceInfo)
}

fun timeLeft(timestamp: Long?): String {
  val remaining = ((timestamp ?: 0L) - System.currentTimeMillis()).coerceAtLeast(0L) / 1_000L
  return "%02d:%02d".format(remaining / 60, remaining % 60)
}
