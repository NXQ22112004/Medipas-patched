package vn.medipass.app.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityControlsTest {
  @Test
  fun appLockStartsAfterOneMinuteInBackground() {
    assertFalse(LifecycleLockPolicy.shouldLock(10_000L, 69_999L))
    assertTrue(LifecycleLockPolicy.shouldLock(10_000L, 70_000L))
  }

  @Test
  fun appLockIgnoresMissingOrInvalidBackgroundTimestamp() {
    assertFalse(LifecycleLockPolicy.shouldLock(0L, 100_000L))
    assertFalse(LifecycleLockPolicy.shouldLock(20_000L, 19_000L))
  }

  @Test
  fun detectsCommonEmulatorBuildProperties() {
    assertTrue(
      DeviceIntegrity.isEmulator(
        fingerprint = "generic/sdk_gphone64_x86_64",
        model = "sdk_gphone64_x86_64",
        manufacturer = "Google",
        product = "sdk_gphone64_x86_64",
        hardware = "ranchu"
      )
    )
    assertTrue(
      DeviceIntegrity.isEmulator(
        fingerprint = "vendor/device/release",
        model = "Pixel Emulator",
        manufacturer = "Google",
        product = "pixel",
        hardware = "tensor"
      )
    )
  }

  @Test
  fun doesNotFlagTypicalPhysicalDevice() {
    assertFalse(
      DeviceIntegrity.isEmulator(
        fingerprint = "google/cheetah/cheetah:16/AB1A.240501.001/release-keys",
        model = "Pixel 7 Pro",
        manufacturer = "Google",
        product = "cheetah",
        hardware = "tensor"
      )
    )
  }

  @Test
  fun rejectsFullyAndPartiallyObscuredTouches() {
    assertTrue(TapjackingProtection.isObscured(0b01, 0b01, 0b10))
    assertTrue(TapjackingProtection.isObscured(0b10, 0b01, 0b10))
    assertFalse(TapjackingProtection.isObscured(0b100, 0b01, 0b10))
  }
}
