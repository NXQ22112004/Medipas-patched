package vn.medipass.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.medipass.app.data.DoctorSessions
import vn.medipass.app.data.ShareSession
import vn.medipass.app.data.ShareStatus

class DoctorSessionsTest {
  private val now = 1_000_000L

  private fun session(
    id: String,
    status: ShareStatus,
    name: String = "",
    expiresAt: Long? = now + 60_000,
    allowNotes: Boolean = true,
    reason: String? = null
  ) = ShareSession(
    id = id, token = null, scopes = listOf("Dị ứng"), durationMinutes = 15, allowNotes = allowNotes,
    createdAt = 0, qrExpiresAt = 0, expiresAt = expiresAt, status = status, patientName = name, closeReason = reason
  )

  @Test
  fun keepsChosenPatientWhenAnotherPatientApproves() {
    val a = session("a", ShareStatus.ACTIVE, "Minh")
    val b = session("b", ShareStatus.ACTIVE, "Hai")
    assertEquals("a", DoctorSessions.chooseSelected("a", listOf(b, a), now))
  }

  @Test
  fun autoSelectsOnlyWhenExactlyOnePatientIsReadable() {
    val a = session("a", ShareStatus.ACTIVE, "Minh")
    val b = session("b", ShareStatus.ACTIVE, "Hai")
    assertEquals("a", DoctorSessions.chooseSelected(null, listOf(a), now))
    assertNull(DoctorSessions.chooseSelected(null, listOf(a, b), now))
    assertNull(DoctorSessions.chooseSelected("gone", listOf(a, b), now))
  }

  @Test
  fun expiredOrClosedSessionIsNotReadableEvenBeforeTheServerSaysSo() {
    assertTrue(!DoctorSessions.isReadable(session("a", ShareStatus.ACTIVE, expiresAt = now - 1), now))
    assertTrue(!DoctorSessions.isReadable(session("a", ShareStatus.ACTIVE, expiresAt = null), now))
    assertTrue(!DoctorSessions.isReadable(session("a", ShareStatus.REVOKED), now))
    assertNull(DoctorSessions.chooseSelected("a", listOf(session("a", ShareStatus.ACTIVE, expiresAt = now - 1)), now))
  }

  @Test
  fun tellsTheDoctorWhatHappenedToEachRequest() {
    val before = listOf(
      session("approved", ShareStatus.WAITING_FOR_PATIENT),
      session("declined", ShareStatus.WAITING_FOR_PATIENT),
      session("revoked", ShareStatus.ACTIVE, "Minh"),
      session("expired", ShareStatus.ACTIVE, "Hai"),
      session("same", ShareStatus.ACTIVE, "Ba")
    )
    val after = listOf(
      session("approved", ShareStatus.ACTIVE, "Lan"),
      session("declined", ShareStatus.REVOKED, reason = "DECLINED"),
      session("revoked", ShareStatus.REVOKED, "Minh", reason = "REVOKED_BY_PATIENT"),
      session("expired", ShareStatus.EXPIRED, "Hai", reason = "EXPIRED"),
      session("same", ShareStatus.ACTIVE, "Ba"),
      session("new", ShareStatus.WAITING_FOR_PATIENT)
    )
    assertEquals(
      listOf(
        "Lan đã đồng ý. Mở mục “Đang xem” để đọc hồ sơ.",
        "Bệnh nhân đã từ chối yêu cầu truy cập của bạn.",
        "Minh đã thu hồi quyền xem hồ sơ.",
        "Phiên xem hồ sơ của Hai đã hết giờ."
      ),
      DoctorSessions.transitions(before, after)
    )
    assertTrue(DoctorSessions.transitions(emptyList(), after).isEmpty())
  }

  @Test
  fun blocksNotesThatWouldFailOrGoToTheWrongPlace() {
    val open = session("a", ShareStatus.ACTIVE, "Minh")
    assertEquals("Hãy chọn bệnh nhân nhận ghi chú", DoctorSessions.noteProblem("x", null, now))
    assertEquals("Nội dung ghi chú không được để trống", DoctorSessions.noteProblem("   ", open, now))
    assertEquals("Bệnh nhân chỉ cho phép xem, không nhận ghi chú", DoctorSessions.noteProblem("x", session("v", ShareStatus.ACTIVE, allowNotes = false), now))
    assertEquals("Phiên với bệnh nhân này đã đóng", DoctorSessions.noteProblem("x", session("c", ShareStatus.ACTIVE, expiresAt = now - 1), now))
    assertEquals("Ghi chú tối đa 3000 ký tự", DoctorSessions.noteProblem("a".repeat(3001), open, now))
    assertNull(DoctorSessions.noteProblem("Uống thuốc sau ăn", open, now))
  }

  @Test
  fun acceptsScannedOrTypedCodes() {
    assertEquals("abc_DEF-123", DoctorSessions.normalizeToken("medipass:abc_DEF-123"))
    assertEquals("abc_DEF-123", DoctorSessions.normalizeToken("  abc_DEF-123 \n"))
    assertNull(DoctorSessions.normalizeToken("   "))
    assertNull(DoctorSessions.normalizeToken("medipass:"))
    assertNull(DoctorSessions.normalizeToken("ab cd"))
    assertNull(DoctorSessions.normalizeToken(null))
  }

  @Test
  fun labelsAreVietnamese() {
    assertEquals("Chờ bệnh nhân duyệt", DoctorSessions.noteStatusLabel("PENDING"))
    assertEquals("Bệnh nhân đã từ chối", DoctorSessions.statusLabel(session("d", ShareStatus.REVOKED, reason = "DECLINED")))
    assertEquals("Bệnh nhân", DoctorSessions.patientLabel(session("w", ShareStatus.WAITING_FOR_PATIENT)))
  }
}
