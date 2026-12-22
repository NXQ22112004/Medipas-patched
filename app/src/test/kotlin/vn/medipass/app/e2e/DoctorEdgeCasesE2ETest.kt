package vn.medipass.app.e2e

import android.app.Activity
import android.content.Intent
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.journeyapps.barcodescanner.CaptureActivity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import vn.medipass.app.MainActivity
import vn.medipass.app.data.DemoAppState
import vn.medipass.app.data.ShareStatus
import vn.medipass.app.data.api.ApiProvider
import vn.medipass.app.security.TestHooks
import vn.medipass.app.ui.MediPassViewModel
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlin.concurrent.thread

/**
 * Edge cases of the doctor role, run on the real app screens against a running backend: camera button,
 * rotation, closing and reopening the app, losing the network, double taps, a session that really expires,
 * and switching accounts. The network is cut by a small proxy between the app and the server.
 *
 * Every check prints one line "CHECK|id|PASS or FAIL|description|detail" so that all results are collected
 * even when one of them fails; the test fails at the end if any check failed.
 *
 * Run one test method per Gradle invocation (--tests "...DoctorEdgeCasesE2ETest.<method>"): when several run in
 * the same Robolectric sandbox, later tests can start with the first test's application and its saved login.
 *
 * Opt-in: MEDIPASS_E2E_BASE_URL and MEDIPASS_E2E_PATIENT2 (as for DoctorFlowE2ETest). The expiry test also
 * needs MEDIPASS_E2E_H2_JAR and MEDIPASS_E2E_H2_URL (the server's H2 file opened with AUTO_SERVER=TRUE).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DoctorEdgeCasesE2ETest {
  @get:Rule val compose = createEmptyComposeRule()

  private val baseUrl: String? = System.getProperty("medipass.e2e.baseUrl")
  private val patient2: String? = System.getProperty("medipass.e2e.patient2")
  private lateinit var proxy: ToggleProxy
  private var scenario: ActivityScenario<MainActivity>? = null
  private val failures = mutableListOf<String>()

  init {
    FakeAndroidKeyStore.install()
  }

  @Before
  fun setUp() {
    assumeTrue("MEDIPASS_E2E_BASE_URL not set", baseUrl != null && patient2 != null)
    val target = java.net.URI(baseUrl!!)
    proxy = ToggleProxy(target.port)
    // The app talks to the server through the proxy so the test can pull the plug.
    ApiProvider.baseUrlOverrideForTests = "http://127.0.0.1:${proxy.port}/"
    ApiProvider::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    // Every test starts signed out, as on a newly installed app.
    androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
      .getSharedPreferences("medipass_session", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    TestHooks.autoUnlockForTests = true // no fingerprint in Robolectric; the lock itself is checked in L4/L5
    for (patient in listOf(p1(), p2())) closeOpenShares(patient)
  }

  @After
  fun tearDown() {
    runCatching { scenario?.close() }
    if (::proxy.isInitialized) proxy.close()
    TestHooks.autoUnlockForTests = false
    if (failures.isNotEmpty()) throw AssertionError("Failed checks: " + failures.joinToString())
  }

  // ---------------- results ----------------
  private fun check(id: String, description: String, ok: Boolean, detail: String = "") {
    println("CHECK|$id|${if (ok) "PASS" else "FAIL"}|$description|$detail")
    if (!ok) failures += id
  }

  // ---------------- patients' phones (HTTP, straight to the server) ----------------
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

  private fun login(email: String, password: String = "demo1234"): String =
    JSONObject(http("POST", "/api/auth/login", body = JSONObject().put("email", email).put("password", password)).second)
      .getString("accessToken")

  private fun p1() = login("minh.nguyen.medipass.demo@gmail.com")
  private fun p2(): String { val (e, p) = patient2!!.split(":", limit = 2); return login(e, p) }
  private val doctorEmail = "tran.vanb.medipass.demo@gmail.com"

  private fun closeOpenShares(patient: String) {
    val mine = JSONArray(http("GET", "/api/shares/mine", patient).second)
    for (i in 0 until mine.length()) {
      val item = mine.getJSONObject(i)
      if (item.getString("status") in setOf("ACTIVE", "WAITING_FOR_PATIENT", "QR_READY")) {
        http("POST", "/api/shares/${item.getString("id")}/revoke", patient)
      }
    }
  }

  private fun createShare(token: String, minutes: Int = 30): JSONObject = JSONObject(
    http("POST", "/api/shares", token, JSONObject()
      .put("scopes", JSONArray(listOf("Dị ứng", "Bệnh nền", "Lần khám gần đây")))
      .put("durationMinutes", minutes).put("allowNotes", true)).second
  )

  private fun decide(token: String, shareId: String, approved: Boolean) =
    http("POST", "/api/shares/$shareId/decision", token, JSONObject().put("approved", approved)).first

  private fun doctorNotes(doctorToken: String): List<JSONObject> {
    val arr = JSONArray(http("GET", "/api/shares/notes/mine", doctorToken).second)
    return (0 until arr.length()).map { arr.getJSONObject(it) }
  }

  // ---------------- app helpers ----------------
  private fun launch() {
    scenario = ActivityScenario.launch(MainActivity::class.java)
    compose.waitForIdle()
  }

  private fun relaunch() {
    // Like swiping the app away and opening it again: the activity and its ViewModel are destroyed.
    scenario?.close()
    launch()
  }

  private fun activity(): MainActivity {
    var result: MainActivity? = null
    scenario!!.onActivity { result = it }
    return result!!
  }

  private fun state(): DemoAppState = ViewModelProvider(activity())[MediPassViewModel::class.java].state

  private fun screenText(): String = runCatching { compose.onRoot().printToString(maxDepth = 40) }.getOrDefault("(no screen)")

  private fun visibleTexts(): String =
    Regex("Text = '\\[([^\\]]*)\\]'").findAll(screenText()).map { it.groupValues[1] }.joinToString(" | ")

  private fun hasText(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

  /** Steps the virtual clock by hand so that snackbars (4 s) are not skipped. Returns false on timeout. */
  private fun seeText(text: String, timeoutMs: Long = 45_000): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    compose.mainClock.autoAdvance = false
    try {
      while (!hasText(text)) {
        if (System.currentTimeMillis() > deadline) return false
        compose.mainClock.advanceTimeBy(50)
        Thread.sleep(10)
      }
      return true
    } finally {
      compose.mainClock.autoAdvance = true
    }
  }

  private fun waitForText(text: String, timeoutMs: Long = 45_000) {
    if (!seeText(text, timeoutMs)) {
      println("=== Screen while waiting for \"$text\" ===\n" + visibleTexts())
      throw AssertionError("Text not shown within ${timeoutMs / 1000} s: $text")
    }
  }

  /** Collects every snackbar shown during [ms] of real time. */
  private fun snackbarsDuring(ms: Long): List<String> {
    val seen = linkedSetOf<String>()
    val deadline = System.currentTimeMillis() + ms
    compose.mainClock.autoAdvance = false
    try {
      while (System.currentTimeMillis() < deadline) {
        state().toast?.let { seen += it }
        snackbarTexts().forEach { seen += it }
        compose.mainClock.advanceTimeBy(50)
        Thread.sleep(10)
      }
    } finally {
      compose.mainClock.autoAdvance = true
    }
    return seen.toList()
  }

  private fun snackbarTexts(): List<String> {
    // Snackbar messages are the texts that are not part of the page; recognise them by their known prefixes.
    val all = Regex("Text = '\\[([^\\]]*)\\]'").findAll(screenText()).map { it.groupValues[1] }.toList()
    return all.filter { t ->
      listOf("Đã gửi", "Không", "Máy chủ", "Mã ", "Phiên", "Đang", "Bệnh nhân đã", "Ghi chú", "Dữ liệu", "Thao tác", "Lỗi", "Mạng", "Kiểm tra")
        .any { t.startsWith(it) } && t.length > 12
    }
  }

  private fun SemanticsNodeInteraction.tap() {
    compose.runOnIdle {
      val window = activity().window
      val imm = activity().getSystemService(android.view.inputmethod.InputMethodManager::class.java)
      imm.hideSoftInputFromWindow(window.decorView.windowToken, 0)
      window.decorView.findFocus()?.clearFocus()
    }
    compose.mainClock.advanceTimeBy(5_000)
    compose.waitForIdle()
    performScrollTo()
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    performClick()
    compose.mainClock.autoAdvance = true
  }

  private fun nav(title: String) {
    compose.onAllNodesWithText(title)[0].performClick()
    compose.waitForIdle()
  }

  private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label, substring = true))

  private fun signIn(email: String = doctorEmail, password: String = "demo1234") {
    if (!seeText("Mật khẩu", 15_000)) println("=== Screen before sign-in === auth=" + state().authenticated + " act=" + activity() + "\n" + visibleTexts().take(100))
    field("Email").performTextInput(email)
    field("Mật khẩu").performTextInput(password)
    compose.onNodeWithText("Đăng nhập").tap()
    waitForText("Chào bác sĩ")
  }

  private fun typeCode(code: String) {
    nav("Quét QR")
    field("Mã chia sẻ").performTextClearance()
    field("Mã chia sẻ").performTextInput(code)
  }

  private fun claimByHand(token: String) {
    typeCode(token)
    compose.onNodeWithText("Gửi mã").tap()
    waitForText("Đã gửi yêu cầu")
  }

  private fun openSession(patient: String, minutes: Int = 30): JSONObject {
    val share = createShare(patient, minutes)
    claimByHand(share.getString("token"))
    check("PRE-" + share.getString("id").take(4), "Bệnh nhân đồng ý (chuẩn bị)", decide(patient, share.getString("id"), true) == 200)
    compose.waitUntil(45_000) {
      state().doctorSessions.any { it.id == share.getString("id") && it.status == ShareStatus.ACTIVE }
    }
    return share
  }

  // =====================================================================================
  @Test
  fun cameraButtonScanResultAndBackground() {
    launch(); signIn()
    nav("Quét QR")
    // C1: the camera button opens the scanner screen.
    compose.onNodeWithText("Mở camera quét QR").tap()
    val shadow = shadowOf(activity())
    val first = shadow.nextStartedActivityForResult
    check("C1", "Nút “Mở camera quét QR” mở màn hình quét của ZXing", first?.intent?.component?.className == CaptureActivity::class.java.name,
      "intent=${first?.intent}")
    // C2: a double tap must not open two scanners on top of each other.
    compose.onNodeWithText("Mở camera quét QR").performClick()
    compose.onNodeWithText("Mở camera quét QR").performClick()
    compose.waitForIdle()
    var extra = 0
    while (shadow.nextStartedActivityForResult != null) extra++
    check("C2", "Bấm 2 lần nhanh nút camera chỉ mở 1 màn hình quét", extra <= 1, "số màn hình quét được mở thêm: $extra")
    // C3: while the scanner is on top, MainActivity is stopped and saves its state; this must not crash.
    val crash = runCatching {
      scenario!!.moveToState(Lifecycle.State.CREATED)
      scenario!!.moveToState(Lifecycle.State.RESUMED)
      compose.waitForIdle()
    }.exceptionOrNull()
    check("C3", "App bác sĩ không văng khi màn hình quét che lên rồi quay lại", crash == null && hasText("Quét mã bệnh nhân"),
      crash?.toString() ?: "")
    // C4: a successful scan result ("medipass:<token>") sends the request.
    val share = createShare(p1())
    shadow.receiveResult(first!!.intent, Activity.RESULT_OK,
      Intent().putExtra("SCAN_RESULT", "medipass:" + share.getString("token")).putExtra("SCAN_RESULT_FORMAT", "QR_CODE"))
    check("C4", "Kết quả quét QR gửi yêu cầu truy cập", seeText("Đã gửi yêu cầu"), visibleTexts().take(300))
    // C5: backing out of the scanner does nothing and shows no error.
    compose.onNodeWithText("Mở camera quét QR").tap()
    val again = shadow.nextStartedActivityForResult
    shadow.receiveResult(again.intent, Activity.RESULT_CANCELED, null)
    val after = snackbarsDuring(3_000)
    check("C5", "Thoát màn hình quét không báo lỗi", after.none { it.contains("không hợp lệ") || it.contains("lỗi", true) }, after.toString())
    // C6: scanning a QR code that is not a MediPass code (e.g. a web link).
    compose.onNodeWithText("Mở camera quét QR").tap()
    val third = shadow.nextStartedActivityForResult
    shadow.receiveResult(third.intent, Activity.RESULT_OK,
      Intent().putExtra("SCAN_RESULT", "https://example.com/menu").putExtra("SCAN_RESULT_FORMAT", "QR_CODE"))
    val msgs = snackbarsDuring(6_000)
    check("C6", "Quét mã QR lạ (không phải MediPass) báo mã không hợp lệ",
      msgs.any { it.contains("không phải", true) || it.contains("không hợp lệ") }, msgs.toString())
  }

  // =====================================================================================
  @Test
  fun rotationKeepsWhatTheDoctorWasDoing() {
    launch(); signIn()
    typeCode("ma-dang-go-do")
    scenario!!.recreate(); compose.waitForIdle()
    check("R1", "Xoay máy giữ mã đang gõ dở", hasText("ma-dang-go-do") && hasText("Quét mã bệnh nhân"), visibleTexts().take(200))
    check("R2", "Xoay máy giữ nguyên tab đang mở (Quét QR)", hasText("Quét mã bệnh nhân"))
    val s1 = openSession(p1())
    val s2 = openSession(p2())
    nav("Đang xem")
    // choose patient 2 explicitly
    val rows = compose.onAllNodesWithText("Lê Thị Hai", substring = true)
    for (i in 0 until rows.fetchSemanticsNodes().size) {
      if (state().selectedShareId == s2.getString("id")) break
      runCatching { rows[i].performScrollTo().performClick() }
      compose.waitForIdle()
    }
    compose.waitUntil(20_000) { state().selectedShareId == s2.getString("id") }
    scenario!!.recreate(); compose.waitForIdle()
    check("R3", "Xoay máy giữ bệnh nhân đang chọn", state().selectedShareId == s2.getString("id"), "selected=${state().selectedShareId}")
    nav("Ghi chú")
    compose.onNodeWithText("Minh Nguyễn · còn", substring = true).performScrollTo().performClick()
    field("Ghi chú hoặc đơn thuốc").performTextInput("Ghi chú đang viết dở")
    scenario!!.recreate(); compose.waitForIdle()
    check("R4", "Xoay máy giữ ghi chú đang viết dở", hasText("Ghi chú đang viết dở"))
    check("R5", "Xoay máy giữ người nhận ghi chú đã chọn", hasText("Gửi cho Minh Nguyễn"), visibleTexts().take(300))
    check("R6", "Không tạo phiên trùng sau nhiều lần xoay", state().doctorSessions.count { it.id == s1.getString("id") } == 1)
  }

  // =====================================================================================
  @Test
  fun closingAndReopeningTheApp() {
    launch(); signIn()
    val share = createShare(p1())
    claimByHand(share.getString("token"))
    // L4: closing the app completely and opening it again must lock it before any patient data is shown.
    TestHooks.autoUnlockForTests = false
    relaunch()
    check("L4", "Mở lại app sau khi tắt hẳn: app yêu cầu mở khóa (vân tay / mã máy) trước khi hiện hồ sơ",
      seeText("Ứng dụng đã khóa", 30_000) && !hasText("Chào bác sĩ"), visibleTexts().take(200))
    TestHooks.autoUnlockForTests = true
    compose.onNodeWithText("Mở khóa").performClick()
    compose.waitForIdle()
    check("L1", "Mở lại app vẫn đăng nhập, không phải gõ lại mật khẩu", seeText("Chào bác sĩ", 30_000), visibleTexts().take(200))
    check("L2", "Mở lại app vẫn thấy yêu cầu đang chờ bệnh nhân", seeText("Đang chờ bệnh nhân xác nhận", 30_000))
    // the patient approves while the doctor's app is closed
    scenario!!.close()
    decide(p1(), share.getString("id"), true)
    launch()
    compose.waitUntil(45_000) { state().doctorSessions.any { it.id == share.getString("id") && it.status == ShareStatus.ACTIVE } }
    nav("Đang xem")
    check("L3", "Bệnh nhân đồng ý khi app bác sĩ đang tắt: mở lại thấy hồ sơ", seeText("Chẩn đoán", 30_000) || seeText("Dị ứng", 5_000),
      visibleTexts().take(300))
    // L5: leaving the app in the background for more than 60 s locks it (designed behaviour).
    TestHooks.autoUnlockForTests = false
    scenario!!.moveToState(Lifecycle.State.CREATED)
    Thread.sleep(61_000)
    scenario!!.moveToState(Lifecycle.State.RESUMED)
    compose.waitForIdle()
    check("L5", "Để app ở nền hơn 60 giây rồi quay lại: app khóa, hồ sơ bị che", seeText("Ứng dụng đã khóa", 10_000), visibleTexts().take(200))
  }

  // =====================================================================================
  @Test
  fun losingTheNetwork() {
    launch(); signIn()
    val share = createShare(p1())
    typeCode(share.getString("token"))
    proxy.offline = true
    compose.onNodeWithText("Gửi mã").tap()
    val msgs = snackbarsDuring(8_000)
    check("N1", "Mất mạng khi gửi mã: báo đúng là mất kết nối (không nói “máy chủ từ chối”)",
      msgs.any { it.contains("mạng", true) || it.contains("kết nối", true) } && msgs.none { it.contains("từ chối") }, msgs.toString())
    check("N2", "Sau lỗi mạng, nút gửi mã dùng lại được", !state().claiming)
    check("N3", "Khi mất mạng, đầu trang không còn ghi “API ĐÃ KẾT NỐI”", !hasText("API ĐÃ KẾT NỐI"), visibleTexts().take(160))
    proxy.offline = false
    compose.onNodeWithText("Gửi mã").tap()
    check("N4", "Có mạng lại: gửi lại cùng mã thành công", seeText("Đã gửi yêu cầu"), visibleTexts().take(200))
    // approval arrives while the doctor is offline
    proxy.offline = true
    decide(p1(), share.getString("id"), true)
    Thread.sleep(2_000)
    proxy.offline = false
    check("N5", "Có mạng lại: app tự nhận ra bệnh nhân đã đồng ý", seeText("đã đồng ý", 60_000))
    // a note while offline
    nav("Ghi chú")
    field("Ghi chú hoặc đơn thuốc").performTextInput("Ghi chú khi mất mạng")
    proxy.offline = true
    compose.onNodeWithText("Gửi cho Minh Nguyễn").tap()
    val noteMsgs = snackbarsDuring(8_000)
    check("N6", "Mất mạng khi gửi ghi chú: báo lỗi mạng rõ ràng", noteMsgs.any { it.contains("mạng", true) || it.contains("kết nối", true) }, noteMsgs.toString())
    check("N7", "Ghi chú chưa gửi được vẫn còn trong ô (không mất chữ)", hasText("Ghi chú khi mất mạng"))
    check("N8", "Nút gửi ghi chú dùng lại được sau lỗi mạng", !state().noteSending)
    proxy.offline = false
    if (hasText("Gửi cho Minh Nguyễn")) compose.onNodeWithText("Gửi cho Minh Nguyễn").tap()
    seeText("Đã gửi ghi chú", 20_000)
    val count = doctorNotes(login(doctorEmail)).count { it.getString("content") == "Ghi chú khi mất mạng" }
    check("N9", "Có mạng lại gửi ghi chú: máy chủ có đúng 1 ghi chú", count == 1, "số ghi chú: $count")
    // reopen the app while offline
    scenario!!.close()
    proxy.offline = true
    launch()
    val offlineStart = snackbarsDuring(10_000)
    val stillSignedIn = !hasText("Đăng nhập bằng tài khoản")
    check("N10", "Mở app khi mất mạng: không bị đẩy ra màn hình đăng nhập", stillSignedIn, visibleTexts().take(250))
    check("N11", "Mở app khi mất mạng: có thông báo mất kết nối", offlineStart.any { it.contains("mạng", true) || it.contains("kết nối", true) } ||
      hasText("mất kết nối") || hasText("Mất kết nối") || hasText("CHƯA KẾT NỐI"), offlineStart.toString() + " | " + visibleTexts().take(200))
    proxy.offline = false
    check("N12", "Có mạng lại sau khi mở app lúc mất mạng: tự vào lại được, không cần đăng nhập lại",
      seeText("Chào bác sĩ", 45_000), visibleTexts().take(250))
  }

  // =====================================================================================
  @Test
  fun doubleTaps() {
    launch(); signIn()
    val share = createShare(p1())
    typeCode(share.getString("token"))
    compose.mainClock.advanceTimeBy(5_000)
    compose.onNodeWithText("Gửi mã").performScrollTo()
    compose.mainClock.autoAdvance = false
    compose.onNodeWithText("Gửi mã").performClick()
    compose.onNodeWithText("Gửi mã").performClick()
    compose.mainClock.autoAdvance = true
    val msgs = snackbarsDuring(8_000)
    check("D1", "Bấm “Gửi mã” 2 lần: chỉ báo đã gửi, không báo lỗi mã đã dùng", msgs.any { it.startsWith("Đã gửi") } &&
      msgs.none { it.contains("đã dùng") || it.contains("hết hạn") }, msgs.toString())
    check("D2", "Bấm “Gửi mã” 2 lần: chỉ 1 yêu cầu trong danh sách", state().doctorSessions.count { it.id == share.getString("id") } == 1)
    decide(p1(), share.getString("id"), true)
    compose.waitUntil(45_000) { state().doctorSessions.any { it.id == share.getString("id") && it.status == ShareStatus.ACTIVE } }
    nav("Ghi chú")
    field("Ghi chú hoặc đơn thuốc").performTextInput("Ghi chú bấm hai lần")
    compose.mainClock.advanceTimeBy(5_000)
    compose.onNodeWithText("Gửi cho Minh Nguyễn").performScrollTo()
    compose.mainClock.autoAdvance = false
    compose.onNodeWithText("Gửi cho Minh Nguyễn").performClick()
    runCatching { compose.onNodeWithText("Gửi cho Minh Nguyễn").performClick() }
    runCatching { compose.onNodeWithText("Đang gửi…").performClick() }
    compose.mainClock.autoAdvance = true
    val noteMsgs = snackbarsDuring(8_000)
    val count = doctorNotes(login(doctorEmail)).count { it.getString("content") == "Ghi chú bấm hai lần" }
    check("D3", "Bấm gửi ghi chú 2 lần: máy chủ chỉ có 1 ghi chú", count == 1, "số ghi chú: $count")
    check("D4", "Bấm gửi ghi chú 2 lần: không hiện lỗi “đã được gửi” khó hiểu", noteMsgs.none { it.contains("đã được gửi và đang chờ") }, noteMsgs.toString())
    // double tap on a tab and on reload
    nav("Đang xem")
    compose.mainClock.autoAdvance = false
    runCatching { compose.onNodeWithText("Tải lại hồ sơ").performScrollTo().performClick().performClick() }
    compose.mainClock.autoAdvance = true
    val reloadMsgs = snackbarsDuring(5_000)
    check("D5", "Bấm “Tải lại hồ sơ” 2 lần không gây lỗi", reloadMsgs.none { it.contains("lỗi", true) || it.contains("từ chối") }, reloadMsgs.toString())
  }

  // =====================================================================================
  @Test
  fun sessionReallyExpires() {
    val h2Jar = System.getenv("MEDIPASS_E2E_H2_JAR")
    val h2Url = System.getenv("MEDIPASS_E2E_H2_URL")
    assumeTrue("H2 access not configured", h2Jar != null && h2Url != null)
    launch(); signIn()
    val share = openSession(p1())
    nav("Đang xem")
    waitForText("Tải lại hồ sơ")
    // Make the server-side session end 20 s from now, as if 15 minutes had passed.
    val endAt = System.currentTimeMillis() + 20_000
    val proc = ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp", h2Jar, "org.h2.tools.Shell",
      "-url", h2Url, "-user", "sa", "-password", "",
      "-sql", "update share_grants set access_expires_at_epoch_ms=$endAt where id='${share.getString("id")}'")
      .redirectErrorStream(true).start()
    val out = proc.inputStream.bufferedReader().readText(); proc.waitFor()
    check("E0", "Rút ngắn thời hạn phiên trong CSDL (chuẩn bị)", out.contains("(Update count: 1"), out.takeLast(120))
    val msgs = snackbarsDuring(60_000)
    check("E1", "Hết giờ: app báo “đã hết giờ”", msgs.any { it.contains("hết giờ") }, msgs.toString())
    check("E2", "Hết giờ: hồ sơ biến khỏi màn hình", !hasText("Tải lại hồ sơ"), visibleTexts().take(300))
    val (code, _) = http("GET", "/api/shares/${share.getString("id")}/records", login(doctorEmail))
    check("E3", "Hết giờ: máy chủ không cho đọc hồ sơ", code in setOf(403, 410), "HTTP $code")
    nav("Ghi chú")
    check("E4", "Hết giờ: không còn chọn được bệnh nhân này để gửi ghi chú", !hasText("Minh Nguyễn · còn"), visibleTexts().take(300))
  }

  // =====================================================================================
  @Test
  fun switchingDoctorAccountsDoesNotLeakPatients() {
    // approve the second demo doctor through the admin API
    val admin = login("admin.medipass.demo@gmail.com")
    val doctors = JSONArray(http("GET", "/api/admin/doctors", admin).second)
    val d2 = (0 until doctors.length()).map { doctors.getJSONObject(it) }.first { it.getString("email").startsWith("nguyen.hai.an") }
    http("POST", "/api/admin/doctors/${d2.getString("id")}/decision", admin, JSONObject().put("approved", true))
    launch(); signIn()
    openSession(p1())
    nav("Ghi chú")
    field("Ghi chú hoặc đơn thuốc").performTextInput("Ghi chú riêng của bác sĩ 1")
    compose.onNodeWithText("Gửi cho Minh Nguyễn").tap()
    waitForText("Chờ bệnh nhân duyệt")
    // sign out from the role menu in the header
    compose.onAllNodesWithText("Bác sĩ")[0].performClick()
    compose.waitForIdle()
    compose.onNodeWithText("Đăng xuất").performClick()
    waitForText("Đăng nhập")
    signIn("nguyen.hai.an.medipass.demo@gmail.com")
    compose.waitForIdle()
    val leaked = hasText("Minh Nguyễn")
    check("S1", "Đổi sang bác sĩ khác: không thấy bệnh nhân của bác sĩ trước", !leaked, visibleTexts().take(300))
    nav("Ghi chú")
    check("S2", "Đổi sang bác sĩ khác: không thấy ghi chú của bác sĩ trước", !hasText("Ghi chú riêng của bác sĩ 1"))
    check("S3", "Đổi sang bác sĩ khác: tên trên đầu trang là bác sĩ mới", hasText("nguyen.hai.an"), visibleTexts().take(160))
  }

  // =====================================================================================
  @Test
  fun emptyScreensSayWhatToDo() {
    launch(); signIn()
    nav("Đang xem")
    val viewing = visibleTexts()
    check("V1", "Chưa có bệnh nhân: tab Đang xem không báo sai “Phiên không còn hiệu lực”", !viewing.contains("không còn hiệu lực"), viewing.take(300))
    nav("Ghi chú")
    field("Ghi chú hoặc đơn thuốc").performTextInput("thuốc 1")
    compose.waitForIdle()
    val notes = visibleTexts()
    check("V2", "Chưa có bệnh nhân: nút gửi ghi chú bị khóa và có lời giải thích", notes.contains("Không có bệnh nhân nào cho phép gửi ghi chú"), notes.take(300))
    runCatching { compose.onNodeWithText("Gửi để bệnh nhân duyệt").performScrollTo().performClick() }
    val msgs = snackbarsDuring(4_000)
    check("V3", "Chưa có bệnh nhân: bấm gửi không ra thông báo sai “chỉ cho phép xem hoặc đã đóng”", msgs.none { it.contains("chỉ cho phép xem") }, msgs.toString())
    nav("Tổng quan")
    check("V4", "Tổng quan khi chưa có phiên: hướng dẫn quét mã", hasText("Chưa có") || hasText("Quét"), visibleTexts().take(300))
  }
}

