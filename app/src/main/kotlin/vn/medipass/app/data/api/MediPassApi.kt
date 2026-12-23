package vn.medipass.app.data.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.PUT
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path

interface MediPassApi {
  @POST("api/auth/login")
  suspend fun login(@Body request: LoginBody): LoginDto

  @POST("api/auth/refresh")
  suspend fun refresh(@Body request: RefreshBody): RefreshDto

  @POST("api/auth/register/otp")
  suspend fun sendRegistrationOtp(@Body request: SendOtpBody): Response<Unit>

  @POST("api/auth/register")
  suspend fun register(@Body request: RegisterBody): UserDto

  @GET("api/auth/me")
  suspend fun me(): UserDto

  @POST("api/auth/logout")
  suspend fun logout(@Header("Authorization") authorization: String): Response<Unit>

  @GET("api/records")
  suspend fun patientRecords(): List<HealthRecordDto>

  @POST("api/records")
  suspend fun createPatientRecord(@Body request: CreateRecordBody): HealthRecordDto

  @PUT("api/records/{recordId}")
  suspend fun updatePatientRecord(@Path("recordId") recordId: String, @Body request: CreateRecordBody): HealthRecordDto

  @DELETE("api/records/{recordId}")
  suspend fun deletePatientRecord(@Path("recordId") recordId: String): Response<Unit>

  @POST("api/shares")
  suspend fun createShare(@Body request: CreateShareBody): ShareDto

  @POST("api/shares/claim")
  suspend fun claim(@Body request: TokenBody): ClaimDto

  @GET("api/shares/{shareId}")
  suspend fun share(@Path("shareId") shareId: String): ShareDto

  @GET("api/shares/pending")
  suspend fun pendingShare(): Response<ShareDto>

  @GET("api/shares/mine")
  suspend fun myShares(): List<ShareDto>

  @GET("api/shares/active")
  suspend fun activeShares(): List<ShareDto>

  /** Doctor: waiting, active and recently closed sessions of the last 24 hours. */
  @GET("api/shares/doctor")
  suspend fun doctorShares(): List<ShareDto>

  /** Doctor: own notes with the patient's decision. */
  @GET("api/shares/notes/mine")
  suspend fun myNotes(): List<NoteDto>

  @POST("api/shares/{shareId}/decision")
  suspend fun decideShare(@Path("shareId") shareId: String, @Body request: DecisionBody): DecisionDto

  @POST("api/shares/{shareId}/revoke")
  suspend fun revokeShare(@Path("shareId") shareId: String): ShareDto

  @GET("api/shares/{shareId}/records")
  suspend fun sharedRecords(@Path("shareId") shareId: String): List<HealthRecordDto>

  @POST("api/shares/{shareId}/notes")
  suspend fun submitNote(@Path("shareId") shareId: String, @Body request: NoteBody): NoteDto

  @GET("api/shares/notes/pending")
  suspend fun pendingNotes(): List<NoteDto>

  @PATCH("api/shares/notes/{noteId}")
  suspend fun reviewNote(@Path("noteId") noteId: String, @Body request: NoteReviewBody): NoteDto

  @GET("api/audit")
  suspend fun myAudit(): List<AuditDto>

  @GET("api/admin/doctors")
  suspend fun allDoctors(): List<DoctorReviewDto>

  @GET("api/admin/doctors/pending")
  suspend fun pendingDoctors(): List<DoctorReviewDto>

  @POST("api/admin/doctors/{doctorId}/decision")
  suspend fun decideDoctor(@Path("doctorId") doctorId: String, @Body request: DecisionBody): DoctorReviewDto

  @GET("api/admin/alerts")
  suspend fun alerts(): List<SecurityAlertDto>

  @GET("api/admin/accounts")
  suspend fun allAccounts(): List<AccountAdminDto>

  @POST("api/admin/accounts/{accountId}/unlock")
  suspend fun unlockAccount(@Path("accountId") accountId: String): AccountAdminDto

  @POST("api/admin/audit/verify")
  suspend fun verifyAudit(): IntegrityDto
}
