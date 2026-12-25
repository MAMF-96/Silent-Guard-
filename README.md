<div align="center">

# 🛡️ Silent Guard

### Record what matters, silently, with just your volume buttons.

**[⬇️ Download the latest version](../../releases/latest)** · [How to use it](docs/USER_GUIDE.md) · Android 12 and newer · English & العربية

<img src="docs/screenshots/dark/02_dashboard.png" width="230" alt="Home screen"> <img src="docs/screenshots/dark/04_vault.png" width="230" alt="Private vault"> <img src="docs/screenshots/dark/06_settings_7_disguise.png" width="230" alt="Disguise">

</div>

---

Silent Guard is your personal safety recorder. In a dangerous or uncomfortable moment, press a quick pattern on your phone's **volume buttons**, even with the phone in your pocket and the screen off, and it starts recording video or sound. A small vibration tells you it's working. Your recordings are locked in a private vault that only you can open.

**No account. No cloud. Your recordings never leave your phone.**

---

## ✨ What it does

🎥 **One-press recording**
Start video, audio or a photo from the big button on the home screen, or without even looking at your phone.

🔘 **Volume-button triggers**
Press *Down – Up – Down* to start recording video and the same again to stop. It works with the app closed and the screen locked. A short vibration confirms it.

🔒 **Private, encrypted vault**
Recordings are locked away the moment they finish. They don't show up in your gallery, and nobody can open them without your PIN.

🕵️ **Hide the app**
Make Silent Guard look like a Calculator, Notes, Weather or another everyday app. It even matches your phone's icon style: Samsung, Xiaomi, OPPO, OnePlus, vivo, Pixel or Huawei.

🧮 **Calculator lock**
Opening the app shows a real, working calculator. Only your secret PIN gets you in.

🛡️ **Decoy and panic PINs**
Forced to unlock? A decoy PIN opens an empty-looking app. A panic PIN quietly erases everything.

🏦 **Banking-friendly**
One tap in your quick panel switches the volume-button feature off, so your banking apps open normally.

📖 **Picture guide for every setting**
Not a tech person? Illustrated steps show exactly where to tap on your phone.

🔄 **Updates itself**
The app checks for a new version and installs it with one tap. Your recordings and settings stay.

🌗 **Light and dark look, English and Arabic**

---

## 📸 Screenshots

| Setup helper | Home | Camera | Vault |
|---|---|---|---|
| <img src="docs/screenshots/dark/01_setup_1.png" width="180"> | <img src="docs/screenshots/dark/02_dashboard.png" width="180"> | <img src="docs/screenshots/dark/03_camera.png" width="180"> | <img src="docs/screenshots/dark/04_vault.png" width="180"> |

| Volume-button triggers | Hide the app | Panic & decoy PINs | Picture guide |
|---|---|---|---|
| <img src="docs/screenshots/dark/06_settings_3_triggers.png" width="180"> | <img src="docs/screenshots/dark/06_settings_7_disguise.png" width="180"> | <img src="docs/screenshots/dark/06_settings_6_duress.png" width="180"> | <img src="docs/screenshots/dark/08_guide_2_accessibility.png" width="180"> |

| Light look | Settings | Banking switch | Security |
|---|---|---|---|
| <img src="docs/screenshots/light/02_dashboard.png" width="180"> | <img src="docs/screenshots/dark/05_settings.png" width="180"> | <img src="docs/screenshots/dark/08_guide_4_banking.png" width="180"> | <img src="docs/screenshots/dark/06_settings_5_security.png" width="180"> |

---

## 📥 Get it

1. Download **SilentGuard-….apk** from **[Releases](../../releases/latest)**. A new version appears there automatically after every update.
2. Open it on your phone and tap **Install**. If Play Protect blocks it, see the [install help](docs/USER_GUIDE.md#-install).
3. Follow the short setup helper. That's it.

After that, the app tells you when a new version is out and updates itself with one tap.

👉 **[Full step-by-step guide with pictures](docs/USER_GUIDE.md)**

---

## 🔐 Your privacy

- The app **never uploads anything**. Its only internet use is checking GitHub for a new version of the app, and you can turn that off.
- Recordings are **encrypted on your phone**.
- The volume-button feature uses Android's accessibility service **only to see volume-button presses**. It cannot read your screen, messages or passwords.
- No ads, no tracking, no account.

---

<details>
<summary><b>For developers</b></summary>

- [Technical reference](docs/TECHNICAL.md): build, CI, permissions, triggers, vault format, PIN model, limitations
- [Architecture](docs/ARCHITECTURE.md)
- [Permission guide (text)](docs/PERMISSIONS_GUIDE.md)
- CI builds, tests on Android 13 and 14 emulators, takes the screenshots above, and publishes each successful build of `main` as a release.

</details>
