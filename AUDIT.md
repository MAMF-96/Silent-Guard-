# Silent Guard — Full Audit (v2)

**Date:** 2026-12-02 · **Commit audited:** `8df3f42` (main)
**Method:** 11 ECC agents, read-only, models mixed by task:

| Area | Agent | Model |
|---|---|---|
| Code quality + lint | `code-reviewer` | Sonnet |
| Kotlin / Android | `kotlin-reviewer` | Opus |
| Security | `security-reviewer` | Opus |
| UI / UX / accessibility | `a11y-architect` | Sonnet |
| Architecture | `architect` | Opus |
| Performance & battery | `performance-optimizer` | Sonnet |
| Silent failures | `silent-failure-hunter` | Sonnet |
| Test coverage | `pr-test-analyzer` | Haiku |
| Type design | `type-design-analyzer` | Haiku |
| Comments & docs | `comment-analyzer` | Haiku |
| Feature ideas | `planner` | Opus |

**Baseline:**
- **CI:** green. It compiles, 33 unit tests pass, and the debug APK builds.
- **Lint:** 6 errors and 133 warnings. Lint is set to non-blocking in CI, so these don't fail the build.
- **Previous audit (v1, Arabic):** mostly fixed; it stays in git history.
- **Caveat:** nothing has been tested on a real device yet. Findings marked *(device test)* need a phone to confirm.

All paths are relative to `app/src/main/java/com/example/` unless they start with `app/` or `res/`.

---

## Executive summary

**Verdict:** good progress, but not release-ready. There are 3 blocker groups:

1. **The safety path still fails silently.**
   - A trigger can buzz "started" while nothing records.
   - A missing or revoked camera/mic permission crashes the whole app, including the trigger.
   - Recording errors in the background are never shown.
2. **Duress protection is weaker than it looks.**
   - PIN hashes can be cracked offline, and they are labelled by role (real, decoy, panic).
   - The vault key isn't tied to the PIN.
   - Biometric unlock isn't bound to a key and always opens the real vault.
   - A coercer in decoy mode can still delete real evidence through the storage settings.
3. **The UI isn't accessible and isn't localized.**
   - There are zero accessibility semantics.
   - Several colors fail contrast.
   - Nearly every string is hardcoded English, even though `supportsRtl` is already on.

Status of the earlier audit (v1):
- **Fully fixed:** BG-1..3, K2–K6, K8, K9, K11–K14, S1, S4, S6, S13, S14, S15.
- **Mostly fixed:** S8.
- **Fixed for the tile only:** S10.
- **Partially fixed:** K1, S2, S3, S5, S7, S9, S12.
- **Resolved by removing the feature:** S11 (SOS).

---

## Part A — Findings

Severity legend: 🔴 Critical / High · 🟠 Medium · ⚪ Low

### A1. Reliability & silent failures (safety-critical)

