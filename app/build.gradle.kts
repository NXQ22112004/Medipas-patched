import java.net.URI

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
}

val releaseApiBaseUrl = providers.gradleProperty("medipassApiBaseUrl")
  .orElse(providers.environmentVariable("MEDIPASS_API_BASE_URL"))
  .getOrElse("https://api.example.invalid/")
val releaseCertificatePins = providers.gradleProperty("medipassCertificatePins")
  .orElse(providers.environmentVariable("MEDIPASS_CERTIFICATE_PINS"))
  .getOrElse("")

val verifyReleaseSecurityConfiguration = tasks.register("verifyReleaseSecurityConfiguration") {
  doLast {
    val apiUri = URI(releaseApiBaseUrl)
    require(apiUri.scheme.equals("https", ignoreCase = true) && !apiUri.host.isNullOrBlank()) {
      "Release API must be an HTTPS URL with a valid host"
    }
    val pins = releaseCertificatePins.split(',').map(String::trim).filter(String::isNotEmpty)
    require(pins.size >= 2) {
      "Release builds require a primary and backup certificate pin in medipassCertificatePins"
    }
    require(pins.all { it.matches(Regex("sha256/[A-Za-z0-9+/]{43}=")) }) {
      "Certificate pins must use sha256/<base64 SHA-256 digest> format"
    }
  }
}
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
  dependsOn(verifyReleaseSecurityConfiguration)
}

android {
  namespace = "vn.medipass.app"
  compileSdk = 36
  defaultConfig {
    applicationId = "vn.medipass.app"
    minSdk = 26
    targetSdk = 36
    versionCode = 1
    versionName = "0.2.0"
    manifestPlaceholders["allowCleartextTraffic"] = "false"
    buildConfigField("String", "API_BASE_URL", "\"$releaseApiBaseUrl\"")
    buildConfigField("String", "API_CERTIFICATE_PINS", "\"$releaseCertificatePins\"")
  }
  buildTypes {
    debug {
      manifestPlaceholders["allowCleartextTraffic"] = "true"
      buildConfigField("String", "API_BASE_URL", "\"http://10.0.2.2:8081/\"")
      buildConfigField("String", "API_CERTIFICATE_PINS", "\"\"")
    }
    release {
      isMinifyEnabled = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all { test ->
        // Opt-in end-to-end run: MEDIPASS_E2E_BASE_URL=http://localhost:8081/ ./gradlew :app:testDebugUnitTest
        System.getenv("MEDIPASS_E2E_BASE_URL")?.let { test.systemProperty("medipass.e2e.baseUrl", it) }
        System.getenv("MEDIPASS_E2E_PATIENT2")?.let { test.systemProperty("medipass.e2e.patient2", it) }
      }
    }
  }
}
kotlin { jvmToolchain(17) }

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.rootbeer)
  implementation(libs.zxing.embedded)
  implementation(libs.androidx.fragment.ktx)
  implementation(libs.retrofit.core)
  implementation(libs.retrofit.gson)
  testImplementation("junit:junit:4.13.2")
  // End-to-end UI tests on the JVM (Robolectric) against a running local backend; skipped when none is configured.
  testImplementation("org.robolectric:robolectric:4.18.1")
  testImplementation("androidx.test:core:1.7.0")
  testImplementation("androidx.test.ext:junit:1.3.0")
  testImplementation(platform(libs.androidx.compose.bom))
  testImplementation("androidx.compose.ui:ui-test-junit4")
  debugImplementation("androidx.compose.ui:ui-test-manifest")
  debugImplementation(libs.androidx.compose.ui.tooling)
}
