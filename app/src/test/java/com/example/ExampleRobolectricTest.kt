package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.security.AppSecurityManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  // AppSecurityManager is a process-wide singleton with persisted caches: reset it around every
  // test so results never depend on test execution order.
  @Before
  fun resetSecurityStateBefore() {
    AppSecurityManager.resetForTesting(ApplicationProvider.getApplicationContext<Context>())
  }

  @After
  fun resetSecurityStateAfter() {
    AppSecurityManager.resetForTesting(ApplicationProvider.getApplicationContext<Context>())
  }

  @Test
  fun `read app name string from context on Android 12 and up`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Silent Guard", appName)
  }

  @Test
  fun `panic wipe removes files from safety vault`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefsRepo = com.example.data.datastore.PreferencesRepository(context)
    val storageRepo = com.example.storage.StorageRepository(context, prefsRepo)

    val testFile = storageRepo.createEmergencyPhotoFile()
    testFile.writeText("sample encrypted surveillance bytes")
    assertEquals(true, testFile.exists())

    val deleted = storageRepo.panicWipeAll()
    assertEquals(true, deleted >= 1)
    assertEquals(false, testFile.exists())
  }

  @Test
  fun `evaluatePinEntry identifies panic and decoy PINs`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val realHash = com.example.security.AppSecurityManager.hashPin("1111")
    val decoyHash = com.example.security.AppSecurityManager.hashPin("2222")
    val panicHash = com.example.security.AppSecurityManager.hashPin("9999")

    com.example.security.AppSecurityManager.setCachedDecoyPin(context, decoyHash)
    com.example.security.AppSecurityManager.setCachedPanicPin(context, panicHash)

    val realRes = com.example.security.AppSecurityManager.evaluatePinEntry("1111", realHash, context)
    assertEquals(com.example.security.AppSecurityManager.UnlockType.REAL_UNLOCKED, realRes)
    assertEquals(false, com.example.security.AppSecurityManager.isDecoyMode.value)

    val decoyRes = com.example.security.AppSecurityManager.evaluatePinEntry("2222", realHash, context)
    assertEquals(com.example.security.AppSecurityManager.UnlockType.DECOY_UNLOCKED, decoyRes)
    assertEquals(true, com.example.security.AppSecurityManager.isDecoyMode.value)

    val panicRes = com.example.security.AppSecurityManager.evaluatePinEntry("9999", realHash, context)
    assertEquals(com.example.security.AppSecurityManager.UnlockType.PANIC_WIPE_TRIGGERED, panicRes)
    assertEquals(true, com.example.security.AppSecurityManager.isDecoyMode.value)

    val failRes = com.example.security.AppSecurityManager.evaluatePinEntry("0000", realHash, context)
    assertEquals(com.example.security.AppSecurityManager.UnlockType.FAILED, failRes)
  }

  @Test
  fun `evaluatePinEntry unlocks correctly when PIN is 0000`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val zeroHash = com.example.security.AppSecurityManager.hashPin("0000")
    val res = com.example.security.AppSecurityManager.evaluatePinEntry("0000", zeroHash, context)
    assertEquals(com.example.security.AppSecurityManager.UnlockType.REAL_UNLOCKED, res)
    assertEquals(false, com.example.security.AppSecurityManager.isDecoyMode.value)
  }

  @Test
  fun `decoy mode state toggle hides duress options`() {
    com.example.security.AppSecurityManager.setDecoyMode(true)
    assertEquals(true, com.example.security.AppSecurityManager.isDecoyMode.value)
    com.example.security.AppSecurityManager.setDecoyMode(false)
    assertEquals(false, com.example.security.AppSecurityManager.isDecoyMode.value)
  }

  @Test
  fun `authenticateToDisableAppLock triggers fallback when device has no lock`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    var fallbackTriggered = false
    var successTriggered = false
    var errorTriggered = false

    val isSecure = com.example.security.AppSecurityManager.isDeviceCredentialConfigured(context)
    assertEquals(false, isSecure)

    val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).get()
    com.example.security.AppSecurityManager.authenticateToDisableAppLock(
      activity = activity,
      onSuccess = { successTriggered = true },
      onFallbackToAppPin = { fallbackTriggered = true },
      onError = { errorTriggered = true }
    )

    assertEquals(true, fallbackTriggered)
    assertEquals(false, successTriggered)
    assertEquals(false, errorTriggered)
  }

  @Test
  fun `setAppLockEnabled false wipes and resets PIN code`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefsRepo = com.example.data.datastore.PreferencesRepository(context)
    val testHash = com.example.security.AppSecurityManager.hashPin("4321")

    com.example.security.AppSecurityManager.setCachedPin(
      context = context,
      hash = testHash,
      appLockEnabled = true
    )
    assertEquals(true, com.example.security.AppSecurityManager.hasPinConfigured(context))

    val switchLauncherAliasUseCase = com.example.domain.usecase.SwitchLauncherAliasUseCase(
      com.example.stealth.IconSwitchManager(context, prefsRepo)
    )
    val viewModel = com.example.ui.viewmodel.SettingsViewModel(
      preferencesRepository = prefsRepo,
      switchLauncherAliasUseCase = switchLauncherAliasUseCase
    )

    // Disabling the lock now requires the current real PIN (S1). A wrong PIN must be rejected.
    viewModel.setAppLockEnabled(false, "0000")
    idleMainUntil { viewModel.aliasSwitchMessage.value != null }
    assertEquals(true, com.example.security.AppSecurityManager.hasPinConfigured(context))

    viewModel.setAppLockEnabled(false, "4321")
    idleMainUntil { !com.example.security.AppSecurityManager.hasPinConfigured(context) }

    assertEquals(false, com.example.security.AppSecurityManager.hasPinConfigured(context))
    assertEquals("", com.example.security.AppSecurityManager.getCachedPinHash(context))
  }

  @Test
  fun `hashPin produces salted pbkdf2 format`() {
    val a = AppSecurityManager.hashPin("123456")
    val b = AppSecurityManager.hashPin("123456")
    val parts = a.split('$')
    assertEquals(4, parts.size)
    assertEquals("pbkdf2", parts[0])
    assertTrue(parts[1].toInt() >= 120_000)
    assertEquals(16, java.util.Base64.getDecoder().decode(parts[2]).size)
    assertTrue("salt must be random", a != b)
    assertTrue(AppSecurityManager.verifyPin("123456", a))
    assertTrue(AppSecurityManager.verifyPin("123456", b))
    assertEquals(false, AppSecurityManager.verifyPin("123457", a))
    assertTrue(AppSecurityManager.isValidPinFormat("12345678"))
    assertEquals(false, AppSecurityManager.isValidPinFormat("123"))
    assertEquals(false, AppSecurityManager.isValidPinFormat("123456789"))
  }

  @Test
  fun `legacy sha256 hash is accepted once and migrated to pbkdf2`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    val legacy = digest.digest("silent_guard_salt_2580".toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
    AppSecurityManager.setCachedPin(context, legacy, appLockEnabled = true)
    assertTrue(AppSecurityManager.isLegacyHash(AppSecurityManager.getCachedPinHash(context)))

    val res = AppSecurityManager.evaluatePinEntry("2580", legacy, context)
    assertEquals(AppSecurityManager.UnlockType.REAL_UNLOCKED, res)

    val migrated = AppSecurityManager.getCachedPinHash(context)
    assertTrue(migrated.startsWith("pbkdf2$"))
    assertTrue(AppSecurityManager.verifyPin("2580", migrated))
    val persisted = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
      .getString("pin_code_hash", "")
    assertEquals(migrated, persisted)
  }

  @Test
  fun `wrong PINs escalate into a persistent lockout`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val realHash = AppSecurityManager.hashPin("1357")
    repeat(AppSecurityManager.FREE_ATTEMPTS) {
      assertEquals(
        AppSecurityManager.UnlockType.FAILED,
        AppSecurityManager.evaluatePinEntry("0000", realHash, context)
      )
    }
    assertEquals(AppSecurityManager.FREE_ATTEMPTS, AppSecurityManager.getFailedAttemptCount(context))
    assertTrue(AppSecurityManager.getLockoutRemainingMs(context) in 1L..30_000L)
    // Even the correct PIN is refused while locked out.
    assertEquals(
      AppSecurityManager.UnlockType.LOCKED_OUT,
      AppSecurityManager.evaluatePinEntry("1357", realHash, context)
    )
    assertEquals(30_000L, AppSecurityManager.lockoutDurationForFailures(5))
    assertEquals(60_000L, AppSecurityManager.lockoutDurationForFailures(6))
    assertEquals(15 * 60_000L, AppSecurityManager.lockoutDurationForFailures(50))
  }

  @Test
  fun `decoy PIN never authorizes sensitive settings changes`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val realHash = AppSecurityManager.hashPin("1111")
    AppSecurityManager.setCachedPin(context, realHash, appLockEnabled = true)
    AppSecurityManager.setCachedDecoyPin(context, AppSecurityManager.hashPin("2222"))
    assertEquals(false, AppSecurityManager.verifyCurrentRealPin(context, "2222"))
    assertTrue(AppSecurityManager.verifyCurrentRealPin(context, "1111"))
  }

  @Test
  fun `backgrounding resets the vault-only session`() {
    AppSecurityManager.setVaultSessionUnlocked(true)
    assertEquals(true, AppSecurityManager.isVaultSessionUnlocked.value)
    AppSecurityManager.onAppBackgrounded()
    assertEquals(false, AppSecurityManager.isVaultSessionUnlocked.value)
  }

  /** Drives the paused Robolectric main looper (viewModelScope) until [done] or a timeout. */
  private fun idleMainUntil(timeoutMs: Long = 10_000L, done: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      if (done()) return
      Thread.sleep(50)
    }
  }
}