| ID | Sev | Finding | Where | Fix |
|---|---|---|---|---|
| R1 | 🔴 | The "started" vibration fires before the service starts. A FAILED or DEFERRED result is only logged, and an audio failure is only `Log.e`. The user feels the buzz, but nothing records. | `trigger/HardwareTriggerController.kt` ~245-296, `trigger/TriggerServiceStarter.kt` | Vibrate only after a confirmed `Active` state. Use a distinct "failed" pattern and post a high-priority "Recording failed – tap to retry" notification. |
| R2 | 🔴 | If a capture service is missing its camera/mic permission ("Only this time" expired, or auto-revoked), it calls `stopSelf()` before `startForeground()`. The whole process crashes, including the accessibility trigger. | `service/RecordingService.kt:132,166-198`, `EmergencyPhotoService.kt:81`, `EmergencyAudioService.kt:62` | Check permissions in `TriggerServiceStarter.start` and in `RecordingSessionController.startRecording`. Never start the service without the permission. |
| R3 | 🔴 | When the DEFERRED path falls back to a notification and that notification can't be posted (notifications disabled), nothing reports FAILED. The fallback notification is low-visibility. | `TriggerServiceStarter.kt` ~120-160 | Report FAILED, use a different haptic for DEFERRED, and warn in Settings when notifications are off. |
| R4 | 🔴 | Recording errors are invisible in the background. A later state can overwrite `Error` with `Completed`. Several stop paths set no error at all. | `service/RecordingService.kt` 189-231, 333-345, 418-428 | Publish the error first, post a failure notification, and never allow `Completed` after an error. |
| R5 | 🔴 | **Protection status isn't visible.** The user isn't told when the accessibility service is unbound, when the trigger service fails to start, or after a reboot. The toggle says "enabled" while nothing is armed. | `VolumeKeyAccessibilityService.kt`, `HardwareTriggerService.kt:227-262`, `BootReceiver.kt` | Show one "Protection status" surface: a Dashboard banner, a Settings line and an optional notification, driven by the real service and accessibility state. |
| R6 | 🟠 | Photo-during-recording is silently dropped when the quality fallback bound without stills. The UI stays stuck on "SNAPPING…". | `camera/EmergencyPhotoCaptureController.kt:171`, `RecordingService.kt:537,847` | Return false when `imageCapture == null` so it falls back to the photo service, and pass an `onError`. |
| R7 | 🟠 | Re-triggering audio while the previous file is still being encrypted kills the new recording. | `EmergencyAudioService.kt:73,213,222` | Add a session generation counter, or use `stopSelfResult(startId)`. |
| R8 | 🟠 | Re-triggering video during the seal window is read as "stop" or ignored, because `sessionActive` is never reset. | `HardwareTriggerController.kt:234`, `RecordingService.kt:139,688` | Reset the flag when termination starts, base the toggle on `Active`/`Starting` only, and queue the start. |
| R9 | 🟠 | The Quick Settings tile starts the camera service directly, bypassing the background fallback. *(device test)* | `service/QuickRecordTileService.kt:61` | Route it through `TriggerServiceStarter`, or use `startActivityAndCollapse` to open `TriggerLaunchActivity`. |
| R10 | 🟠 | The camera screen preview can take the camera from `RecordingService` while recording is starting, stopping, or was started by a trigger. *(device test)* | `ui/screens/CameraScreen.kt:121,155` | Gate the preview on `isServiceRunning`, not on `Active`. |
| R11 | 🟠 | Stopping while recording is still starting re-opens the camera after termination. | `RecordingService.kt:232-265` | Check `isStoppingSession` after `awaitFuture`, or cancel the init job. |
| R12 | 🟠 | Several settings are never applied: `audioBitrate`, `audioFormat`, `videoFps`, `photoQuality`, `jpegQuality`, `hardwareSequenceClicks`, `photoSequenceClicks`. The saved trigger timeout is **lost after a restart**. | `data/datastore/AppPreferences.kt`, `HardwareTriggerController.configureDetector` 112-142, `EmergencyAudioService.kt:145` | Wire them up or delete them, and apply `hardwareSequenceTimeoutMs` in `configureDetector`. |
| R13 | 🟠 | A corrupt DataStore crashes recording, boot start and triggers, because `.first()` has no `.catch`. An invalid enum value silently falls back to the default `AUTO_DELETE_OLDEST`. | `AppPreferences.kt:166-243`, `RecordingService.kt:66,234` | Add `.catch { emit(emptyPreferences()) }`, give `serviceScope` a SupervisorJob and handler, and log corrupt keys. |
| R14 | 🟠 | When `startStorage`'s status ticker throws, the segment rotation and quota guard stop silently. | `storage/StorageRepository.kt:143`, `RecordingService` ticker | try/catch and restart the ticker. |
| R15 | ⚪ | `START_STICKY` with a null intent starts a spurious recording after a process kill. | `RecordingService.kt:118,159`, `EmergencyAudioService.kt:59` | Use `START_NOT_STICKY`, or treat a null intent as stop. |
| R16 | ⚪ | The photo trigger runs blocking binder and file work inside the accessibility `onKeyEvent`. | `VolumeKeyAccessibilityService.kt:53` | Post the work to `TriggerServiceStarter.scope`. |
| R17 | ⚪ | `ensureConfigured` isn't atomic. A key press before the first DataStore emission uses defaults. | `HardwareTriggerController.kt:101` | `AtomicBoolean.compareAndSet`; load the config synchronously from the fast cache. |
| R18 | ⚪ | The in-app shake detector isn't armed on cold start, because it reads settings before they load. | `MainActivity.kt:276` | Arm it from the settings collector. |

### A2. Security & privacy

