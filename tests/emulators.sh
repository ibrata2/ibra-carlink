#!/usr/bin/env bash
# Starts two Android 11 emulators: 5554 (car/TV screen) and 5556 (phone).
set -e
SDK=${ANDROID_HOME:-$ANDROID_SDK_ROOT}
SM=$SDK/cmdline-tools/latest/bin/sdkmanager
AM=$SDK/cmdline-tools/latest/bin/avdmanager
IMG="system-images;android-30;google_apis;x86_64"
yes | $SM --licenses >/dev/null 2>&1 || true
$SM --install "emulator" "platform-tools" "$IMG" >/dev/null
for n in rx tx; do echo no | $AM create avd -n $n -k "$IMG" -d pixel_4 --force >/dev/null; done
EMU=$SDK/emulator/emulator
nohup $EMU -avd rx -port 5554 -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -no-snapshot -camera-back none -memory 2048 > rx.log 2>&1 &
nohup $EMU -avd tx -port 5556 -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -no-snapshot -camera-back none -memory 2048 > tx.log 2>&1 &
for s in emulator-5554 emulator-5556; do
  adb -s $s wait-for-device
  for i in $(seq 1 120); do
    [ "$(adb -s $s shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
    sleep 5
  done
  echo "$s booted"
done
sleep 20
