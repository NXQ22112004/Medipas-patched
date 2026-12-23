package vn.medipass.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
import vn.medipass.app.data.api.RefreshBody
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

  /** Admin: every account, to find and unlock one that is locked after wrong passwords (AD-05). */
  var accounts by mutableStateOf<List<vn.medipass.app.data.api.AccountAdminDto>>(emptyList())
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

  /** A closed session the patient has dismissed with "Tạo phiên chia sẻ mới"; polling must not bring it back (BN-01). */
  private var dismissedShareId: String? = null

  /** One request at a time for each button that changes data, so a double tap acts once. */
  var busy by mutableStateOf<String?>(null)
    private set

  /** Work of the signed-in account; cancelled as a whole by [signOut]. */
  private var sessionJob: Job = SupervisorJob(scope.coroutineContext[Job])
  private var logoutJob: Job? = null

  private fun rethrowCancellation(error: Exception) {
    if (error is kotlinx.coroutines.CancellationException) throw error
  }

  private inline fun guarded(action: String, crossinline block: suspend () -> Unit) {
    if (busy != null) return
    busy = action
    scope.launch(sessionJob) {
      try {
        block()
      } finally {
        busy = null
      }
    }
  }
  private var restoring = false
  private var pendingClaimToken: String? = null
  /** One sync or claim at a time, so a background sync cannot overwrite a claim that just finished (BS-13). */
  private val syncMutex = Mutex()

  init {
    needsUnlock = tokenStore.read() != null
    restoreSession()
  }

  fun signIn(email: String, password: String) {
    if (loading) return
    scope.launch(sessionJob) {
      loading = true
      try {
        // The server signs out this whole phone, so a late sign-out must not hit the new login.
        withTimeoutOrNull(5_000) { logoutJob?.join() }
        logoutJob?.cancel()
        val response = api.login(LoginBody(email.trim(), password))
        tokenStore.save(response.accessToken, response.refreshToken)
        applyUser(response.user)
        authenticated = true
        loadRemoteData(quiet = false, wait = true)
        toast = "Đã đăng nhập · vai trò do máy chủ xác định"
      } catch (error: Exception) {
        rethrowCancellation(error)
        tokenStore.clear()
        toast = if ((error as? HttpException)?.code() == 401) "Email hoặc mật khẩu không đúng"
          else errorMessage(error, "Không thể đăng nhập vào MediPass API")
      } finally {
        loading = false
      }
    }
  }

  fun sendRegistrationOtp(email: String, onResult: (OtpSendResult) -> Unit = {}) {
    scope.launch(sessionJob) {
      try {
        val response = api.sendRegistrationOtp(SendOtpBody(email.trim()))
        if (!response.isSuccessful) throw HttpException(response)
        toast = "Đã gửi yêu cầu · mã OTP sẽ tới email trong giây lát"
        onResult(OtpSendResult.SENT)
      } catch (error: Exception) {
        rethrowCancellation(error)
        if (error is HttpException && error.code() == 429) {
          toast = "Mã vừa được gửi · hãy kiểm tra email (cả mục Spam) hoặc chờ 1 phút để gửi lại"
          onResult(OtpSendResult.WAIT)
        } else {
          toast = errorMessage(error, "Không gửi được OTP · kiểm tra kết nối hoặc cấu hình SMTP")
          onResult(OtpSendResult.FAILED)
        }
      }
    }
  }

  fun registerAccount(email: String, code: String, displayName: String, password: String, role: String, organization: String?, onResult: (Boolean) -> Unit = {}) {
    guarded("register") {
      try {
        api.register(RegisterBody(email.trim(), code.trim(), displayName.trim(), password, role, organization?.trim()?.ifBlank { null }))
        toast = if (role == "DOCTOR") "Đăng ký thành công · chờ admin duyệt trước khi đăng nhập" else "Đăng ký thành công · hãy đăng nhập"
        onResult(true)
      } catch (error: Exception) {
        rethrowCancellation(error)
        toast = errorMessage(error, "Không đăng ký được tài khoản")
        onResult(false)
      }
    }
  }

  /**
   * Leaves the account at once, also without a network. Everything still running for this account is cancelled
   * first, so a late answer cannot put its health data on the next user's screen (BN2-09).
   */
  fun signOut() {
    val access = tokenStore.read()
    val refresh = tokenStore.readRefreshToken()
    sessionJob.cancel()
    sessionJob = SupervisorJob(scope.coroutineContext[Job])
    tokenStore.clear()
    busy = null
    dismissedShareId = null
    accounts = emptyList()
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
    if (access == null) return
    logoutJob = scope.launch {
      try {
        if (api.logout("Bearer $access").code() == 401 && refresh != null) {
          api.logout("Bearer " + api.refresh(RefreshBody(refresh)).accessToken)
        }
      } catch (error: Exception) {
        // The login is already gone from this phone even when the server cannot be told.
      }
    }
  }

  private fun restoreSession() {
    if (tokenStore.read() == null) return
    restoring = true
    scope.launch(sessionJob) {
      loading = true
      try {
        while (true) {
          try {
            applyUser(api.me())
            authenticated = true
            markOnline()
            loadRemoteData(quiet = true, wait = true)
            break
          } catch (error: Exception) {
            rethrowCancellation(error)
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
    guarded("createShare") {
      try {
        requireRole("PATIENT")
        // Not while a poll runs: its older answer would erase the new QR, and the code is sent only once (BN2-10).
        syncMutex.withLock {
          val created = api.createShare(CreateShareBody(scopes, durationMinutes, allowNotes))
          created.token?.let { code -> tokenStore.saveShareCode(created.id, code, created.qrExpiresAtEpochMs) }
          dismissedShareId = null
          share = created.toSession()
          accessRequest = false
        }
        toast = "Mã chia sẻ đã được máy chủ tạo · token chỉ trả một lần"
        // The QR is on screen already; refresh in the background so "Hủy mã QR" works at once.
        scope.launch(sessionJob) { loadRemoteData(quiet = true, wait = true) }
      } catch (error: Exception) {
        rethrowCancellation(error)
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
    scope.launch(sessionJob) {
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
        rethrowCancellation(error)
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
    scope.launch(sessionJob) { loadSelectedRecords() }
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
      rethrowCancellation(error)
      toast = errorMessage(error, "Không tải được hồ sơ bệnh nhân")
    }
  }

  /** [shareId] is the request the patient was looking at when asked for the fingerprint, not whatever came later (BN2-12). */
  fun approveAccess(shareId: String? = share?.id) {
    if (shareId == null) return
    guarded("approveAccess") {
      try {
        requireRole("PATIENT")
        api.decideShare(shareId, DecisionBody(true))
        accessRequest = false
        toast = "Máy chủ đã cấp quyền trong phạm vi và thời hạn đã chọn"
        loadRemoteData(quiet = true, wait = true)
      } catch (error: Exception) {
        rethrowCancellation(error)
        toast = errorMessage(error, "Không thể xác nhận yêu cầu")
      }
    }
  }

  fun declineAccess() {
    val current = share ?: return
    guarded("declineAccess") {
      try {
        api.decideShare(current.id, DecisionBody(false))
        accessRequest = false
        share = current.copy(status = ShareStatus.REVOKED)
        toast = "Máy chủ đã ghi nhận từ chối"
        loadRemoteData(quiet = true, wait = true)
      } catch (error: Exception) {
        rethrowCancellation(error)
        toast = errorMessage(error, "Không thể từ chối yêu cầu")
      }
    }
  }

  /** Patient: ends one specific session (there can be several doctors at once). */
  fun revokeShareById(shareId: String) {
    guarded("revokeShareById") {
      try {
        requireRole("PATIENT")
        api.revokeShare(shareId)
        toast = "Đã thu hồi quyền xem của bác sĩ"
        loadRemoteData(quiet = true, wait = true)
      } catch (error: Exception) {
        rethrowCancellation(error)
        toast = errorMessage(error, "Không thể thu hồi phiên")
      }
    }
  }

  fun revokeShare(shareId: String? = share?.id) {
    if (shareId == null) return
    guarded("revokeShare") {
      try {
        api.revokeShare(shareId)
        share?.takeIf { it.id == shareId }?.let {
          accessRequest = false
          share = it.copy(status = ShareStatus.REVOKED)
        }
        toast = "Quyền truy cập đã bị thu hồi trên máy chủ"
        loadRemoteData(quiet = true, wait = true)
      } catch (error: Exception) {
        rethrowCancellation(error)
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
    scope.launch(sessionJob) {
      try {
        api.submitNote(target!!.id, NoteBody(note.trim()))
        toast = "Đã gửi ghi chú cho " + DoctorSessions.patientLabel(target) + " · chờ bệnh nhân duyệt"
        onSent()
        myNotes = api.myNotes().map { it.toNoteItem() }
      } catch (error: Exception) {
        rethrowCancellation(error)
        toast = errorMessage(error, "Không gửi được ghi chú")
      } finally {
        noteSending = false
      }
    }
  }

  fun approveNote(approved: Boolean) {
    val noteId = pendingNoteId ?: return
    guarded("approveNote") {
      try {
        api.reviewNote(noteId, NoteReviewBody(approved))
        pendingNote = null
        pendingNoteId = null
        toast = if (approved) "Ghi chú đã được duyệt và lưu vào hồ sơ" else "Đã từ chối ghi chú"
        loadRemoteData(quiet = true, wait = true)
      } catch (error: Exception) {
        rethrowCancellation(error)
        toast = errorMessage(error, "Không xử lý được ghi chú")
      }
    }
  }

  fun approveDoctor(doctorId: String, approved: Boolean) {
    guarded("approveDoctor") {
      try {
        api.decideDoctor(doctorId, DecisionBody(approved))
        toast = if (approved) "Máy chủ đã duyệt tài khoản bác sĩ" else "Máy chủ đã từ chối tài khoản bác sĩ"
        loadRemoteData(quiet = true, wait = true)
      } catch (error: Exception) {
        rethrowCancellation(error)
        toast = errorMessage(error, "Không thể cập nhật tài khoản bác sĩ")
      }
    }
  }

  fun unlockAccount(accountId: String) {
    guarded("unlockAccount") {
      try {
        api.unlockAccount(accountId)
        toast = "Đã mở khóa tài khoản · người dùng đăng nhập lại được ngay"
        loadRemoteData(quiet = true, wait = true)
      } catch (error: Exception) {
        rethrowCancellation(error)
        if (isNetworkError(error)) online = false
        toast = errorMessage(error, "Không mở khóa được tài khoản")
      }
    }
  }

  fun verifyIntegrity() {
    guarded("verifyIntegrity") {
      try {
        val result = api.verifyAudit()
        integrityResult = result.valid
        integritySummary = result.summary + " · " + result.checkedEvents + " bản ghi"
        toast = result.summary
        if (authRole != "ADMIN") {
          auditEntries = api.myAudit().map { it.toAuditEntry() }
        }
      } catch (error: Exception) {
        rethrowCancellation(error)
        toast = errorMessage(error, "Không kiểm tra được chuỗi HMAC")
      }
    }
  }

  /**
   * Adds a record, or changes it when [recordId] is given. [onSaved] runs only after the server accepted it, so the
   * form keeps what was typed when the network or the server says no (BN-03), and a double tap saves once.
   */
  fun savePatientRecord(
    recordId: String?, scopeName: String, title: String, content: String, facility: String? = null,
    clinician: String? = null, diagnosis: String? = null, visitDateEpochMs: Long? = null, onSaved: () -> Unit = {}
  ) {
    guarded("saveRecord") {
      try {
        requireRole("PATIENT")
        val body = CreateRecordBody(scopeName, title.trim(), content.trim(), facility, clinician, diagnosis, visitDateEpochMs)
        if (recordId == null) api.createPatientRecord(body) else api.updatePatientRecord(recordId, body)
        markOnline()
        toast = if (recordId == null) "Hồ sơ đã được lưu mã hóa trên máy chủ" else "Đã lưu thay đổi của hồ sơ"
        onSaved()
        refreshPatientRecords()
      } catch (error: Exception) {
        rethrowCancellation(error)
        if (isNetworkError(error)) online = false
        toast = errorMessage(error, "Không lưu được hồ sơ")
      }
    }
  }

  fun createPatientRecord(scopeName: String, title: String, content: String, facility: String? = null, clinician: String? = null, diagnosis: String? = null, visitDateEpochMs: Long? = null) =
    savePatientRecord(null, scopeName, title, content, facility, clinician, diagnosis, visitDateEpochMs)

  /** Removes a record the patient added by mistake (BN-04). */
  fun deletePatientRecord(recordId: String, onDeleted: () -> Unit = {}) {
    guarded("deleteRecord") {
      try {
        val response = api.deletePatientRecord(recordId)
        if (!response.isSuccessful && response.code() != 404) throw retrofit2.HttpException(response)
        toast = "Đã xóa hồ sơ"
        onDeleted()
        refreshPatientRecords()
      } catch (error: Exception) {
        rethrowCancellation(error)
        if (isNetworkError(error)) online = false
        toast = errorMessage(error, "Không xóa được hồ sơ")
      }
    }
  }

  /** The change is already stored: a failed reload must not be reported as a failed save (BN2-13). */
  private suspend fun refreshPatientRecords() {
    try {
      syncMutex.withLock { patientRecords = api.patientRecords().map { it.toPatientRecord() } }
    } catch (error: Exception) {
      rethrowCancellation(error)
      if (isNetworkError(error)) online = false
    }
  }

  fun refreshDoctorRecords() {
    scope.launch(sessionJob) { loadSelectedRecords() }
  }

  fun resolveToast() { toast = null }

  fun showMessage(message: String) { toast = message }
  fun notify(message: String) { toast = message }

  fun startNewShare() {
    dismissedShareId = share?.id
    share = null
    accessRequest = false
  }

  /** Cancels a QR that has not been scanned yet. */
  fun cancelQr() {
    val current = share ?: return
    guarded("cancelQr") {
      try {
        api.revokeShare(current.id)
        tokenStore.clearShareCode()
        dismissedShareId = current.id
        share = null
        toast = "Đã hủy mã QR · mã cũ không dùng được nữa"
        loadRemoteData(quiet = true, wait = true)
      } catch (error: Exception) {
        rethrowCancellation(error)
        if (isNetworkError(error)) online = false
        toast = errorMessage(error, "Không hủy được mã QR")
      }
    }
  }

  fun tick(now: Long = System.currentTimeMillis()) {
    // While offline, check again sooner so the doctor sees the network come back (BS2-05).
    val interval = if (online) 15_000L else 5_000L
    if (!authenticated || syncMutex.isLocked || now - lastSyncAt < interval) return
    lastSyncAt = now
    scope.launch(sessionJob) { loadRemoteData(quiet = true) }
  }

  /** [wait]: after an action, wait for a running poll instead of skipping, or its older answer stays on screen (BN2-10). */
  private suspend fun loadRemoteData(quiet: Boolean, wait: Boolean = false) {
    if (!authenticated) return
    if (wait) syncMutex.lock() else if (!syncMutex.tryLock()) return
    try {
      when (authRole) {
        "PATIENT" -> {
          val previous = share
          val sessions = api.myShares()
          val latest = sessions.firstOrNull()
          share = latest?.takeIf { it.id != dismissedShareId }
            ?.toSession(previous?.takeIf { it.id == latest.id }?.token ?: tokenStore.readShareCode(latest.id))
          if (latest?.status != "QR_READY") tokenStore.clearShareCode()
          // With several doctors allowed at once, every readable session must stay visible and revocable.
          val pending = api.pendingShare()
          val pendingDto = if (pending.isSuccessful) pending.body() else null
          accessRequest = pendingDto != null
          if (pendingDto != null) {
            requestDoctor = listOf(pendingDto.doctorName, pendingDto.doctorOrganization)
              .filter { it.isNotBlank() }.joinToString(" · ")
            share = pendingDto.toSession(previous?.takeIf { it.id == pendingDto.id }?.token)
          }
          // Everything readable that is not the session on screen, also when a waiting request took its place (BN2-11).
          patientActiveShares = sessions.filter { it.status == "ACTIVE" && it.id != share?.id }.map { it.toSession() }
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
          accounts = runCatching { api.allAccounts() }.getOrDefault(accounts)
        }
      }
      if (!quiet) lastSyncAt = System.currentTimeMillis()
      markOnline()
    } catch (error: Exception) {
      rethrowCancellation(error)
      if (isNetworkError(error)) online = false
      if (!quiet || (error as? HttpException)?.code() == 401) toast = errorMessage(error, "Không tải được dữ liệu máy chủ")
    } finally {
      syncMutex.unlock()
    }
  }

  private fun requireRole(expected: String) {
    if (!authenticated || authRole != expected) {
      throw IllegalStateException("Đăng nhập bằng tài khoản " + roleLabel(expected).lowercase() + " để tiếp tục")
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

/** Vietnamese names for the codes the server uses (BN-07, BN-08, AD-04). */
fun roleLabel(role: String): String = when (role) {
  "PATIENT" -> "Bệnh nhân"
  "DOCTOR" -> "Bác sĩ"
  "ADMIN" -> "Quản trị viên"
  else -> role
}

fun shareStatusLabel(status: ShareStatus?): String = when (status) {
  null -> "Chưa có phiên"
  ShareStatus.QR_READY -> "Mã QR đang chờ quét"
  ShareStatus.WAITING_FOR_PATIENT -> "Chờ bạn đồng ý"
  ShareStatus.ACTIVE -> "Đang mở"
  ShareStatus.REVOKED -> "Đã đóng"
  ShareStatus.EXPIRED -> "Đã hết hạn"
  ShareStatus.QR_EXPIRED -> "Mã QR đã hết hạn"
}

fun accountStatusLabel(status: String): String = when (status) {
  "ACTIVE", "APPROVED" -> "Đang hoạt động"
  "PENDING" -> "Chờ duyệt"
  "DISABLED" -> "Đã khóa / thu hồi"
  "LOCKED" -> "Tạm khóa do sai mật khẩu"
  else -> status
}

fun auditActionLabel(action: String): String = when (action) {
  "LOGIN_SUCCESS" -> "Đăng nhập"
  "LOGIN_FAILED" -> "Đăng nhập sai"
  "LOGOUT" -> "Đăng xuất"
  "ACCOUNT_LOCKED" -> "Tài khoản bị khóa tạm thời"
  "ACCOUNT_UNLOCKED" -> "Admin mở khóa tài khoản"
  "ACCOUNT_REGISTERED" -> "Tạo tài khoản"
  "REFRESH_TOKEN_REUSE" -> "Phiên đăng nhập bị dùng lại bất thường"
  "HEALTH_RECORD_CREATED" -> "Thêm hồ sơ"
  "HEALTH_RECORD_UPDATED" -> "Sửa hồ sơ"
  "HEALTH_RECORD_DELETED" -> "Xóa hồ sơ"
  "HEALTH_RECORD_READ" -> "Bác sĩ xem hồ sơ"
  "SHARE_CREATED" -> "Tạo mã chia sẻ"
  "SHARE_CLAIMED" -> "Bác sĩ quét mã"
  "SHARE_APPROVED" -> "Đồng ý chia sẻ"
  "SHARE_DECLINED" -> "Từ chối chia sẻ"
  "SHARE_REVOKED" -> "Thu hồi quyền xem"
  "SHARE_EXPIRED" -> "Phiên chia sẻ hết hạn"
  "SHARE_SUPERSEDED" -> "Phiên cũ được thay bằng phiên mới"
  "NOTE_SUBMITTED" -> "Bác sĩ gửi ghi chú"
  "NOTE_APPROVED" -> "Duyệt ghi chú"
  "NOTE_REJECTED" -> "Từ chối ghi chú"
  "QR_REJECTED" -> "Mã chia sẻ không hợp lệ"
  "QR_RATE_LIMITED" -> "Nhập sai mã chia sẻ quá nhiều lần"
  "DOCTOR_APPROVED" -> "Duyệt tài khoản bác sĩ"
  "DOCTOR_REJECTED" -> "Từ chối / thu hồi tài khoản bác sĩ"
  "DEMO_DATA_SEEDED" -> "Tạo dữ liệu mẫu"
  else -> action.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}

enum class OtpSendResult { SENT, WAIT, FAILED }