| ID | Sev | Finding | Where | Fix |
|---|---|---|---|---|
| N1 | 🔴 | **Offline PIN cracking plus role disclosure.** The real, decoy and panic hashes are stored side by side under named keys. A 4-digit PIN at 120k PBKDF2 iterations falls in seconds on a GPU. A forensic examiner learns the real PIN *and* that a decoy and a panic PIN exist. | `security/AppSecurityManager.kt:123,302,322` | HMAC the PIN with a non-exportable Keystore/StrongBox key before PBKDF2, so brute force only works on-device under the lockout. Store the roles in one unlabeled blob, and allow longer PINs. |
| N2 | 🔴 | **The vault key isn't tied to the PIN.** There is no user-auth, unlocked-device or StrongBox binding. Root or a forensic agent on a phone unlocked since boot decrypts everything, so the app lock is only a screen. | `storage/VaultKeyProvider.kt:24-31` | Hybrid scheme. **Recording** encrypts each file key to a public key, so no PIN is needed to record. **Viewing** needs the private key, which is wrapped by a key derived from the PIN plus a Keystore pepper. **Panic wipe** then only destroys that small wrapped blob. |
| N3 | 🔴 | **Biometric unlock isn't bound to a key.** There is no `CryptoObject` and no invalidation on new fingerprint enrollment. Someone who knows the screen-lock PIN enrolls their own finger and opens the real vault. A forced finger also never gives the decoy. | `AppSecurityManager.kt:642-678` | Require a CryptoObject whose key is invalidated on enrollment, and warn that biometrics bypass the decoy. |
| N4 | 🟠 | In decoy or vault-only mode, a coercer can set the storage quota plus `AUTO_DELETE_OLDEST`, record, and **delete real evidence**. They can also turn the triggers off. | `ui/viewmodel/SettingsViewModel.kt:43-53`, `StorageRepository.kt:171-196` | Gate these settings behind the real PIN, hide them in decoy mode, and never prune during a decoy session. |
| N5 | 🟠 | Shake and volume triggers can **stop** a recording without unlocking the phone, e.g. during a struggle or by a coercer who knows the sequence. | `HardwareTriggerController.kt:238`, `ShakeDetector.kt` | Triggers only start recording. Stopping needs an unlock or a separate long sequence. |
| N6 | 🟠 | The lockout can be skipped by setting the clock forward. | `AppSecurityManager.kt:465-485` | Use `elapsedRealtime` plus the boot count. |
| N7 | 🟠 | **Plaintext stays on disk.** Media is only encrypted after recording ends. A seal failure or crash leaves the plaintext forever, and the `vault_plain/` cache survives a crash. `metadata.json` claims "encrypted at rest". | `StorageRepository.kt:377,423`, services | At startup, re-encrypt leftovers, delete `*.sealing`/`*.part`, and clear the cache. Long term, encrypt while recording (see F7). |
| N8 | 🟠 | The camera screen shows the real photo count in decoy mode, which gives the decoy away. | `ui/screens/CameraScreen.kt:367,763,811` | Show 0 in decoy mode, as the Dashboard does. |
| N9 | 🟠 | Panic wipe doesn't wait for capture to stop. A file finishing afterwards creates a **new key** and survives. `destroyKey` swallows errors, partial wipes are reported as complete, and the wipe is lost if the process dies. | `StorageRepository.kt:600-660`, `VaultKeyProvider.kt:42` | Set a persistent "wiping" flag that blocks capture and key creation, wait for Idle, re-list the files, verify, and re-run on the next launch. |
| N10 | 🟠 | Lockout and PIN writes **fail open**. A SharedPreferences error means no lockout. A failed `commit()` is ignored, and the in-memory value changes first, so the PIN or panic PIN can silently revert after a restart. Settings still says "PIN set successfully". | `AppSecurityManager.kt:100-175,292-330,440-545`, `SettingsViewModel.kt:260-290` | Fail closed, persist first, check `commit()`, read back, and show an error. |
| N11 | 🟠 | Security state has 3 sources of truth: the SharedPreferences fast cache, DataStore, and memory. Writes aren't atomic, and `initLockState` reconciliation can silently turn the lock off. | `AppPreferences.kt:358-499`, `AppSecurityManager.kt:249-297` | One authoritative store with a derived cache (see architecture phase 2). |
| N12 | ⚪ | Timing differs by role: the panic PIN costs 1 PBKDF2 run, the decoy 2, the real PIN 3. The panic PIN is ignored during a lockout. | `AppSecurityManager.kt:535-581` | Compute all three in constant time, and decide on purpose whether panic works during a lockout. |
| N13 | ⚪ | Places that reveal the disguise: "Silent Guard" in notifications and the accessibility list, the "Stealth Record / Recording…" tile label on the lock screen, `*/SilentGuard` export folders, the app ID, and "SECURITY LOCK ACTIVE" shown even in mask mode. | `res/values/strings.xml`, `StorageRepository.kt:478`, `AppLockScreen.kt:251,260` | Neutral labels and folder names, plus conditional text. |
| N14 | ⚪ | `Log.e` is kept in release and logs file paths. | `app/proguard-rules.pro`, `StorageRepository.kt:459`, `MediaProcessor.kt:70,235` | Strip `Log.e`, or remove the interpolated paths. |
| N15 | ⚪ | Path guard without a trailing separator, so a sibling folder like `safety_vault2` passes. | `StorageRepository.kt:447` | Compare against `canonicalPath + File.separator`. |
| N16 | ⚪ | `authenticateToDisableAppLock` is dead code that still accepts the device credential. The ViewModel's PIN re-check skips the lockout counter. The FileProvider exposes the unused `safety_vault/` path. | `AppSecurityManager.kt:711-768`, `SettingsViewModel.kt:208`, `res/xml/file_paths.xml:3` | Delete it, use `verifyCurrentRealPin`, and remove the path. |

