#!/usr/bin/env bash
set -u
PKG=com.meesho.scanner
OUT=ci/out; mkdir -p $OUT
exec > >(tee $OUT/run.log) 2>&1
shot(){ adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null || true; }
bc(){ adb shell am broadcast -a "com.meesho.scanner.$1" -n $PKG/.DebugReceiver "${@:2}" >/dev/null; }
collect(){
  bc DEBUG_LOG; sleep 1
  adb logcat -d -s MeeshoDiag > $OUT/diag.txt 2>&1
  adb logcat -d > $OUT/logcat.txt 2>&1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml $OUT/ui.xml >/dev/null 2>&1
  cp /tmp/history.log $OUT/ 2>/dev/null; shot final
}
fail(){ echo "FAIL: $*"; collect; echo "---- diag ----"; cat $OUT/diag.txt; exit 1; }
step(){ echo "== $*"; }

python3 ci/server.py >/dev/null 2>&1 &
SRV=$!
trap 'kill $SRV 2>/dev/null' EXIT
sleep 1

dismiss(){ for i in 1 2 3 4; do
  adb shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1; adb pull /sdcard/d.xml /tmp/d.xml >/dev/null 2>&1
  python3 ci/dismiss.py /tmp/d.xml && sleep 2 || break; done; }

front(){
  adb shell dumpsys window | grep mCurrentFocus | grep -q "com.android.chrome" && return 0
  echo "  (chrome not in front, bringing it back)"
  adb shell monkey -p com.android.chrome -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 3; dismiss
}

step "prepare device"
adb shell settings put global hide_error_dialogs 1
sleep 20
adb root >/dev/null 2>&1; adb wait-for-device; sleep 2
adb shell "echo '_ --disable-fre --no-first-run --no-default-browser-check' > /data/local/tmp/chrome-command-line"
adb shell chmod 755 /data/local/tmp/chrome-command-line
adb shell am force-stop com.android.chrome

step "install + permissions"
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || fail "install"
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.ScanAccessibilityService
adb shell settings put secure accessibility_enabled 1
for i in $(seq 1 20); do
  adb shell dumpsys accessibility | grep -q "ScanAccessibilityService" && break; sleep 1
done
adb shell dumpsys accessibility | grep -q "ScanAccessibilityService" || fail "accessibility service not enabled"

step "start overlay"
adb shell am start-foreground-service -n $PKG/.OverlayService >/dev/null
sleep 3
adb shell dumpsys activity services $PKG | grep -q OverlayService || fail "overlay service not running"

step "open mock page in Chrome"
adb shell am start -a android.intent.action.VIEW -d http://10.0.2.2:8000/index.html com.android.chrome >/dev/null
python3 ci/check.py loaded || fail "page not loaded"
sleep 5; dismiss; sleep 2; shot 1_page_loaded
adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" | head -3

step "fill field 1,2,3"
front; bc DEBUG_FILL --ei idx 0 --es value AAA111; python3 ci/check.py expect AAA111 "" "" || fail "field 1 not filled"
shot 2_field1
front; bc DEBUG_FILL --ei idx 1 --es value BBB222; python3 ci/check.py expect AAA111 BBB222 "" || fail "field 2 not filled"
front; bc DEBUG_FILL --ei idx 2 --es value CCC333; python3 ci/check.py expect AAA111 BBB222 CCC333 || fail "field 3 not filled"
shot 3_all_filled

step "clear last, rescan, reset"
front; bc DEBUG_CLEAR;  python3 ci/check.py expect AAA111 BBB222 "" || fail "clear last"
front; bc DEBUG_FILL --ei idx 2 --es value CCC999; python3 ci/check.py expect AAA111 BBB222 CCC999 || fail "rescan"
front; bc DEBUG_RESET;  python3 ci/check.py expect "" "" "" || fail "reset"
shot 4_after_reset

step "camera screen launches (non-fatal)"
adb shell am start -n $PKG/.ScanActivity >/dev/null; sleep 5; shot 5_scan_screen
adb shell dumpsys activity activities | grep -q "ScanActivity" && echo "scan screen up" || echo "WARN: scan screen not detected"
adb shell input keyevent KEYCODE_BACK

collect
echo "ALL TESTS PASSED"
exit 0
