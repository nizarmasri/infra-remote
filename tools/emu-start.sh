#!/bin/sh
# Idempotent: makes sure the shared headless emulator (AVD Pixel_8_API_34, serial emulator-5554)
# is booted. Headless and silent: no window, no audio. Safe to call any time.
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
ADB="$SDK/platform-tools/adb"
[ -x "$ADB" ] || ADB=adb
booted() { [ "$("$ADB" -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; }
if booted; then exit 0; fi
# Only one starter at a time.
exec /usr/bin/lockf -k -t 600 "$(dirname "$0")/../.emu-start.lock" sh -c '
  SDK="'"$SDK"'"; ADB="'"$ADB"'"
  booted() { [ "$("$ADB" -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d "\r")" = "1" ]; }
  if booted; then exit 0; fi
  if ! pgrep -f "qemu-system-aarch64.*Pixel_8_API_34" >/dev/null 2>&1; then
    nohup "$SDK/emulator/emulator" -avd Pixel_8_API_34 -no-window -no-audio -no-boot-anim \
      -no-snapshot-save -netdelay none -netspeed full >/tmp/infra-emulator.log 2>&1 &
  fi
  i=0
  while [ $i -lt 90 ]; do
    if booted; then
      "$ADB" -s emulator-5554 shell settings put system screen_off_timeout 2147483647 >/dev/null 2>&1
      "$ADB" -s emulator-5554 shell settings put global window_animation_scale 1 >/dev/null 2>&1
      exit 0
    fi
    sleep 4; i=$((i+1))
  done
  exit 1
'
