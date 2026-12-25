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

adb root >/dev/null 2>&1 || true
sleep 3
adb wait-for-device
KEYDEV="$(adb shell getevent -pl 2>/dev/null | tr -d '\r' | awk '/add device/{d=$4} /KEY_VOLUMEDOWN/{print d; exit}')"
log "Volume key input device: ${KEYDEV:-none}"
adb shell getevent -pl > "$OUT/getevent.txt" 2>&1 || true
if [ -z "$KEYDEV" ]; then log "FAIL: no input device with volume keys"; exit 1; fi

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

# Real hardware key events written to the kernel input device that owns the volume keys
# (needs `adb root`). `adb shell input keyevent` is injected after accessibility key
# filtering, so the service would never see it.
press() {
  local code="$1"
  # Down and up in one shell call: two separate adb calls can be ~1 s apart on a slow
  # CI emulator, which the service rightly reads as a long press.
  adb shell "sendevent $KEYDEV 1 $code 1; sendevent $KEYDEV 0 0 0; sleep 0.08; sendevent $KEYDEV 1 $code 0; sendevent $KEYDEV 0 0 0"
  sleep 0.35
}

send_sequence() {
  # Default video sequence: Down - Up - Down.
  press 114   # KEY_VOLUMEDOWN
  press 115   # KEY_VOLUMEUP
  press 114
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
    if [ "$how" = "simulate" ]; then
      stop_recording
      sleep 3
      return 0
    fi
    # The same sequence again must stop the recording.
    adb shell log -t E2E "case-$name-stop"
    send_sequence
    for _ in $(seq 1 20); do
      if ! is_recording; then
        log "PASS: $name (stopped by repeating the sequence)"
        sleep 3
        return 0
      fi
      sleep 1
    done
    log "FAIL: $name (repeating the sequence did not stop the recording)"
    adb logcat -d > "$OUT/logcat-$name-stop.txt"
    stop_recording
    sleep 3
    return 1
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

log "Case 3: launcher icon switch (Calculator, Samsung style)"
launcher_entries() {
  adb shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PKG"
}
adb shell am broadcast -n "$RECEIVER" -a com.example.debug.SWITCH_ICON
sleep 4
launcher_entries > "$OUT/launcher-after-switch.txt"
if grep -q "AliasSamsungCalculator" "$OUT/launcher-after-switch.txt" && \
   [ "$(grep -c "$PKG/" "$OUT/launcher-after-switch.txt")" -eq 1 ]; then
  log "PASS: icon-switch (exactly one launcher entry: Samsung calculator)"
else
  log "FAIL: icon-switch"; cat "$OUT/launcher-after-switch.txt"; FAILED=1
fi
adb logcat -c
adb shell am broadcast -n "$RECEIVER" -a com.example.debug.PUBLISH_ICON
sleep 4
adb logcat -d > "$OUT/logcat-icon-publish.txt"
if grep -q "PACKAGE_CHANGED\|Publishing pending launcher icon change" "$OUT/logcat-icon-publish.txt"; then
  log "PASS: icon-publish"
else
  log "FAIL: icon-publish"; FAILED=1
fi
launcher_entries > "$OUT/launcher-after-publish.txt"
grep -q "AliasSamsungCalculator" "$OUT/launcher-after-publish.txt" || { log "FAIL: icon lost after publish"; FAILED=1; }

adb logcat -d > "$OUT/logcat-final.txt"
if [ "$FAILED" -ne 0 ]; then
  log "Background trigger e2e FAILED"
  exit 1
fi
log "Background trigger e2e PASSED"
