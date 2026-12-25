# Silent Guard architecture

This document describes how the Android app is organised. Every statement reflects the code as it is in the repository. For build, CI, permissions and user-facing behaviour, see [../README.md](../README.md).

## Build layout

- Single Gradle module: `:app`. The root project is named `Silent Guard`.
- Kotlin with Jetpack Compose (Material 3), CameraX (`camera-camera2`, `camera-video`, `camera-view`), DataStore Preferences, Navigation Compose, and kotlinx-coroutines.
- Source sets: `main` (the app), `debug` (`DebugConfigReceiver` and its manifest entry, used only by the e2e test), `test` (Robolectric and JUnit), `androidTest` (the Android Studio template only).
- Versions are in `gradle/libs.versions.toml`: AGP 9.1.1, Kotlin 2.2.10, Gradle 9.3.1 (wrapper).

## Layers

```
 +--------------------------------------------------------------+
 |  UI  (ui/…, MainActivity)                                    |
 |  Compose screens, ViewModels, dialogs, theme                 |
 +----------------------+---------------------------------------+
                        |
 +----------------------v---------------------------------------+
 |  Services and triggers  (service/, trigger/, receiver/)      |
 |  Foreground services, accessibility service, hand-off        |
 |  activity, key-sequence detection, start feedback            |
 +----------+-----------------------------+---------------------+
            |                             |
 +----------v-----------+   +-------------v--------------------+
 |  Recording and       |   |  Storage and vault  (storage/)   |
 |  capture             |   |  Sealed files, vault keys,       |
 |  (recording/,        |-->|  migration, wipe, quota,         |
 |   camera/, audio/,   |   |  export and share                |
 |   media/)            |   +-------------+--------------------+
 +----------------------+                 |
                                +---------v--------------------+
 +------------------------+     |  Security  (security/)       |
 |  Settings and state    |<----|  PIN roles, lockout, app lock|
 |  (data/datastore/)     |     |  biometric, vault session    |
 +------------------------+     +------------------------------+
```

Arrows show the main direction of calls. The UI calls into the services and storage layers. The trigger and recording services call into storage to seal and write files, and into the security layer through `AppSecurityManager` where a PIN is needed. Settings are read by everything through `PreferencesRepository`.

## Package map

Paths are relative to `app/src/main/java/com/example/`. Status notes follow the table.

