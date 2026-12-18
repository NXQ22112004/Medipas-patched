plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.compose.compiler) apply false
  id("org.springframework.boot") version "4.2.0" apply false
}
