#!/bin/bash
# Röktest: installera, lägg in testdata, öppna skärmar, läs in en bild via "dela", slumpklicka. Fångar krascher.
set -x
P=se.dadcoo.glosor
OUT=smoke-out; mkdir -p $OUT
APK=app/build/outputs/apk/debug/app-debug.apk
adb wait-for-device
adb install -r $APK
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb push .github/smoke/glosor.json /data/local/tmp/glosor.json
adb shell run-as $P sh -c 'mkdir -p files && cp /data/local/tmp/glosor.json files/glosor.json'
adb logcat -c

shot() { adb exec-out screencap -p > $OUT/$1.png; }

adb shell am start -W -n $P/.MainActivity; sleep 6; shot 01-home
# Starta dagens pass (första knappen "Starta")
adb shell input tap 540 1100; sleep 4; shot 02-tap
adb shell input keyevent KEYCODE_BACK; sleep 2

# Dela en bild till appen -> OCR
adb push .github/smoke/list.png /sdcard/Pictures/list.png
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/list.png
sleep 4
ID=$(adb shell content query --uri content://media/external/images/media --projection _id --where "_display_name=\'list.png\'" | grep -o '_id=[0-9]*' | head -1 | cut -d= -f2)
echo "media id: $ID"
if [ -n "$ID" ]; then
  adb shell am start -W -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM content://media/external/images/media/$ID --grant-read-uri-permission -n $P/.MainActivity
  sleep 25; shot 03-ocr
fi
adb shell input keyevent KEYCODE_BACK; sleep 2

# Slumpklick
adb shell monkey -p $P --throttle 120 --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 -s 7 -v 2500 > $OUT/monkey.txt 2>&1
sleep 3; shot 04-after-monkey
adb shell am start -W -n $P/.MainActivity; sleep 5; shot 05-restart

adb logcat -d > $OUT/logcat.txt
grep -n -E "FATAL EXCEPTION|AndroidRuntime|Fatal signal|ANR in|backtrace:" -A 45 $OUT/logcat.txt > $OUT/crash.log || true
grep -E "CRASH|NOT RESPONDING|Monkey aborted" $OUT/monkey.txt >> $OUT/crash.log || true
adb shell run-as $P cat files/crash.txt >> $OUT/crash.log 2>/dev/null || true
exit 0