| Package | Key files | Purpose |
|---|---|---|
| `com.example` | `MainActivity.kt` | Launch and routing. Chooses between the calculator disguise, the app lock and the main navigation. Runs the startup storage sweep. Feeds volume keys to the trigger controller while the accessibility service is not connected. |
| `audio` | `EmergencyAudioRecordingController.kt` | Observable state for emergency audio recording (`isRecording`, `lastError`). |
| `camera` | `CaptureConfig.kt`, `CameraCapabilities.kt`, `CameraModels.kt`, `EmergencyPhotoCaptureController.kt`, `PhotoQualityOption.kt`, `VideoQualityOption.kt`, `AudioQualityOption.kt` | Capture configuration, camera capability probing, quality options, and the emergency photo controller. `AudioQualityOption.kt` has no references outside its own file. |
| `data.datastore` | `AppPreferences.kt` | `PreferencesRepository` over DataStore and the `UserSettings` model. Includes the fast flags read on the key-event thread. |
| `debug` (debug source set) | `DebugConfigReceiver.kt` | Broadcast receiver for the e2e test: configure the trigger, simulate a sequence, stop recording. Protected by `android.permission.DUMP`. Not in release builds. |
| `domain.usecase` | `StartRecordingUseCase.kt`, `StopRecordingUseCase.kt`, `GetRecordingsUseCase.kt`, `DeleteRecordingUseCase.kt`, `SwitchLauncherAliasUseCase.kt` | Thin use cases called from the view models and `MainActivity`. |
| `emergency` | `EmergencyAlertManager.kt` | Discreet start and stop haptics. No references in the code, so it is currently unused. |
| `feedback` | `HapticFeedback.kt` | Vibration patterns (`STARTED`, `DEFERRED`, `FAILED`, `STOPPED`). |
| `media` | `MediaProcessor.kt` | Media processing helpers (used by the media editor and the watermark path). |
| `permissions` | `PermissionManager.kt` | Runtime permission checks and the list requested for recording. |
| `receiver` | `BootReceiver.kt` | `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`. Re-applies trigger configuration; starts the shake service when enabled. |
| `recording` | `RecordingSessionController.kt`, `RecordingState.kt`, `ServiceSupport.kt` | Process-wide recording state (`Idle`, `Preparing`, `Starting`, `Active`, `Stopping`, `Saving`, `Completed`, `Error`) that the UI and triggers observe. |
| `security` | `AppSecurityManager.kt`, `SecurityStore.kt`, `SecurityModels.kt`, `PinHasher.kt`, `PinKeyMaterial.kt`, `LockoutPolicy.kt`, `VaultBinding.kt` | PIN roles, verifier storage, lockout, verified-PIN tokens, app lock and biometric state, and the vault session. |
| `service` | `RecordingService.kt`, `EmergencyPhotoService.kt`, `EmergencyAudioService.kt`, `HardwareTriggerService.kt`, `VolumeKeyAccessibilityService.kt`, `QuickRecordTileService.kt` | Android services and components (see the next section). |
| `stealth` | `LauncherAlias.kt`, `IconSwitchManager.kt`, `CustomShortcutManager.kt` | Switching the launcher icon among the activity aliases declared in the manifest, and custom shortcuts. |
| `storage` | `StorageRepository.kt`, `SealedFormat.kt`, `VaultCrypto.kt`, `VaultKeyCodec.kt`, `VaultKeyStore.kt`, `VaultMigrator.kt`, `VaultWiper.kt`, `WipeGuard.kt`, `StoragePolicy.kt`, `ExportRegistry.kt`, `SealedMediaDataSource.kt`, `SafeFiles.kt`, `RecordingSegment.kt` | Vault files and formats, key model, migration, wipe, quota, export and share. |
| `trigger` | `HardwareTriggerController.kt`, `HardwareButtonSequenceDetector.kt`, `HardwareSequenceType.kt`, `TriggerServiceStarter.kt`, `CaptureStartFeedback.kt`, `CaptureAlerts.kt`, `TriggerLaunchActivity.kt`, `ScreenOffVolumeKeySession.kt`, `ShakeDetector.kt`, `TriggerConfigCache.kt`, `TriggerTiming.kt`, `ProtectionStatus.kt`, `BackgroundTriggerSetup.kt` | Trigger logic: sequence detection, start dispatch, start confirmation, the visible hand-off activity, screen-off key capture, shake detection, status, and settings helpers. |
| `ui` | `navigation/AppNavigation.kt`; `screens/` (Dashboard, Camera, Vault, Settings, AppLock, CalculatorDisguise, FakeCrash); `screens/settings/`; `screens/onboarding/`; `components/`; `media/` (built-in player, media editor); `viewmodel/` (Main, Camera, Vault, Settings); `theme/` | Compose UI. |
| `ui.viewmodel` | `MainViewModel.kt`, `CameraViewModel.kt`, `VaultViewModel.kt`, `SettingsViewModel.kt` | State holders that call the use cases, the trigger controller and `AppSecurityManager`. |

Resources: `res/values/` (English) and `res/values-ar/` (Arabic), `res/xml/` (accessibility service configuration, locale configuration, file provider paths, backup rules), and `res/drawable/` (aliases and icons).

## Services, receivers and activities

Declared in `app/src/main/AndroidManifest.xml`.

| Component | Exported | Role |
|---|---|---|
| `MainActivity` | yes (launcher) | Main UI. Target of all launcher aliases. Uses `singleTop`, excluded from recents. |
| 13 `activity-alias` entries | yes (launcher) | Disguise icons and labels. Only the default alias is enabled at install time. |
| `RecordingService` | no | Video recording as a foreground service (`camera\|microphone\|shortService`). |
| `EmergencyPhotoService` | no | Single photo capture (`camera\|shortService`). |
| `EmergencyAudioService` | no | Audio recording (`microphone\|shortService`). |
| `HardwareTriggerService` | no | Shake detection as a `specialUse` foreground service. Runs only while enabled. |
| `VolumeKeyAccessibilityService` | yes, protected by `BIND_ACCESSIBILITY_SERVICE` | Volume-key events and the screen-off key session. |
| `TriggerLaunchActivity` | no | Invisible hand-off activity: show-when-locked, turn-screen-on, starts a capture service from `onResume`, then finishes. Uses `noHistory`. |
| `QuickRecordTileService` | yes, protected by `BIND_QUICK_SETTINGS_TILE` | Quick Settings tile that starts a video. |
| `BootReceiver` | yes (system broadcasts) | Re-arms trigger configuration after boot or package replacement. |
| `FileProvider` | no | Shares files from `cache/vault_thumbnails/` only, as configured in `res/xml/file_paths.xml`. |

