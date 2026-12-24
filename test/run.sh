#!/bin/bash
# Санҷиш дар эмулятор: APK-ҳои имзошуда + сайти корӣ (пайванди имзо, экрани пурра, QR → барнома, кушодани такрорӣ)
set -x; OUT=$1; mkdir -p "$OUT"; U=https://atlas-kassa.vercel.app
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
top() { echo "$1: $(adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -1)" >> "$OUT/links.txt"; }
start() { adb shell monkey -p tj.atlas.$1 -c android.intent.category.LAUNCHER 1; }
home() { adb shell input keyevent KEYCODE_HOME; sleep 2; }
adb wait-for-device; adb logcat -c; adb shell dumpsys package com.android.chrome | grep versionName | head -1 > "$OUT/links.txt"
adb shell "echo 'chrome --disable-fre --no-default-browser-check --no-first-run' > /data/local/tmp/chrome-command-line"; adb shell am set-debug-app --persistent com.android.chrome
for k in bozor admin; do adb install -r signed/atlas-$k.apk; adb shell pm verify-app-links --re-verify tj.atlas.$k; done; sleep 20
for k in bozor admin; do adb shell pm get-app-links tj.atlas.$k | grep vercel; done >> "$OUT/links.txt"
start admin; sleep 2; shot admin-splash; sleep 23; shot admin-1; top admin-1; home
start bozor; sleep 20; shot bozor-1; top bozor-1; adb shell input keyevent KEYCODE_BACK; sleep 2; top bozor-back; home
start admin; sleep 12; shot admin-2; top admin-2; home
adb shell am force-stop com.android.chrome; start admin; sleep 20; shot admin-3; top admin-3; home
adb shell "am start -W -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d '$U/market.html#/shop/11?src=cd'"; sleep 18; shot bozor-shop; top bozor-shop; home
sleep 25; start bozor; sleep 12; shot bozor-2; top bozor-2
adb logcat -d -s AndroidRuntime:E > "$OUT/logcat.txt"
exit 0
