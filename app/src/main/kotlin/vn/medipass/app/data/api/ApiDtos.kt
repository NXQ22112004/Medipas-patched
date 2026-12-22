package vn.medipass.app.data.api

data class LoginBody(val email: String, val password: String)
data class SendOtpBody(val email: String)
data class RegisterBody(val email: String, val code: String, val displayName: String, val password: String, val role: String, val organization: String?)
data class UserDto(
  val id: String = "",
  val email: String = "",
  val displayName: String = "",
  val organization: String? = null,
  val role: String = "PATIENT",
  val doctorApproved: Boolean = false
)
data class LoginDto(
  val accessToken: String = "",
  val tokenType: String = "Bearer",
  val expiresAtEpochMs: Long = 0,
  val refreshToken: String = "",
  val refreshExpiresAtEpochMs: Long = 0,
  val user: UserDto = UserDto()
)
data class RefreshBody(val refreshToken: String)
data class RefreshDto(
  val accessToken: String = "",
  val tokenType: String = "Bearer",
  val expiresAtEpochMs: Long = 0,
  val refreshToken: String = "",
  val refreshExpiresAtEpochMs: Long = 0
)
data class CreateRecordBody(val scope: String, val title: String, val content: String, val facility: String? = null, val clinician: String? = null, val diagnosis: String? = null, val visitDateEpochMs: Long? = null)
data class CreateShareBody(val scopes: List<String>, val durationMinutes: Int, val allowNotes: Boolean)
data class ShareDto(
  val id: String = "",
  val token: String? = null,
  val scopes: List<String> = emptyList(),
  val durationMinutes: Int = 30,
  val allowNotes: Boolean = false,
  val createdAtEpochMs: Long = 0,
  val qrExpiresAtEpochMs: Long = 0,
  val accessExpiresAtEpochMs: Long? = null,
  val status: String = "QR_READY",
  val patientName: String = "",
  val doctorName: String = "",
  val doctorOrganization: String = "",
  val closeReason: String? = null
)
data class TokenBody(val token: String)
data class ClaimDto(val shareId: String = "", val status: String = "", val claimedAtEpochMs: Long = 0)
data class DecisionBody(val approved: Boolean)
data class DecisionDto(val shareId: String = "", val status: String = "", val accessExpiresAtEpochMs: Long? = null)
data class HealthRecordDto(
  val id: String = "",
  val scope: String = "",
  val title: String = "",
  val content: String = "",
  val recordedAtEpochMs: Long = 0,
  val facility: String? = null,
  val clinician: String? = null,
  val diagnosis: String? = null,
  val visitDateEpochMs: Long? = null
)
data class NoteBody(val content: String)
data class NoteReviewBody(val approved: Boolean)
data class NoteDto(
  val id: String = "",
  val shareId: String = "",
  val doctorName: String = "",
  val content: String = "",
  val status: String = "",
  val createdAtEpochMs: Long = 0,
  val patientName: String = "",
  val reviewedAtEpochMs: Long? = null
)
data class AuditDto(
  val id: Long = 0,
  val actor: String = "",
  val action: String = "",
  val detail: String = "",
  val device: String = "",
  val deviceInfo: String = "unknown",
  val resourceId: String = "",
  val occurredAtEpochMs: Long = 0,
  val previousHash: String = "",
  val hash: String = ""
)
data class DoctorReviewDto(
  val id: String = "",
  val email: String = "",
  val displayName: String = "",
  val organization: String? = null,
  val doctorApproved: Boolean = false,
  /** PENDING, APPROVED or DISABLED */
  val status: String = ""
)
data class SecurityAlertDto(
  val action: String = "",
  val detail: String = "",
  val occurredAtEpochMs: Long = 0,
  val label: String? = null,
  val accountEmail: String? = null,
  val accountName: String? = null,
  val device: String? = null
)

data class AccountAdminDto(
  val id: String = "",
  val email: String = "",
  val displayName: String = "",
  val role: String = "",
  val status: String = "",
  val lockedUntilEpochMs: Long? = null
)
data class IntegrityDto(
  val valid: Boolean = false,
  val brokenAtEventId: Long? = null,
  val checkedEvents: Long = 0,
  val summary: String = ""
)
