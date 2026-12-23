package vn.medipass.app

import android.os.Build
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import vn.medipass.app.security.DeviceIntegrity
import vn.medipass.app.security.DeviceIntegrityState
import vn.medipass.app.security.TapjackingProtection
import vn.medipass.app.ui.MediPassApp
import vn.medipass.app.ui.theme.MediPassTheme
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class MainActivity : FragmentActivity() {
  private var deviceIntegrity by mutableStateOf(DeviceIntegrityState())
  private var rejectingObscuredGesture = false

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Release builds block screenshots and screen sharing of health data. Debug builds allow them so the app can
    // be demonstrated on a projector or recorded (BS-02).
    if (!BuildConfig.DEBUG) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    window.decorView.filterTouchesWhenObscured = true
    // The header is dark in every role, so the clock and battery icons on it must be light.
    enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))

    Thread({
      val result = DeviceIntegrity.detect(applicationContext)
      runOnUiThread { deviceIntegrity = result }
    }, "medipass-device-integrity").apply {
      isDaemon = true
      start()
    }

    setContent {
      MediPassTheme {
        MediPassApp(
          onStepUp = { title, onAuthenticated -> authenticateWithKeystore(title, onAuthenticated) },
          onUnlock = { title, onAuthenticated -> authenticateForUnlock(title, onAuthenticated) },
          deviceIntegrity = deviceIntegrity
        )
      }
    }
  }

  override fun dispatchTouchEvent(event: MotionEvent): Boolean {
    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
      val partiallyObscuredFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED
      } else {
        0
      }
      rejectingObscuredGesture = TapjackingProtection.isObscured(
        event.flags,
        MotionEvent.FLAG_WINDOW_IS_OBSCURED,
        partiallyObscuredFlag
      )
    }
    if (rejectingObscuredGesture) {
      if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
        rejectingObscuredGesture = false
      }
      return true
    }
    return super.dispatchTouchEvent(event)
  }

  private fun authenticateWithKeystore(title: String, onAuthenticated: () -> Unit) {
    if (BuildConfig.DEBUG && vn.medipass.app.security.TestHooks.autoUnlockForTests) {
      onAuthenticated()
      return
    }
    try {
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.ENCRYPT_MODE, getOrCreateStepUpKey())
      val prompt = BiometricPrompt(
        this,
        ContextCompat.getMainExecutor(this),
        object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            runCatching {
              result.cryptoObject?.cipher?.doFinal("MediPass step-up".toByteArray())
            }.onSuccess { onAuthenticated() }
              .onFailure { notifyStepUpUnavailable("Xác thực không hợp lệ, vui lòng thử lại.") }
          }

          override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON && errorCode != BiometricPrompt.ERROR_USER_CANCELED) {
              notifyStepUpUnavailable("Không xác thực được: $errString")
            }
          }
        }
      )
      // From Android 11 the screen PIN is accepted too, still bound to the Keystore key, so a phone or
      // emulator without fingerprint can still create a QR or approve (CH-02).
      val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle("Xác thực để tiếp tục thao tác nhạy cảm")
        .apply {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
          } else {
            setNegativeButtonText("Hủy")
          }
        }
        .build()
      prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    } catch (_: android.security.keystore.KeyPermanentlyInvalidatedException) {
      // A new fingerprint/face was enrolled: drop the old key so the next attempt creates a fresh one.
      runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(STEP_UP_KEY_ALIAS) }
      notifyStepUpUnavailable("Sinh trắc học trên máy vừa thay đổi. Hãy bấm lại để xác thực.")
    } catch (_: Exception) {
      // Sensitive actions remain blocked when strong biometric authentication is unavailable,
      // but the user must be told instead of the button silently doing nothing.
      notifyStepUpUnavailable(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "Máy chưa đặt mã khóa màn hình hay vân tay. Hãy đặt trong Cài đặt › Bảo mật rồi thử lại."
        else "Thiết bị chưa bật sinh trắc học mạnh (vân tay/khuôn mặt). Hãy cài đặt trong Cài đặt hệ thống."
      )
    }
  }

  private fun authenticateForUnlock(title: String, onAuthenticated: () -> Unit) {
    if (BuildConfig.DEBUG && vn.medipass.app.security.TestHooks.autoUnlockForTests) {
      onAuthenticated()
      return
    }
    // A phone with no fingerprint and no screen PIN cannot unlock: say so instead of a button that does nothing (CH-02).
    val unlockAuthenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
      BiometricManager.from(this).canAuthenticate(unlockAuthenticators) != BiometricManager.BIOMETRIC_SUCCESS
    ) {
      notifyStepUpUnavailable("Máy chưa đặt mã khóa màn hình hay vân tay. Hãy đặt trong Cài đặt, hoặc bấm “Đăng nhập lại bằng mật khẩu”.")
      return
    }
    val prompt = BiometricPrompt(
      this,
      ContextCompat.getMainExecutor(this),
      object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
          onAuthenticated()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
          if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON && errorCode != BiometricPrompt.ERROR_USER_CANCELED) {
            notifyStepUpUnavailable("Không mở khóa được: $errString")
          }
        }
      }
    )
    val builder = BiometricPrompt.PromptInfo.Builder()
      .setTitle(title)
      .setSubtitle("Mở khóa bằng sinh trắc học hoặc mã khóa thiết bị")
    when {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
        builder.setAllowedAuthenticators(
          BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
      }
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> builder.setDeviceCredentialAllowed(true)
      else -> builder.setNegativeButtonText("Hủy")
    }
    runCatching { prompt.authenticate(builder.build()) }
  }

  private fun getOrCreateStepUpKey(): SecretKey {
    val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val alias = STEP_UP_KEY_ALIAS
    (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    val spec = KeyGenParameterSpec.Builder(
      alias,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setRandomizedEncryptionRequired(true)
      .setUserAuthenticationRequired(true)
      .apply {
        // A key that also accepts the screen PIN cannot be tied to biometric enrollment.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        } else {
          setUserAuthenticationValidityDurationSeconds(-1)
        }
      }
      .build()
    generator.init(spec)
    return generator.generateKey()
  }

  private fun notifyStepUpUnavailable(message: String) {
    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
  }

  private companion object {
    // v2: the key also accepts the screen PIN (Android 11+), so it needs a new alias.
    const val STEP_UP_KEY_ALIAS = "medipass_step_up_key_v2"
  }
}
