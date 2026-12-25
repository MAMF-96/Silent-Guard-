package com.example

import android.content.Context
import com.example.security.LockoutClock
import com.example.security.PinKeyMaterial
import com.example.security.VaultBinding
import javax.crypto.Cipher

/** Records what the security layer asks of the vault. */
internal class FakeVault : VaultBinding {
  var unlocked = false
  var lastPin: String? = null
  var pinUnlocks = 0
  var pinChangeResult = true
  var wrappedWith: String? = null
  override fun isUnlocked() = unlocked
  override fun unlockWithPin(context: Context, pin: CharArray): Boolean {
    pinUnlocks++
    lastPin = String(pin)
    unlocked = true
    return true
  }
  override fun unlockWithoutPin(context: Context): Boolean {
    unlocked = true
    return true
  }
  override fun lock() {
    unlocked = false
  }
  override fun onPinChanged(context: Context, newPin: CharArray?): Boolean {
    if (pinChangeResult) wrappedWith = newPin?.let { String(it) }
    return pinChangeResult
  }
  override fun createBiometricEnrollCipher(context: Context): Cipher? = null
  override fun completeBiometricEnroll(context: Context, cipher: Cipher) = false
  override fun createBiometricUnlockCipher(context: Context): Cipher? = null
  override fun unlockWithBiometricCipher(context: Context, cipher: Cipher) = false
  override fun clearBiometric(context: Context) {}
}

internal class FakeClock : LockoutClock {
  var elapsed = 1_000_000L
  var boot = 7
  var wall = 1_700_000_000_000L
  override fun elapsedRealtime() = elapsed
  override fun bootCount() = boot
  override fun wallTimeMs() = wall
}

/** Software keys whose sealing can be made to fail, to exercise fail-closed writes. */
internal class SwitchableKeys(private val inner: PinKeyMaterial) : PinKeyMaterial {
  var failSeal = false
  override fun pepper(input: ByteArray) = inner.pepper(input)
  override fun seal(plain: ByteArray): ByteArray {
    if (failSeal) throw IllegalStateException("seal failed")
    return inner.seal(plain)
  }
  override fun open(sealed: ByteArray) = inner.open(sealed)
}
