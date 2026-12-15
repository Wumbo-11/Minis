#!/usr/bin/env bash
set -euo pipefail

TEST_URL="${1:-https://ash-speed.hetzner.com/100MB.bin}"
mkdir -p emu-report

echo "=== Installing Minis Debug APK ==="
adb install -r app/build/outputs/apk/debug/app-debug.apk

echo "=== Granting Overlay & Notification Permissions ==="
adb shell appops set dev.wumbo.sdm SYSTEM_ALERT_WINDOW allow
adb shell pm grant dev.wumbo.sdm android.permission.POST_NOTIFICATIONS || true

echo "=== Launching Minis Floating Overlay & Starting Test Download ==="
echo "TEST_URL=$TEST_URL"
adb logcat -c
adb shell am start -n dev.wumbo.sdm/.capture.CaptureActivity \
  -a android.intent.action.SEND -t text/plain \
  --es android.intent.extra.TEXT "$TEST_URL"

sleep 2
adb exec-out screencap -p > emu-report/01-downloading-2s.png
sleep 4
adb exec-out screencap -p > emu-report/02-downloading-6s.png
sleep 8
adb exec-out screencap -p > emu-report/03-after-14s.png

echo "=== Checking Downloaded Files ==="
adb shell "ls -lh /sdcard/Download/Minis/ /sdcard/Download/Minis/Other/ 2>&1 || true" | tee emu-report/files.txt

echo "=== Capturing App Logcat & Crash Check ==="
adb logcat -d -v time | grep -E "dev\.wumbo\.sdm|AndroidRuntime|FATAL|IdmEngine|DownloadService" > emu-report/logcat.txt || true
tail -n 60 emu-report/logcat.txt || true

if grep -q "FATAL EXCEPTION" emu-report/logcat.txt; then
  echo "CRASH DETECTED!"
  exit 1
fi

echo "=== Android 13 Emulator Test PASSED ==="
