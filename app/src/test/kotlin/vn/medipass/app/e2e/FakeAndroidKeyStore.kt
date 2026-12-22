package vn.medipass.app.e2e

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey

/**
 * The JVM has no "AndroidKeyStore". This in-memory stand-in lets the real TokenStore run under Robolectric:
 * keys are ordinary AES keys kept in a map, which is enough to exercise the app's flows in tests.
 */
class FakeAndroidKeyStore : Provider("AndroidKeyStore", 1.0, "In-memory AndroidKeyStore for JVM tests") {
  init {
    put("KeyStore.AndroidKeyStore", FakeKeyStoreSpi::class.java.name)
    put("KeyGenerator.AES", FakeAesKeyGeneratorSpi::class.java.name)
  }

  companion object {
    val keys = ConcurrentHashMap<String, SecretKey>()

    fun install() {
      if (Security.getProvider("AndroidKeyStore") == null) Security.addProvider(FakeAndroidKeyStore())
    }
  }
}

class FakeKeyStoreSpi : KeyStoreSpi() {
  override fun engineGetKey(alias: String, password: CharArray?): Key? = FakeAndroidKeyStore.keys[alias]
  override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null
  override fun engineGetCertificate(alias: String?): Certificate? = null
  override fun engineGetCreationDate(alias: String?): Date = Date()
  override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) {
    FakeAndroidKeyStore.keys[alias] = key as SecretKey
  }
  override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) = Unit
  override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) = Unit
  override fun engineDeleteEntry(alias: String) { FakeAndroidKeyStore.keys.remove(alias) }
  override fun engineAliases(): Enumeration<String> = Collections.enumeration(FakeAndroidKeyStore.keys.keys)
  override fun engineContainsAlias(alias: String): Boolean = FakeAndroidKeyStore.keys.containsKey(alias)
  override fun engineSize(): Int = FakeAndroidKeyStore.keys.size
  override fun engineIsKeyEntry(alias: String): Boolean = FakeAndroidKeyStore.keys.containsKey(alias)
  override fun engineIsCertificateEntry(alias: String?): Boolean = false
  override fun engineGetCertificateAlias(cert: Certificate?): String? = null
  override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
  override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
  override fun engineLoad(param: KeyStore.LoadStoreParameter?) = Unit
}

class FakeAesKeyGeneratorSpi : KeyGeneratorSpi() {
  private var alias: String? = null
  override fun engineInit(random: SecureRandom?) = Unit
  override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) {
    alias = (params as? KeyGenParameterSpec)?.keystoreAlias
  }
  override fun engineInit(keysize: Int, random: SecureRandom?) = Unit
  override fun engineGenerateKey(): SecretKey {
    val key = KeyGenerator.getInstance("AES", "SunJCE").apply { init(256) }.generateKey()
    alias?.let { FakeAndroidKeyStore.keys[it] = key }
    return key
  }
}
