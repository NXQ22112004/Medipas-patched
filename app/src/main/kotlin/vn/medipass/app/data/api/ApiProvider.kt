package vn.medipass.app.data.api

import android.content.Context
import android.os.Build
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import vn.medipass.app.BuildConfig
import java.io.IOException

object ApiProvider {
  @Volatile private var instance: MediPassApi? = null

  /** End-to-end tests only: points a debug build at a local test server. Ignored in release builds. */
  @Volatile var baseUrlOverrideForTests: String? = null

  private val baseUrl: String
    get() = baseUrlOverrideForTests?.takeIf { BuildConfig.DEBUG } ?: BuildConfig.API_BASE_URL

  fun get(context: Context): MediPassApi {
    return instance ?: synchronized(this) {
      instance ?: build(context.applicationContext).also { instance = it }
    }
  }

  private fun build(context: Context): MediPassApi {
    val tokenStore = TokenStore(context)
    val configuredPins = BuildConfig.API_CERTIFICATE_PINS
      .split(',')
      .map(String::trim)
      .filter(String::isNotEmpty)

    if (!BuildConfig.DEBUG) {
      check(BuildConfig.API_BASE_URL.startsWith("https://", ignoreCase = true)) {
        "Release API_BASE_URL must use HTTPS"
      }
      check(configuredPins.size >= 2) {
        "Release builds require primary and backup pins in medipassCertificatePins"
      }
    }

    val pinner = if (configuredPins.isNotEmpty()) {
      val host = java.net.URI(BuildConfig.API_BASE_URL).host
        ?: error("API_BASE_URL must include a host when pinning is enabled")
      CertificatePinner.Builder().add(host, *configuredPins.toTypedArray()).build()
    } else {
      CertificatePinner.DEFAULT
    }
    val deviceId = tokenStore.deviceId()
    val deviceInfo = listOf(
      Build.MANUFACTURER.takeIf(String::isNotBlank),
      Build.MODEL.takeIf(String::isNotBlank),
      "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    ).filterNotNull().distinct().joinToString(" / ").take(160)

    val refreshClient = OkHttpClient.Builder()
      .certificatePinner(pinner)
      .addInterceptor { chain ->
        val request = chain.request().newBuilder()
          .header(DEVICE_HEADER, deviceId)
          .header(DEVICE_INFO_HEADER, deviceInfo)
          .build()
        chain.proceed(request)
      }
      .build()
    val refreshApi = retrofit(refreshClient)
    val refreshLock = Any()

    val client = OkHttpClient.Builder()
      .certificatePinner(pinner)
      .addInterceptor { chain ->
        val requestBuilder = chain.request().newBuilder()
          .header(DEVICE_HEADER, deviceId)
          .header(DEVICE_INFO_HEADER, deviceInfo)
        // Sign-out carries its own token: the saved one is already gone, or belongs to the next user.
        if (chain.request().header("Authorization") == null) {
          tokenStore.read()?.let { token -> requestBuilder.header("Authorization", "Bearer $token") }
        }
        chain.proceed(requestBuilder.build())
      }
      .authenticator(object : Authenticator {
        override fun authenticate(route: okhttp3.Route?, response: Response): Request? =
          synchronized(refreshLock) {
            val path = response.request.url.encodedPath
            if (path == "/api/auth/login" || path == "/api/auth/refresh" || path == "/api/auth/logout") return@synchronized null
            if (responseCount(response) >= 2) return@synchronized null

            val currentAccessToken = tokenStore.read()
            val previousAccessToken = response.request.header("Authorization")
            if (currentAccessToken != null && previousAccessToken != "Bearer $currentAccessToken") {
              return@synchronized response.request.newBuilder()
                .header("Authorization", "Bearer $currentAccessToken")
                .build()
            }

            val refreshToken = tokenStore.readRefreshToken() ?: return@synchronized null
            val refreshed = try {
              runBlocking { refreshApi.refresh(RefreshBody(refreshToken)) }
            } catch (error: Exception) {
              if ((error as? HttpException)?.code() in 400..403) {
                tokenStore.clear()
                return@synchronized null
              }
              // Network down or server error: the login is still good, so keep it and report a network error.
              // Clearing it here signed the user out whenever the signal dropped after 15 minutes (BN2-08).
              throw error as? IOException ?: IOException("Session refresh failed", error)
            }
            if (refreshed.accessToken.isBlank() || refreshed.refreshToken.isBlank()) {
              tokenStore.clear()
              return@synchronized null
            }
            tokenStore.save(refreshed.accessToken, refreshed.refreshToken)
            response.request.newBuilder()
              .header("Authorization", "Bearer ${refreshed.accessToken}")
              .build()
          }
      })
      .build()

    return retrofit(client)
  }

  private fun retrofit(client: OkHttpClient): MediPassApi =
    Retrofit.Builder()
      .baseUrl(baseUrl)
      .client(client)
      .addConverterFactory(GsonConverterFactory.create())
      .build()
      .create(MediPassApi::class.java)

  private fun responseCount(response: Response): Int {
    var count = 1
    var prior = response.priorResponse
    while (prior != null) {
      count++
      prior = prior.priorResponse
    }
    return count
  }

  private const val DEVICE_HEADER = "X-MediPass-Device-Id"
  private const val DEVICE_INFO_HEADER = "X-MediPass-Device-Info"
}
