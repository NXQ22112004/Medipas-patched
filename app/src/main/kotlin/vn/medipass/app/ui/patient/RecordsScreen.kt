package vn.medipass.app.ui.patient

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.medipass.app.data.*
import vn.medipass.app.ui.components.*
import vn.medipass.app.ui.theme.*

internal const val ALL_RECORDS = "Tất cả"
private const val TITLE_MAX = 160
private const val CONTENT_MAX = 3000
private const val EARLIEST_VISIT_MS = -2_208_988_800_000L // 01/01/1900
private val viDate = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.forLanguageTag("vi")).apply { isLenient = false }

/** Parses dd/MM/yyyy; null when empty, or Long.MIN_VALUE when the text is not a valid past date. */
private fun parseVisitDate(text: String): Long? {
  if (text.isBlank()) return null
  // "yyyy" alone also accepts 26 as the year 26 (BN2-07).
  if (!Regex("""\d{1,2}/\d{1,2}/\d{4}""").matches(text.trim())) return Long.MIN_VALUE
  val parsed = runCatching { viDate.parse(text.trim())?.time }.getOrNull() ?: return Long.MIN_VALUE
  return if (parsed > System.currentTimeMillis() || parsed < EARLIEST_VISIT_MS) Long.MIN_VALUE else parsed
}