### A3. Code quality, lint & Kotlin

| ID | Sev | Finding | Where | Fix |
|---|---|---|---|---|
| C1 | 🔴 | **Lint errors 1-3 are a real bug.** The code copies `MediaExtractor` sample flags into `MediaCodec` buffer flags. `SAMPLE_FLAG_PARTIAL_FRAME` (4) has the same value as `BUFFER_FLAG_END_OF_STREAM`, which can truncate edited videos. | `media/MediaProcessor.kt:158,191,293` | Add a `toBufferFlags()` mapping helper. |
| C2 | 🟠 | Lint errors 4-6: `dispatchKeyEvent` is a restricted API. | `MainActivity.kt:288,306` | Use `onKeyUp`, or `@SuppressLint`. |
| C3 | 🔴 | `MainActivity.onStop` wipes share and export copies with `keepRecentShares=false`. Opening a share target stops the activity, so the receiving app gets a deleted file. | `MainActivity.kt:253`, `StorageRepository.kt:426` | Pass `keepRecentShares = true` and apply the grace period to `EXPORT_*` too. |
| C4 | 🟠 | Dead code: `simulateHardwareTest*`, the `*EmergencyPhotos` helpers, `detector`, `onVolumeKeyPressed`, `VolumeKeyDirection`, `lastResult`, and the unused `RecordingEvent`. | `MainViewModel.kt:140-183`, `HardwareTriggerController.kt:30,50,218`, `recording/RecordingState.kt:56` | Delete them. |
| C5 | 🟠 | The three sequence setters are copies of each other and write the detectors directly, bypassing `configureDetector`. | `SettingsViewModel.kt:352-480` | One `updateSequence(slot, type)` helper. |
| C6 | 🟠 | `HardwareTriggerService` runs as a foreground service even when shake is off; it now only hosts shake detection. It's also restarted on every `onStop`. | `MainActivity.kt:257`, `HardwareTriggerService.kt` | Start it only when shake is enabled and it isn't already running. |
| C7 | 🟠 | `awaitFuture` cancels CameraX's shared provider future, which can break CameraX for the life of the process. *(verify)* | `recording/FutureAwait.kt` | Use `ProcessCameraProvider.awaitInstance()`. |
| C8 | ⚪ | `CancellationException` is swallowed by `catch (e: Exception)`. Detector fields are written across threads without `@Volatile`. | `camera/CameraCapabilities.kt:33`, `VaultViewModel.kt`, `HardwareButtonSequenceDetector.kt:28` | Rethrow cancellation and mark the fields `@Volatile`. |
| C9 | ⚪ | `excludeFromRecents` on `<activity-alias>` is ignored. `loadInstalledApps` needs `<queries>`. `android.media.ExifInterface` should be `androidx.exifinterface`. There are 32 unused resources and 15 outdated dependencies. | Manifest, `SettingsScreen.kt:2238` | Lint cleanup, then a lint baseline. |
| C10 | ⚪ | `EmergencyAlertManager` now only does haptics, so the name is misleading, and the vibration code is duplicated. | `emergency/EmergencyAlertManager.kt` | Rename to `HapticFeedback` with one `vibrate(pattern)`. |

### A4. Architecture

- **Current state:**
  - One module, about 17.5k lines.
  - No `Application` class and no dependency injection.
  - About 12 global `object` singletons with mutable state act as the shared state between services and UI.
  - Repositories are created around 15 times.
  - The UI calls the singletons directly: about 150 references, 33 of them in `AppLockScreen`.
