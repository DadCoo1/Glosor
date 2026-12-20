#!/bin/bash
# Röktest som gör som en användare: läs in bild -> spara -> träna -> lämna -> stäng -> starta igen.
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
# Tryck på ett val i chip-raden; rulla raden tills det syns
tap_chip() {
  local name="$1"
  for i in 1 2 3 4 5 6 7 8 9 10; do ui | grep -qF 'text="Asien' && break; sleep 2; done
  local y=$(ui | tr '>' '\n' | grep -F 'text="Asien' | head -1 | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '[0-9]*' | sed -n '2p;4p' | tr '\n' ' ')
  set -- $y; local cy=$(( (${1:-280}+${2:-350})/2 ))
  for dir in left right; do
    for i in 1 2 3 4; do
      local b=$(ui | tr '>' '\n' | grep -F "$name\" " | grep 'text=' | head -1 | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '[0-9]*' | tr '\n' ' ')
      if [ -n "$b" ]; then set -- $b; adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 )); sleep 2; return 0; fi
      if [ $dir = left ]; then adb shell input swipe 900 $cy 250 $cy 300; else adb shell input swipe 250 $cy 900 $cy 300; fi; sleep 1
    done
  done
  echo "HITTADE INTE CHIP: $name"; return 1
}
crashed() { adb logcat -d | grep -E "FATAL EXCEPTION|Fatal signal" >/dev/null; }

# 1. Första start, utan data
adb shell am start -W -n $P/.MainActivity; sleep 6; shot 01-home; texts

# 2. Dela en tabellbild via appens egen FileProvider -> OCR -> spara
adb exec-in run-as $P sh -c 'mkdir -p cache/photos && cat > cache/photos/list.png' < .github/smoke/list.png
adb shell run-as $P ls -la cache/photos
adb shell am start -W -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM content://$P.files/photos/list.png -n $P/.MainActivity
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

swipe_up() { adb shell input swipe 540 1900 540 700 300; sleep 1; }
# 6. Grammatik
tap_text "Svenska" && sleep 3 && texts | head -8
tap_text "Ordklasser" && sleep 4 && shot 10-grammar-sv && swipe_up && shot 10b-grammar-sv
echo "== Tabellceller (vänsterkant x) =="
ui | tr '>' '\n' | grep -E 'text="(Substantiv|Verb|Adjektiv|Adverb|Pronomen|namn på saker|vad någon gör|beskriver hur något|ersätter ett substantiv|bil, Sara|springa, äter|stor, rolig|jag, hon)' | grep -o 'text="[^"]*".*bounds="[^"]*"' | sed -E 's/text="([^"]{0,22})[^"]*".*bounds="\[([0-9]+),([0-9]+)\].*/x=\2 y=\3 \1/' | sort -t= -k3 -n
for i in 1 2 3 4 5 6 7 8; do swipe_up; done; shot 11-ramsor
tap_text "Testa dig själv" && sleep 3 && texts | head -10
adb shell input tap 540 1150; sleep 2; shot 12-quiz; texts | grep -E "Rätt|Inte riktigt" | head -2
adb shell input keyevent KEYCODE_BACK; sleep 2; adb shell input keyevent KEYCODE_BACK; sleep 2
tap_text "Engelska" && sleep 2 && tap_text "Oregelbundna verb" && sleep 4 && swipe_up && shot 13-grammar-en
adb shell input keyevent KEYCODE_BACK; sleep 2
tap_text "Franska" && sleep 2 && tap_text "Passé composé" && sleep 3 && shot 14-grammar-fr && texts | head -6
adb shell input keyevent KEYCODE_BACK; sleep 2; adb shell input keyevent KEYCODE_BACK; sleep 2

