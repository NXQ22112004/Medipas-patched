package vn.medipass.app.e2e

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import vn.medipass.app.MainActivity
import vn.medipass.app.data.api.ApiProvider
import vn.medipass.app.ui.MediPassViewModel

/**
 * Runs the real doctor screens (Compose UI + DemoAppState + Retrofit) against a running local backend.
 * Patient actions are done over HTTP, like a second phone. Opt-in: set MEDIPASS_E2E_BASE_URL and
 * MEDIPASS_E2E_PATIENT2 ("email:password" of a second patient account), otherwise the test is skipped.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DoctorFlowE2ETest {
  @get:Rule val compose = createAndroidComposeRule<MainActivity>()

  private val baseUrl: String? = System.getProperty("medipass.e2e.baseUrl")
  private val patient2: String? = System.getProperty("medipass.e2e.patient2")

  init {
    FakeAndroidKeyStore.install()
    System.getProperty("medipass.e2e.baseUrl")?.let { ApiProvider.baseUrlOverrideForTests = it }
  }

  @Before
  fun requireServer() {
    assumeTrue("MEDIPASS_E2E_BASE_URL not set", baseUrl != null && patient2 != null)
  }

  // ---------- HTTP helpers acting as the patients' phones ----------
  private val client = okhttp3.OkHttpClient()

  private fun http(method: String, path: String, token: String? = null, body: Any? = null): Pair<Int, String> {
    val json = "application/json".toMediaType()
    val requestBody = body?.toString()?.toRequestBody(json) ?: if (method == "GET") null else "".toRequestBody(json)
    val request = okhttp3.Request.Builder()
      .url(baseUrl!!.trimEnd('/') + path)
      .method(method, requestBody)
      .header("X-MediPass-Device-Id", "e2e-patient-phone-01")
      .apply { token?.let { header("Authorization", "Bearer $it") } }
      .build()
    client.newCall(request).execute().use { response -> return response.code to (response.body?.string() ?: "") }
  }

  private fun login(email: String, password: String): String =
    JSONObject(http("POST", "/api/auth/login", body = JSONObject().put("email", email).put("password", password)).second)
      .getString("accessToken")

  private fun createShare(token: String, allowNotes: Boolean = true): JSONObject = JSONObject(
    http("POST", "/api/shares", token, JSONObject()
      .put("scopes", JSONArray(listOf("Dị ứng", "Bệnh nền", "Lần khám gần đây")))
      .put("durationMinutes", 30).put("allowNotes", allowNotes)).second
  )

  private fun decide(token: String, shareId: String, approved: Boolean) =
    assertEquals(200, http("POST", "/api/shares/$shareId/decision", token, JSONObject().put("approved", approved)).first)

  // ---------- UI helpers ----------
  /**
   * Snackbars disappear after 4 s of the test's virtual clock. With auto-advance on, one idle wait can skip
   * those 4 s and the message is never seen, so the clock is stepped by hand while waiting.
   */
  private fun waitForText(text: String, timeoutMs: Long = 45_000) {
    val deadline = System.currentTimeMillis() + timeoutMs
    compose.mainClock.autoAdvance = false
    try {
      while (compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty()) {
        if (System.currentTimeMillis() > deadline) {
          println("=== Screen while waiting for \"$text\" ===\n" + compose.onRoot().printToString(maxDepth = 30))
          println("=== toast=" + state().toast + " claiming=" + state().claiming + " sessions=" + state().doctorSessions.size)
          throw AssertionError("Text not shown within ${timeoutMs / 1000} s: $text")
        }
        compose.mainClock.advanceTimeBy(50)
        Thread.sleep(10)
      }
    } finally {
      compose.mainClock.autoAdvance = true
    }
  }

  private fun waitForNoText(text: String, timeoutMs: Long = 45_000) =
    compose.waitUntil(timeoutMs) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }

  private fun SemanticsNodeInteraction.tap() {
    // Close the on-screen keyboard first, as a user would before tapping a button it covers.
    compose.runOnUiThread {
      val window = compose.activity.window
      val imm = compose.activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
      imm.hideSoftInputFromWindow(window.decorView.windowToken, 0)
      window.decorView.findFocus()?.clearFocus()
    }
    // An earlier snackbar may still sit over the bottom of the screen (4 s on the virtual clock); a user
    // would wait for it to go away before tapping a button underneath.
    compose.mainClock.advanceTimeBy(5_000)
    compose.waitForIdle()
    performScrollTo()
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false // see waitForText: do not skip the snackbar that answers this tap
    performClick() // a real touch event, through MainActivity's tapjacking filter
    compose.mainClock.autoAdvance = true
  }

  private fun nav(title: String) = compose.onAllNodesWithText(title)[0].performClick()

  private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label, substring = true))

  private fun state() = ViewModelProvider(compose.activity)[MediPassViewModel::class.java].state

  private fun claimByHand(token: String) {
    nav("Quét QR")
    field("Mã chia sẻ").performTextClearance()
    field("Mã chia sẻ").performTextInput(token)
    compose.onNodeWithText("Gửi mã").tap()
    waitForText("Đã gửi yêu cầu")
  }

  @Test
  fun doctorDemoFromStartToEnd() {
    val p1 = login("minh.nguyen.medipass.demo@gmail.com", "demo1234")
    val (p2Email, p2Password) = patient2!!.split(":", limit = 2)
    val p2 = login(p2Email, p2Password)
    // Start clean: the patients close sessions left over from earlier runs.
    for (patient in listOf(p1, p2)) {
      val mine = JSONArray(http("GET", "/api/shares/mine", patient).second)
      for (i in 0 until mine.length()) {
        val item = mine.getJSONObject(i)
        if (item.getString("status") in setOf("ACTIVE", "WAITING_FOR_PATIENT", "QR_READY")) {
          http("POST", "/api/shares/${item.getString("id")}/revoke", patient)
        }
      }
    }
    val diagnosis = "I10 – Tăng huyết áp vô căn " + System.currentTimeMillis()
    http("POST", "/api/records", p1, JSONObject().put("scope", "Bệnh nền").put("title", "Khám nội tổng quát")
      .put("content", "Huyết áp 130/85").put("facility", "BVĐK tỉnh Bắc Ninh").put("clinician", "BS. Phạm Thị Hằng")
      .put("diagnosis", diagnosis).put("visitDateEpochMs", 1797800000000L))

    // 1. Doctor signs in through the real login screen.
    field("Email").performTextInput("tran.vanb.medipass.demo@gmail.com")
    field("Mật khẩu").performTextInput("demo1234")
    compose.onNodeWithText("Đăng nhập").tap()
    waitForText("Chào bác sĩ")

    // 2. BS-08: a wrong code gives a Vietnamese message.
    nav("Quét QR")
    field("Mã chia sẻ").performTextInput("ma-khong-ton-tai")
    compose.onNodeWithText("Gửi mã").tap()
    waitForText("Mã QR không hợp lệ hoặc đã hết hạn")

    // 3. BS-02: manual code entry works; BS-12: patient name hidden while waiting.
    val share1 = createShare(p1)
    nav("Quét QR")
    field("Mã chia sẻ").performTextClearance()
    field("Mã chia sẻ").performTextInput("medipass:" + share1.getString("token"))
    compose.onNodeWithText("Gửi mã").tap()
    waitForText("Đã gửi yêu cầu")
    nav("Tổng quan")
    waitForText("Đang chờ bệnh nhân xác nhận")
    assertEquals("", state().doctorSessions.first { it.id == share1.getString("id") }.patientName)

    // 4. BS-03: rotation (activity recreated) keeps the pending request.
    compose.activityRule.scenario.recreate()
    waitForText("Đang chờ bệnh nhân xác nhận")

    // 5. BS-10: approval is announced; BS-05: diagnosis, facility, visit date are shown.
    decide(p1, share1.getString("id"), true)
    waitForText("Minh Nguyễn đã đồng ý")
    nav("Đang xem")
    waitForText(diagnosis)
    waitForText("Cơ sở: BVĐK tỉnh Bắc Ninh")
    waitForText("Ngày khám:")

    // 6. BS-01: a second patient approving does not take over the screen.
    val share2 = createShare(p2)
    claimByHand(share2.getString("token"))
    decide(p2, share2.getString("id"), true)
    compose.waitUntil(45_000) {
      state().doctorSessions.any { it.id == share2.getString("id") && it.status == vn.medipass.app.data.ShareStatus.ACTIVE }
    }
    nav("Đang xem")
    waitForText("Đổi bệnh nhân")
    assertEquals(share1.getString("id"), state().selectedShareId)
    waitForText(diagnosis)

    // 7. BS-04: patient 1 makes a new QR code; the doctor keeps reading.
    createShare(p1)
    assertEquals(200, http("GET", "/api/shares/${share1.getString("id")}/records", login("tran.vanb.medipass.demo@gmail.com", "demo1234")).first)

    // 8. BS-01/BS-06: the note goes to the chosen patient, the box clears, the status is shown in Vietnamese.
    nav("Ghi chú")
    compose.onNodeWithText("Minh Nguyễn · còn", substring = true).tap()
    val noteText = "Giảm muối, tái khám sau 2 tuần " + System.currentTimeMillis()
    field("Ghi chú hoặc đơn thuốc").performTextInput(noteText)
    compose.onNodeWithText("Gửi cho Minh Nguyễn").tap()
    waitForText("Đã gửi ghi chú cho Minh Nguyễn")
    waitForText("Chờ bệnh nhân duyệt")
    waitForText("0/3000") // the text box was cleared after the server accepted the note
    assertFalse(state().noteSending)
    val p1Notes = JSONArray(http("GET", "/api/shares/notes/pending", p1).second)
    val p2Notes = JSONArray(http("GET", "/api/shares/notes/pending", p2).second)
    assertEquals(1, (0 until p1Notes.length()).count { p1Notes.getJSONObject(it).getString("content") == noteText })
    assertEquals(0, (0 until p2Notes.length()).count { p2Notes.getJSONObject(it).getString("content") == noteText })

    // 9. BS-06/BS-07: approval is visible to the doctor and the record keeps the doctor's name.
    val noteId = (0 until p1Notes.length()).map { p1Notes.getJSONObject(it) }.first { it.getString("content") == noteText }.getString("id")
    assertEquals(200, http("PATCH", "/api/shares/notes/$noteId", p1, JSONObject().put("approved", true)).first)
    waitForText("Đã duyệt · đã lưu vào hồ sơ")
    val records = JSONArray(http("GET", "/api/records", p1).second)
    val saved = (0 until records.length()).map { records.getJSONObject(it) }.first { it.getString("content") == noteText }
    assertEquals("BS. Trần Văn B", saved.getString("clinician"))

    // 10. BS-10/BS-11: revocation is announced and the records disappear; the other patient remains.
    assertEquals(200, http("POST", "/api/shares/${share1.getString("id")}/revoke", p1).first)
    waitForText("Minh Nguyễn đã thu hồi quyền xem hồ sơ")
    nav("Đang xem")
    waitForNoText(diagnosis)
    assertEquals(share2.getString("id"), state().selectedShareId)

    // 11. BS-10: a declined request is announced.
    val share3 = createShare(p1)
    claimByHand(share3.getString("token"))
    decide(p1, share3.getString("id"), false)
    waitForText("Bệnh nhân đã từ chối yêu cầu truy cập")
  }
}
