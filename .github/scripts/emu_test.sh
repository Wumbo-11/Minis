#!/usr/bin/env bash
set -euo pipefail

TEST_URL="${1:-https://github.com/Wumbo-11/Minis/releases/download/v1.0.3/Minis-v1.0.3-arm64-release.apk}"
mkdir -p emu-report

dump_ui() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb pull /sdcard/ui.xml emu-report/ui_tmp.xml >/dev/null 2>&1 || true
}

find_center() {
  local mode="$1"
  local query="$2"
  python3 - "$mode" "$query" <<'PY'
import re, sys, xml.etree.ElementTree as ET
mode, query = sys.argv[1], sys.argv[2]
try:
    tree = ET.parse("emu-report/ui_tmp.xml")
except Exception:
    sys.exit(1)
for node in tree.iter("node"):
    val = node.attrib.get("content-desc" if mode == "desc" else "text", "")
    if query.lower() in val.lower():
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            if x2 > x1 and y2 > y1:
                print(f"{(x1+x2)//2} {(y1+y2)//2} {x2-x1} {y2-y1}")
                sys.exit(0)
sys.exit(1)
PY
}

tap_node() {
  local mode="$1"
  local query="$2"
  dump_ui
  local coords
  if coords=$(find_center "$mode" "$query"); then
    read -r cx cy w h <<<"$coords"
    echo "TAP [$mode=$query] -> ($cx, $cy) size=${w}x${h}"
    adb shell input tap "$cx" "$cy"
    return 0
  fi
  echo "NODE NOT FOUND: [$mode=$query]"
  return 1
}

wait_for_node() {
  local mode="$1"
  local query="$2"
  for i in $(seq 1 25); do
    dump_ui
    # Auto-dismiss cold-boot "System UI isn't responding" dialog on software-GPU emulator
    if coords=$(find_center text "Wait" 2>/dev/null); then
      read -r wx wy _ _ <<<"$coords"
      echo "Dismissing ANR dialog via Wait ($wx, $wy)"
      adb shell input tap "$wx" "$wy"
      sleep 1
      dump_ui
    fi
    if find_center "$mode" "$query" >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  return 1
}

echo "=== 1. Installing Minis Debug APK ==="
adb install -r app/build/outputs/apk/debug/app-debug.apk

echo "=== 2. Granting Permissions (Overlay + Notifications) ==="
adb shell appops set dev.wumbo.sdm SYSTEM_ALERT_WINDOW allow
adb shell pm grant dev.wumbo.sdm android.permission.POST_NOTIFICATIONS || true
adb shell cmd uimode night no || true
adb logcat -c

echo "=== 3. Launching via MainActivity (Launcher Entry) ==="
adb shell am start -n dev.wumbo.sdm/.ui.MainActivity
if ! wait_for_node text "Settings"; then
  echo "ERROR: Main floating overlay did not appear on launch!"
  adb exec-out screencap -p > emu-report/00-launch-failed.png
  exit 1
fi
sleep 1
adb exec-out screencap -p > emu-report/01-main-launch.png
cp emu-report/ui_tmp.xml emu-report/ui_01_main.xml

echo "=== 4. Testing Minimize -> Green Floating Pill (Floating Hijau) ==="
adb shell dumpsys window windows | grep -E "Window #|dev\.wumbo\.sdm|mFrame" > emu-report/windows_card.txt || true
tap_node desc "Minimize"
sleep 1.5
adb shell dumpsys window windows | grep -E "Window #|dev\.wumbo\.sdm|mFrame" > emu-report/windows_pill.txt || true
if ! wait_for_node desc "FloatingPill"; then
  echo "ERROR: FloatingPill (floating hijau) did not appear after minimize!"
  adb exec-out screencap -p > emu-report/02-pill-missing.png
  exit 1
fi
PILL_INFO=$(find_center desc "FloatingPill")
echo "FloatingPill verified on Android 13: $PILL_INFO"
adb exec-out screencap -p > emu-report/02-minimized-green-pill.png

