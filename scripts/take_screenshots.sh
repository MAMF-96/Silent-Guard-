#!/usr/bin/env bash
# Runs the ScreenshotTour instrumentation test and pulls the PNGs to screenshots-out/.
# Usage: take_screenshots.sh <dir with app-debug.apk and app-debug-androidTest.apk>
set -u
APK_DIR="${1:-apk}"
PKG="com.aistudio.silentguard.afechn"
OUT="screenshots-out"
mkdir -p "$OUT/dark" "$OUT/light"

adb wait-for-device
adb install -r -g "$APK_DIR/app-debug.apk"
adb install -r "$APK_DIR/app-debug-androidTest.apk"
RUNNER=$(adb shell pm list instrumentation | tr -d '\r' | grep "target=$PKG" | head -1 | sed 's/^instrumentation:\([^ ]*\).*/\1/')
echo "Runner: $RUNNER"
adb shell wm size 1080x2400
adb shell wm density 420
adb shell settings put global window_animation_scale 0
adb shell settings put system screen_off_timeout 600000
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard || true

STATUS=0
for mode in dark light; do
  if [ "$mode" = dark ]; then adb shell cmd uimode night yes; else adb shell cmd uimode night no; fi
  adb shell pm clear "$PKG" >/dev/null
  for p in CAMERA RECORD_AUDIO POST_NOTIFICATIONS; do adb shell pm grant "$PKG" "android.permission.$p" || true; done
  sleep 3
  adb shell am instrument -w -e class com.example.ScreenshotTour "$RUNNER" | tee "$OUT/instrument-$mode.txt"
  grep -q "^OK " "$OUT/instrument-$mode.txt" || STATUS=1
  adb pull "/sdcard/Android/data/$PKG/files/screenshots/." "$OUT/$mode/" || STATUS=1
done
adb logcat -d > "$OUT/logcat.txt"
ls -R "$OUT"
exit $STATUS
