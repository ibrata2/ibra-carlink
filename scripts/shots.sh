#!/usr/bin/env bash
# Takes real screenshots of each edition on the CI emulator.
set -x
OUT=screenshots
mkdir -p $OUT
adb shell settings put system accelerometer_rotation 0
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb install -r -g IBRA-CARLINK-CAR.apk
adb install -r -g IBRA-CARLINK-TV.apk
adb install -r -g IBRA-CARLINK-PHONE.apk

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  pos=$(python3 scripts/tap.py /tmp/ui.xml "$1")
  [ -n "$pos" ] && adb shell input tap $pos
}
run() { # package size density name
  adb shell wm size $2
  adb shell wm density $3
  adb shell settings put system user_rotation 0
  sleep 3
  adb shell am force-stop $1
  adb shell am start -W -n $1/com.ibraprogram.carlink.MainActivity
  sleep 7
  shot "$4-1-main"
  adb shell input swipe 500 900 500 200 300 || true
  tap_text "حول"; sleep 3
  shot "$4-2-about"
  adb shell input keyevent 4
  adb shell am force-stop $1
}
run com.ibraprogram.carlink        1024x600  160 car
run com.ibraprogram.carlink.tv     1920x1080 320 tv
run com.ibraprogram.carlink.phone  1080x2400 420 phone
adb shell wm size reset
ls -la $OUT