# 7. Geografi (starta om appen så att vi står på startsidan)
adb shell am force-stop $P; sleep 1; adb shell am start -W -n $P/.MainActivity; sleep 8
tap_text "Geografi" || { swipe_up; tap_text "Geografi"; }
sleep 8; shot 15-globe; texts | head -12
tap_text "Europa"; sleep 5; shot 16-europe
tap_text "Norden"; sleep 5; shot 17-norden
adb shell input tap 790 760; sleep 3; shot 18-fact; echo "== Faktaruta =="; texts | head -25
tap_text "Alla"; sleep 4
tap_text "&#128506;"; sleep 2; tap_text "Floder"; tap_text "Flaggor"; tap_text "Berg och"; tap_text "Sjöar"; adb shell input keyevent KEYCODE_BACK; sleep 3; shot 19-layers
tap_text "Peka ut landet"; sleep 5; shot 20-drill; texts | head -6
adb shell input tap 540 1100; sleep 2; shot 21-drill-tap; texts | grep -E "Det där|Rätt" | head -2
tap_text "Vet inte"; sleep 2; shot 22-drill-answer
tap_text "Nästa"; sleep 3
echo "== Fråga 2 =="; adb shell input tap 540 1100; sleep 2; shot 22b-drill-2; texts | grep -E "Var ligger|Det där|Rätt" | head -2
adb shell input tap 300 1300; sleep 2; texts | grep -E "Det där|Rätt|Här ligger" | head -2
adb shell input keyevent KEYCODE_BACK; sleep 3
tap_text "Skriv huvudstaden"; sleep 4; texts | grep -E "huvudstaden i" | head -1
adb shell input text "Paris"; sleep 1; tap_text "Rätta"; sleep 2; shot 23-capital; texts | grep -E "Rätt|Nästan" | head -2
adb shell input keyevent KEYCODE_BACK; sleep 3
swipe_up; tap_text "Gör"; sleep 2; shot 24-homework; tap_text "Spara"; sleep 2; shot 25-homework-saved
tap_text "&#128197; Läxor"; sleep 3; shot 25b-homework-list; texts | grep -E "Läxor i geografi|Ny läxa|Redigera" | head -3
tap_text "Redigera"; sleep 2; shot 25c-homework-edit; tap_text "Avbryt"; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 3; shot 26-home-geo

# 7b. Dra flaggorna
adb shell am force-stop $P; sleep 1; adb shell am start -W -n $P/.MainActivity; sleep 8
tap_text "Geografi"; sleep 6
tap_text "Dra flaggorna" || { swipe_up; tap_text "Dra flaggorna"; }; sleep 5; shot 27-drag; texts | head -5
fb=$(ui | tr '>' '\n' | grep -E 'text="&#127[4-9][0-9]{2};&#127' | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '[0-9]*' | tr '\n' ' ')
echo "flaggor: $fb"
set -- $fb
if [ -n "$1" ]; then
  adb shell input draganddrop $(( ($1+$3)/2 )) $(( ($2+$4)/2 )) 540 1000 1500; sleep 2; shot 28-drag-drop
  texts | grep -E "Det där|Rätt|Släpp" | head -2
fi
adb shell input keyevent KEYCODE_BACK; sleep 2; adb shell input keyevent KEYCODE_BACK; sleep 2

# 7c. Hav, delstater, provinser, landskap och län
adb shell am force-stop $P; sleep 1; adb shell am start -W -n $P/.MainActivity; sleep 8
tap_text "Geografi"; sleep 8
tap_text "Europa"; sleep 5
tap_text "&#127754; Hav"; sleep 5; shot 37-hav
adb shell input tap 540 700; sleep 3; shot 38-hav-fact; texts | head -8
tap_chip "USA"; sleep 5; shot 34-usa
tap_text "Mellanvästern"; sleep 5; shot 35-midwest
tap_chip "Kanada"; sleep 5; shot 36-kanada
tap_chip "Sverige"; sleep 5; shot 30-landskap; texts | grep -E "landskap|Landskap" | head -3
adb shell input tap 600 900; sleep 3; shot 31-landskap-fact; texts | head -12
tap_text "Län"; sleep 5; shot 32-lan
tap_text "Peka ut"; sleep 5; shot 33-lan-drill; texts | grep -E "Var ligger" | head -1
adb shell input tap 540 1000; sleep 2; texts | grep -E "Det där|Rätt" | head -1
adb shell input keyevent KEYCODE_BACK; sleep 3
tap_text "Skriv"; sleep 4; texts | grep -E "Vad heter" | head -1; adb shell input keyevent KEYCODE_BACK; sleep 3
adb logcat -d | grep "Geodata laddad"

# 8. Slumpklick
adb shell monkey -p $P --throttle 150 --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 -s 7 -v 1500 > $OUT/monkey.txt 2>&1

adb logcat -d > $OUT/logcat.txt
grep -n -E "FATAL EXCEPTION|Fatal signal" -A 50 $OUT/logcat.txt > $OUT/crash.log || true
grep -E "CRASH" $OUT/monkey.txt >> $OUT/crash.log || true
echo "== crash.txt i appen ==" >> $OUT/crash.log
adb shell run-as $P cat files/crash.txt >> $OUT/crash.log 2>/dev/null || true
exit 0
