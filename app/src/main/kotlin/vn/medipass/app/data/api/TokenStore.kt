package vn.medipass.app.data.api

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class TokenStore(context: Context) {
  private val preferences = context.applicationContext.getSharedPreferences("medipass_session", Context.MODE_PRIVATE)

  fun save(accessToken: String, refreshToken: String) {
    preferences.edit()
      .putString(KEY_ACCESS_TOKEN, encrypt(accessToken))
      .putString(KEY_REFRESH_TOKEN, encrypt(refreshToken))
      .apply()
  }

  fun read(): String? = decrypt(preferences.getString(KEY_ACCESS_TOKEN, null))

  fun readRefreshToken(): String? = decrypt(preferences.getString(KEY_REFRESH_TOKEN, null))

  @Synchronized
  fun deviceId(): String {
    preferences.getString(KEY_DEVICE_ID, null)?.let { return it }
    return UUID.randomUUID().toString().also {
      preferences.edit().putString(KEY_DEVICE_ID, it).apply()
    }
  }

  fun clear() {
    preferences.edit()
      .remove(KEY_ACCESS_TOKEN)
      .remove(KEY_REFRESH_TOKEN)
      .remove(KEY_SHARE_CODE)
      .apply()
  }

  /**
   * The server returns a share code only once. It is kept here, encrypted with the Keystore key, until the QR
   * expires, so closing and reopening the app does not lose a QR the patient is about to show (BN-02).
   */
  fun saveShareCode(shareId: String, code: String, expiresAtEpochMs: Long) {
    preferences.edit().putString(KEY_SHARE_CODE, encrypt("$shareId\n$expiresAtEpochMs\n$code")).apply()
  }

  fun readShareCode(shareId: String, now: Long = System.currentTimeMillis()): String? {
    val parts = decrypt(preferences.getString(KEY_SHARE_CODE, null))?.split("\n") ?: return null
    if (parts.size != 3 || parts[0] != shareId) return null
    if ((parts[1].toLongOrNull() ?: 0L) <= now) {
      clearShareCode()
      return null
    }
    return parts[2]
  }

  fun clearShareCode() {
    preferences.edit().remove(KEY_SHARE_CODE).apply()
  }

  private fun encrypt(value: String): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key())
    val packed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
    return Base64.encodeToString(packed, Base64.NO_WRAP)
  }

  private fun decrypt(encoded: String?): String? {
    if (encoded == null) return null
    return runCatching {
      val packed = Base64.decode(encoded, Base64.NO_WRAP)
      require(packed.size > IV_LENGTH)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, packed.copyOfRange(0, IV_LENGTH)))
      cipher.doFinal(packed.copyOfRange(IV_LENGTH, packed.size)).toString(Charsets.UTF_8)
    }.getOrNull()
  }

  private fun key(): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    generator.init(
      KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setRandomizedEncryptionRequired(true)
        .build()
    )
    return generator.generateKey()
  }

  private companion object {
    const val KEY_ALIAS = "medipass_api_token"
    const val KEY_ACCESS_TOKEN = "access_token"
    const val KEY_REFRESH_TOKEN = "refresh_token"
    const val KEY_DEVICE_ID = "app_install_id"
    const val KEY_SHARE_CODE = "share_code"
    const val IV_LENGTH = 12
  }
}
