#!/bin/bash
set -x; OUT=$1; mkdir -p "$OUT"
adb wait-for-device; adb shell dumpsys package com.google.android.webview | grep versionName | head -1 > "$OUT/log.txt"
for i in 1 2 3; do convert -size 900x700 "plasma:red-blue" -gravity center -pointsize 120 -annotate 0 "PHOTO $i" /tmp/p$i.jpg; adb push /tmp/p$i.jpg /sdcard/Pictures/photo$i.jpg; adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/photo$i.jpg; done
adb shell content call --uri content://media --method scan_volume --arg external_primary; adb shell content query --uri content://media/external/images/media --projection _id:_data:date_modified; adb shell settings put global hide_error_dialogs 1; node test/serve.mjs site.br & sleep 2; adb reverse tcp:8080 tcp:8080; adb install -r kassa-debug.apk; adb logcat -c; adb shell am start -W -n tj.atlas.kassa/.MainActivity; sleep 20
PID=$(adb shell pidof tj.atlas.kassa | tr -d '\r'); adb forward tcp:9333 localabstract:webview_devtools_remote_$PID
node test/photo.mjs "$OUT" >> "$OUT/log.txt" 2>&1
adb logcat -d | grep -iE "AtlasPhoto|chromium|cr_|FATAL|picker" | tail -60 >> "$OUT/log.txt"; cat "$OUT/log.txt"
kill %1; exit 0
