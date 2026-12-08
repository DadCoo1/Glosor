#!/bin/bash
# Röktest som gör som en användare: läs in bild -> spara -> träna -> lämna -> stäng -> starta igen.
set -x
P=se.dadcoo.glosor
OUT=smoke-out; mkdir -p $OUT
APK=app/build/outputs/apk/debug/app-debug.apk
adb wait-for-device
# Vänta tills emulatorn verkligen startat och dölj systemets "svarar inte"-rutor
adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 2; done'
sleep 25
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS
adb install -r $APK
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb logcat -c

shot() { adb exec-out screencap -p > $OUT/$1.png; }
ui() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml; }
# Tryck på första elementet vars text innehåller $1
tap_text() {
  dismiss
  local b=$(ui | tr '>' '\n' | grep -F "text=\"$1" | head -1 | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '[0-9]*' | tr '\n' ' ')
  if [ -z "$b" ]; then echo "HITTADE INTE: $1"; return 1; fi
  set -- $b; adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 2
}
dismiss() {
  local x=$(ui)
  if echo "$x" | grep -q "isn't responding"; then
    local b=$(echo "$x" | tr '>' '\n' | grep -F 'text="Wait"' | head -1 | grep -o '[0-9]*' | tr '\n' ' ')
    set -- $b; [ -n "$1" ] && adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 2
  fi
}
texts() { dismiss; ui | grep -o 'text="[^"]*"' | grep -v 'text=""' | head -40; }
crashed() { adb logcat -d | grep -E "FATAL EXCEPTION|Fatal signal" >/dev/null; }

# 1. Första start, utan data
adb shell am start -W -n $P/.MainActivity; sleep 6; shot 01-home; texts

# 2. Dela en tabellbild -> OCR -> spara
adb push .github/smoke/list.png /sdcard/Pictures/list.png
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/list.png; sleep 4
ID=$(adb shell content query --uri content://media/external/images/media --projection _id --where "_display_name=\'list.png\'" | grep -o '_id=[0-9]*' | head -1 | cut -d= -f2)
adb shell am start -W -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM content://media/external/images/media/$ID --grant-read-uri-permission -n $P/.MainActivity
sleep 30; shot 02-ocr; echo "== OCR-skärm =="; texts
tap_text "Spara och börja" ; sleep 8; shot 03-learn; echo "== Lär in =="; texts

# 3. Träna en stund
for i in $(seq 1 6); do tap_text "Nästa" || break; done
for i in $(seq 1 4); do tap_text "Vänd kortet" && tap_text "Kan" ; done
shot 04-training
# Avsluta passet och gå till listan
adb shell input keyevent KEYCODE_BACK; sleep 3; shot 05-back; texts
tap_text "Desperados" || tap_text "Vecka"; sleep 4; shot 06-deck; texts
tap_text "Djupförståelse"; sleep 4; shot 07-deep
# 4. Lämna appen och stäng processen (som när Android rensar den)
adb shell input keyevent KEYCODE_HOME; sleep 3
adb shell am force-stop $P; sleep 2
# 5. Starta igen
adb shell am start -W -n $P/.MainActivity; sleep 10; shot 08-restart; echo "== Efter omstart =="; texts
adb shell am force-stop $P; sleep 1
adb shell am start -W -n $P/.MainActivity; sleep 10; shot 09-restart2; texts

# 6. Slumpklick
adb shell monkey -p $P --throttle 150 --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 -s 7 -v 1500 > $OUT/monkey.txt 2>&1

adb logcat -d > $OUT/logcat.txt
grep -n -E "FATAL EXCEPTION|Fatal signal" -A 50 $OUT/logcat.txt > $OUT/crash.log || true
grep -E "CRASH" $OUT/monkey.txt >> $OUT/crash.log || true
echo "== crash.txt i appen ==" >> $OUT/crash.log
adb shell run-as $P cat files/crash.txt >> $OUT/crash.log 2>/dev/null || true
exit 0
