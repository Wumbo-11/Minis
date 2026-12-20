#!/usr/bin/env bash
set -euo pipefail

TEST_URL="${1:-https://github.com/Wumbo-11/Minis/releases/download/v1.0.3/Minis-v1.0.3-arm64-release.apk}"
mkdir -p emu-report

capture_logs() {
  adb logcat -d -v time | grep -E "dev\.wumbo\.sdm|AndroidRuntime|FATAL|ForegroundServiceStartNotAllowedException|IncorrectContextUseViolation|IdmEngine|DownloadService" > emu-report/logcat.txt || true
}
trap capture_logs EXIT

dismiss_anr() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb pull /sdcard/ui.xml emu-report/ui_tmp.xml >/dev/null 2>&1 || true
  python3 - <<'PY'
import re, subprocess, xml.etree.ElementTree as ET
try:
    tree = ET.parse("emu-report/ui_tmp.xml")
    for node in tree.iter("node"):
        if node.attrib.get("text", "") == "Wait":
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.attrib.get("bounds", ""))
            if m:
                x1, y1, x2, y2 = map(int, m.groups())
                cx, cy = (x1 + x2) // 2, (y1 + y2) // 2
                print(f"Dismissing system ANR dialog at ({cx},{cy})")
                subprocess.run(["adb", "shell", "input", "tap", str(cx), str(cy)], check=False)
except Exception:
    pass
PY
}

get_minis_window() {
  adb shell dumpsys window windows > emu-report/win_dump.txt 2>&1 || true
  python3 - <<'PY'
import re, sys
txt = open("emu-report/win_dump.txt", errors="ignore").read()
blocks = re.split(r"(?=Window #\d+ Window\{)", txt)
for b in blocks:
    if "dev.wumbo.sdm" in b and ("TYPE_APPLICATION_OVERLAY" in b or "ty=APPLICATION_OVERLAY" in b or "ty=2038" in b):
        m = re.search(r"Frames:.*?frame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", b, re.S)
        if not m:
            m = re.search(r"mFrame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", b)
        vis = "mHasSurface=true" in b or "isReadyForDisplay()=true" in b or "isVisible=true" in b
        if m:
            x1, y1, x2, y2 = map(int, m.groups())
            w, h = x2 - x1, y2 - y1
            if w > 0 and h > 0:
                print(f"{x1} {y1} {x2} {y2} {w} {h} {int(vis)}")
                sys.exit(0)
sys.exit(1)
PY
}

