package vn.medipass.app.security

/** End-to-end tests only. Ignored in release builds (checked against BuildConfig.DEBUG by the caller). */
object TestHooks {
  /** Robolectric has no fingerprint or device PIN; when true the app-lock and step-up prompts succeed at once. */
  @Volatile var autoUnlockForTests: Boolean = false
}
