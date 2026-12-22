package vn.medipass.app.data

/**
 * Pure rules for the doctor's side of the app, kept free of Android types so they can be unit tested.
 * They answer: which sessions can be read right now, which patient is selected, and what to tell the
 * doctor when a session changes state (approved, declined, revoked, expired).
 */
object DoctorSessions {
  fun isReadable(session: ShareSession, now: Long): Boolean =
    session.status == ShareStatus.ACTIVE && session.expiresAt != null && session.expiresAt > now

  fun active(sessions: List<ShareSession>, now: Long): List<ShareSession> =
    sessions.filter { isReadable(it, now) }

  fun waiting(sessions: List<ShareSession>): List<ShareSession> =
    sessions.filter { it.status == ShareStatus.WAITING_FOR_PATIENT }

  /**
   * Keeps the patient the doctor chose for as long as that session is readable. A new patient approving
   * never takes over the screen (BS-01). With exactly one readable session it is chosen automatically;
   * with several and no valid choice the doctor must pick.
   */
  fun chooseSelected(currentId: String?, sessions: List<ShareSession>, now: Long): String? {
    val readable = active(sessions, now)
    if (currentId != null && readable.any { it.id == currentId }) return currentId
    return readable.singleOrNull()?.id
  }

  fun patientLabel(session: ShareSession): String = session.patientName.ifBlank { "Bệnh nhân" }

  /** Messages for sessions whose state changed between two syncs. Nothing is reported on the first load. */
  fun transitions(previous: List<ShareSession>, current: List<ShareSession>): List<String> {
    val before = previous.associateBy { it.id }
    return current.mapNotNull { now ->
      val old = before[now.id] ?: return@mapNotNull null
      if (old.status == now.status) return@mapNotNull null
      val name = patientLabel(now)
      when {
        old.status == ShareStatus.WAITING_FOR_PATIENT && now.status == ShareStatus.ACTIVE ->
          "$name đã đồng ý. Mở mục “Đang xem” để đọc hồ sơ."
        now.status == ShareStatus.REVOKED && now.closeReason == "DECLINED" ->
          "Bệnh nhân đã từ chối yêu cầu truy cập của bạn."
        now.status == ShareStatus.REVOKED && now.closeReason == "DOCTOR_DISABLED" ->
          "Phiên với $name đã đóng vì tài khoản bác sĩ bị vô hiệu hóa."
        now.status == ShareStatus.REVOKED ->
          "$name đã thu hồi quyền xem hồ sơ."
        now.status == ShareStatus.EXPIRED ->
          "Phiên xem hồ sơ của $name đã hết giờ."
        else -> null
      }
    }
  }

  fun statusLabel(session: ShareSession): String = when (session.status) {
    ShareStatus.WAITING_FOR_PATIENT -> "Đang chờ bệnh nhân xác nhận"
    ShareStatus.ACTIVE -> "Đang được xem"
    ShareStatus.EXPIRED -> "Đã hết giờ"
    ShareStatus.QR_READY, ShareStatus.QR_EXPIRED -> "Mã chưa dùng"
    ShareStatus.REVOKED -> when (session.closeReason) {
      "DECLINED" -> "Bệnh nhân đã từ chối"
      "DOCTOR_DISABLED" -> "Đóng do tài khoản bác sĩ bị vô hiệu hóa"
      else -> "Bệnh nhân đã thu hồi quyền"
    }
  }

  fun noteStatusLabel(status: String): String = when (status) {
    "PENDING" -> "Chờ bệnh nhân duyệt"
    "APPROVED" -> "Đã duyệt · đã lưu vào hồ sơ"
    "REJECTED" -> "Bệnh nhân đã từ chối"
    else -> "Không rõ trạng thái"
  }

  const val NOTE_MAX_LENGTH = 3000

  /** Null when the note can be sent, otherwise the reason shown to the doctor. */
  fun noteProblem(text: String, target: ShareSession?, now: Long): String? = when {
    target == null -> "Hãy chọn bệnh nhân nhận ghi chú"
    !isReadable(target, now) -> "Phiên với bệnh nhân này đã đóng"
    !target.allowNotes -> "Bệnh nhân chỉ cho phép xem, không nhận ghi chú"
    text.isBlank() -> "Nội dung ghi chú không được để trống"
    text.trim().length > NOTE_MAX_LENGTH -> "Ghi chú tối đa $NOTE_MAX_LENGTH ký tự"
    else -> null
  }

  /** Accepts the QR text ("medipass:<token>") or the bare token typed or pasted by hand. */
  fun normalizeToken(raw: String?): String? =
    raw?.trim()?.removePrefix("medipass:")?.trim()?.takeIf { it.isNotEmpty() && it.length <= 100 && !it.any(Char::isWhitespace) }
}
