package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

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

    viewModel.setAppLockEnabled(false)
    kotlinx.coroutines.runBlocking {
      kotlinx.coroutines.delay(200)
    }

    assertEquals(false, com.example.security.AppSecurityManager.hasPinConfigured(context))
    assertEquals("", com.example.security.AppSecurityManager.getCachedPinHash(context))
  }
}