- **Main problems:**
  - Security state has dual or triple sources of truth (N11).
  - God objects: `AppSecurityManager` (~790 lines) and `HardwareTriggerController`.
  - Three different paths start a recording, each with different checks.
  - There are 4 different error models.
  - Several files are huge: `SettingsScreen.kt` 3107 lines, `MediaEditorDialog.kt` 1440, `RecordingService.kt` 856. `UserSettings` is one flat class with 50 fields, so any setting change re-emits to every listener.

**Roadmap:**

| Phase | Content | Effort | Risk |
|---|---|---|---|
| 0 | Bug fixes (R12, C1, C3) and characterization tests for PIN, lockout and detector | S | Low |
| 1 | `Application` + `AppContainer` composition root, one instance of each repository (Hilt optional later) | S–M | Low |
| 2 | Split `AppSecurityManager` into `PinHasher`, `LockoutPolicy`, `BiometricAuthenticator` and `SecurityRepository`. One store, a `LockViewModel`, and security use cases | M | Med–High |
| 3 | `CaptureSessionRepository` with services as the only writers. One `StartCapture(target)` use case for every entry point. Remove `activeInstance` | M | Medium |
| 4 | Split `UserSettings` into feature flows. Typed `DomainError` plus a `UiEvent` channel. Split Settings by section | M | Low |
| 5 | *(optional)* Modules `:core:security`, `:core:data`, `:core:trigger`, `:feature:*` | L | Low–Med |

### A5. Type design

| ID | Finding | Fix |
|---|---|---|
| T1 | Invalid lock states can exist, e.g. lock on with no PIN, or biometric on with no PIN. | `sealed AppLock { Disabled; Enabled(pin, biometric, vaultOnly) }` |
| T2 | `UnlockType` mixes unlocking with a destructive wipe, and `LOCKED_OUT` carries no remaining time. | `sealed PinResult { Unlocked(mode); PanicWiped; Failed(left); LockedOut(ms) }` |
| T3 | `PinGateRequest` passes the **plaintext PIN** to callbacks. | Pass an opaque `VerifiedPin` token. |
| T4 | The PIN hash is a bare String. `""` means "absent" and the format is detected by prefix. | `value class PinHash` (`Pbkdf2` \| `Legacy`) and `PinHash?` |
| T5 | Camera facing is the string `"BACK"`/`"FRONT"` in about 10 places, although a `CameraFacing` enum exists. | Use the enum and convert only at the Intent boundary. |
| T6 | `RecordingSegment` holds video, audio and photo, told apart by sentinel strings. | `sealed StoredMedia { Video; Audio; Photo }` |
| T7 | `UserSettings` is a 50-field class, and every default is duplicated in the mapper. | Split per feature with one source for defaults. |
| T8 | Sentinel values (`0` = unlimited or off), unconstrained ints, and mixed time units. | Value classes such as `Fps` and `JpegQuality`, plus a sealed `SegmentLength`. |

### A6. Performance & battery

| ID | Sev | Finding | Fix |
|---|---|---|---|
| P1 | 🔴 | Video playback decrypts the **whole file** to disk before the first frame. A 1 GB video means several seconds of waiting plus 1 GB of disk writes. Audio does the same. | A seekable decrypting `MediaDataSource`; the chunks are a fixed size, so offsets can be computed. |
| P2 | 🟠 | `SealedFormat` allocates about 2 MB per chunk plus a new `Cipher` each time, roughly 3 GB of garbage per 1 GB video. | Reuse buffers, use `doFinal` into a preallocated output, and check remaining length instead of peeking. Estimated 1.3–2× faster. |
| P3 | 🟠 | Vault load does a Keystore lookup and opens each file twice. Estimated 1–3 s for 500 files. | Cache the `SecretKey`, read the header once, and cache metadata by name, size and mtime. |
| P4 | 🟠 | Thumbnail loading has no concurrency limit or de-duplication. Sealed JPEGs are decoded without sampling. | A Semaphore of 2–3, per-key de-dupe, and `inSampleSize`. |
| P5 | 🟠 | `refreshPhotoCount` and `loadVault` list files on the **main thread**, on every resume. | Move them to `Dispatchers.IO`. |
| P6 | 🟠 | Full-resolution `decodeFile` in the photo viewer, editor and processor risks running out of memory. *Possible bug: the editor may decode a sealed JPEG and get null.* | Sample to display size and pass the decrypted path. |
| P7 | ⚪ | The shake sensor runs at `SENSOR_DELAY_GAME` (~50 Hz) continuously. Estimated 1–3% battery per day. | `SENSOR_DELAY_UI` plus `maxReportLatencyUs` for hardware batching. |
| P8 | ⚪ | `getStorageStatus()` lists the vault every second while recording. | Cache it, or refresh every N seconds. |
| P9 | ⚪ | `MainActivity` collects all of `UserSettings`, so any change recomposes the whole tree. Selection toggles recompose every vault row. | Split state, use `collectAsStateWithLifecycle`, and per-row booleans. |
| P10 | ⚪ | Startup does synchronous work and shows a black screen until DataStore loads. There is no baseline profile. Batch share decrypts every item to disk. | Splash screen, seed from the fast cache, baseline profile, and a streaming `ContentProvider`. |
| P11 | ⚪ | `material-icons-extended` is included, and the Compose BOM `2024.09.00` is old. | Copy the ~15 icons the app uses, and bump the BOM. |