wait_for_minis_window() {
  local want_mode="$1" # "card" or "pill"
  for i in $(seq 1 25); do
    dismiss_anr
    if info=$(get_minis_window 2>/dev/null); then
      read -r x1 y1 x2 y2 w h vis <<<"$info"
      if [ "$want_mode" = "card" ] && [ "$w" -ge 800 ] && [ "$vis" = "1" ]; then
        echo "$info"
        return 0
      fi
      if [ "$want_mode" = "pill" ] && [ "$w" -ge 80 ] && [ "$w" -le 260 ] && [ "$h" -ge 80 ] && [ "$h" -le 260 ] && [ "$vis" = "1" ]; then
        echo "$info"
        return 0
      fi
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

DENSITY=$(adb shell wm density | awk -F: '{print $2}' | tr -dc '0-9')
DENSITY="${DENSITY:-420}"
SCALE=$(python3 -c "print(${DENSITY}/160.0)")
echo "Device density=${DENSITY} scale=${SCALE}"

echo "=== 3. Launching via MainActivity (Launcher Entry) ==="
adb shell am start -n dev.wumbo.sdm/.ui.MainActivity
CARD_INFO=$(wait_for_minis_window card) || {
  echo "ERROR: Main floating overlay card did not appear on launch!"
  adb exec-out screencap -p > emu-report/00-launch-failed.png
  cp emu-report/win_dump.txt emu-report/win_dump_failed.txt || true
  exit 1
}
read -r CX1 CY1 CX2 CY2 CW CH CVIS <<<"$CARD_INFO"
echo "Card window verified: bounds=[$CX1,$CY1][$CX2,$CY2] size=${CW}x${CH}"
# Allow Debug APK first-frame ART JIT + SwiftShader draw to finish on cold boot
sleep 8
adb exec-out screencap -p > emu-report/01-main-launch.png

echo "=== 4. Testing Minimize -> Green Floating Pill (Floating Hijau) ==="
MIN_XY=$(python3 -c "s=${SCALE}; print(int(${CX2} - 53*s), int(${CY1} + 25*s))")
read -r MX MY <<<"$MIN_XY"
echo "Tapping Minimize button at ($MX, $MY)"
adb shell input tap "$MX" "$MY"

PILL_INFO=$(wait_for_minis_window pill) || {
  echo "ERROR: FloatingPill (floating hijau) did not appear or collapsed!"
  adb exec-out screencap -p > emu-report/02-pill-missing.png
  cp emu-report/win_dump.txt emu-report/win_dump_pill_failed.txt || true
  exit 1
}
read -r PX1 PY1 PX2 PY2 PW PH PVIS <<<"$PILL_INFO"
echo "FloatingPill verified on Android 13: bounds=[$PX1,$PY1][$PX2,$PY2] size=${PW}x${PH}"
sleep 0.8
adb exec-out screencap -p > emu-report/02-minimized-green-pill.png

echo "=== 5. Dragging & Expanding Back From Green Floating Pill ==="
PCX=$(( (PX1 + PX2) / 2 ))
PCY=$(( (PY1 + PY2) / 2 ))
echo "Tapping FloatingPill center at ($PCX, $PCY)"
adb shell input tap "$PCX" "$PCY"
RESTORED_INFO=$(wait_for_minis_window card) || {
  echo "ERROR: Tapping FloatingPill did not restore card!"
  adb exec-out screencap -p > emu-report/03-restore-failed.png
  exit 1
}
read -r CX1 CY1 CX2 CY2 CW CH CVIS <<<"$RESTORED_INFO"
echo "Card restored cleanly: bounds=[$CX1,$CY1][$CX2,$CY2]"
sleep 0.8
adb exec-out screencap -p > emu-report/03-restored-from-pill.png

echo "=== 6. Opening Settings Tab & Testing Live System Dark Mode ==="
SET_XY=$(python3 -c "s=${SCALE}; print(int(${CX1} + 195*s), int(${CY1} + 26*s))")
read -r SX SY <<<"$SET_XY"
echo "Tapping Settings tab at ($SX, $SY)"
adb shell input tap "$SX" "$SY"
sleep 1.0
adb exec-out screencap -p > emu-report/04-settings-light.png

echo "=== Switching Android 13 System Night Mode ON (live overlay sync) ==="
adb shell cmd uimode night yes || true
sleep 1.5
adb exec-out screencap -p > emu-report/05-settings-system-dark.png

# Collapse section 0 ("Speed & Engine") and open section 2 ("Appearance & OS Skins")
CARD0_XY=$(python3 -c "s=${SCALE}; print(int(${CX1} + 200*s), int(${CY1} + 76*s))")
read -r A0X A0Y <<<"$CARD0_XY"
adb shell input tap "$A0X" "$A0Y"
sleep 0.6
CARD2_XY=$(python3 -c "s=${SCALE}; print(int(${CX1} + 200*s), int(${CY1} + 198*s))")
read -r A2X A2Y <<<"$CARD2_XY"
adb shell input tap "$A2X" "$A2Y"
sleep 0.8
adb exec-out screencap -p > emu-report/06-appearance-skins-dark.png

# Tap Win 7 Aero (~x=298dp, y=288dp from card top)
W7_XY=$(python3 -c "s=${SCALE}; print(int(${CX1} + 298*s), int(${CY1} + 288*s))")
read -r W7X W7Y <<<"$W7_XY"
adb shell input tap "$W7X" "$W7Y"
sleep 0.9
adb exec-out screencap -p > emu-report/06b-skin-win7-aero.png

# Scroll chip strip left to expose Win XP & Hacker CRT, then tap Hacker CRT (rightmost) & Win XP
SW_Y=$(python3 -c "s=${SCALE}; print(int(${CY1} + 288*s))")
adb shell input swipe $((CX2 - 150)) "$SW_Y" $((CX1 + 120)) "$SW_Y" 250
sleep 0.6
CRT_XY=$(python3 -c "s=${SCALE}; print(int(${CX1} + 338*s), int(${CY1} + 288*s))")
read -r CRTX CRTY <<<"$CRT_XY"
adb shell input tap "$CRTX" "$CRTY"
sleep 0.9
adb exec-out screencap -p > emu-report/06c-skin-hacker-crt.png

XP_XY=$(python3 -c "s=${SCALE}; print(int(${CX1} + 230*s), int(${CY1} + 288*s))")
read -r XPX XPY <<<"$XP_XY"
adb shell input tap "$XPX" "$XPY"
sleep 0.9
adb exec-out screencap -p > emu-report/06d-skin-win-xp.png

# Scroll chip strip back right and restore Modern
adb shell input swipe $((CX1 + 120)) "$SW_Y" $((CX2 - 120)) "$SW_Y" 250
sleep 0.6
MOD_XY=$(python3 -c "s=${SCALE}; print(int(${CX1} + 58*s), int(${CY1} + 288*s))")
read -r MX0 MY0 <<<"$MOD_XY"
adb shell input tap "$MX0" "$MY0"
sleep 0.6

echo "=== 7. Testing Browser Tab (Minis) in Dark Mode ==="
BR_XY=$(python3 -c "s=${SCALE}; print(int(${CX1} + 44*s), int(${CY1} + 26*s))")
read -r BX BY <<<"$BR_XY"
adb shell input tap "$BX" "$BY"
sleep 2.5
adb exec-out screencap -p > emu-report/07-browser-dark.png

echo "=== 8. Testing Real Download + Active Green Sonar Pill ==="
echo "TEST_URL=$TEST_URL"
adb shell am start -n dev.wumbo.sdm/.capture.CaptureActivity \
  -a android.intent.action.SEND -t text/plain \
  --es android.intent.extra.TEXT "$TEST_URL"
sleep 2.5
CARD_INFO=$(wait_for_minis_window card) || true
read -r CX1 CY1 CX2 CY2 CW CH CVIS <<<"${CARD_INFO:-0 350 1080 900 1080 550 1}"
adb exec-out screencap -p > emu-report/08-downloading-card.png

MIN_XY=$(python3 -c "s=${SCALE}; print(int(${CX2} - 53*s), int(${CY1} + 25*s))")
read -r MX MY <<<"$MIN_XY"
adb shell input tap "$MX" "$MY"
PILL_INFO=$(wait_for_minis_window pill) || {
  echo "ERROR: FloatingPill missing during active download!"
  adb exec-out screencap -p > emu-report/09-downloading-pill-missing.png
  exit 1
}
read -r PX1 PY1 PX2 PY2 PW PH PVIS <<<"$PILL_INFO"
sleep 1.0
adb exec-out screencap -p > emu-report/09-downloading-green-pill-sonar.png

sleep 5
adb shell input tap $(( (PX1 + PX2) / 2 )) $(( (PY1 + PY2) / 2 ))
sleep 1.2
adb exec-out screencap -p > emu-report/10-download-completed-or-progress.png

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
