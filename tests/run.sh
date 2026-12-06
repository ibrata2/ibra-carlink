#!/usr/bin/env bash
pip install pillow >/dev/null 2>&1 || true
bash tests/emulators.sh
bash tests/e2e.sh 2>&1 | tee e2e.log
mkdir -p test-report
cp e2e.log test-report/log.txt
cp tx.log test-report/emulator-phone.log 2>/dev/null || true
adb -s emulator-5554 logcat -d -s AndroidRuntime:E MediaCodec:E CCodec:E IBRA-CARLINK:V > test-report/logcat-screen.txt 2>/dev/null || true
adb -s emulator-5556 logcat -d -s AndroidRuntime:E MediaCodec:E CCodec:E IBRA-CARLINK:V > test-report/logcat-phone.txt 2>/dev/null || true
exit 0
