# Silent Guard: technical reference

Silent Guard is a personal safety app for Android. It records video, audio and photos, can start a capture from a hardware volume-key sequence while the app is in the background or the screen is off, and keeps the results in an on-device encrypted vault. The app can present a launcher disguise and a calculator-style lock screen, and it supports a decoy PIN and a panic PIN.

The app's only network use is the built-in updater (`update/AppUpdater.kt`). It reads `https://api.github.com/repos/MAMF-96/Silent-Guard-/releases/latest` when the app comes to the foreground, at most every 6 hours, and can be turned off. It downloads an APK only when the user taps Update. Media, settings and vault data are never sent anywhere. Before installing, the updater checks that the downloaded APK has the same package name and signing certificate as the installed app. Android enforces the same rule. Installation uses a `PackageInstaller` session with `USER_ACTION_NOT_REQUIRED` (API 31+), so after the first update (which needs the "Install unknown apps" permission and a confirmation) later updates may install without a prompt. The updater refuses to install while a capture is running.

Every successful CI build of `main` is published as a GitHub release `v1.0.<run>` with `SilentGuard-1.0.<run>.apk`. The app's `versionCode` is `100 + <run>`, which is how the updater compares versions.

- Namespace (Kotlin package root): `com.example`
- Application ID: `com.aistudio.silentguard.afechn`
- Version: `versionName "1.0.<CI run number>"`, `versionCode 100 + <CI run number>` (local builds: 1.0.0 / 100)
- minSdk 31 (Android 12), targetSdk 36, compileSdk 36.1 (`release(36) { minorApiLevel = 1 }`)
- Languages: English and Arabic (see [Localization](#localization))

See [docs/ARCHITECTURE.md](ARCHITECTURE.md) for a package map and the component layout.

## What the app does

- **Recording.** Video with audio (CameraX), with optional front or back camera. Recording runs in a foreground service (`RecordingService`) and can continue with the screen off. Segment length is configurable; the default of 0 means one continuous recording.
- **Emergency audio and photos.** Audio-only recording (`EmergencyAudioService`) and single photo capture (`EmergencyPhotoService`). Audio is enabled by default; emergency photos are off by default.
- **Triggers.** Hardware volume-key sequences (opt-in), an optional shake gesture, and a Quick Settings tile. See [Background triggers](#background-triggers).
- **Vault.** Finished media is sealed to a vault public key and viewed, shared or exported from inside the app. See [Vault format and key model](#vault-format-and-key-model).
- **Disguise.** The launcher icon and label can be switched among 14 activity aliases (the default plus 13 disguise profiles). An optional calculator screen can be shown in front of the app; entering the PIN there unlocks it.
- **PIN protection.** Optional app lock with real, decoy and panic PINs, an escalating lockout, and optional biometric unlock of the real vault. See [PIN, decoy and panic model](#pin-decoy-and-panic-model).

Nothing is uploaded. Plaintext copies do exist in some places (see [Where plaintext exists](#where-plaintext-exists)); read that section before relying on the app's protection.

## Build

Requirements:

- JDK 21 (what CI uses; the Android Gradle Plugin needs 17 or newer)
- Android SDK with `platforms;android-36`, `platforms;android-36.1` and `build-tools;36.0.0` (the packages CI installs)
- The Gradle wrapper in the repository (Gradle 9.3.1). Use `./gradlew`, not a system Gradle.

Debug APK:

```bash
./gradlew :app:assembleDebug
# Output: app/build/outputs/apk/debug/
```

Debug builds are signed with the default Android debug keystore, which the build creates automatically. No keystore or secret is needed.

Other useful tasks:

```bash
./gradlew :app:testDebugUnitTest   # unit tests (Robolectric for some)
./gradlew :app:lintDebug           # lint, report under app/build/reports/
```

Release builds (`isMinifyEnabled` and `isShrinkResources` are on) are signed only when all of these environment variables are set and the keystore file exists: `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`, and optionally `KEY_ALIAS` (default `upload`). Otherwise the release APK is unsigned. Never commit a keystore; `.gitignore` excludes `*.jks`, `*.keystore` and `*.p12`.

`.env.example` documents that the app needs no API keys or other build-time secrets. Anything placed in the APK can be extracted, so do not add secrets to it.

## Continuous integration

Workflow: `.github/workflows/android-ci.yml`. It runs on pushes and pull requests to `main`, and on manual dispatch. A newer push cancels an in-flight run for the same ref.

**Job `build` (lint, test, assemble):**

1. Sets up JDK 21 (Temurin) and the Android SDK packages listed above.
2. Caches Robolectric jars under `~/.m2/repository/org/robolectric`.
3. Selects `./gradlew`. Gradle 9.3.1 is installed only if the wrapper is missing.
4. Creates an empty `.env` file. The current build does not read it; no secrets plugin is configured.
5. Runs `:app:lintDebug` with `continue-on-error: true`. Lint findings do not fail the build.
6. Runs `:app:testDebugUnitTest`, retried once after 60 seconds to absorb Maven rate limits.
7. Runs `:app:assembleDebug`.
8. Uploads unit-test reports, test-result XML, the lint report, and the debug APK as artifacts (these uploads run even when earlier steps fail).

**Job `trigger-e2e` (background volume-key trigger on an emulator):**

- Runs after `build`. Downloads the debug APK, enables KVM, and starts an Android 14 (API 34) `google_apis` x86_64 emulator with no window, software GPU, no snapshot, and emulated cameras.
- Runs `bash scripts/e2e_background_trigger.sh apk`, then uploads `e2e-out/` as the `trigger-e2e-logs` artifact.

`scripts/e2e_background_trigger.sh` needs `adb root`, which is available on the emulator. It installs the debug APK, arms the trigger through a debug-only broadcast receiver (`app/src/debug`), enables the accessibility service, and then checks three cases. A case passes when `RecordingService` becomes a foreground service:

1. App in the background, simulated sequence (checks the start path only; the broadcast feeds the detector directly).
2. App in the background, screen on, real volume-key events written to the kernel input device with `sendevent`.
3. Screen off with the keyguard, real key events.

The e2e test covers only that emulator image. It is not evidence that the trigger works on any particular phone or Android version.

## Permissions

The main manifest declares the following. Each is listed with the code that uses it.

| Permission | Why |
|---|---|
| `CAMERA` | Video and photo capture. Required for video, photo and shake triggers. |
| `RECORD_AUDIO` | Audio recording, and the audio track of video. Video still records without it (muted). |
| `POST_NOTIFICATIONS` | Foreground-service notifications, the tap-to-start fallback when a background start is blocked, and capture-failure alerts. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CAMERA`, `FOREGROUND_SERVICE_MICROPHONE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Run the capture services and the shake service in the foreground. |
| `WAKE_LOCK` | Partial wake locks while a capture runs with the screen off. |
| `VIBRATE` | Discreet haptic confirmation (started, deferred, failed). Can be turned off in settings. |
| `RECEIVE_BOOT_COMPLETED` | `BootReceiver` re-applies trigger settings after boot or app update. It starts the shake service only if the trigger, shake detection and start-at-boot are all enabled. |
| `MODIFY_AUDIO_SETTINGS` | Screen-off volume-key capture adjusts and then restores the media volume (see below). |
| `USE_BIOMETRIC`, `USE_FINGERPRINT` | Optional biometric unlock through `BiometricPrompt`. Biometric unlock always opens the real vault. |
| `INTERNET` | Built-in updater only: checks GitHub Releases and downloads a newer APK. |
| `REQUEST_INSTALL_PACKAGES` | Built-in updater: hands the downloaded APK to Android's installer. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Opens the system prompt that exempts the app from battery optimization, so background triggers are less likely to be killed. The user decides. |
| Accessibility service (`BIND_ACCESSIBILITY_SERVICE`) | Receives volume-key events only (see below). |

Also declared: `uses-feature` entries for camera, autofocus, microphone and telephony, all with `required="false"`, so the app installs on devices without them. The app does not request storage permissions: exports go through `MediaStore`.

**Accessibility service.** `VolumeKeyAccessibilityService` is the only accessibility service. Its configuration sets `flagRequestFilterKeyEvents` and `canRetrieveWindowContent="false"`. It reads only volume-key events and never blocks them; it does not read screen content or handle accessibility events. The user must enable it manually in system Accessibility settings. The app opens that screen but cannot enable the service itself. This permission is required only for the volume-key trigger.

**Battery optimization.** Background triggers depend on Android not stopping the app's processes. The app asks the user to exempt it. The exemption is optional, and the trigger may be unreliable without it on OEM builds that aggressively stop background apps.

## Background triggers

Background triggers are off by default (`hardwareTriggerServiceEnabled = false`). The user enables them in settings.

### Sequences

A sequence is a short pattern of volume-key taps. Four patterns exist: Down-Up-Down, Up-Down-Up, Up-Up-Down and Down-Down-Up. Each trigger has its own configurable pattern:

| Trigger | Action | Default pattern | Default state |
|---|---|---|---|
| Sequence A | Start video recording | Down-Up-Down | On |
| Sequence B | Single emergency photo | Up-Down-Up | Off |
| Sequence C | Start emergency audio | Up-Up-Down | On |

Timing: the gap between two taps is 300 to 2000 ms (the user's "detection timeout", clamped by `TriggerTiming`). The whole sequence window is at least 1.5 s. A tap is a key-up with a duration of 400 ms or less and no auto-repeat. Two accepted steps must be at least 100 ms apart.

A video or audio trigger toggles: the first sequence starts the capture and the same sequence again stops it. A repeat while a start is still in progress is ignored. The photo trigger takes one photo each time.

Volume presses are ignored while the phone is ringing or in a call (audio mode is `IN_CALL`, `IN_COMMUNICATION`, `RINGTONE` or `CALL_SCREENING`). A key press received during call audio also starts a 4 s window in which later key steps are suppressed.

### Foreground path (app visible)

`MainActivity.onKeyUp` also feeds presses to the same controller, but only while the accessibility service is not connected. When the service is connected it is the single source of key steps, so each press is counted once.

### Background path (app hidden, screen on)

The chain is:

1. `VolumeKeyAccessibilityService.onKeyEvent` receives each key press, filters for tap-type key-up events, and returns `false` so the system still changes the volume. Steps are processed one at a time on a serial dispatcher.
2. `HardwareTriggerController.onHardwareKeyPressed` applies the debounce and call filters, then feeds the three detectors. When a sequence completes, it calls the matching `execute…TriggerAction`.
3. For video, `decideVideoTrigger` chooses one of three outcomes: start now, start while the previous session is still being sealed (the service queues it), or do nothing because a recording is already running.
4. `CaptureStartFeedback.startAndConfirm` checks the required permission, performs the start, and waits for a real confirmation (6 s by default, 20 s when queued). It gives haptic feedback when the capture is running, and posts a capture-failure notification when it is not. It keeps watching for up to 30 s for a late start.
5. `TriggerServiceStarter.start` starts the service directly if the app's process is in the foreground. Otherwise it stores the request and launches `TriggerLaunchActivity`. If that activity does not consume the request within 3 s, the starter posts a high-priority notification whose tap starts the capture.
6. `TriggerLaunchActivity` is an invisible, non-exported activity. It sets show-when-locked and turn-screen-on, starts the service from `onResume`, stays visible for 1.5 s so the system grants camera and microphone access, and then finishes.
7. `RecordingService` enters the foreground with the camera type (and the microphone type if audio is enabled) and records segments into the vault.

The Quick Settings tile (`QuickRecordTileService`) starts a video through the same starter.

### Screen-off path

With the screen off, Android sends volume keys to the active media session, not to accessibility services. `ScreenOffVolumeKeySession` covers this gap:

- It is armed when the screen turns off (the accessibility service listens for `ACTION_SCREEN_OFF`), or when the service connects while the device is not interactive. It is armed only if the trigger is enabled, and only if no other audio is playing at that moment.
- It holds a local `MediaSession` in the playing state, but plays no audio.
- It records the media-stream volume, then keeps the volume away from 0 and maximum so that every press changes it. The direction of each press is read from the `VOLUME_CHANGED` broadcast for the music stream. Changes the session makes itself are ignored.
- Presses feed the same `HardwareTriggerController` as the background path.
- On `ACTION_SCREEN_ON`, service unbind or service destroy, it releases the session and restores the saved media volume.

Limits, in addition to those above:

- Arming happens once, when the screen turns off. The code does not re-check whether music starts later, so the session can remain armed while other audio plays, and the media volume is then adjusted under that audio.
- The screen lights briefly when a capture starts from the screen-off path, because the hand-off activity turns the screen on.
- Behavior depends on the Android version and the device manufacturer. The e2e test covers only an API 34 emulator.

### Shake trigger

The optional shake trigger (`ShakeDetector`, off by default) runs in `HardwareTriggerService`, a foreground service of type `specialUse`. It runs only while both the trigger and shake detection are enabled, and it starts a video. Volume keys are not handled by this service. A shake in the app's foreground is also handled by an in-app detector.

## Vault format and key model

### Storage locations

| Location (app-private) | Contents |
|---|---|
| `filesDir/safety_vault/` | Vault files. Finished media is sealed here (`SGSEAL02`, or legacy `SGSEAL01`). |
| `noBackupFilesDir/vault_keys/` | Public key (`vault.pub`) and wrapped private-key blobs. Excluded from backup. |
| `cacheDir/vault_plain/` | Decrypted copies for in-app viewing and editing. Cleared by `clearPlaintextCache`. |
| `cacheDir/vault_thumbnails/` | Thumbnails and share copies, exposed to other apps through a `FileProvider`. |

Backup is disabled (`allowBackup="false"`).

### Sealed file format

Files are encrypted with AES-256-GCM in chunks. Default chunk size is 1 MiB.

Version 2 (`SGSEAL02`, used for all new files):

```
MAGIC(8 "SGSEAL02") | chunkSize:int | keyId(8) | ephPubLen:u16 | ephPub
  | wrapIv(12) | wrappedLen:u16 | wrappedKey
then:
  record(meta)   AAD "M"   durationMs:long, hasAudio:byte
  record(thumb)  AAD "T"   JPEG bytes (may be empty)
  record(data)*  AAD "D"+index+lastFlag; all records but the last hold exactly chunkSize bytes
record = ciphertextLength:int | iv(12) | ciphertext+tag
```

Each file has its own random content key. That key is wrapped with ECIES: an ephemeral ECDH P-256 key pair against the vault public key, the shared secret run through HKDF-SHA256 (info `"SGSEAL02 file key"` plus the key ID), and the result encrypted with AES-256-GCM. The wrap is authenticated with every header byte before `wrapIv` as associated data. A reordered, truncated or oversized chunk fails authentication or the length checks.

Version 1 (`SGSEAL01`, legacy): the content key is an Android Keystore AES key. These files are still readable. After an unlock, `VaultMigrator` re-seals each one to version 2 through a temporary file that is verified by decrypting it again, then atomically renamed. The legacy Keystore key is deleted only when no version 1 file remains.

### Key model

- **Vault key pair.** A software EC P-256 key pair. The public key is stored in plain form, so capture can seal new files at any time without the PIN.
- **Private key storage.** Stored only wrapped, in one or more of these forms:
  - **PIN wrap:** PBKDF2-HMAC-SHA256 over the PIN, with a random salt, then HMAC-SHA256 under a non-exportable Android Keystore key, then AES-256-GCM. Guessing the PIN requires this device.
  - **Device wrap:** an AES-GCM Keystore key. Used when no PIN is configured.
  - **Biometric wrap (optional):** an AES-GCM Keystore key that requires strong biometric authentication. It is invalidated by a new biometric enrollment.
- **Keystore keys.** Created in StrongBox when the device has it, otherwise in the TEE.
- **Unlocked state.** Viewing requires the private key in memory (`isUnlocked`). `lock()` drops it, along with cached per-file keys.
- **Sealing needs no PIN.** Recording and sealing use only the public key, so a capture works while the vault is locked.

### Where plaintext exists

The app encrypts media at rest, but these windows hold plaintext:

- **While recording.** CameraX writes each segment as a plaintext `.mp4` into `safety_vault/`. The segment is sealed when it is finalized. Emergency photos and audio follow the same sequence.
- **Sealing failure.** If sealing fails, the file is left unencrypted and a warning is logged. At the next app start, `StorageRepository.startupSweep` seals leftover plaintext media that has not been written for at least 2 minutes and is not part of an active capture.
- **Viewing and editing.** The decrypted copy lives in `vault_plain/` until the cache is cleared.
- **Sharing.** Share copies are written to `vault_thumbnails/share/`. They are removed when the plaintext cache is cleared, and recent ones are kept for a short grace period.
- **Export.** Export writes a plaintext copy into the public Pictures, Movies or Music folder under `SilentGuard/`, through `MediaStore`. Exported files are outside the vault. The app records them in a registry so a panic wipe can try to delete them too, but that deletion is best effort: the user may have moved or copied them elsewhere.

## PIN, decoy and panic model

Three PIN roles exist: real, decoy and panic. A PIN is 4 to 12 digits. The app stores up to three PIN slots and the lock settings in one AES-GCM sealed record, in a dedicated preferences file. The role of each slot is inside the sealed record, so key names reveal nothing.

Entering a PIN on the lock screen or the calculator screen:

- **Real PIN:** unlocks the real vault.
- **Decoy PIN:** opens a decoy session that does not show the real vault. Quota pruning is suspended during decoy sessions, so evidence is neither deleted nor blocked.
- **Panic PIN:** locks the vault, sets a persistent wipe flag, stops any capture, destroys the vault keys, deletes the vault entries and verifies the result, and then presents the app as the decoy session. Exported copies are deleted on a best-effort basis. If the wipe is interrupted, it is resumed on the next start. During a lockout, a panic PIN is still evaluated and wipes, but the screen answers the same way as for any other entry, so the wipe is not revealed.

Lockout: the first 5 wrong PINs are free. From the 5th failure on, the lockout starts at 30 seconds and doubles with each further failure, up to 15 minutes. It is measured on the monotonic clock within one boot, so moving the wall clock does not shorten it. Across a reboot, time while the device was off does not count. If the state cannot be read, a base lockout applies.

Sensitive settings changes (setting, changing or removing PINs, changing the app lock or its vault-only option, and biometric enrollment) require re-entering the real PIN. This produces a single-use verification that expires after five minutes. Decoy and panic PINs cannot pass that check.

Biometric unlock always opens the real vault. The app shows a warning about this wherever biometric unlock is offered.

Notes:

- PIN hashing is PBKDF2-HMAC-SHA256 over a Keystore HMAC of the PIN (`PinHasher`), so a copied record cannot be guessed offline. Older PIN formats are accepted once and upgraded on the next successful entry.
- Quota pruning deletes the oldest vault recordings when a storage quota is set and free space is needed. It does not run during decoy sessions.

## Localization

The app ships English (default) and Arabic. `res/values-ar/` mirrors the English string files. The only English entries without an Arabic counterpart are `lock_brand` and `lock_calc_deg` in `strings_lock.xml`, which are marked `translatable="false"`. `res/xml/locales_config.xml` declares both locales.

The app does not have an in-app language switch. The language follows the device language.

## Repository layout

```
app/src/main/java/com/example/   application code (see docs/ARCHITECTURE.md)
app/src/main/res/                resources, including values-ar/
app/src/debug/                   debug-only receiver used by the e2e script
app/src/test/                    unit and Robolectric tests
app/src/androidTest/             instrumented test template
scripts/e2e_background_trigger.sh emulator end-to-end test for the volume-key trigger
.github/workflows/android-ci.yml CI pipeline
docs/                            project documentation
```

## Known limitations

- Background volume-key triggers depend on the accessibility service being enabled, on battery-optimization exemption, and on OEM behavior. The app cannot guarantee that a trigger starts on every device.
- The screen-off trigger changes the media volume temporarily and does not re-check for playing audio after arming.
- Plaintext exists during recording and until sealing completes, and in viewing, sharing and export copies. Exports are plaintext by design.
- Test coverage is partial. The unit tests cover the sequence detector, the sealed format, vault crypto, parts of the security layer and some trigger logic. The instrumented test source is still the Android Studio template. The e2e job is the only on-device check of the background trigger, and it runs on one emulator image.
