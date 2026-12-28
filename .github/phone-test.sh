#!/bin/bash
# The whole app on an emulator: first start, alarm with the screen locked, reminder, reading a note photo, restart.
mkdir -p shots; P=com.promyday.app; R=shots/result.txt; : > $R
say() { echo "$*" | tee -a $R; }
adb shell settings put global hide_error_dialogs 1; adb logcat -c
adb install -r -g android/app/build/outputs/apk/debug/app-debug.apk
adb shell cmd appops set $P USE_FULL_SCREEN_INTENT allow; adb shell dumpsys deviceidle whitelist +$P >/dev/null
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 8
node .github/page.mjs first 2>&1 | tee -a $R
pic() { adb exec-out screencap -p > shots/$1.png; }
pic 1-home
node .github/page.mjs setup 2>&1 | tee -a $R; pic 2-routines
node .github/page.mjs ocr 2>&1 | tee -a $R
node .github/page.mjs home 2>&1 | tee -a $R; sleep 1; pic 3-home
# a loud alarm two minutes ahead, app swiped away, phone locked
node .github/page.mjs alarm 2>&1 | tee -a $R; sleep 2
adb shell input keyevent HOME; sleep 1; adb shell input keyevent SLEEP; sleep 2; adb shell am kill $P
say "process after kill: $(adb shell pidof $P | tr -d '\r')"
adb shell dumpsys alarm | grep -A3 "$P" | head -40 > shots/alarms.txt
for i in $(seq 150); do adb shell dumpsys activity services $P | grep -q "RingService" && break; sleep 1; done
sleep 4; say "ringing after ${i}s: $(adb shell dumpsys activity services $P | grep -c 'ServiceRecord.*RingService')  screen: $(adb shell dumpsys power | grep -oE 'mWakefulness=\w+')  on top: $(adb shell dumpsys activity activities | grep -m1 -oE 'topResumedActivity=.*AlarmActivity' | wc -l)"
pic 4-alarm; adb shell dumpsys audio | grep -iE "USAGE_ALARM.*started|state:started" | head -3 | tee -a $R
[ -n "$(adb shell dumpsys activity services $P | grep 'ServiceRecord.*RingService')" ] && say "ALARM OK"
# close it with the button
adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; B=$(adb shell cat /sdcard/u.xml | grep -oE 'text="Tutup"[^>]*bounds="[^"]*"' | grep -oE '[0-9]+' | tail -4 | xargs)
set -- $B; [ -n "$4" ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 3
[ "$(adb shell dumpsys activity services $P | grep -c 'ServiceRecord.*RingService')" = 0 ] && say "CLOSE OK"
# the soft reminder was set for the minute after
for i in $(seq 80); do adb shell dumpsys notification --noredact | grep -q "Uji peringatan" && { say "REMINDER OK"; break; }; sleep 1; done
adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; adb shell cmd statusbar expand-notifications; sleep 2; pic 5-reminder; adb shell cmd statusbar collapse
# restart: the next alarm must be set again without opening the app
adb logcat -d -s pmday:* AndroidRuntime:E > shots/log.txt
adb reboot; adb wait-for-device; for i in $(seq 90); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 40
say "after restart: $(adb logcat -d -s pmday:I | grep -E 'boot|next2' | tail -2 | xargs)"
adb shell dumpsys alarm | grep -q "$P" && adb logcat -d -s pmday:I | grep -qE "next2 [0-9]{13}" && say "RESTART OK"
adb logcat -d -s pmday:* AndroidRuntime:E >> shots/log.txt
cat $R; for k in "FIRST OK" "PRAYER OK" "OCR OK" "ALARM OK" "CLOSE OK" "REMINDER OK" "RESTART OK"; do grep -q "$k" $R || { echo "::error::missing: $k"; F=1; }; done; exit ${F:-0}