### A7. UI / UX & accessibility (design)

**Contrast (WCAG):**
- `TextMuted #64748B` is 3.1–4.1:1 and fails, yet it's used for real content.
- The border is 1.9:1.
- Light-mode accents fail: Cyan 3.7, Emerald 3.8, Amber 3.2.
- White on red is 3.85.

| ID | Sev | Finding | Fix |
|---|---|---|---|
| D1 | 🔴 | **Zero accessibility semantics** in the whole `ui/` tree: no Role, stateDescription, heading or liveRegion. | Add roles to clickable boxes, `toggleable`/`selectable`, and headings. |
| D2 | 🔴 | The PIN screen is unusable with TalkBack: the dots have no semantics, errors aren't live regions, and errors are shown by color alone. | One "3 of 4 digits" node, assertive live regions for errors, and a non-color error cue. |
| D3 | 🔴 | Color contrast failures (see above). | `TextMuted` → about `#8394AB`. Darken light accents (`#0E7490`, `#047857`, `#B45309`). Compute `onAccent` from luminance. |
| D4 | 🔴 | Touch targets of 22–42dp in the media player and editor, a bare "✕" in Settings, and dimension scaling down to 0.8×, which gives 38dp buttons. | `minimumInteractiveComponentSize()`, and clamp scaling to at least 1.0. |
| D5 | 🔴 | Hardcoded 9–11sp fonts with fixed-height containers clip at 200% font scale. Only `bodyLarge` is defined in `Type.kt`. | A full type scale with a 12sp minimum and `heightIn(min=)`. |
| D6 | 🔴 | **No localization.** Only 18 `stringResource` uses, no `values-ar`, and letter-spacing and ALL-CAPS break Arabic. | Extract strings, add `values-ar` and `locales_config`, auto-mirrored icons, and zero letter-spacing for Arabic. |
| D7 | 🔴 | **No onboarding.** Permissions are requested from 6 places, and the trigger setup is buried in Settings → Hardware Guardian. | A 4-step first-run wizard plus a "Setup incomplete" banner (see F4). |
| D8 | 🔴 | The accessibility disclosure is 11sp text, and "ENABLE" opens system settings directly. Play requires a prominent disclosure **with consent**. | A modal with Agree/Decline and step-by-step instructions. |
| D9 | 🟠 | `SettingsScreen` is about 3000 lines with 6 scrolling tabs, the Security tab alone ~900 lines, and clipped 10sp labels. | A list → detail settings home. Put decoy and panic under "Advanced / Duress" with plain-language help. |
| D10 | 🟠 | Duplicate TalkBack announcements: nav icons repeat their label, and the record button reads its icon and its text. No reduced-motion support for the pulse. | Null contentDescriptions, merged semantics, and respect for `ANIMATOR_DURATION_SCALE`. |
| D11 | 🟠 | Toasts are used for results: they aren't announced reliably and have no Undo. | `SnackbarHost` with Undo and item-count confirmations. |
| D12 | 🟠 | Recording status isn't clear: no "background recording active since…", no clear failure state, and a single tap stops a recording. | A status chip, a failure state with retry, and hold-to-stop. |
| D13 | 🟠 | The vault has a bare empty state, a 14dp select icon, and no sort, filter or select-all. | Guidance, a 48dp select button, "N selected", and filter chips. |
| D14 | 🟠 | Palette values are duplicated (`Color.kt`, `Theme.kt` hex literals, `LocalCustomTheme`). Red, amber and green have no light variants. Portrait is locked. | One semantic token layer (success, warning, danger, onAccent). Allow landscape. |
| D15 | ⚪ | The "cyber HUD" style uses Monospace caps at 10–11sp for full sentences, and headings are flat. | Keep mono caps for labels and badges only; use a 22/16/13 hierarchy. |
| D16 | ⚪ | Jargon navigation labels (Guard, Lens, Vault, Config), mixed spacing values, and no visible focus rings. | Home, Camera, Vault, Settings; a 4/8/12/16/24 spacing scale; focus indicators. |