## Trigger architecture

There are two sources of volume-key events, and at most one is active at a time.

- **Accessibility service connected** (`VolumeKeyAccessibilityService`): every volume press reaches `onKeyEvent`. This is the source in the background and while the screen is locked.
- **Accessibility service not connected**: `MainActivity.onKeyUp` provides the presses, but only while the app is in the foreground.

Both call `HardwareTriggerController.onHardwareKeyPressed`. Sequence detection is serial on a single dispatcher, so steps arrive in order.

### Detection

`HardwareTriggerController` owns three `HardwareButtonSequenceDetector` instances:

| Detector | Action | Pattern (default) | Enabled (default) |
|---|---|---|---|
| A | Start video (`executeVideoTriggerAction`) | Down-Up-Down | yes |
| B | Single emergency photo (`executePhotoTriggerAction`) | Up-Down-Up | no |
| C | Start emergency audio (`executeAudioTriggerAction`) | Up-Up-Down | yes |

The detector checks the buffered taps against one of four `HardwareSequenceType` patterns. Gaps are limited by `TriggerTiming` (300 to 2000 ms between taps; at least 1.5 s for the whole window). `KEY_DEBOUNCE_MS` is 100 ms. Presses during call or ringing audio are ignored (`AudioManager` mode), and a 4 s suppression window follows a press received during call audio.

### Start dispatch

```
key step
  -> HardwareTriggerController.onHardwareKeyPressed
       -> sequence completes -> execute<Target>TriggerAction
            -> (video) decideVideoTrigger: START / START_QUEUED / ALREADY_RECORDING
            -> CaptureStartFeedback.startAndConfirm
                 -> permission check (CAMERA for video and photo, RECORD_AUDIO for audio)
                 -> launch lambda -> TriggerServiceStarter.start(context, request)
                       -> app in foreground (IMPORTANCE_FOREGROUND):
                            startDirect -> startForegroundService(service intent)
                       -> otherwise, or if refused:
                            deferToVisibleLaunch
                              -> pendingRequest = request
                              -> startActivity(TriggerLaunchActivity)
                              -> after 3 s, if not consumed: fallback notification
                 -> wait for confirmation (RecordingState / EmergencyAudioRecordingController /
                    EmergencyPhotoCaptureController), or a TriggerSignal from the starter
                 -> haptics and CaptureAlerts on success or failure
```

`TriggerLaunchActivity.onResume` takes the pending request (`consumePendingRequest`), calls `runFromVisibleActivity` (a direct start with no further fallback, to avoid loops), and remains visible for 1.5 s.

`TriggerServiceStarter` publishes `TriggerSignal` events (`FALLBACK_POSTED`, `FAILED`) on a replay buffer of 16. `CaptureStartFeedback` filters those events by a sequence number taken before the start.

### Screen-off path

With the screen off, the system routes volume keys to the active media session. `ScreenOffVolumeKeySession` (created by the accessibility service) does the following:

1. Arms on `ACTION_SCREEN_OFF`, or on connect if the device is not interactive. It does nothing unless the trigger is enabled, and it does nothing if `AudioManager.isMusicActive()` is true at that moment. It is not re-checked afterwards; there is no playback callback.
2. Creates a local `MediaSession` in the playing state and registers for `android.media.VOLUME_CHANGED_ACTION`.
3. Saves the music-stream volume and moves it away from 0 and maximum (`keepOffLimits`), so each press changes the volume. Changes the session makes itself are recognised with `selfSetValue` and ignored.
4. Reads the direction (up or down) from each `VOLUME_CHANGED` broadcast for `STREAM_MUSIC` and passes it to `HardwareTriggerController`.
5. On `ACTION_SCREEN_ON`, service unbind or destroy, releases the session, unregisters the receiver and restores the saved volume.

Because the hand-off activity sets turn-screen-on, a capture started this way lights the screen briefly.

### Shake

`ShakeDetector` runs inside `HardwareTriggerService` when both the trigger and shake detection are enabled. A detected shake calls `executeVideoTriggerAction`. `MainActivity` also runs an in-app detector while resumed when the background service is not hosting it.