/** Forwards TCP connections to the backend; [offline] = true drops every connection like a lost network. */
class ToggleProxy(private val targetPort: Int) {
  private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
  private val sockets = Collections.synchronizedList(mutableListOf<Socket>())
  val port: Int get() = server.localPort

  @Volatile var offline: Boolean = false
    set(value) {
      field = value
      if (value) synchronized(sockets) { sockets.forEach { runCatching { it.close() } }; sockets.clear() }
    }

  init {
    thread(isDaemon = true, name = "toggle-proxy") {
      while (!server.isClosed) {
        val client = try { server.accept() } catch (_: Exception) { break }
        if (offline) { runCatching { client.close() }; continue }
        sockets += client
        thread(isDaemon = true) {
          try {
            val upstream = Socket("127.0.0.1", targetPort)
            sockets += upstream
            thread(isDaemon = true) { pipe(client.getInputStream(), upstream.getOutputStream(), client, upstream) }
            pipe(upstream.getInputStream(), client.getOutputStream(), client, upstream)
          } catch (_: Exception) {
            runCatching { client.close() }
          }
        }
      }
    }
  }

  private fun pipe(input: InputStream, output: OutputStream, a: Socket, b: Socket) {
    try {
      val buffer = ByteArray(16 * 1024)
      while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        output.write(buffer, 0, n); output.flush()
      }
    } catch (_: Exception) {
    } finally {
      runCatching { a.close() }; runCatching { b.close() }
    }
  }

  fun close() {
    runCatching { server.close() }
    offline = true
  }
}
