#!/bin/bash
# Санҷиш дар эмулятори Android TV: қулф, рамз, кушодан, огоҳӣ, қулфи худкор бе интернет, қулфи пулт
set -x; OUT=$1; A11Y=$2; mkdir -p "$OUT"; P=tj.atlas.tv
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
echo pin > /tmp/mode; pkill -f stub.mjs; node test/stub.mjs > "$OUT/stub.log" 2>&1 &
sleep 1; adb wait-for-device; adb logcat -c; adb install -r -t atlas-tv-debug.apk
if [ "$A11Y" = 1 ]; then adb shell settings put secure enabled_accessibility_services $P/$P.KeyService; adb shell settings put secure accessibility_enabled 1; else adb shell appops set $P SYSTEM_ALERT_WINDOW allow; fi
adb shell am start -W -n $P/.MainActivity --es api http://10.0.2.2:8099 --es pin 1234; sleep 12; shot 1-pin
echo lock > /tmp/mode; sleep 7; shot 2-lock
adb shell input keyevent KEYCODE_HOME; sleep 3; shot 3-home   # Home қулфро намекушояд
adb shell dumpsys window | grep -E "mCurrentFocus|AtlasTV" | head -8 > "$OUT/focus.txt"
adb shell input keyevent KEYCODE_BACK; adb shell input keyevent KEYCODE_BACK; adb shell input keyevent KEYCODE_BACK; sleep 1; shot 4-staff
for k in 1 1 1 1; do adb shell input keyevent KEYCODE_$k; done; for i in 1 2; do adb shell input keyevent KEYCODE_DPAD_DOWN; done; adb shell input keyevent KEYCODE_DPAD_RIGHT; adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 1; shot 5-wrong
for k in 1 2 3 4; do adb shell input keyevent KEYCODE_$k; done; sleep 1; adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 1; shot 6-menu
adb shell input keyevent KEYCODE_BACK
echo open > /tmp/mode; sleep 7; shot 7-open; adb shell dumpsys audio | grep -A3 "STREAM_MUSIC:" | head -4 > "$OUT/audio.txt"
echo end:70 > /tmp/mode; sleep 16; shot 8-warn
echo err > /tmp/mode; sleep 62; shot 9-over; adb shell dumpsys audio | grep -A3 "STREAM_MUSIC:" | head -4 >> "$OUT/audio.txt"
echo lock > /tmp/mode; adb reboot; adb wait-for-device; for i in $(seq 60); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 30; shot 10-boot
adb shell pidof $P > "$OUT/pid.txt"; adb logcat -d -s AtlasTV:* AndroidRuntime:E > "$OUT/logcat.txt"
echo lock > /tmp/mode; adb shell am start -n $P/.MainActivity; sleep 2
exit 0
