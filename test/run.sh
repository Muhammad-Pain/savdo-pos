#!/bin/bash
set -x; OUT=$1; mkdir -p "$OUT"
adb wait-for-device; (adb shell dumpsys webviewupdate | grep -i "current webview"; adb shell getprop ro.build.version.release) > "$OUT/log.txt"
for i in 1 2 3; do convert -size 900x700 "plasma:red-blue" -gravity center -pointsize 120 -annotate 0 "PHOTO $i" /tmp/p$i.jpg; adb push /tmp/p$i.jpg /sdcard/Pictures/photo$i.jpg; done
adb shell content call --uri content://media --method scan_volume --arg external_primary; sleep 5
adb shell settings put global hide_error_dialogs 1; node test/serve.mjs site.br & sleep 2; adb install -r kassa-debug.apk; adb logcat -c
for M in A B C; do
  adb reverse tcp:8080 tcp:8080; adb shell am force-stop tj.atlas.kassa; adb shell am start -W -n tj.atlas.kassa/.MainActivity --es m $M; sleep 8; echo "##### $M" >> "$OUT/log.txt"
  for i in $(seq 1 15); do PID=$(adb shell pidof tj.atlas.kassa | tr -d '\r'); adb forward --remove-all; adb forward tcp:9333 localabstract:webview_devtools_remote_$PID; curl -s -m 5 http://127.0.0.1:9333/json | grep -q '"page"' && break; sleep 3; done
  timeout 200 node test/photo.mjs "$OUT" $M >> "$OUT/log.txt" 2>&1
done
adb logcat -d | grep -iE "AtlasPhoto|chromium: |cr_|FATAL|tj.atlas.kassa" | grep -viE "AppsFilter|PickerSync" | cut -c1-400 | tail -150 >> "$OUT/log.txt"
kill %1; exit 0