## Recording and sealing pipeline

1. `RecordingService` starts in the foreground with the camera type, and the microphone type if audio is enabled. It falls back to camera-only if the combined type is refused. It acquires a partial wake lock for screen-off capture.
2. CameraX (`VideoCapture` with `Recorder`) writes each segment to `safety_vault/SG_<timestamp>_<index>.mp4` through `StorageRepository.createSegmentFile`. Photos and audio use `PHOTO_…jpg` and `AUDIO_….m4a` names.
3. When a segment is finalized, `RecordingService.keepSegment` calls `sealInBackground`. That calls `StorageRepository.sealMediaFile`, which writes `<file>.sealing` with `SealedFormat.sealV2`, syncs it, renames it over the original and deletes the plaintext copy in `vault_plain/`. Failures are logged and the plaintext file is kept.
4. `EmergencyPhotoService` and `EmergencyAudioService` seal their outputs the same way.
5. At app start, `MainActivity` calls `StorageRepository.startupSweep`. It resumes an interrupted panic wipe, deletes stale `.sealing`, `.part` and `.migrating` files, seals plaintext media that has not been written for 2 minutes (skipped while a capture is busy), and clears the plaintext cache.
6. Quota: if a storage quota is configured, `hasStorageForRecording` may prune the oldest recordings. Pruning is suspended during decoy sessions and while `pruningSuspended` is set.

## Storage and vault

### Files and directories

| Path | Contents |
|---|---|
| `filesDir/safety_vault/` | Vault files (sealed, or plaintext while a capture is in progress or sealing has failed). |
| `noBackupFilesDir/vault_keys/` | `vault.pub` (plain public key), `vault_priv.pin`, `vault_priv.dev`, `vault_priv.bio` (wrapped private key blobs). Written by `VaultCrypto`. |
| `cacheDir/vault_plain/` | Decrypted copies for viewing and editing. |
| `cacheDir/vault_thumbnails/` | Thumbnails, and `share/` for copies handed to other apps. |

The wipe-in-progress flag is not a file: `WipeGuard` stores it in the SharedPreferences file `sg_wipe_guard`.

### Classes

- **`SealedFormat`** reads and writes the container. `sealV2` writes `SGSEAL02` with a per-file key wrapped to the vault public key. Reading supports `SGSEAL01` (Keystore key) and `SGSEAL02`. Records are AES-256-GCM with the record type and index in the associated data.
- **`VaultKeyCodec`** holds the pure `javax.crypto` helpers: EC P-256 key pairs, ECIES wrap and unwrap (ECDH, HKDF-SHA256 with the label `SGSEAL02 file key` and the key ID, AES-256-GCM), PBKDF2 and AES-GCM for the key blobs.
- **`VaultCrypto`** is the key manager: wraps the private key with a PIN (PBKDF2, then the Keystore pepper HMAC, then AES-GCM), with the device key (AES-GCM Keystore key), or with a biometric-bound key. It exposes `unlockWithPin`, `unlockWithoutPin`, `lock`, `onPinChanged`, the biometric enroll and unlock calls, `destroyAllVerified`, and the `keyring` used to open files.
- **`VaultKeyStore`** is the Android Keystore adapter (StrongBox when available, otherwise TEE). `InMemoryVaultKeyStore` replaces it in unit tests. Aliases: `silent_guard_vault_wrap_v2`, `silent_guard_vault_pepper_v2`, `silent_guard_vault_bio_v2`, and the legacy `silent_guard_vault_key_v1`.
- **`VaultMigrator`** re-seals `SGSEAL01` files to `SGSEAL02` after an unlock. Each file goes through a `.migrating` temp file, is verified by decrypting it again, then renamed over the original. The legacy key is deleted only when no version 1 file remains.
- **`StorageRepository`** is the facade for listing, sealing, plaintext copies, thumbnails, quota, export (`MediaStore` into `Pictures|Movies|Music/SilentGuard`), share intents, delete, and panic wipe.
- **`VaultWiper`** performs the panic wipe: sets the wipe flag, stops capture, destroys keys and verifies, deletes vault entries, and attempts to delete exported copies (`WipeResult` reports what was not deleted; exported copies are not part of the completeness check).
- **`WipeGuard`** holds the persistent wipe flag, so an interrupted wipe resumes at the next start.
- **`SealedMediaDataSource`** is a `MediaDataSource` that decrypts sealed files chunk by chunk on read, so the built-in player does not need a plaintext file. Reads fail while the vault is locked.
- **`ExportRegistry`** stores the `MediaStore` URIs of exported copies in a preferences file, so the panic wipe can try to delete them.

