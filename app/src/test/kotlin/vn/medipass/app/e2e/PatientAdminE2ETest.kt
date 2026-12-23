package vn.medipass.app.e2e

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import vn.medipass.app.MainActivity
import vn.medipass.app.data.DemoAppState
import vn.medipass.app.data.api.ApiProvider
import vn.medipass.app.security.TestHooks
import vn.medipass.app.ui.MediPassViewModel

/**
 * End-to-end tests of the patient and admin roles on the real app screens against a running backend, like
 * DoctorEdgeCasesE2ETest: every screen and action, rotation, closing and reopening the app, losing the network
 * and double taps. Doctor actions are done over HTTP, like a second phone.
 *
 * Each check prints "CHECK|id|PASS or FAIL|description|detail"; the test fails at the end if any check failed.
 * Run one test method per Gradle invocation (see DoctorEdgeCasesE2ETest). Opt-in: MEDIPASS_E2E_BASE_URL and
 * MEDIPASS_E2E_PATIENT2; the registration test also needs MEDIPASS_E2E_MAILBOX (the fake SMTP Maildir).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PatientAdminE2ETest {
  @get:Rule val compose = createEmptyComposeRule()

  private val baseUrl: String? = System.getProperty("medipass.e2e.baseUrl")
  private val patient2: String? = System.getProperty("medipass.e2e.patient2")
  private lateinit var proxy: ToggleProxy
  private var scenario: ActivityScenario<MainActivity>? = null
  private val failures = mutableListOf<String>()

  private val patientEmail = "minh.nguyen.medipass.demo@gmail.com"
  private val doctorEmail = "tran.vanb.medipass.demo@gmail.com"
  private val adminEmail = "admin.medipass.demo@gmail.com"

  init {
    FakeAndroidKeyStore.install()
  }

  @Before
  fun setUp() {
    assumeTrue("MEDIPASS_E2E_BASE_URL not set", baseUrl != null && patient2 != null)
    proxy = ToggleProxy(java.net.URI(baseUrl!!).port)
    ApiProvider.baseUrlOverrideForTests = "http://127.0.0.1:${proxy.port}/"
    ApiProvider::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
    androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
      .getSharedPreferences("medipass_session", android.content.Context.MODE_PRIVATE).edit().clear().commit()
    TestHooks.autoUnlockForTests = true
    closeOpenShares(login(patientEmail))
  }

  @After
  fun tearDown() {
    runCatching { scenario?.close() }
    if (::proxy.isInitialized) proxy.close()
    TestHooks.autoUnlockForTests = false
    if (failures.isNotEmpty()) throw AssertionError("Failed checks: " + failures.joinToString())
  }

  private fun check(id: String, description: String, ok: Boolean, detail: String = "") {
    println("CHECK|$id|${if (ok) "PASS" else "FAIL"}|$description|${detail.replace("\n", " ")}")
    if (!ok) failures += id
  }

  // ---------------- HTTP (doctor's phone, admin tools, checks) ----------------
  private val client = okhttp3.OkHttpClient()

  private fun http(method: String, path: String, token: String? = null, body: Any? = null): Pair<Int, String> {
    val json = "application/json".toMediaType()
    val requestBody = body?.toString()?.toRequestBody(json) ?: if (method == "GET") null else "".toRequestBody(json)
    val request = okhttp3.Request.Builder()
      .url(baseUrl!!.trimEnd('/') + path)
      .method(method, requestBody)
      .header("X-MediPass-Device-Id", "e2e-other-phone-0001")
      .apply { token?.let { header("Authorization", "Bearer $it") } }
      .build()
    client.newCall(request).execute().use { response -> return response.code to (response.body?.string() ?: "") }
  }

  private fun login(email: String, password: String = "demo1234"): String =
    JSONObject(http("POST", "/api/auth/login", body = JSONObject().put("email", email).put("password", password)).second)
      .getString("accessToken")

  private fun array(pair: Pair<Int, String>): List<JSONObject> =
    runCatching { JSONArray(pair.second) }.getOrDefault(JSONArray()).let { arr -> (0 until arr.length()).map { arr.getJSONObject(it) } }

  private fun closeOpenShares(patient: String) {
    array(http("GET", "/api/shares/mine", patient)).filter { it.getString("status") in setOf("ACTIVE", "WAITING_FOR_PATIENT", "QR_READY") }
      .forEach { http("POST", "/api/shares/${it.getString("id")}/revoke", patient) }
  }

  private fun myShares(patient: String) = array(http("GET", "/api/shares/mine", patient))

  // ---------------- app helpers ----------------
  /**
   * Under Robolectric a dialog window is never drawn, so its Compose view keeps "layout pending" forever and
   * every wait times out. [pump] measures, lays out and draws every Compose view by hand before each step.
   */
  private fun pump() {
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)!!
    val roots = global.javaClass.getDeclaredField("mRoots").apply { isAccessible = true }.get(global) as List<*>
    roots.forEach { root ->
      val view = root!!.javaClass.getMethod("getView").invoke(root) as? android.view.View ?: return@forEach
      fun walk(x: android.view.View) {
        if (x is androidx.compose.ui.platform.ViewRootForTest && x.hasPendingMeasureOrLayout) {
          val v = x.view
          v.measure(android.view.View.MeasureSpec.makeMeasureSpec(v.width, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(v.height, android.view.View.MeasureSpec.EXACTLY))
          v.layout(v.left, v.top, v.right, v.bottom)
          if (v.width > 0 && v.height > 0) v.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)))
        }
        if (x is android.view.ViewGroup) for (i in 0 until x.childCount) walk(x.getChildAt(i))
      }
      walk(view)
    }
  }

  private fun waitFor(ms: Long, condition: () -> Boolean): Boolean {
    val deadline = System.currentTimeMillis() + ms
    while (!condition()) { if (System.currentTimeMillis() > deadline) return false; settle(50); Thread.sleep(10) }
    return true
  }

  /** Lets [ms] of app time pass, frame by frame, laying out dialogs on the way. */
  private fun settle(ms: Long = 300) {
    var t = 0L
    while (t < ms) { compose.mainClock.advanceTimeByFrame(); pump(); t += 16 }
  }

  private fun launch() {
    // The clock is stepped by hand: a blinking text cursor never lets Compose become idle on its own.
    compose.mainClock.autoAdvance = false
    scenario = ActivityScenario.launch(MainActivity::class.java)
    settle(500)
    settle()
  }

  private fun relaunch() {
    scenario?.close()
    launch()
  }

  private fun activity(): MainActivity {
    var result: MainActivity? = null
    scenario!!.onActivity { result = it }
    return result!!
  }

  private fun state(): DemoAppState = ViewModelProvider(activity())[MediPassViewModel::class.java].state

  /** Texts of every window (screen and dialogs). */
  private fun visibleTexts(): String = runCatching {
    pump()
    val roots = compose.onAllNodes(isRoot())
    (0 until roots.fetchSemanticsNodes().size).joinToString(" | ") { i ->
      Regex("Text = '\\[([^\\]]*)\\]'").findAll(roots[i].printToString(maxDepth = 60)).map { it.groupValues[1] }.joinToString(" | ")
    }
  }.getOrDefault("(no screen)")

  private fun hasText(text: String): Boolean { pump(); return compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

  private fun seeText(text: String, timeoutMs: Long = 45_000): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    compose.mainClock.autoAdvance = false
    try {
      while (!hasText(text)) {
        if (System.currentTimeMillis() > deadline) return false
        settle(50)
        Thread.sleep(10)
      }
      return true
    } finally {
      compose.mainClock.autoAdvance = false
    }
  }

  private fun waitForText(text: String, timeoutMs: Long = 45_000) {
    if (!seeText(text, timeoutMs)) {
      println("=== Screen while waiting for \"$text\" ===\n" + visibleTexts())
      throw AssertionError("Text not shown within ${timeoutMs / 1000} s: $text")
    }
  }

  /** Snackbar messages (and toasts) seen during [ms]. */
  private fun messagesDuring(ms: Long): List<String> {
    val seen = linkedSetOf<String>()
    val deadline = System.currentTimeMillis() + ms
    compose.mainClock.autoAdvance = false
    try {
      while (System.currentTimeMillis() < deadline) {
        state().toast?.let { seen += it }
        settle(50)
        Thread.sleep(10)
      }
    } finally {
      compose.mainClock.autoAdvance = false
    }
    return seen.toList()
  }

  /**
   * performScrollTo needs the clock to run: it loops until the node is on screen. With the clock stopped it never
   * ends, and with the clock running a dialog never becomes idle. So scroll with the clock running, and only when
   * no dialog is open (buttons in dialogs are on screen anyway).
   */
  private fun scrollIntoView(node: SemanticsNodeInteraction) {
    pump()
    if (compose.onAllNodes(isRoot()).fetchSemanticsNodes().size > 1) return
    compose.mainClock.autoAdvance = true
    try {
      runCatching { node.performScrollTo() }
    } finally {
      compose.mainClock.autoAdvance = false
    }
    pump()
  }

  private fun SemanticsNodeInteraction.tap() {
    pump()
    scenario!!.onActivity {
      val window = activity().window
      val imm = activity().getSystemService(android.view.inputmethod.InputMethodManager::class.java)
      imm.hideSoftInputFromWindow(window.decorView.windowToken, 0)
      window.decorView.findFocus()?.clearFocus()
    }
    settle(1_500)
    settle()
    scrollIntoView(this)
    settle()
    click(this)
    settle(600)
  }

  /**
   * Taps through the button's click action. A button at the very bottom of a page can sit under the bottom bar after
   * scrolling in Robolectric, where a simulated finger would hit the bar instead; a real user scrolls a bit more.
   */
  private fun click(node: SemanticsNodeInteraction) {
    runCatching { node.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }
      .onFailure { runCatching { node.performClick() } }
  }

  /** Two taps in a row, faster than any reply from the server. */
  private fun doubleTap(text: String) {
    settle(1_500)
    pump()
    settle()
    scrollIntoView(compose.onAllNodesWithText(text)[0])
    compose.mainClock.autoAdvance = false
    click(compose.onAllNodesWithText(text)[0])
    click(compose.onAllNodesWithText(text)[0])
    compose.mainClock.autoAdvance = false
  }

  private fun nav(title: String) {
    pump()
    // The bottom bar item is the last node with this exact text.
    val nodes = compose.onAllNodesWithText(title)
    nodes[nodes.fetchSemanticsNodes().size - 1].performClick()
    settle(1_000)
    settle()
  }

  private fun field(label: String): androidx.compose.ui.test.SemanticsNodeInteractionCollection = pump().let { compose.onAllNodes(hasSetTextAction() and hasText(label, substring = true)) }

  private fun type(label: String, text: String) {
    val nodes = field(label)
    nodes[nodes.fetchSemanticsNodes().size - 1].performTextInput(text)
    settle(100)
  }

  private fun signIn(email: String, password: String = "demo1234", expect: String) {
    waitForText("Mật khẩu", 15_000)
    type("Email", email)
    type("Mật khẩu", password)
    compose.onNodeWithText("Đăng nhập").tap()
    waitForText(expect)
  }

  private val englishCodes = Regex("\\b(QR_READY|QR_EXPIRED|WAITING_FOR_PATIENT|ACTIVE|REVOKED|EXPIRED|PATIENT|DOCTOR|ADMIN|[A-Z]+_[A-Z_]+)\\b")

  private fun englishCodesOnScreen(): List<String> =
    englishCodes.findAll(visibleTexts()).map { it.value }.filterNot { it == "API" }.distinct().toList()

  // =====================================================================================
  @Test
  fun patientEveryScreenSpeaksVietnamese() {
    launch(); signIn(patientEmail, expect = "Chào")
    val found = mutableMapOf<String, List<String>>()
    for (tab in listOf("Tổng quan", "Hồ sơ", "Chia sẻ", "Nhật ký", "Cá nhân")) {
      nav(tab); settle()
      found[tab] = englishCodesOnScreen()
    }
    found.forEach { (tab, codes) -> check("K-$tab", "Màn hình “$tab” không hiện mã tiếng Anh", codes.isEmpty(), codes.toString()) }
    nav("Nhật ký")
    val audit = visibleTexts()
    check("K-uuid", "Nhật ký không hiện mã hồ sơ / mã cài đặt dạng chuỗi dài khó hiểu",
      !Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}").containsMatchIn(audit), audit.take(300))
    nav("Cá nhân")
    check("K-role", "Trang Cá nhân ghi vai trò bằng tiếng Việt (“Bệnh nhân”)", hasText("Bệnh nhân"), visibleTexts().take(300))
  }

  // =====================================================================================
  @Test
  fun patientRecords() {
    launch(); signIn(patientEmail, expect = "Chào")
    val patient = login(patientEmail)
    nav("Hồ sơ")
    // H1: add a record through the dialog
    val title = "Khám tai mũi họng " + System.currentTimeMillis() % 100000
    compose.onNodeWithText("Thêm hồ sơ", substring = true).tap()
    check("H2", "Hộp thoại thêm hồ sơ có ô nhập ngày khám", hasText("Ngày khám"), visibleTexts().take(400))
    type("Tên hồ sơ", title)
    type("Chẩn đoán", "Viêm họng cấp")
    type("Ghi chú / nội dung", "Uống thuốc 5 ngày")
    // H6: rotation with the dialog open keeps what was typed
    scenario!!.recreate(); settle()
    check("H6", "Xoay máy khi đang nhập hồ sơ: hộp thoại và chữ vẫn còn", hasText("Thêm hồ sơ sức khỏe") && hasText(title), visibleTexts().take(300))
    if (!hasText("Thêm hồ sơ sức khỏe")) {
      compose.onNodeWithText("Thêm hồ sơ", substring = true).tap()
      if (!hasText(title)) type("Tên hồ sơ", title)
      if (!hasText("Uống thuốc 5 ngày")) type("Ghi chú / nội dung", "Uống thuốc 5 ngày")
    }
    val before = array(http("GET", "/api/records", patient)).size
    doubleTap("Lưu")
    val saveMsgs = messagesDuring(6_000)
    val after = array(http("GET", "/api/records", patient))
    check("H1", "Thêm hồ sơ: lưu được và hiện trong danh sách", seeText(title, 20_000), saveMsgs.toString())
    check("H5", "Bấm “Lưu” 2 lần chỉ tạo 1 hồ sơ", after.size - before == 1 && after.count { it.optString("title") == title } == 1,
      "trước $before, sau ${after.size}")
    // H3: the title box stops at the server limit and shows a counter, instead of a late server error
    compose.onNodeWithText("Thêm hồ sơ", substring = true).tap()
    type("Tên hồ sơ", "T".repeat(200))
    type("Ghi chú / nội dung", "Nội dung quan trọng không được mất")
    check("H3", "Ô tên hồ sơ dừng ở 160 ký tự và có bộ đếm", hasText("160/160") && !hasText("T".repeat(161)), visibleTexts().takeLast(300))
    // H4: saving without network keeps the form and says why
    proxy.offline = true
    compose.onNodeWithText("Lưu").tap()
    val offMsgs = messagesDuring(8_000)
    check("H4", "Lưu khi mất mạng: báo mất kết nối, hộp thoại và chữ vẫn còn",
      offMsgs.any { it.contains("kết nối") } && hasText("Nội dung quan trọng không được mất"), offMsgs.toString())
    proxy.offline = false
    // once the network is back the same form is saved without retyping
    waitFor(5_000) { state().busy == null }
    compose.onNodeWithText("Lưu").tap()
    check("H4b", "Có mạng lại: bấm Lưu lần nữa là lưu được, không phải gõ lại", seeText("Hồ sơ đã được lưu", 20_000) || waitFor(10_000) {
      array(http("GET", "/api/records", patient)).any { it.optString("content") == "Nội dung quan trọng không được mất" }
    })
    settle(1_000)
    // H7: filters follow the five record types
    nav("Hồ sơ")
    pump()
    scrollIntoView(compose.onNodeWithText("Khám bệnh"))
    runCatching { compose.onNodeWithText("Khám bệnh").performClick() }
    settle()
    val filtered = visibleTexts()
    check("H7", "Bộ lọc “Khám bệnh” không lẫn mục “Bệnh nền”", !filtered.contains("Bệnh nền ·"), filtered.take(300))
    check("H7b", "Có bộ lọc cho mục Dị ứng", hasText("Dị ứng"), filtered.take(200))
    // H8: a wrong record can be edited and deleted from the list
    runCatching { compose.onNodeWithText("Tất cả").performClick() }
    settle()
    check("H8", "Hồ sơ nhập sai có nút Sửa / Xóa", hasText("Sửa") && hasText("Xóa"), "")
    if (hasText("Sửa")) {
      // open the editor of the record just added (it is the newest, so the first card)
      compose.onAllNodesWithText("Sửa")[0].tap()
      settle()
      check("H8a", "Bấm Sửa: hộp thoại “Sửa hồ sơ” điền sẵn nội dung cũ", hasText("Sửa hồ sơ"), visibleTexts().takeLast(300))
      type("Chẩn đoán", " · đã sửa")
      compose.onNodeWithText("Lưu").tap()
      val edited = waitFor(15_000) {
        array(http("GET", "/api/records", patient)).any { it.optString("diagnosis").contains("đã sửa") }
      }
      check("H8b", "Sửa hồ sơ: máy chủ lưu nội dung mới", edited, "")
      val before = array(http("GET", "/api/records", patient)).size
      compose.onAllNodesWithText("Xóa")[0].tap()
      settle()
      check("H8c", "Bấm Xóa: hỏi lại trước khi xóa", hasText("Xóa hồ sơ?"))
      doubleTap("Xóa hẳn")
      val deleted = waitFor(15_000) { array(http("GET", "/api/records", patient)).size == before - 1 }
      val msgs = messagesDuring(3_000)
      check("H8d", "Xóa (bấm 2 lần): xóa đúng 1 hồ sơ, không báo lỗi", deleted && msgs.none { it.contains("Không xóa") }, "trước $before; $msgs")
    }
  }

  private fun SemanticsNodeInteraction.performTextClearance2() {
    runCatching { performTextClearance() }
  }

  // =====================================================================================
  @Test
  fun patientFoldersAndEmergencyCard() {
    launch(); signIn(patientEmail, expect = "Chào")
    waitForText("Amlodipine 5 mg")
    // A folder on the home tab opens the records of that type only.
    compose.onNodeWithText("Thuốc").tap()
    check("G1", "Chạm bìa “Thuốc” ở Tổng quan: chỉ thấy hồ sơ thuốc", hasText("Amlodipine 5 mg") && !hasText("Tái khám tim mạch"), visibleTexts().take(400))
    nav("Hồ sơ")
    check("G2", "Bấm tab Hồ sơ: hiện lại tất cả hồ sơ", hasText("Amlodipine 5 mg") && hasText("Tái khám tim mạch"), visibleTexts().take(400))

    nav("Tổng quan")
    compose.onNodeWithText("Thẻ\nkhẩn cấp").tap()
    check("G3", "Thẻ khẩn cấp hiện dị ứng, thuốc và bệnh nền", listOf("Penicillin", "Amlodipine 5 mg", "Tăng huyết áp").all { hasText(it) }, visibleTexts().take(400))
    check("G4b", "Thẻ khẩn cấp không hiện xét nghiệm và lần khám", !hasText("Kết quả xét nghiệm") && !hasText("Tái khám tim mạch"))
    val switches = compose.onAllNodesWithText("Thuốc đang dùng")
    switches[switches.fetchSemanticsNodes().size - 1].tap()
    check("G5b", "Tắt mục Thuốc: thuốc không còn trên thẻ", !hasText("Amlodipine 5 mg") && hasText("Penicillin"), visibleTexts().take(400))
    scenario!!.recreate(); settle()
    check("G6b", "Xoay máy: vẫn ở thẻ khẩn cấp, mục đã tắt vẫn tắt", hasText("Gọi cấp cứu 115") && !hasText("Amlodipine 5 mg"), visibleTexts().take(400))
    relaunch()
    if (seeText("Mở khóa", 15_000)) compose.onNodeWithText("Mở khóa").tap()
    waitForText("Chào", 30_000)
    compose.onNodeWithText("Thẻ\nkhẩn cấp").tap()
    check("G7", "Mở lại app: lựa chọn trên thẻ được giữ", hasText("Penicillin") && !hasText("Amlodipine 5 mg"), visibleTexts().take(400))
  }

  // =====================================================================================
  @Test
  fun patientShareFlow() {
    launch(); signIn(patientEmail, expect = "Chào")
    val patient = login(patientEmail)
    val doctor = login(doctorEmail)
    nav("Chia sẻ")
    if (hasText("Tạo phiên chia sẻ mới")) compose.onNodeWithText("Tạo phiên chia sẻ mới").tap()
    // S11: a changed selection survives rotation
    scrollIntoView(compose.onAllNodesWithText("Dị ứng")[0])
    compose.onAllNodesWithText("Dị ứng")[0].performClick()
    scrollIntoView(compose.onNodeWithText("Cho phép gửi ghi chú / đơn thuốc"))
    click(compose.onNodeWithText("Cho phép gửi ghi chú / đơn thuốc"))
    settle()
    scenario!!.recreate(); settle()
    val countBefore = myShares(patient).size
    doubleTap("Tiếp tục xác thực")
    check("S1", "Tạo mã QR: hiện màn hình mã", seeText("Sẵn sàng chia sẻ", 20_000), visibleTexts().take(200))
    val created = myShares(patient)
    check("S4", "Bấm “Tiếp tục xác thực” 2 lần chỉ tạo 1 mã", created.size - countBefore == 1, "trước $countBefore, sau ${created.size}")
    val qr = created.first()
    check("S11", "Bỏ chọn “Dị ứng”, cho phép ghi chú, rồi xoay máy: mã tạo ra đúng lựa chọn",
      !qr.getJSONArray("scopes").toString().contains("Dị ứng") && qr.optBoolean("allowNotes"), qr.toString().take(200))
    // S2: rotation keeps the QR code
    scenario!!.recreate(); settle()
    check("S2", "Xoay máy: mã QR vẫn còn", hasText("Sẵn sàng chia sẻ"), visibleTexts().take(200))
    val token = state().share?.token
    // S3: closing and reopening the app keeps the QR code
    relaunch()
    waitForText("Chào", 30_000)
    nav("Chia sẻ")
    check("S3", "Tắt mở lại app: mã QR còn hạn vẫn hiện lại được", seeText("Sẵn sàng chia sẻ", 10_000), visibleTexts().take(200))
    // The doctor scans (over HTTP). If the QR was lost, use the token kept by the test.
    val code = state().share?.token ?: token
    check("S-pre", "Có mã để bác sĩ quét (chuẩn bị)", code != null)
    val (claimCode, _) = http("POST", "/api/shares/claim", doctor, JSONObject().put("token", code))
    check("S-pre2", "Bác sĩ quét mã (chuẩn bị)", claimCode == 200, "HTTP $claimCode")
    check("S5", "Bệnh nhân thấy yêu cầu kèm tên bác sĩ", seeText("Yêu cầu chia sẻ hồ sơ", 30_000) && seeText("BS. Trần Văn B", 5_000), visibleTexts().take(300))
    doubleTap("Đồng ý")
    val approveMsgs = messagesDuring(6_000)
    check("S6", "Bấm “Đồng ý” 2 lần: phiên mở, không báo lỗi", seeText("Quyền truy cập đang mở", 20_000) &&
      approveMsgs.none { it.contains("đã thay đổi") || it.contains("Không thể") }, approveMsgs.toString())
    // S7/S8: a note from the doctor is approved once
    val shareId = myShares(patient).first { it.getString("status") == "ACTIVE" }.getString("id")
    val noteText = "Tái khám sau 7 ngày " + System.currentTimeMillis() % 100000
    http("POST", "/api/shares/$shareId/notes", doctor, JSONObject().put("content", noteText))
    nav("Tổng quan")
    check("S7", "Ghi chú của bác sĩ hiện để bệnh nhân duyệt", seeText("GHI CHÚ CHỜ BẠN DUYỆT", 30_000) && hasText(noteText), visibleTexts().take(300))
    doubleTap("Duyệt")
    val noteMsgs = messagesDuring(6_000)
    val saved = array(http("GET", "/api/records", patient)).count { it.optString("content") == noteText }
    check("S8", "Bấm “Duyệt” 2 lần: ghi chú lưu đúng 1 lần, không báo lỗi", saved == 1 && noteMsgs.none { it.contains("Không xử lý") || it.contains("đã thay đổi") },
      "số hồ sơ: $saved; $noteMsgs")
    // S9: revoke
    nav("Chia sẻ")
    compose.onNodeWithText("Thu hồi quyền truy cập").tap()
    check("S9", "Thu hồi: hiện “Bạn đã đóng phiên”, bác sĩ không đọc được nữa",
      seeText("Bạn đã đóng phiên", 20_000) && http("GET", "/api/shares/$shareId/records", doctor).first == 403, visibleTexts().take(200))
    // S10: the new-share screen must stay while the patient is choosing
    compose.onNodeWithText("Tạo phiên chia sẻ mới").tap()
    val stayed = !seeText("Bạn đã đóng phiên", 25_000)
    check("S10", "Bấm “Tạo phiên chia sẻ mới”: màn hình chọn mục không tự quay lại sau 15 giây", stayed && hasText("Bạn muốn chia sẻ gì?"), visibleTexts().take(200))
    // S12: decline
    if (!hasText("Tiếp tục xác thực")) { nav("Tổng quan"); nav("Chia sẻ") }
    compose.onNodeWithText("Tiếp tục xác thực").tap()
    waitForText("Sẵn sàng chia sẻ", 20_000)
    val second = myShares(patient).first()
    http("POST", "/api/shares/claim", doctor, JSONObject().put("token", state().share?.token))
    waitForText("Yêu cầu chia sẻ hồ sơ", 30_000)
    compose.onAllNodesWithText("Từ chối")[0].tap()
    // Once the server answer is loaded the closed screen names the reason ("Bạn đã từ chối yêu cầu").
    val closedShown = seeText("Bạn đã từ chối yêu cầu", 20_000) || hasText("Bạn đã đóng phiên")
    waitFor(10_000) { array(http("GET", "/api/shares/doctor", doctor)).any { it.getString("id") == second.getString("id") && it.getString("status") != "WAITING_FOR_PATIENT" } }
    val declined = array(http("GET", "/api/shares/doctor", doctor)).firstOrNull { it.getString("id") == second.getString("id") }
    check("S12", "Từ chối yêu cầu: phiên đóng, bác sĩ biết bị từ chối",
      closedShown && declined?.optString("closeReason") == "DECLINED",
      "màn hình đóng=$closedShown; lý do=${declined?.optString("closeReason")}; trạng thái=${declined?.optString("status")}; ${messagesDuring(1_000)}")
    // S13: cancelling an unused QR
    compose.onNodeWithText("Tạo phiên chia sẻ mới").tap()
    compose.onNodeWithText("Tiếp tục xác thực").tap()
    waitForText("Sẵn sàng chia sẻ", 20_000)
    val qrId = myShares(patient).first().getString("id")
    compose.onNodeWithText("Hủy mã QR").tap()
    val cancelMsgs = messagesDuring(4_000)
    waitFor(10_000) { myShares(patient).first { it.getString("id") == qrId }.getString("status") != "QR_READY" }
    val cancelled = myShares(patient).first { it.getString("id") == qrId }
    check("S13", "Hủy mã QR chưa dùng: mã bị hủy trên máy chủ", cancelled.getString("status") != "QR_READY",
      cancelled.getString("status") + " busy=" + state().busy + " " + cancelMsgs)
  }

  // =====================================================================================
  @Test
  fun patientOfflineAndReopen() {
    launch(); signIn(patientEmail, expect = "Chào")
    val doctor = login(doctorEmail)
    nav("Chia sẻ")
    if (hasText("Tạo phiên chia sẻ mới")) compose.onNodeWithText("Tạo phiên chia sẻ mới").tap()
    proxy.offline = true
    compose.onNodeWithText("Tiếp tục xác thực").tap()
    val m1 = messagesDuring(6_000)
    check("O1", "Tạo mã khi mất mạng: báo mất kết nối", m1.any { it.contains("kết nối") }, m1.toString())
    check("O4", "Mất mạng: đầu trang báo “MẤT KẾT NỐI”", seeText("MẤT KẾT NỐI", 20_000), visibleTexts().take(160))
    proxy.offline = false
    compose.onNodeWithText("Tiếp tục xác thực").tap()
    waitForText("Sẵn sàng chia sẻ", 20_000)
    http("POST", "/api/shares/claim", doctor, JSONObject().put("token", state().share?.token))
    waitForText("Yêu cầu chia sẻ hồ sơ", 30_000)
    proxy.offline = true
    compose.onNodeWithText("Đồng ý").tap()
    val m2 = messagesDuring(6_000)
    check("O2", "Đồng ý khi mất mạng: báo mất kết nối, yêu cầu vẫn còn", m2.any { it.contains("kết nối") } && hasText("Yêu cầu chia sẻ hồ sơ"), m2.toString())
    proxy.offline = false
    compose.onNodeWithText("Đồng ý").tap()
    check("O3", "Có mạng lại: đồng ý được", seeText("Quyền truy cập đang mở", 20_000), visibleTexts().take(200))
    // O7: reopening the app asks for the phone lock before showing anything
    scenario!!.close()
    TestHooks.autoUnlockForTests = false
    launch()
    check("O7", "Mở lại app: app khóa trước khi hiện hồ sơ", seeText("Ứng dụng đã khóa", 20_000) && !hasText("Quyền truy cập đang mở"), visibleTexts().take(200))
    check("O7b", "Màn hình khóa có lối thoát “Đăng nhập lại bằng mật khẩu” cho máy không cài khóa màn hình", hasText("Đăng nhập lại bằng mật khẩu"))
    TestHooks.autoUnlockForTests = true
    compose.onNodeWithText("Mở khóa").tap()
    check("O7c", "Mở khóa xong: vào lại đúng phiên đang mở", seeText("Chào", 20_000), visibleTexts().take(200))
    // O5: reopening without network keeps the patient signed in
    scenario!!.close()
    proxy.offline = true
    launch()
    check("O5", "Mở app khi mất mạng: không bị đăng xuất", seeText("Không kết nối được máy chủ", 20_000) && !hasText("Tạo tài khoản mới"), visibleTexts().take(200))
    proxy.offline = false
    runCatching { compose.onNodeWithText("Thử lại ngay").tap() }
    if (seeText("Mở khóa", 15_000)) compose.onNodeWithText("Mở khóa").tap()
    check("O6", "Có mạng lại: tự vào lại, phiên chia sẻ vẫn mở", seeText("Chào", 30_000), visibleTexts().take(200))
  }

  // =====================================================================================
  @Test
  fun patientRegistrationAndLogout() {
    val email = registerThroughDialog("PATIENT", "Phạm Thị Tư", prefix = "G") ?: return
    // the login form keeps the email; type the password and sign in
    signInAfterRegistration(email)
    check("G4", "Tài khoản mới đăng nhập được, trang chủ trống có hướng dẫn", hasText("Chưa có hồ sơ"), visibleTexts().take(300))
    // logout from the role menu
    compose.onAllNodesWithText("Bệnh nhân")[0].performClick()
    settle()
    compose.onNodeWithText("Đăng xuất").performClick()
    check("G5", "Đăng xuất: về màn hình đăng nhập", seeText("Tạo tài khoản mới", 20_000), visibleTexts().take(200))
    relaunch()
    check("G6", "Đăng xuất rồi mở lại app: vẫn ở màn hình đăng nhập", seeText("Tạo tài khoản mới", 15_000) && !hasText("Chào"), visibleTexts().take(200))
  }

  @Test
  fun doctorRegistrationWithOtp() {
    val email = registerThroughDialog("DOCTOR", "Bác sĩ Đỗ Văn Năm", prefix = "R") ?: return
    check("R-doc1", "Đăng ký bác sĩ: báo chờ admin duyệt", hasText("chờ admin duyệt") || state().toast.orEmpty().contains("chờ admin duyệt"), visibleTexts().take(200))
    val (code, body) = http("POST", "/api/auth/login", body = JSONObject().put("email", email).put("password", "matkhau-123456"))
    check("R-doc2", "Bác sĩ mới chưa được duyệt: chưa đăng nhập được", code == 403, "$code $body")
    val admin = login(adminEmail)
    val pending = array(http("GET", "/api/admin/doctors", admin)).firstOrNull { it.getString("email") == email }
    check("R-doc3", "Admin thấy bác sĩ mới ở trạng thái chờ duyệt, kèm cơ sở công tác", pending?.getString("status") == "PENDING" && pending.optString("organization").contains("Bệnh viện E2E"), pending.toString())
  }

  /** Opens the registration dialog, checks the OTP field, sends the code, reads it from the mailbox and registers. */
  private fun registerThroughDialog(role: String, name: String, prefix: String): String? {
    val mailbox = System.getenv("MEDIPASS_E2E_MAILBOX")
    assumeTrue("MEDIPASS_E2E_MAILBOX not set", mailbox != null)
    launch()
    waitForText("Tạo tài khoản mới", 15_000)
    compose.onNodeWithText("Tạo tài khoản mới").performClick()
    settle()
    val email = "${role.lowercase()}.e2e.${System.currentTimeMillis() % 1000000}@test.vn"
    check("$prefix-otp0", "Mở hộp thoại đăng ký ($role): ô nhập mã OTP hiện ngay", field("Mã OTP email").fetchSemanticsNodes().isNotEmpty(), visibleTexts().take(300))
    type("Họ và tên", name)
    type("Email", email)
    type("Mật khẩu (ít nhất 10 ký tự)", "matkhau-123456")
    if (role == "DOCTOR") {
      compose.onNodeWithText("Bác sĩ").performClick(); settle()
      type("Cơ sở công tác", "Bệnh viện E2E")
    }
    scenario!!.recreate(); settle()
    check("${prefix}1", "Xoay máy khi đang đăng ký: hộp thoại và chữ vẫn còn", hasText("Đăng ký MediPass") && hasText(name), visibleTexts().take(300))
    if (!hasText("Đăng ký MediPass")) return null
    val inbox = java.io.File(mailbox, "new")
    val before = inbox.listFiles().orEmpty().map { it.name }.toSet()
    val clickedAt = System.currentTimeMillis()
    compose.onNodeWithText("Gửi mã OTP").performClick()
    val answered = seeText("Gửi lại mã sau", 10_000)
    val answerMs = System.currentTimeMillis() - clickedAt
    println("TIMING|$prefix|server answered OTP request in $answerMs ms")
    check("$prefix-otp1", "Bấm Gửi mã OTP: máy chủ trả lời ngay (dưới 3 giây), nút chuyển sang đếm ngược", answered && answerMs < 3_000, "$answerMs ms; " + visibleTexts().take(200))
    check("$prefix-otp2", "Sau khi gửi: có hướng dẫn xem cả mục Spam", hasText("Spam"))
    check("$prefix-otp3", "Trong 60 giây không bấm gửi lại được (tránh bấm liên tục)", compose.onAllNodes(hasText("Gửi lại mã sau", substring = true) and isEnabled()).fetchSemanticsNodes().isEmpty())
    var code: String? = null
    while (code == null && System.currentTimeMillis() - clickedAt < 60_000) {
      code = inbox.listFiles().orEmpty().filter { it.name !in before }.map { it.readText() }.lastOrNull { it.contains(email) }
        ?.let { Regex("\\b(\\d{6})\\b").findAll(it.substringAfter("\n\n")).lastOrNull()?.value }
      if (code == null) settle(200)
    }
    println("TIMING|$prefix|mail with the code arrived ${System.currentTimeMillis() - clickedAt} ms after the click")
    check("$prefix-pre", "Nhận được mã OTP qua email", code != null)
    scenario!!.recreate(); settle()
    check("$prefix-otp4", "Xoay máy sau khi gửi mã: ô OTP và đếm ngược vẫn còn", field("Mã OTP email").fetchSemanticsNodes().isNotEmpty() && hasText("Gửi lại mã sau"), visibleTexts().take(300))
    type("Mã OTP email", if (code!!.startsWith("1")) "2" + code.drop(1) else "1" + code.drop(1))
    compose.onAllNodesWithText("Đăng ký")[compose.onAllNodesWithText("Đăng ký").fetchSemanticsNodes().size - 1].performClick()
    val wrong = messagesDuring(5_000)
    check("${prefix}2", "Nhập sai OTP: hộp thoại giữ nguyên, báo lỗi tiếng Việt", hasText("Đăng ký MediPass") && wrong.isNotEmpty() && wrong.none { Regex("[A-Z]{4,}").containsMatchIn(it) }, wrong.toString())
    val otpField = field("Mã OTP email"); val last = otpField.fetchSemanticsNodes().size - 1
    otpField[last].performTextClearance(); otpField[last].performTextInput(code)
    compose.onAllNodesWithText("Đăng ký")[compose.onAllNodesWithText("Đăng ký").fetchSemanticsNodes().size - 1].performClick()
    check("${prefix}3", "Nhập đúng OTP: đăng ký thành công", seeText("Đăng ký thành công", 20_000) || messagesDuring(1).any { it.contains("Đăng ký thành công") }, visibleTexts().take(200))
    return email
  }

  @Test
  fun registrationOtpOffline() {
    launch()
    waitForText("Tạo tài khoản mới", 15_000)
    compose.onNodeWithText("Tạo tài khoản mới").performClick(); settle()
    type("Email", "offline.e2e.${System.currentTimeMillis() % 1000000}@test.vn")
    proxy.offline = true
    compose.onNodeWithText("Gửi mã OTP").performClick()
    val msgs = messagesDuring(8_000)
    check("R-off1", "Mất mạng khi bấm Gửi mã OTP: báo lỗi kết nối bằng tiếng Việt", msgs.any { it.contains("kết nối") }, msgs.toString())
    check("R-off2", "Mất mạng: ô OTP vẫn hiện, nút gửi lại bấm được ngay (không bị đếm ngược)", field("Mã OTP email").fetchSemanticsNodes().isNotEmpty() && compose.onAllNodes(androidx.compose.ui.test.hasText("Gửi lại mã OTP") and isEnabled()).fetchSemanticsNodes().isNotEmpty(), visibleTexts().take(300))
    proxy.offline = false
    compose.onNodeWithText("Gửi lại mã OTP").performClick()
    check("R-off3", "Có mạng lại: gửi được mã", seeText("Gửi lại mã sau", 10_000), visibleTexts().take(300))
  }

  private fun signInAfterRegistration(email: String) {
    waitForText("Mật khẩu", 15_000)
    val emailField = field("Email"); val e = emailField.fetchSemanticsNodes().size - 1
    emailField[e].performTextClearance(); emailField[e].performTextInput(email)
    val pw = field("Mật khẩu"); val p = pw.fetchSemanticsNodes().size - 1
    pw[p].performTextClearance(); pw[p].performTextInput("matkhau-123456")
    compose.onNodeWithText("Đăng nhập").tap()
    waitForText("Chào", 30_000)
  }

  // =====================================================================================
  @Test
  fun adminEveryScreen() {
    val admin = login(adminEmail)
    // a failed login of the patient, to produce an alert, and patient 2 locked by five wrong passwords
    http("POST", "/api/auth/login", body = JSONObject().put("email", patientEmail).put("password", "sai-mat-khau"))
    repeat(5) { http("POST", "/api/auth/login", body = JSONObject().put("email", patient2!!.substringBefore(":")).put("password", "sai-mat-khau-000")) }
    launch(); signIn(adminEmail, expect = "Trung tâm kiểm soát")
    val doctors = array(http("GET", "/api/admin/doctors", admin))
    val pending = doctors.firstOrNull { it.getString("status") == "PENDING" }
    check("AA1", "Tổng quan admin: số bác sĩ chờ duyệt đúng", pending == null || hasText(pending.getString("displayName")), visibleTexts().take(300))
    check("AA2", "Tổng quan admin có cả nút Duyệt và Từ chối cho bác sĩ chờ", pending == null || (hasText("Duyệt tài khoản bác sĩ") && hasText("Từ chối")), visibleTexts().take(300))
    check("AA-codes-home", "Tổng quan admin không hiện mã tiếng Anh", englishCodesOnScreen().isEmpty(), englishCodesOnScreen().toString())
    nav("Bác sĩ")
    check("AA3", "Tab Bác sĩ liệt kê mọi bác sĩ kèm trạng thái", doctors.all { hasText(it.getString("displayName")) }, visibleTexts().take(300))
    scenario!!.recreate(); settle()
    check("AA9", "Xoay máy: vẫn ở tab Bác sĩ", hasText("Tài khoản bác sĩ"))
    if (pending != null) {
      doubleTap("Duyệt")
      val msgs = messagesDuring(6_000)
      val (code, _) = http("POST", "/api/auth/login", body = JSONObject().put("email", pending.getString("email")).put("password", "demo1234"))
      check("AA4", "Duyệt bác sĩ (bấm 2 lần): bác sĩ đăng nhập được, không báo lỗi", code == 200 && msgs.none { it.contains("Không thể") }, "login $code; $msgs")
    }
    // revoke then approve again the demo doctor
    // the first "Thu hồi quyền" button belongs to the first active doctor in the list (sorted by name)
    val target = array(http("GET", "/api/admin/doctors", admin)).first { it.getString("status") == "APPROVED" }
    doubleTap("Thu hồi quyền (đóng mọi phiên đang mở)")
    waitFor(20_000) { state().doctorAccounts.any { it.id == target.getString("id") && it.status == "DISABLED" } }
    val (blocked, body) = http("POST", "/api/auth/login", body = JSONObject().put("email", target.getString("email")).put("password", "demo1234"))
    check("AA6", "Thu hồi bác sĩ: bác sĩ không đăng nhập được, được báo lý do", blocked == 403 && body.contains("thu hồi"), "$blocked $body")
    seeText("Duyệt lại", 10_000)
    compose.onAllNodesWithText("Duyệt lại")[0].tap()
    waitFor(20_000) { state().doctorAccounts.any { it.id == target.getString("id") && it.status == "APPROVED" } }
    check("AA8", "Duyệt lại bác sĩ đã thu hồi", http("POST", "/api/auth/login", body = JSONObject().put("email", target.getString("email")).put("password", "demo1234")).first == 200)
    nav("Cảnh báo")
    val alerts = visibleTexts()
    check("AA10", "Cảnh báo cho biết tài khoản nào bị đăng nhập sai", alerts.contains("minh.nguyen") || alerts.contains("Minh Nguyễn"), alerts.take(300))
    check("AA11", "Cảnh báo hiện bằng tiếng Việt, không hiện mã như LOGIN_FAILED", englishCodesOnScreen().isEmpty(), englishCodesOnScreen().toString())
    check("AA15", "Admin có danh sách tài khoản, thấy tài khoản bị khóa", hasText("Tài khoản người dùng") && hasText("Tạm khóa do sai mật khẩu"), visibleTexts().takeLast(300))
    if (hasText("Mở khóa tài khoản")) {
      doubleTap("Mở khóa tài khoản")
      val p2 = patient2!!.split(":")
      val ok = waitFor(15_000) { http("POST", "/api/auth/login", body = JSONObject().put("email", p2[0]).put("password", p2[1])).first == 200 }
      check("AA15b", "Bấm “Mở khóa tài khoản”: người dùng đăng nhập lại được ngay", ok)
    }
    nav("Toàn vẹn")
    compose.onNodeWithText("Chạy kiểm tra toàn vẹn").tap()
    check("AA12", "Kiểm tra toàn vẹn nhật ký: báo toàn vẹn", seeText("Chuỗi nhật ký toàn vẹn", 20_000), visibleTexts().take(200))
    // offline
    nav("Bác sĩ")
    proxy.offline = true
    compose.onAllNodesWithText("Thu hồi quyền (đóng mọi phiên đang mở)")[0].tap()
    val off = messagesDuring(6_000)
    check("AA13", "Admin thao tác khi mất mạng: báo mất kết nối", off.any { it.contains("kết nối") }, off.toString())
    check("AA14", "Admin mất mạng: đầu trang báo “MẤT KẾT NỐI”", seeText("MẤT KẾT NỐI", 20_000))
    proxy.offline = false
    TestHooks.autoUnlockForTests = false
    relaunch()
    check("AA16", "Mở lại app admin: app khóa trước", seeText("Ứng dụng đã khóa", 20_000), visibleTexts().take(160))
  }
}
