package vn.medipass.app.ui.patient

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.medipass.app.data.*
import vn.medipass.app.ui.components.*
import vn.medipass.app.ui.theme.*

internal const val EMERGENCY_CARD = "Thẻ khẩn cấp"

private val emergencyTypes = listOf("Dị ứng", "Thuốc đang dùng", "Bệnh nền").map(::recordTypeOf)

/**
 * What a helper needs first, from records already loaded for the signed-in patient. It sits behind the app lock like
 * every other screen. Which parts are shown is the patient's choice; only those on/off choices are kept on the phone,
 * never the records.
 */
@Composable
internal fun EmergencyCardScreen(state: DemoAppState, onBack: () -> Unit) {
  val context = LocalContext.current
  val prefs = remember { context.getSharedPreferences("medipass_emergency_card", Context.MODE_PRIVATE) }
  fun key(type: RecordType) = state.userEmail.hashCode().toString() + ":" + type.scope
  val shown = remember(state.userEmail) {
    mutableStateMapOf<String, Boolean>().apply { emergencyTypes.forEach { put(it.scope, prefs.getBoolean(key(it), true)) } }
  }
  Column(
    Modifier.fillMaxSize().background(coralGround).verticalScroll(rememberScrollState()).padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = onBack) { Icon(MediIcons.Back, "Quay lại", tint = ink) }
      Text(EMERGENCY_CARD, color = ink, style = MaterialTheme.typography.headlineLarge)
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.White)) {
      Row(Modifier.fillMaxWidth().background(ink).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("Người bệnh", color = PatientPalette.onDeepMuted, fontSize = 14.sp)
          Text(state.userName, color = Color.White, style = MaterialTheme.typography.headlineMedium)
        }
        Icon(MediIcons.Cross, null, Modifier.size(44.dp), tint = coral)
      }
      Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        val visible = emergencyTypes.filter { shown[it.scope] == true }
        if (visible.isEmpty()) Text("Thẻ đang trống. Bật một mục bên dưới để hiện.", color = ink)
        visible.forEach { type ->
          val records = state.patientRecords.filter { it.scope == type.scope }
          Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconDisc(type.icon, type.color, type.onColor)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(type.scope, color = mutedInk, fontSize = 13.sp)
              // "Nothing recorded" is not the same as "no allergy", and a helper must not read it that way.
              if (records.isEmpty()) Text("Chưa ghi trong hồ sơ", color = ink, style = MaterialTheme.typography.titleMedium)
              records.forEach { record ->
                Column {
                  Text(record.title, color = ink, style = MaterialTheme.typography.titleLarge)
                  Text(record.content, color = ink, fontSize = 14.sp)
                }
              }
            }
          }
        }
      }
    }
    Column {
      Text("Bạn chọn mục được hiện", color = ink, style = MaterialTheme.typography.titleLarge)
      emergencyTypes.forEach { type ->
        val on = shown[type.scope] == true
        Row(
          Modifier.fillMaxWidth().toggleable(value = on, role = Role.Switch) { value ->
            shown[type.scope] = value
            prefs.edit().putBoolean(key(type), value).apply()
          }.padding(vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(type.scope, Modifier.weight(1f), color = ink, fontWeight = FontWeight.SemiBold)
          Switch(
            checked = on, onCheckedChange = null,
            colors = SwitchDefaults.colors(uncheckedTrackColor = coralGround, uncheckedBorderColor = ink, uncheckedThumbColor = ink)
          )
        }
      }
    }
    // Opens the dialer with the number filled in; the person still presses call.
    PrimaryAction("Gọi cấp cứu 115", icon = MediIcons.Phone, container = red) {
      runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:115"))) }
        .onFailure { state.showMessage("Máy này không gọi điện được · hãy dùng điện thoại khác để gọi 115") }
    }
    Text("Chỉ xem được sau khi mở khóa MediPass.", Modifier.fillMaxWidth(), color = ink, fontSize = 14.sp, textAlign = TextAlign.Center)
  }
}