@Composable
internal fun RecordsScreen(state: DemoAppState, filter: String, onFilter: (String) -> Unit) {
  // Everything in the form is saved across rotation and kept until the server has accepted it (BN-03).
  var addDialog by rememberSaveable { mutableStateOf(false) }
  var editingId by rememberSaveable { mutableStateOf<String?>(null) }
  var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
  var newTitle by rememberSaveable { mutableStateOf("") }
  var newContent by rememberSaveable { mutableStateOf("") }
  var facility by rememberSaveable { mutableStateOf("") }
  var clinician by rememberSaveable { mutableStateOf("") }
  var diagnosis by rememberSaveable { mutableStateOf("") }
  var visitDate by rememberSaveable { mutableStateOf("") }
  var newScope by rememberSaveable { mutableStateOf("Lần khám gần đây") }
  val records = state.patientRecords

  fun clearForm() {
    newTitle = ""; newContent = ""; facility = ""; clinician = ""; diagnosis = ""; visitDate = ""
    newScope = "Lần khám gần đây"; editingId = null; addDialog = false
  }

  Page(
    "Hồ sơ của bạn",
    hero = {
      // One filter per record type, so "Khám bệnh" no longer also shows "Bệnh nền" (BN-10).
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TypeChip(ALL_RECORDS, Color.White, ink, filter == ALL_RECORDS) { onFilter(ALL_RECORDS) }
        recordTypes.forEach { type -> TypeChip(type.label, type.color, type.onColor, filter == type.label) { onFilter(type.label) } }
      }
      PrimaryAction("Thêm hồ sơ", icon = MediIcons.Plus, onDark = true) { clearForm(); addDialog = true }
    }
  ) {
    val wanted = recordTypes.firstOrNull { it.label == filter }?.scope
    val shown = records.filter { wanted == null || it.scope == wanted }.sortedByDescending { it.visitDate ?: it.recordedAt }
    if (shown.isEmpty()) {
      SoftCard {
        Text(if (records.isEmpty()) "Chưa có hồ sơ lưu trên máy chủ" else "Không có hồ sơ thuộc bộ lọc này", color = ink, style = MaterialTheme.typography.titleMedium)
        Text("Bạn có thể tạo hồ sơ mới; nội dung sẽ được mã hóa trước khi lưu.", color = mutedInk, fontSize = 14.sp)
      }
    }
    Column {
      var year: String? = null
      shown.forEach { record ->
        val day = formatDay(record.visitDate ?: record.recordedAt)
        if (day.takeLast(4) != year) {
          year = day.takeLast(4)
          Text("Năm $year", Modifier.padding(bottom = 10.dp), color = ink, style = MaterialTheme.typography.titleLarge)
        }
        TimelineRow(
          record, day,
          onEdit = {
            editingId = record.id; newScope = record.scope; newTitle = record.title; newContent = record.content
            facility = record.facility.orEmpty(); clinician = record.clinician.orEmpty(); diagnosis = record.diagnosis.orEmpty()
            visitDate = record.visitDate?.let { viDate.format(java.util.Date(it)) }.orEmpty()
            addDialog = true
          },
          onDelete = { deletingId = record.id }
        )
      }
    }
  }
  if (addDialog) {
    val parsedDate = parseVisitDate(visitDate)
    val problem = when {
      newTitle.isBlank() -> "Nhập tên hồ sơ"
      newContent.isBlank() -> "Nhập nội dung"
      newTitle.length > TITLE_MAX -> "Tên hồ sơ tối đa $TITLE_MAX ký tự"
      parsedDate == Long.MIN_VALUE -> "Ngày khám phải theo dạng ngày/tháng/năm và không ở tương lai"
      else -> null
    }
    AlertDialog(
      onDismissRequest = { if (state.busy == null) addDialog = false },
      title = { Text(if (editingId == null) "Thêm hồ sơ sức khỏe" else "Sửa hồ sơ") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Nội dung sẽ lưu vào cơ sở dữ liệu mã hóa của MediPass.", color = mutedInk, fontSize = 14.sp)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            recordTypes.forEach { type ->
              FilterChip(
                selected = newScope == type.scope,
                onClick = { newScope = type.scope },
                label = { Text(type.scope, fontSize = 13.sp) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = type.color, selectedLabelColor = type.onColor)
              )
            }
          }
          OutlinedTextField(
            value = newTitle, onValueChange = { newTitle = it.take(TITLE_MAX) }, label = { Text("Tên hồ sơ") }, singleLine = true,
            supportingText = { Text("${newTitle.length}/$TITLE_MAX") }
          )
          OutlinedTextField(
            value = visitDate, onValueChange = { visitDate = it.filter { c -> c.isDigit() || c == '/' }.take(10) },
            label = { Text("Ngày khám (ngày/tháng/năm, tùy chọn)") }, singleLine = true,
            isError = parsedDate == Long.MIN_VALUE
          )
          OutlinedTextField(value = facility, onValueChange = { facility = it.take(250) }, label = { Text("Cơ sở y tế (tùy chọn)") }, singleLine = true)
          OutlinedTextField(value = clinician, onValueChange = { clinician = it.take(120) }, label = { Text("Bác sĩ (tùy chọn)") }, singleLine = true)
          OutlinedTextField(value = diagnosis, onValueChange = { diagnosis = it.take(1500) }, label = { Text("Chẩn đoán (tùy chọn)") }, minLines = 2)
          OutlinedTextField(value = newContent, onValueChange = { newContent = it.take(CONTENT_MAX) }, label = { Text("Ghi chú / nội dung") }, minLines = 3)
          if (problem != null && (newTitle.isNotEmpty() || newContent.isNotEmpty() || visitDate.isNotEmpty())) {
            Text(problem, color = red, fontSize = 13.sp)
          }
          state.toast?.let { Text(it, color = amber, fontSize = 13.sp) }
          if (state.busy == "saveRecord") Text("Đang lưu lên máy chủ…", color = mutedInk, fontSize = 13.sp)
        }
      },
      confirmButton = {
        TextButton(
          enabled = problem == null && state.busy == null,
          onClick = {
            state.savePatientRecord(
              editingId, newScope, newTitle, newContent, facility, clinician, diagnosis,
              parsedDate?.takeIf { it != Long.MIN_VALUE }
            ) { clearForm() }
          }
        ) { Text("Lưu") }
      },
      dismissButton = { TextButton(onClick = { clearForm() }) { Text("Hủy") } }
    )
  }
  deletingId?.let { id ->
    val record = records.firstOrNull { it.id == id }
    AlertDialog(
      onDismissRequest = { deletingId = null },
      title = { Text("Xóa hồ sơ?") },
      text = { Text("“${record?.title.orEmpty()}” sẽ bị xóa khỏi máy chủ. Bác sĩ đang được chia sẻ cũng không còn thấy mục này.") },
      confirmButton = {
        TextButton(enabled = state.busy == null, onClick = { state.deletePatientRecord(id) { deletingId = null } }) { Text("Xóa hẳn", color = red) }
      },
      dismissButton = { TextButton(onClick = { deletingId = null }) { Text("Giữ lại") } }
    )
  }
}

