#!/usr/bin/env bash
# End-to-end check of the background volume-key trigger on an emulator.
# Usage: scripts/e2e_background_trigger.sh <dir-with-debug-apk>
# Passes only if the volume-key sequence starts RecordingService as a foreground
# service while the app is in the background, (1) screen on and (2) screen off.
set -u

APK_DIR="${1:-apk}"
PKG="com.aistudio.silentguard.afechn"
SVC="com.example.service.RecordingService"
A11Y="$PKG/com.example.service.VolumeKeyAccessibilityService"
RECEIVER="$PKG/com.example.debug.DebugConfigReceiver"
OUT="e2e-out"
mkdir -p "$OUT"

log() { echo "[e2e] $*"; }

APK="$(ls "$APK_DIR"/*.apk | head -n1)"
log "Installing $APK"
adb install -r -g "$APK" || { log "install failed"; exit 1; }
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb logcat -c

log "Configuring trigger (debug receiver)"
adb shell am broadcast -n "$RECEIVER" -a com.example.debug.CONFIGURE
sleep 3

log "Enabling accessibility service"
adb shell settings put secure enabled_accessibility_services "$A11Y"
adb shell settings put secure accessibility_enabled 1
for _ in $(seq 1 20); do
  if adb logcat -d | grep -q "Volume key accessibility service connected"; then break; fi
  sleep 1
done
if ! adb logcat -d | grep -q "Volume key accessibility service connected"; then
  log "FAIL: accessibility service never connected"
  adb logcat -d > "$OUT/logcat-a11y.txt"
  exit 1
fi

is_recording() {
  adb shell dumpsys activity services "$PKG/$SVC" | grep -q "isForeground=true"
}

# Real hardware key events through the emulator console. `adb shell input keyevent` is
# injected after accessibility key filtering, so the service would never see it.
press() {
  adb emu event send "EV_KEY:$1:1" "EV_SYN:0:0" 2>&1 | tee -a "$OUT/emu-console.txt"
  sleep 0.08
  adb emu event send "EV_KEY:$1:0" "EV_SYN:0:0" 2>&1 | tee -a "$OUT/emu-console.txt"
  sleep 0.35
}

send_sequence() {
  # Default video sequence: Down - Up - Down.
  press KEY_VOLUMEDOWN
  press KEY_VOLUMEUP
  press KEY_VOLUMEDOWN
}

wait_recording() {
  for _ in $(seq 1 30); do
    if is_recording; then return 0; fi
    sleep 1
  done
  return 1
}

stop_recording() {
  adb shell am broadcast -n "$RECEIVER" -a com.example.debug.STOP_RECORDING
  for _ in $(seq 1 20); do
    if ! is_recording; then return 0; fi
    sleep 1
  done
}

run_case() {
  local name="$1"
  local how="${2:-keys}"
  adb shell log -t E2E "case-$name-$how"
  if [ "$how" = "simulate" ]; then
    adb shell am broadcast -n "$RECEIVER" -a com.example.debug.SIMULATE_SEQUENCE
  else
    send_sequence
  fi
  if wait_recording; then
    log "PASS: $name"
    sleep 4
    adb logcat -d > "$OUT/logcat-$name.txt"
    adb shell dumpsys activity services "$PKG/$SVC" > "$OUT/dumpsys-$name.txt"
    stop_recording
    sleep 3
    return 0
  fi
  log "FAIL: $name (RecordingService never became foreground)"
  adb logcat -d > "$OUT/logcat-$name.txt"
  adb shell dumpsys accessibility > "$OUT/dumpsys-accessibility-$name.txt"
  adb shell dumpsys activity services "$PKG" > "$OUT/dumpsys-services-$name.txt"
  adb shell pidof "$PKG" > "$OUT/pid-$name.txt" || true
  return 1
}

FAILED=0

adb shell dumpsys accessibility > "$OUT/dumpsys-accessibility-start.txt"

log "Case 0: app in background, simulated sequence (start path only)"
adb shell input keyevent KEYCODE_HOME
sleep 12
run_case background-simulated simulate || FAILED=1

log "Case 1: app in background, screen on, real key events"
adb shell input keyevent KEYCODE_HOME
sleep 5
run_case background-screen-on || FAILED=1

log "Case 2: screen off, keyguard"
adb shell input keyevent KEYCODE_HOME
adb shell input keyevent KEYCODE_SLEEP
sleep 8
run_case screen-off || FAILED=1
adb shell input keyevent KEYCODE_WAKEUP

adb logcat -d > "$OUT/logcat-final.txt"
if [ "$FAILED" -ne 0 ]; then
  log "Background trigger e2e FAILED"
  exit 1
fi
log "Background trigger e2e PASSED"
