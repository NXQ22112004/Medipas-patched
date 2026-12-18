package vn.medipass.app.security

object TapjackingProtection {
  fun isObscured(eventFlags: Int, fullyObscuredFlag: Int, partiallyObscuredFlag: Int): Boolean =
    eventFlags and fullyObscuredFlag != 0 || eventFlags and partiallyObscuredFlag != 0
}