@Composable
private fun TypeChip(label: String, color: Color, onColor: Color, selected: Boolean, onClick: () -> Unit) {
  // Opened from a folder on the home tab, the chosen filter may start outside the screen.
  val inView = remember { BringIntoViewRequester() }
  LaunchedEffect(selected) { if (selected) inView.bringIntoView() }
  FilterChip(
    modifier = Modifier.bringIntoViewRequester(inView),
    selected = selected,
    onClick = onClick,
    label = { Text(label, Modifier.padding(vertical = 8.dp)) },
    shape = RoundedCornerShape(22.dp),
    border = null,
    colors = FilterChipDefaults.filterChipColors(
      containerColor = LocalRolePalette.current.raised, labelColor = Color.White,
      selectedContainerColor = color, selectedLabelColor = onColor
    )
  )
}

/** One record on the timeline: the day on the left, the colored line of its type, and the record itself. */
@Composable
private fun TimelineRow(record: PatientRecord, day: String, onEdit: () -> Unit, onDelete: () -> Unit) {
  val type = recordTypeOf(record.scope)
  Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Column(Modifier.width(58.dp).padding(top = 4.dp)) {
      Text(day.take(2), color = ink, style = MaterialTheme.typography.headlineSmall)
      Text("Tháng " + day.substring(3, 5).toInt(), color = mutedInk, fontSize = 12.sp, maxLines = 2)
    }
    Box(Modifier.width(44.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
      Box(Modifier.width(12.dp).fillMaxHeight().background(type.color))
      IconDisc(type.icon, type.color, type.onColor)
    }
    Column(
      Modifier.weight(1f).padding(bottom = 14.dp).clip(RoundedCornerShape(4.dp, 22.dp, 22.dp, 22.dp)).background(type.tint)
        .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
      Text(record.scope + " · " + daysAgo(record.visitDate ?: record.recordedAt), color = ink, style = MaterialTheme.typography.labelMedium)
      Text(record.title, color = ink, style = MaterialTheme.typography.titleLarge)
      Text(record.content, color = ink, fontSize = 14.sp)
      record.diagnosis?.takeIf { it.isNotBlank() }?.let { Text("Chẩn đoán: $it", color = ink, fontSize = 14.sp) }
      record.facility?.takeIf { it.isNotBlank() }?.let { Text("Cơ sở: $it", color = mutedInk, fontSize = 13.sp) }
      record.clinician?.takeIf { it.isNotBlank() }?.let { Text("Bác sĩ: $it", color = mutedInk, fontSize = 13.sp) }
      // A record typed wrongly can be corrected or removed (BN-04).
      Row(Modifier.offset(x = (-14).dp)) {
        TextButton(onClick = onEdit, contentPadding = PaddingValues(0.dp)) { Text("Sửa", color = ink) }
        TextButton(onClick = onDelete, contentPadding = PaddingValues(0.dp)) { Text("Xóa", color = red) }
      }
    }
  }
}

/** Whole calendar days between the record and today, in words. */
internal fun daysAgo(epochMs: Long, now: Long = System.currentTimeMillis()): String {
  val zone = java.time.ZoneId.systemDefault()
  fun date(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
  val days = java.time.temporal.ChronoUnit.DAYS.between(date(epochMs), date(now))
  return when {
    days <= 0 -> "hôm nay"
    days == 1L -> "hôm qua"
    days < 30 -> "$days ngày trước"
    days < 365 -> "${days / 30} tháng trước"
    else -> "${days / 365} năm trước"
  }
}
