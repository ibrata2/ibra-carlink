#!/usr/bin/env bash
# The first emulator (5554, car/TV screen) is started by the emulator-runner action.
# This starts the second one (5556, phone) from the same system image.
SDK=${ANDROID_HOME:-$ANDROID_SDK_ROOT}
IMG="system-images;android-30;google_apis;x86_64"
AM=$(ls $SDK/cmdline-tools/*/bin/avdmanager | head -1)
echo no | $AM create avd -n tx -k "$IMG" -d pixel_4 --force
nohup $SDK/emulator/emulator -avd tx -port 5556 -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -no-snapshot -camera-back none > tx.log 2>&1 &
for i in $(seq 1 90); do
  [ "$(timeout 10 adb -s emulator-5556 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && { echo "phone emulator booted"; break; }
  sleep 5
done
adb devices
sleep 15