echo "=== 5. Expanding Back From Green Floating Pill ==="
tap_node desc "FloatingPill"
if ! wait_for_node text "Settings"; then
  echo "ERROR: Tapping FloatingPill did not restore card!"
  adb exec-out screencap -p > emu-report/03-restore-failed.png
  exit 1
fi
sleep 0.8
adb exec-out screencap -p > emu-report/03-restored-from-pill.png

echo "=== 6. Testing Themes & OS Skins ==="
tap_node text "Settings"
sleep 0.8
tap_node text "Appearance"
sleep 0.8

tap_node text "Win 7 Aero"
sleep 0.8
adb exec-out screencap -p > emu-report/04-skin-win7-aero.png

# Swipe horizontal chip row left if Hacker CRT is scrolled off-screen
dump_ui
if ! find_center text "Hacker CRT" >/dev/null 2>&1; then
  if coords=$(find_center text "Win 7 Aero"); then
    read -r ax ay _ _ <<<"$coords"
    adb shell input swipe $((ax + 200)) "$ay" $((ax - 350)) "$ay" 250
    sleep 0.5
  fi
fi

tap_node text "Hacker CRT"
sleep 0.8
adb exec-out screencap -p > emu-report/05-skin-hacker-crt.png

dump_ui
if ! find_center text "Win XP" >/dev/null 2>&1; then
  if coords=$(find_center text "Hacker CRT"); then
    read -r ax ay _ _ <<<"$coords"
    adb shell input swipe $((ax - 150)) "$ay" $((ax + 250)) "$ay" 250
    sleep 0.5
  fi
fi

tap_node text "Win XP"
sleep 0.8
adb exec-out screencap -p > emu-report/06-skin-win-xp.png

dump_ui
if ! find_center text "Modern" >/dev/null 2>&1; then
  if coords=$(find_center text "Win XP"); then
    read -r ax ay _ _ <<<"$coords"
    adb shell input swipe $((ax - 250)) "$ay" $((ax + 350)) "$ay" 250
    sleep 0.5
  fi
fi

tap_node text "Modern"
sleep 0.5
echo "=== Testing Android 13 System Dark Mode auto-sync ==="
adb shell cmd uimode night yes || true
sleep 1.2
adb exec-out screencap -p > emu-report/07-system-dark-mode.png

echo "=== 7. Testing Browser Tab in Dark Mode ==="
tap_node text "Minis"
sleep 2.5
adb exec-out screencap -p > emu-report/08-browser-tab.png

echo "=== 8. Testing Real Download + Active Green Sonar Pill ==="
echo "TEST_URL=$TEST_URL"
adb shell am start -n dev.wumbo.sdm/.capture.CaptureActivity \
  -a android.intent.action.SEND -t text/plain \
  --es android.intent.extra.TEXT "$TEST_URL"
sleep 2
adb exec-out screencap -p > emu-report/09-downloading-card.png
tap_node desc "Minimize" || true
sleep 1.2
adb exec-out screencap -p > emu-report/10-downloading-green-pill.png
sleep 5
tap_node desc "FloatingPill" || true
sleep 1
adb exec-out screencap -p > emu-report/11-download-completed-or-progress.png

echo "=== Checking Downloaded Files ==="
adb shell "ls -lh /sdcard/Download/Minis/ /sdcard/Download/Minis/APK/ /sdcard/Download/Minis/Other/ 2>&1 || true" | tee emu-report/files.txt

echo "=== Capturing App Logcat & Strict Crash Check ==="
adb logcat -d -v time | grep -E "dev\.wumbo\.sdm|AndroidRuntime|FATAL|ForegroundServiceStartNotAllowedException|IncorrectContextUseViolation|IdmEngine|DownloadService" > emu-report/logcat.txt || true
tail -n 60 emu-report/logcat.txt || true

if grep -qE "FATAL EXCEPTION|ForegroundServiceStartNotAllowedException" emu-report/logcat.txt; then
  echo "CRASH OR FGS EXCEPTION DETECTED!"
  exit 1
fi

echo "=== Android 13 Emulator Full Verification PASSED ==="