### Key model in brief

- Sealing needs only the public key, so captures can seal while the vault is locked.
- Viewing needs the private key in memory (`VaultCrypto.isUnlocked`). `lock()` clears it and the cached per-file keys.
- The private key is stored only in wrapped form. Possible wraps: PIN, device, and biometric. Re-wrapping happens on PIN change.

## Security layer

- **`AppSecurityManager`** is the only entry point (an `object`). It holds the cached security state and the vault session flags (`isRealSession`, `isDecoyMode`), issues single-use `VerifiedPin` tokens (5-minute lifetime) for sensitive changes, and dispatches to `VaultBinding`.
- **`SecurityStore`** keeps one `SecurityRecord` (three PIN slots plus the lock settings) as an AES-GCM blob in a dedicated preferences file. `fromLegacy` maps the older labelled keys.
- **`PinHasher`** derives verifiers with PBKDF2-HMAC-SHA256 over an HMAC of the PIN from `KeystorePinKeyMaterial` (`PinKeyMaterial`). Legacy formats are verified but never produced, and are upgraded after a successful match. A dummy derivation pads the work for unused or legacy slots.
- **`LockoutPolicy`** keeps the failure count and an escalating window (free attempts, then 30 s doubling to 15 min). Time is tracked on the monotonic clock with a boot anchor. It fails closed when its state cannot be read.
- **`VaultBinding`** wraps `VaultCrypto` behind an interface so that the security logic can be tested without the Keystore.
- **`SecurityModels`** defines `PinRole` (real, decoy, panic), `PinResult`, `AppLock`, `SecurityState` and `VerifiedPin`.
- Biometric unlock (`BiometricPrompt`) uses a `CryptoObject` cipher from `VaultCrypto` and always opens the real vault.

Entry flow: the lock screen and the calculator disguise both call `AppSecurityManager.evaluatePinEntry`. Real unlocks the real session, decoy opens the decoy session, panic runs `triggerPanic` (lock, destroy the key, then wipe in the background) and reports as decoy.

## Settings and state

- `PreferencesRepository` exposes `userSettingsFlow` (DataStore) and fast accessors such as `isHardwareTriggerEnabledFast()`, which read `SharedPreferences` so they can be used on the key-event thread.
- `TriggerConfigCache` mirrors the trigger settings into a fast cache, so the first key press after a process restart already uses the user's sequences.
- `ProtectionStatus` (`ProtectionState`) records whether the trigger is enabled, the accessibility service is enabled and bound, the shake service is running, notifications are allowed, camera and microphone permissions are granted, and battery optimization is ignored. It turns the gaps into a list of problems, shown in the Settings screen (`ProtectionStatusCard`) and in the persistent status notification.
- `RecordingSessionController` holds the process-wide `RecordingState`. `CaptureStartFeedback` and the UI observe it.

## Testing

Unit tests live under `app/src/test/java/com/example/`:

- `trigger/`: `HardwareButtonSequenceDetectorTest`, `TriggerLogicTest`
- `storage/`: `SealedFormatTest`, `SealedFormatV2Test`, `VaultCryptoTest`, `StorageRepositoryVaultTest`, `StorageStatusTest`
- `recording/`: `CaptureConfigTest`, `RecordingStateTest`
- `stealth/`: `LauncherAliasTest`
- Robolectric and template tests: `ExampleRobolectricTest`, `ExampleUnitTest`

Run with `./gradlew :app:testDebugUnitTest`. The emulator end-to-end test (`scripts/e2e_background_trigger.sh`) is the only on-device check of the background trigger. It is run by the `trigger-e2e` CI job.

## Known architectural notes

- `EmergencyAlertManager` and `AudioQualityOption` have no references outside their own files.
- `CaptureStartFeedback` and `TriggerServiceStarter` have many collaborators; start outcomes flow through `TriggerSignal` events and the per-service state flows, so a late start can still clear an earlier failure alert.
- `VolumeKeyAccessibilityService` and `MainActivity` both feed `HardwareTriggerController`; `MainActivity` yields to the service whenever the service is connected.
