package vn.medipass.app.security

import android.content.Context
import android.os.Build
import com.scottyab.rootbeer.RootBeer

data class DeviceIntegrityState(
  val checked: Boolean = false,
  val rooted: Boolean = false,
  val emulator: Boolean = false
) {
  val compromised: Boolean get() = rooted || emulator
}

object DeviceIntegrity {
  fun detect(context: Context): DeviceIntegrityState {
    val rooted = runCatching { RootBeer(context.applicationContext).isRooted }.getOrDefault(false)
    val emulator = isEmulator(
      Build.FINGERPRINT,
      Build.MODEL,
      Build.MANUFACTURER,
      Build.PRODUCT,
      Build.HARDWARE
    )
    return DeviceIntegrityState(checked = true, rooted = rooted, emulator = emulator)
  }

  fun isEmulator(
    fingerprint: String,
    model: String,
    manufacturer: String,
    product: String,
    hardware: String
  ): Boolean {
    val values = listOf(fingerprint, model, manufacturer, product, hardware).map { it.lowercase() }
    return values[0].startsWith("generic")
      || values[1].contains("emulator")
      || values[1].contains("sdk_gphone")
      || values[2].contains("genymotion")
      || values[3].contains("sdk")
      || values[3].contains("emulator")
      || values[4].contains("goldfish")
      || values[4].contains("ranchu")
  }
}
