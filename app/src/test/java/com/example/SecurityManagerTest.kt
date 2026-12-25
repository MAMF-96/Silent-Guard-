package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.recording.RecordingSessionController
import com.example.security.AppSecurityManager
import com.example.security.PinResult
import com.example.security.PinRole
import com.example.security.SecurityChange
import com.example.security.SoftwarePinKeyMaterial
import com.example.security.UnlockMode
import com.example.security.VerifiedPin
import com.example.storage.InMemoryVaultKeyStore
import com.example.storage.VaultCrypto
import com.example.storage.WipeGuard
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityManagerTest {

  private lateinit var context: Context
  private lateinit var vault: FakeVault
  private lateinit var clock: FakeClock
  private lateinit var keys: SwitchableKeys

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    vault = FakeVault()
    clock = FakeClock()
    keys = SwitchableKeys(SoftwarePinKeyMaterial())
    // The panic PIN runs a real wipe: give it vault keys that work under Robolectric.
    WipeGuard.resetCacheForTesting()
    WipeGuard.finish(context)
    VaultCrypto.setKeyStoreForTesting(InMemoryVaultKeyStore())
    RecordingSessionController.setServiceRunning(false)
    RecordingSessionController.resetToIdle()
    AppSecurityManager.installForTesting(keys, vault, clock)
    AppSecurityManager.resetForTesting(context)
  }

  @After
  fun tearDown() {
    AppSecurityManager.resetForTesting(context)
    VaultCrypto.setKeyStoreForTesting(null)
    WipeGuard.finish(context)
    WipeGuard.resetCacheForTesting()
  }

  private fun pin(s: String) = s.toCharArray()

  private fun token(realPin: String): VerifiedPin {
    val t = AppSecurityManager.verifyCurrentRealPin(context, pin(realPin))
    assertNotNull("real PIN must verify", t)
    return t!!
  }

  /** Real 1111, decoy 2222, panic 9999. */
  private fun configureRoles() {
    assertEquals(SecurityChange.Ok, AppSecurityManager.setRealPin(context, pin("1111"), VerifiedPin.NotRequired))
    assertEquals(SecurityChange.Ok, AppSecurityManager.setRolePin(context, PinRole.DECOY, pin("2222"), token("1111")))
    assertEquals(SecurityChange.Ok, AppSecurityManager.setRolePin(context, PinRole.PANIC, pin("9999"), token("1111")))
  }

  private fun newViewModel(): com.example.ui.viewmodel.SettingsViewModel {
    val prefsRepo = com.example.data.datastore.PreferencesRepository(context)
    return com.example.ui.viewmodel.SettingsViewModel(
      preferencesRepository = prefsRepo,
      switchLauncherAliasUseCase = com.example.domain.usecase.SwitchLauncherAliasUseCase(
        com.example.stealth.IconSwitchManager(context, prefsRepo)
      )
    )
  }

  @Test
  fun `read app name string from context on Android 12 and up`() {
    assertEquals("Silent Guard", context.getString(R.string.app_name))
  }

  @Test
  fun `each PIN role is recognised and only the real PIN opens the vault`() {
    configureRoles()
    vault.pinUnlocks = 0
    vault.unlocked = false

    assertEquals(PinResult.Unlocked(UnlockMode.REAL), AppSecurityManager.evaluatePinEntry(context, pin("1111")))
    assertFalse(AppSecurityManager.isDecoySession.value)
    assertTrue(AppSecurityManager.isRealSession.value)
    assertEquals(1, vault.pinUnlocks)
    assertEquals("1111", vault.lastPin)

    assertEquals(PinResult.Unlocked(UnlockMode.DECOY), AppSecurityManager.evaluatePinEntry(context, pin("2222")))
    assertTrue(AppSecurityManager.isDecoySession.value)
    assertFalse(AppSecurityManager.isRealSession.value)
    assertFalse("decoy must close the vault", vault.unlocked)

    assertEquals(PinResult.PanicWiped, AppSecurityManager.evaluatePinEntry(context, pin("9999")))
    awaitWipe()
    assertTrue(AppSecurityManager.isDecoySession.value)
    assertFalse(vault.unlocked)
    assertEquals("decoy/panic never unlock the vault", 1, vault.pinUnlocks)

    assertTrue(AppSecurityManager.evaluatePinEntry(context, pin("0000")) is PinResult.Failed)
  }

  @Test
  fun `PIN length accepts 4 to 12 digits`() {
    assertTrue(AppSecurityManager.isValidPinFormat("1234"))
    assertTrue(AppSecurityManager.isValidPinFormat("123456789012"))
    assertFalse(AppSecurityManager.isValidPinFormat("123"))
    assertFalse(AppSecurityManager.isValidPinFormat("1234567890123"))
    assertFalse(AppSecurityManager.isValidPinFormat("12a4"))
    assertEquals(SecurityChange.Ok, AppSecurityManager.setRealPin(context, pin("123456789012"), VerifiedPin.NotRequired))
    assertEquals(PinResult.Unlocked(UnlockMode.REAL), AppSecurityManager.evaluatePinEntry(context, pin("123456789012")))
  }

  @Test
  fun `stored record is one sealed blob without role names or hashes`() {
    configureRoles()
    val sp = context.getSharedPreferences("sg_state", Context.MODE_PRIVATE)
    assertEquals(setOf("d"), sp.all.keys)
    val blob = sp.getString("d", "")!!
    assertFalse(blob.contains("pbkdf2"))
    assertFalse(blob.contains("decoy"))
    assertFalse(blob.contains("panic"))
    val legacy = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
    assertFalse(legacy.contains("pin_code_hash"))
    assertFalse(legacy.contains("decoy_pin_code_hash"))
    assertFalse(legacy.contains("panic_pin_code_hash"))
    // Survives a restart.
    AppSecurityManager.simulateRestartForTesting()
    assertEquals(PinResult.Unlocked(UnlockMode.DECOY), AppSecurityManager.evaluatePinEntry(context, pin("2222")))
  }

  @Test
  fun `wrong PINs escalate into a lockout that survives restart`() {
    AppSecurityManager.setRealPin(context, pin("1357"), VerifiedPin.NotRequired)
    repeat(AppSecurityManager.FREE_ATTEMPTS) {
      assertTrue(AppSecurityManager.evaluatePinEntry(context, pin("0000")) is PinResult.Failed)
    }
    assertEquals(AppSecurityManager.FREE_ATTEMPTS, AppSecurityManager.getFailedAttemptCount(context))
    assertEquals(30_000L, AppSecurityManager.getLockoutRemainingMs(context))

    AppSecurityManager.simulateRestartForTesting()
    assertEquals(30_000L, AppSecurityManager.getLockoutRemainingMs(context))
    assertTrue(AppSecurityManager.evaluatePinEntry(context, pin("1357")) is PinResult.LockedOut)
    assertNull(AppSecurityManager.verifyCurrentRealPin(context, pin("1357")))

    assertEquals(30_000L, AppSecurityManager.lockoutDurationForFailures(5))
    assertEquals(60_000L, AppSecurityManager.lockoutDurationForFailures(6))
    assertEquals(15 * 60_000L, AppSecurityManager.lockoutDurationForFailures(50))
  }

  @Test
  fun `wall clock changes and reboots do not shorten the lockout`() {
    AppSecurityManager.setRealPin(context, pin("1357"), VerifiedPin.NotRequired)
    repeat(AppSecurityManager.FREE_ATTEMPTS) { AppSecurityManager.evaluatePinEntry(context, pin("0000")) }
    assertEquals(30_000L, AppSecurityManager.getLockoutRemainingMs(context))

    clock.wall += 24 * 3_600_000L // clock moved forward a day
    assertEquals(30_000L, AppSecurityManager.getLockoutRemainingMs(context))
    clock.wall -= 48 * 3_600_000L // and backward two days
    assertEquals(30_000L, AppSecurityManager.getLockoutRemainingMs(context))

    clock.elapsed += 10_000L
    assertEquals(20_000L, AppSecurityManager.getLockoutRemainingMs(context))

    // Reboot: uptime restarts, time switched off does not count.
    clock.boot += 1
    clock.elapsed = 5_000L
    AppSecurityManager.simulateRestartForTesting()
    assertEquals(20_000L, AppSecurityManager.getLockoutRemainingMs(context))

    clock.elapsed += 20_000L
    assertEquals(0L, AppSecurityManager.getLockoutRemainingMs(context))
    assertEquals(PinResult.Unlocked(UnlockMode.REAL), AppSecurityManager.evaluatePinEntry(context, pin("1357")))
    assertEquals(0, AppSecurityManager.getFailedAttemptCount(context))
  }

  @Test
  fun `without a boot counter a backward wall clock is clamped`() {
    clock.boot = -1
    AppSecurityManager.installForTesting(keys, vault, clock)
    AppSecurityManager.setRealPin(context, pin("1357"), VerifiedPin.NotRequired)
    repeat(AppSecurityManager.FREE_ATTEMPTS) { AppSecurityManager.evaluatePinEntry(context, pin("0000")) }
    clock.elapsed += 5_000L
    clock.wall -= 3_600_000L
    assertEquals(30_000L, AppSecurityManager.getLockoutRemainingMs(context))
    clock.elapsed += 5_000L
    clock.wall += 5_000L
    assertEquals(25_000L, AppSecurityManager.getLockoutRemainingMs(context))
  }

  @Test
  fun `panic PIN still wipes during a lockout but looks like any other entry`() {
    configureRoles()
    repeat(AppSecurityManager.FREE_ATTEMPTS) { AppSecurityManager.evaluatePinEntry(context, pin("0000")) }
    assertTrue(AppSecurityManager.getLockoutRemainingMs(context) > 0L)
    assertTrue(AppSecurityManager.evaluatePinEntry(context, pin("9999")) is PinResult.LockedOut)
    awaitWipe()
    assertTrue(AppSecurityManager.isDecoySession.value)
    assertTrue(AppSecurityManager.evaluatePinEntry(context, pin("1111")) is PinResult.LockedOut)
  }

  @Test
  fun `legacy sha256 and pbkdf2 hashes are migrated on next successful entry`() {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    val legacySha = digest.digest("silent_guard_salt_2580".toByteArray(Charsets.UTF_8))
      .joinToString("") { "%02x".format(it) }
    val salt = ByteArray(16) { it.toByte() }
    val spec = javax.crypto.spec.PBEKeySpec("4444".toCharArray(), salt, 1000, 256)
    val derived = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    val b64 = java.util.Base64.getEncoder()
    val legacyPbkdf2 = "pbkdf2$1000$" + b64.encodeToString(salt) + "$" + b64.encodeToString(derived)

    context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE).edit()
      .putString("pin_code_hash", legacySha)
      .putString("decoy_pin_code_hash", legacyPbkdf2)
      .putBoolean("app_lock_enabled", true)
      .putBoolean("hardware_trigger_enabled", true)
      .commit()

    assertTrue(AppSecurityManager.hasPinOrLockConfigured(context))
    val legacyPrefs = context.getSharedPreferences("security_fast_cache", Context.MODE_PRIVATE)
    assertFalse("labelled keys removed after import", legacyPrefs.contains("pin_code_hash"))
    assertTrue("unrelated keys kept", legacyPrefs.getBoolean("hardware_trigger_enabled", false))
    assertEquals(true, AppSecurityManager.slotNeedsMigrationForTesting(PinRole.REAL))
    assertEquals(true, AppSecurityManager.slotNeedsMigrationForTesting(PinRole.DECOY))

    assertEquals(PinResult.Unlocked(UnlockMode.REAL), AppSecurityManager.evaluatePinEntry(context, pin("2580")))
    assertEquals(false, AppSecurityManager.slotNeedsMigrationForTesting(PinRole.REAL))
    assertEquals(PinResult.Unlocked(UnlockMode.DECOY), AppSecurityManager.evaluatePinEntry(context, pin("4444")))
    assertEquals(false, AppSecurityManager.slotNeedsMigrationForTesting(PinRole.DECOY))

    AppSecurityManager.simulateRestartForTesting()
    assertTrue(AppSecurityManager.hasPinConfigured(context))
    assertEquals(false, AppSecurityManager.slotNeedsMigrationForTesting(PinRole.REAL))
    assertEquals(PinResult.Unlocked(UnlockMode.REAL), AppSecurityManager.evaluatePinEntry(context, pin("2580")))
  }

  @Test
  fun `decoy and panic PINs never authorize sensitive changes and tokens are single use`() {
    configureRoles()
    assertNull(AppSecurityManager.verifyCurrentRealPin(context, pin("2222")))
    assertNull(AppSecurityManager.verifyCurrentRealPin(context, pin("9999")))
    val t = token("1111")
    assertEquals(SecurityChange.Ok, AppSecurityManager.setLockVaultOnly(context, true, t))
    assertTrue(AppSecurityManager.setLockVaultOnly(context, false, t) is SecurityChange.Refused)
    assertTrue(AppSecurityManager.removeRealPin(context, VerifiedPin.NotRequired) is SecurityChange.Refused)
    assertTrue(AppSecurityManager.hasPinConfigured(context))
  }

  @Test
  fun `new PIN must differ from the other roles`() {
    configureRoles()
    assertTrue(AppSecurityManager.setRolePin(context, PinRole.DECOY, pin("9999"), token("1111")) is SecurityChange.Refused)
    assertTrue(AppSecurityManager.setRealPin(context, pin("2222"), token("1111")) is SecurityChange.Refused)
  }

  @Test
  fun `failed writes change nothing and are reported`() {
    configureRoles()
    keys.failSeal = true
    val result = AppSecurityManager.setRolePin(context, PinRole.DECOY, null, token("1111"))
    assertTrue(result is SecurityChange.Failed)
    assertTrue(AppSecurityManager.securityState.value.hasDecoyPin)
    keys.failSeal = false
    AppSecurityManager.simulateRestartForTesting()
    assertEquals(PinResult.Unlocked(UnlockMode.DECOY), AppSecurityManager.evaluatePinEntry(context, pin("2222")))
  }

  @Test
  fun `vault re-wrap failure rolls the PIN change back`() {
    AppSecurityManager.setRealPin(context, pin("1111"), VerifiedPin.NotRequired)
    vault.pinChangeResult = false
    assertTrue(AppSecurityManager.setRealPin(context, pin("5555"), token("1111")) is SecurityChange.Failed)
    AppSecurityManager.simulateRestartForTesting()
    assertEquals(PinResult.Unlocked(UnlockMode.REAL), AppSecurityManager.evaluatePinEntry(context, pin("1111")))
  }

  @Test
  fun `unreadable security record fails closed`() {
    AppSecurityManager.setRealPin(context, pin("1111"), VerifiedPin.NotRequired)
    context.getSharedPreferences("sg_state", Context.MODE_PRIVATE).edit().putString("d", "AAAA").commit()
    AppSecurityManager.simulateRestartForTesting()
    assertTrue(AppSecurityManager.hasPinOrLockConfigured(context))
    assertTrue(AppSecurityManager.evaluatePinEntry(context, pin("1111")) is PinResult.Failed)
    assertTrue(AppSecurityManager.setRealPin(context, pin("2222"), VerifiedPin.NotRequired) is SecurityChange.Refused)
  }

  @Test
  fun `disabling app lock through the view model requires a verified PIN`() {
    AppSecurityManager.setRealPin(context, pin("4321"), VerifiedPin.NotRequired)
    val viewModel = newViewModel()

    viewModel.setAppLockEnabled(false, VerifiedPin.NotRequired)
    awaitOnMain { viewModel.aliasSwitchMessage.value != null }
    assertTrue(AppSecurityManager.hasPinConfigured(context))

    viewModel.setAppLockEnabled(false, token("4321"))
    awaitOnMain { !AppSecurityManager.hasPinConfigured(context) }
    assertFalse(AppSecurityManager.hasPinConfigured(context))
    assertEquals(null, vault.wrappedWith)
  }

  @Test
  fun `storage and trigger settings are read-only in a decoy session`() {
    configureRoles()
    val repo = com.example.data.datastore.PreferencesRepository(context)
    val viewModel = newViewModel()

    assertEquals(PinResult.Unlocked(UnlockMode.DECOY), AppSecurityManager.evaluatePinEntry(context, pin("2222")))
    val before = runBlocking { repo.userSettingsFlow.first().storageLimitMb }
    viewModel.updateStorageLimitMb(before + 111L)
    assertEquals("This setting is unavailable.", viewModel.aliasSwitchMessage.value)
    viewModel.updateCleanupPolicy(com.example.data.datastore.CleanupPolicy.AUTO_DELETE_OLDEST)
    viewModel.toggleShakeTrigger(false)
    ShadowLooper.idleMainLooper()
    assertEquals(before, runBlocking { repo.userSettingsFlow.first().storageLimitMb })

    AppSecurityManager.onAppBackgrounded()
    assertFalse(AppSecurityManager.isRealSession.value)
    assertEquals(PinResult.Unlocked(UnlockMode.REAL), AppSecurityManager.evaluatePinEntry(context, pin("1111")))
    viewModel.updateStorageLimitMb(before + 222L)
    awaitOnMain { runBlocking { repo.userSettingsFlow.first().storageLimitMb } == before + 222L }
    assertEquals(before + 222L, runBlocking { repo.userSettingsFlow.first().storageLimitMb })
  }

  @Test
  fun `backgrounding closes the vault and the vault-only session`() {
    AppSecurityManager.setRealPin(context, pin("1111"), VerifiedPin.NotRequired)
    AppSecurityManager.evaluatePinEntry(context, pin("1111"))
    assertTrue(vault.unlocked)
    AppSecurityManager.setVaultSessionUnlocked(true)
    AppSecurityManager.onAppBackgrounded()
    assertFalse(AppSecurityManager.isVaultSessionUnlocked.value)
    assertFalse(vault.unlocked)
    assertFalse(AppSecurityManager.isRealSession.value)
  }

  @Test
  fun `lockout expires and doubles with every further wrong PIN up to the cap`() {
    AppSecurityManager.setRealPin(context, pin("1357"), VerifiedPin.NotRequired)
    repeat(AppSecurityManager.FREE_ATTEMPTS - 1) { AppSecurityManager.evaluatePinEntry(context, pin("0000")) }
    assertEquals(0L, AppSecurityManager.getLockoutRemainingMs(context))

    val expected = listOf(30_000L, 60_000L, 120_000L, 240_000L, 480_000L, 900_000L, 900_000L)
    for (duration in expected) {
      AppSecurityManager.evaluatePinEntry(context, pin("0000"))
      assertEquals(duration, AppSecurityManager.getLockoutRemainingMs(context))

      // Attempts during the lockout are not counted and do not extend it.
      val failures = AppSecurityManager.getFailedAttemptCount(context)
      assertEquals(PinResult.LockedOut(duration), AppSecurityManager.evaluatePinEntry(context, pin("0000")))
      assertEquals(failures, AppSecurityManager.getFailedAttemptCount(context))

      clock.elapsed += duration - 1L
      assertEquals(1L, AppSecurityManager.getLockoutRemainingMs(context))
      clock.elapsed += 1L
      assertEquals(0L, AppSecurityManager.getLockoutRemainingMs(context))
    }

    assertEquals(PinResult.Unlocked(UnlockMode.REAL), AppSecurityManager.evaluatePinEntry(context, pin("1357")))
    assertEquals(0, AppSecurityManager.getFailedAttemptCount(context))
  }

  @Test
  fun `no role can take the PIN of another role`() {
    configureRoles()
    assertTrue(AppSecurityManager.setRealPin(context, pin("2222"), token("1111")) is SecurityChange.Refused)
    assertTrue(AppSecurityManager.setRealPin(context, pin("9999"), token("1111")) is SecurityChange.Refused)
    assertTrue(AppSecurityManager.setRolePin(context, PinRole.DECOY, pin("1111"), token("1111")) is SecurityChange.Refused)
    assertTrue(AppSecurityManager.setRolePin(context, PinRole.DECOY, pin("9999"), token("1111")) is SecurityChange.Refused)
    assertTrue(AppSecurityManager.setRolePin(context, PinRole.PANIC, pin("1111"), token("1111")) is SecurityChange.Refused)
    assertTrue(AppSecurityManager.setRolePin(context, PinRole.PANIC, pin("2222"), token("1111")) is SecurityChange.Refused)
    // A role may keep its own PIN.
    assertEquals(SecurityChange.Ok, AppSecurityManager.setRolePin(context, PinRole.DECOY, pin("2222"), token("1111")))
    assertEquals(PinResult.Unlocked(UnlockMode.REAL), AppSecurityManager.evaluatePinEntry(context, pin("1111")))
    assertEquals(PinResult.Unlocked(UnlockMode.DECOY), AppSecurityManager.evaluatePinEntry(context, pin("2222")))
  }

  @Test
  fun `a decoy session refuses every security change`() {
    configureRoles()
    val issuedBefore = token("1111")
    assertEquals(PinResult.Unlocked(UnlockMode.DECOY), AppSecurityManager.evaluatePinEntry(context, pin("2222")))

    val results = listOf(
      AppSecurityManager.setRealPin(context, pin("5555"), issuedBefore),
      AppSecurityManager.removeRealPin(context, issuedBefore),
      AppSecurityManager.setAppLockEnabled(context, false, issuedBefore),
      AppSecurityManager.setRolePin(context, PinRole.DECOY, null, issuedBefore),
      AppSecurityManager.setRolePin(context, PinRole.PANIC, pin("8888"), issuedBefore),
      AppSecurityManager.setLockVaultOnly(context, true, issuedBefore),
      AppSecurityManager.disableBiometric(context)
    )
    results.forEach { assertTrue("expected a refusal, got $it", it is SecurityChange.Refused) }

    val state = AppSecurityManager.securityState.value
    assertTrue(state.hasRealPin)
    assertTrue(state.hasDecoyPin)
    assertTrue(state.hasPanicPin)
    assertFalse(state.lockVaultOnly)
    assertEquals(PinResult.Unlocked(UnlockMode.REAL), AppSecurityManager.evaluatePinEntry(context, pin("1111")))
  }

  /** The panic wipe runs on a background thread; wait until it has published its result. */
  private fun awaitWipe() {
    runBlocking { withTimeout(20_000L) { AppSecurityManager.lastWipeResult.first { it != null } } }
  }

  /**
   * Runs the main looper (viewModelScope) until [done]. The work also hops through real IO threads,
   * so this polls, and fails instead of silently continuing when the condition never holds.
   */
  private fun awaitOnMain(done: () -> Boolean) {
    val deadline = System.nanoTime() + 10_000_000_000L
    while (true) {
      ShadowLooper.idleMainLooper()
      if (done()) return
      assertTrue("condition not reached in time", System.nanoTime() < deadline)
      Thread.sleep(5)
    }
  }
}
