package vn.medipass.app.security

object LifecycleLockPolicy {
  const val IDLE_LOCK_MILLIS = 60_000L

  fun shouldLock(backgroundedAtMillis: Long, resumedAtMillis: Long): Boolean =
    backgroundedAtMillis > 0
      && resumedAtMillis >= backgroundedAtMillis
      && resumedAtMillis - backgroundedAtMillis >= IDLE_LOCK_MILLIS
}