### A8. Tests & CI

- **Current tests (33):**
  - The sequence detector (8) and `SealedFormat` (4) are well covered.
  - The security basics have 11 tests.
  - `ExampleUnitTest` is still the `2+2` template.
  - `ExampleRobolectricTest` holds real tests under a template name.
- **Untested:**
  - Trigger start path, accessibility key filter, `RecordingService`, and the photo and audio services.
  - `StorageRepository` list, delete, prune and export.
  - Decoy vault, Settings gating, and all Compose UI (`compose-ui-test` is declared but unused).
- **Flaky:** the panic test doesn't wait for the async wipe; idling uses `Thread.sleep`; lockout tests use the real clock.
- **CI gaps:**
  - No coverage measurement.
  - Lint can't fail the build.
  - No emulator or instrumented job.
  - The workflow pins an `android-36.1` platform (worth checking).

**Top test cases to add:**
1. Panic wipe destroys the key first.
2. Panic wipe deletes the caches, thumbnails and exports.
3. Panic wipe stops recording.
4. Decoy unlock shows an empty vault.
5. Lockout survives a restart.
6. Lockout expires and escalates (fake clock).
7. A backward clock change is clamped.
8. PIN collisions are rejected.
9. Settings refuses changes in decoy mode.
10. Legacy decoy and panic hashes migrate.
11. `SealedFormat` rejects reordered chunks, truncation at a chunk boundary, and oversized lengths.
12. `deleteRecording` rejects a sibling folder or `..` path traversal.
13. Pruning removes the oldest `.mp4` first.
14. Accessibility key classifier as a pure function.
15. `TriggerServiceStarter` DEFERRED and FAILED results.
16. `qualityCandidates` as a pure function.
17. Bind fallback (instrumented).
18. Lock-screen countdown (Compose).
19. Calculator unlock (Compose).
20. `ShakeDetector` thresholds.

### A9. Documentation

- `metadata.json` overstates "encrypted at rest".
- The lockout comment is wrong: lockout starts on the 5th wrong PIN, not after 5.
- The sequence detector's rules comment is wrong.
- Trigger comments overclaim screen-off reliability.
- The "Zero-Knowledge" label in Settings is wrong.
- Comments still carry audit IDs and history notes.
- There is no `README.md`: setup, signing, trigger architecture, vault format and key model, and permission rationale are all undocumented.

---

## Part B — Suggestions menu (pick by number)

### B1. Fix bundles, from the findings above

| # | Bundle | Covers | Effort | Recommendation |
|---|---|---|---|---|
| **1** | **Safety-path reliability:** honest haptics, failure notifications, a protection-status banner, permission pre-checks (no crash), re-trigger races | R1–R11, R15, R16 | M | ⭐ Must |
| **2** | **Quick bug fixes:** muxer flags, share-copy wipe, trigger timeout lost on restart, unused settings, DataStore crash guard, path guard, decoy count on the camera screen | C1, C3, R12–R14, N8, N15 | S | ⭐ Must |
| **3** | **Duress hardening:** settings gated in decoy, triggers only start recording, clock-proof lockout, fail-closed PIN writes, verified panic wipe, startup plaintext sweep | N4–N7, N9, N10, N12 | M | ⭐ Must |
| **4** | **Crypto upgrade:** Keystore-peppered PIN hash, PIN-wrapped vault key (hybrid scheme), biometric CryptoObject | N1–N3 | L | Strongly recommended |
| **5** | **Accessibility pass:** semantics, the PIN screen, contrast, touch targets, type scale, reduced motion | D1–D5, D10 | M | Recommended |
| **6** | **Arabic and RTL localization:** extract strings, `values-ar`, per-app language | D6 | L | Recommended |
| **7** | **Settings redesign:** list-detail layout, Advanced/Duress subpage, split the 3000-line file | D9, A4 Ph4 | M | Recommended |
| **8** | **Vault performance:** streaming playback, faster crypto, cached load, thumbnail limits, IO off the main thread | P1–P6 | M | Recommended |
| **9** | **Architecture phases 1–3:** composition root, security split, one capture use case | A4 | L | Before adding big features |
| **10** | **Tests and CI:** ~20 tests above, Kover coverage, lint baseline and gating, emulator job | A8 | M | Recommended |
| **11** | **Cleanup:** dead code, lint warnings, type fixes T1–T5, rename `HapticFeedback`, README and docs | C4–C10, T*, A9 | S–M | Nice to have |
| **12** | **Visual polish:** semantic color tokens, readable body font, nav labels, snackbars, vault UX, high-contrast mode | D11–D16 | M | Nice to have |

