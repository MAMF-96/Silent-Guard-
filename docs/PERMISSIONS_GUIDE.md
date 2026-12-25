# Silent Guard permission guide

Steps for a Samsung Galaxy Note 20 Ultra on Android 13 (One UI 5) with a sideloaded APK. Wording can differ slightly between phones and updates. The same steps appear in the app as drawn screens.

## 1. Camera, microphone and notifications

1. Camera question: tap **While using the app**.
2. Microphone question: tap **While using the app**.
3. Notification question (Android 13 and later): tap **Allow**.
4. If you denied one earlier: **Settings > Apps > Silent Guard > Permissions**, then allow each one.

## 2. Volume-key trigger (accessibility service)

The service is named **Volume key shortcuts**. It reads only volume button presses. It does not read the screen or what you type. The app has no internet permission.

Android 13 blocks this for sideloaded apps until you allow restricted settings.

### Part A: try to turn it on

1. **Settings > Accessibility > Installed apps**.
2. Tap **Volume key shortcuts**.
3. Tap the switch. A **Restricted setting** message appears. Tap **OK**.

### Part B: allow restricted settings

4. **Settings > Apps > Silent Guard**, then tap the three dots at the top right.
5. Tap **Allow restricted settings**. If there is no menu, do Part A first.
6. Confirm with your fingerprint or PIN.

### Part C: turn it on

7. **Settings > Accessibility > Installed apps > Volume key shortcuts**, then switch it on.
8. Tap **Allow** on the confirmation.

## 3. Battery

1. When the app asks to let it always run in the background, tap **Allow**.
2. Or by hand: **Settings > Apps > Silent Guard > Battery**.
3. Select **Unrestricted**.

Samsung tip:

4. **Settings > Battery and device care > Battery > Background usage limits**.
5. Tap **Never sleeping apps**.
6. Tap **+**, choose Silent Guard, then tap **Add**.

## 4. Banking apps

Some banking apps refuse to open while the volume-key service is on. Turn it off before banking and back on afterwards; the volume-key trigger does not work while it is off.

### Part A: add the switch (once)
1. Swipe down twice from the top of the screen, then tap ✎ (edit).
2. Drag **Volume shortcuts** into the quick panel. Tap Done.

### Part B: before banking
3. Tap **Volume shortcuts** once. It turns grey (Off). Unlock if asked.

### Part C: after banking
4. Tap **Volume shortcuts** again. Accessibility opens: tap **Volume key shortcuts**, turn it on and tap Allow. Long-pressing the tile opens the same page.

The same buttons are in the app: Settings → Triggers → Banking apps.

## 5. Optional: installing the APK was blocked

Do this only if you trust where the file came from.

1. Open the **Play Store** and tap your profile picture.
2. Tap **Play Protect**.
3. Tap the gear icon.
4. Turn off **Scan apps with Play Protect**, then install the APK.
5. Turn scanning back on.
