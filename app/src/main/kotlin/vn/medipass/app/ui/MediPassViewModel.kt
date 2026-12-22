package vn.medipass.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import vn.medipass.app.data.DemoAppState

/**
 * Keeps the app state alive across screen rotation and other configuration changes. Before, the state was
 * created inside the composable and was rebuilt on every rotation, which lost the doctor's pending request
 * and dropped QR scans that arrived while the session was being restored (BS-03).
 */
class MediPassViewModel(application: Application) : AndroidViewModel(application) {
  val state = DemoAppState(application, viewModelScope)
}