### B2. New features (SOS/SMS deliberately excluded)

**Recording & capture**

| # | Feature | Value | Effort | Risk / notes |
|---|---|---|---|---|
| F1 | **Shorter segments + crash recovery**: repair and encrypt unfinished files on start | Less lost if the phone is grabbed | M | Low |
| F2 | Audio-only fallback when the camera is busy or blocked | Never records nothing | S | Low |
| F3 | Auto-stop timer (N minutes) | Battery and storage | S | None |
| F4 | Switch front/back camera mid-recording (new key sequence) | Capture the scene and the person | M | Short gap at switch |
| F5 | Low-light / night mode | Better evidence in the dark | M | Device-dependent |
| F6 | Photo burst during video | Stills plus video | M | Some devices can't do both |

**Vault & privacy**

| # | Feature | Value | Effort | Risk / notes |
|---|---|---|---|---|
| F7 | **Encrypt while recording** | Makes "encrypted at rest" true | L | CPU on low-end phones |
| F8 | Separate decoy vault with harmless sample content | Believable decoy | M | Low |
| F9 | Secure export bundle: password ZIP plus SHA-256/timestamp manifest | Tamper evidence for a lawyer or police | M | Don't claim legal admissibility |
| F10 | Tags and notes on recordings, plus filter | Organize evidence | M | Low |
| F11 | Auto-lock on screen-off with a configurable grace period | Privacy plus convenience | S | Low |

**Stealth & triggers**

| # | Feature | Value | Effort | Risk / notes |
|---|---|---|---|---|
| F12 | **Wire up the dead-man timer**: the setting exists but is unused; recording or lock+wipe only, no SMS | Protection if the user can't act | M | Exact-alarm permission, background limits |
| F13 | **"Test my trigger" button** with haptic plus flash confirmation | Confidence that it works | S | None |
| F14 | Per-trigger confirmation choice: haptic / silent / torch blink | Safer feedback | S | None |
| F15 | Fully working calculator disguise | Convincing disguise | S | Low |
| F16 | Home-screen widget disguised as a clock that starts recording | One-tap start | M | Background-start hand-off |
| F17 | Neutral notification text presets | Stealth | S | Play policy: keep a truthful default |
| F18 | Manufacturer autostart guides (Xiaomi, Samsung, Oppo) | Trigger survives battery killers | S | Intents vary by device |

**UX & reliability**

| # | Feature | Value | Effort | Risk / notes |
|---|---|---|---|---|
| F19 | **First-run setup wizard**: permissions → PIN/decoy → trigger with consent → battery → test | Users end up actually protected | M | Doubles as the Play disclosure |
| F20 | **Safety readiness score / health panel** on the Dashboard | See at a glance what's not armed | S | None |
| F21 | Encrypted local diagnostics log, exportable | Debug failed triggers | S | Never log PINs or paths |
| F22 | Low-storage and thermal auto-downgrade | Recording survives | S | Low |
| F23 | High-contrast and AMOLED black themes | Outdoor and night use | S | None |

**Play Store readiness**

| # | Feature | Value | Effort | Risk / notes |
|---|---|---|---|---|
| F24 | **Play policy pack**: accessibility declaration plus demo video; foreground-service type declarations (camera, microphone, `specialUse` — fix the "alert guardian" text); stalkerware and deceptive-behaviour compliance; disguise labels that don't copy brands | Can pass review | M | **High rejection risk without it** |
| F25 | Data safety form plus privacy policy (on-device only, no network) | Required to publish | S | Update if network is ever added |
| F26 | Release hygiene: real `versionCode`, a non-`com.example` namespace, keep rules for the services, baseline profile | Clean releases | S | R8 stripping services |

### Recommended order

1. **Bundles 1, 2 and 3.** Make the core promise reliable: when the trigger is pressed, it records, or it clearly says that it didn't.
2. **F19, F20 and F13**: the onboarding wizard, health panel and trigger test.
3. **Bundle 4** (crypto) plus **F1**, then **F7**.
4. **Bundles 5, 6 and 7** (accessibility, Arabic, Settings redesign), then **F24, F25 and F26** before any Play release.
5. **Bundle 9** (architecture) before large new features; **10, 11, 12** and the other F-items as desired.

*Reply with the numbers you want (e.g. "1, 2, 3, F19, F13") and they'll be implemented in that order.*
