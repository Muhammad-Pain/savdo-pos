#!/bin/bash
# Санҷиш дар эмулятор: APK-ҳои имзошуда + сайти корӣ (пайванди имзо, экрани пурра, QR → барнома)
set -x; OUT=$1; mkdir -p "$OUT"; U=https://atlas-kassa.vercel.app
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
adb wait-for-device; adb logcat -c
adb shell pm list packages | grep -E "chrome|webview" > "$OUT/browser.txt"; adb shell dumpsys package com.android.chrome | grep versionName >> "$OUT/browser.txt"
adb shell "echo 'chrome --disable-fre --no-default-browser-check --no-first-run' > /data/local/tmp/chrome-command-line"; adb shell am set-debug-app --persistent com.android.chrome
for k in bozor admin; do adb install -r signed/atlas-$k.apk; adb shell pm verify-app-links --re-verify tj.atlas.$k; done
sleep 25; for k in bozor admin; do adb shell pm get-app-links tj.atlas.$k; done > "$OUT/links.txt"
for k in bozor admin; do adb shell monkey -p tj.atlas.$k -c android.intent.category.LAUNCHER 1; sleep 3; shot $k-splash; sleep 22; shot $k-1; adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" >> "$OUT/links.txt"; adb shell input keyevent KEYCODE_HOME; sleep 2; done
# QR-и экрани дуюм: пайванди дӯкон дар барнома кушода мешавад
adb shell "am start -W -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d '$U/market.html#/shop/11?src=cd'" > "$OUT/view.txt"; sleep 20; shot bozor-shop; adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" >> "$OUT/links.txt"
adb shell input keyevent KEYCODE_HOME; adb shell input swipe 540 1900 540 500; sleep 3; shot drawer
adb logcat -d | grep -iE "AndroidRuntime|DigitalAsset|OriginVerif|tj.atlas" | tail -60 > "$OUT/logcat.txt"
exit 0
