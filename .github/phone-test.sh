#!/bin/bash
# The whole app on an emulator: first start, alarm with the screen locked, reminder, reading a note photo, restart.
mkdir -p shots; P=com.promyday.app; R=shots/result.txt; : > $R
adb() { timeout 120 adb "$@" </dev/null; }; node() { timeout 100 node "$@" </dev/null || echo "$2: no answer"; }   # nothing may hang the test
say() { echo "$*" | tee -a $R; }
adb shell settings put global hide_error_dialogs 1; adb logcat -c
adb install -r -g android/app/build/outputs/apk/debug/app-debug.apk
adb shell cmd appops set $P USE_FULL_SCREEN_INTENT allow; adb shell dumpsys deviceidle whitelist +$P >/dev/null
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 8
node .github/page.mjs first 2>&1 | tee -a $R
pic() { adb exec-out screencap -p > shots/$1.png; }
pic 1-home
( for i in $(seq 25); do adb emu geo fix 101.62 3.03 >/dev/null 2>&1; sleep 2; done ) &   # the phone is in Puchong
adb shell settings put secure location_mode 3; node .github/page.mjs setup 2>&1 | tee -a $R; pic 2-routines
node .github/page.mjs ocr 2>&1 | tee -a $R
node .github/page.mjs home 2>&1 | tee -a $R; sleep 1; pic 3-home
# a loud alarm two minutes ahead, app swiped away, phone locked
adb push .github/lagu.mp3 /data/local/tmp/lagu.mp3 >/dev/null; adb shell "run-as $P sh -c 'mkdir -p files/songs; cat /data/local/tmp/lagu.mp3 > files/songs/all'"
node .github/page.mjs alarm 2>&1 | tee -a $R; sleep 2
adb shell input keyevent HOME; sleep 1; adb shell input keyevent SLEEP; sleep 2; adb shell am kill $P
say "process after kill: $(adb shell pidof $P | tr -d '\r')"
adb shell dumpsys alarm | grep -A3 "$P" | head -40 > shots/alarms.txt
for i in $(seq 150); do adb shell dumpsys activity services $P | grep -q "RingService" && break; sleep 1; done
sleep 4; say "ringing after ${i}s: $(adb shell dumpsys activity services $P | grep -c 'ServiceRecord.*RingService')  screen: $(adb shell dumpsys power | grep -oE 'mWakefulness=\w+')  on top: $(adb shell dumpsys activity activities | grep -m1 -oE 'topResumedActivity=.*AlarmActivity' | wc -l)"
pic 4-alarm; adb shell dumpsys audio | grep -iE "USAGE_ALARM.*started|state:started" | head -3 | tee -a $R
[ -n "$(adb shell dumpsys activity services $P | grep 'ServiceRecord.*RingService')" ] && say "ALARM OK"
adb logcat -d -s pmday:I | grep -oE "alarm picture .*" | tail -1 | tee -a $R
adb logcat -d -s pmday:I | grep -q "song all" && say "SONG OK"
# a 7-minute MP3: the alarm must be set to last as long as the song
adb logcat -d -s pmday:I | grep -oE "ring for [0-9]+" | tail -1 | tee -a $R; adb logcat -d -s pmday:I | grep -qE "ring for 4[12][0-9]" && say "LONG OK"
# close it with the button
adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; B=$(adb shell cat /sdcard/u.xml | grep -oE 'text="Tutup"[^>]*bounds="[^"]*"' | grep -oE '[0-9]+' | tail -4 | xargs)
set -- $B; [ -n "$4" ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 3
[ "$(adb shell dumpsys activity services $P | grep -c 'ServiceRecord.*RingService')" = 0 ] && say "CLOSE OK"
# the soft reminder was set for the minute after
for i in $(seq 160); do adb shell dumpsys notification --noredact | grep -q "Uji peringatan" && { say "REMINDER OK"; break; }; sleep 1; done
adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; adb shell cmd statusbar expand-notifications; sleep 2; pic 5-reminder; adb shell cmd statusbar collapse
tap() { local B q; for q in 1 2 3; do adb shell rm -f /sdcard/u.xml; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; B=$(adb shell cat /sdcard/u.xml 2>/dev/null | grep -oiE "(text|content-desc)=\"$1\"[^>]*bounds=\"[^\"]*\"" | head -1 | grep -oE '[0-9]+' | tail -4 | xargs); [ -n "$B" ] && break; [ "$2" = once ] && break; sleep 1; done; set -- $B; [ -n "$4" ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
# "Done" on the notification marks the task inside the app
fired() { adb logcat -d -s pmday:I | grep -c "fire done"; }
for q in 1 2 3 4; do sleep 2; adb shell cmd statusbar expand-notifications; sleep 3; tap "Siap" once; sleep 2; [ "$(fired)" = 0 ] || break; adb shell cmd statusbar collapse; done; pic 5b-after
say "after tap by name: $(fired); seen: $(adb shell cat /sdcard/u.xml | grep -oE 'text="Siap"[^>]*' | head -2 | cut -c1-260 | xargs)"
[ "$(fired)" = 0 ] && { adb shell cmd statusbar expand-notifications; sleep 3; adb shell input tap 224 944; sleep 2; say "after tap by place: $(fired)"; }
[ -z "$(adb shell dumpsys notification --noredact | grep 'Uji peringatan' | grep -v -i history | head -1)" ] && say "notification gone"
adb shell cmd statusbar collapse; sleep 1
# the widget: its picture, and ticking a task in it
adb shell am start -W -n $P/.WidgetTest >/dev/null; sleep 2; pic 6-widget; tap "Siap"; sleep 2; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 4
node .github/page.mjs done 2>&1 | tee -a $R
# qibla: phone flat, its top turned to 292 degrees
adb emu sensor set acceleration 0:0:9.81; adb emu sensor set magnetic-field 37:15:-5; sleep 3; node .github/page.mjs qibla 2>&1 | tee -a $R; pic 5c-qibla
# info shared by another phone: the link opens the app, which asks before saving
adb shell "am start -W -a android.intent.action.VIEW -d 'https://procentralizeapp.web.app/kongsi/promyday/#1i45WylXSUahWylOyUlByKk0qLVIozcpMzAMKKhUAxYyAdBKQjo5WckotSiwGihsChZITy4FqYmNrY3UUopVKEEZ452TmZWbDdCsZGOsaGhoaAYFSbWwsAA' $P" >/dev/null; sleep 3; pic 5d-share; node .github/page.mjs share 2>&1 | tee -a $R
# a phone note as a picture: dish name on top, round bullets, amounts, and a date that must go
node .github/page.mjs list 2>&1 | tee -a $R
node .github/page.mjs polis 2>&1 | tee -a $R
adb shell pm grant com.promyday.app android.permission.CAMERA
node .github/page.mjs photo 2>&1 | tee -a $R
node .github/page.mjs pdf 2>&1 | tee -a $R
node .github/page.mjs sirah 2>&1 | tee -a $R
node .github/page.mjs rates 2>&1 | tee -a $R
node .github/page.mjs id 2>&1 | tee -a $R
# memories: three photos kept in the app, then copied to the gallery
node .github/page.mjs kenang 2>&1 | tee -a $R; pic 6d-kenangan; G=$(adb shell 'ls /sdcard/Pictures/ProMyDay/Uji\ Kenangan' | tr -d '\r' | grep -c jpg); say "gallery files: $G"; [ "$G" = 3 ] && say "GALLERY OK"
# the picker inside the app: folders on the phone, several photos at once, then one photo
for i in cup note polisi; do adb push .github/$i.jpg /sdcard/DCIM/Camera/uji-$i.jpg >/dev/null; adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/DCIM/Camera/uji-$i.jpg >/dev/null; done
adb shell pm grant $P android.permission.READ_MEDIA_IMAGES 2>/dev/null || adb shell pm grant $P android.permission.READ_EXTERNAL_STORAGE; sleep 3
node .github/page.mjs gal 2>&1 | tee -a $R; pic 6e-picker; node .github/page.mjs tar 2>&1 | tee -a $R; node .github/page.mjs fix0; sleep 5; node .github/page.mjs fix 2>&1 | tee -a $R; pic 6y-fix; adb logcat -d -s pmday:* | grep "fix " | tail -3 | tee -a $R
node .github/page.mjs wifi 2>&1 | tee -a $R; pic 6f-wifi
adb shell pm grant $P android.permission.NEARBY_WIFI_DEVICES; node .github/page.mjs hot 2>&1 | tee -a $R; pic 6g-hot
node .github/page.mjs awan 2>&1 | tee -a $R
adb shell pm grant $P android.permission.ACCESS_FINE_LOCATION; node .github/page.mjs harga 2>&1 | tee -a $R; pic 6j-harga
PICS="" node .github/page.mjs tv 2>&1 | tee -a $R; pic 6i-tv; adb logcat -d -s pmday:I | grep ' tv ' | tail -8 | tee -a $R
node .github/page.mjs apps 2>&1 | tee -a $R; sleep 2; pic 6l-apps; node .github/page.mjs appgo 2>&1 | tee -a $R; sleep 5; TOP=$(adb shell dumpsys activity activities | grep -m1 topResumedActivity | xargs); say "app: $TOP"; echo "$TOP" | grep -q com.android.settings && say "APPS OK"; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 2
top1() { adb shell dumpsys activity activities | grep -m1 topResumedActivity | xargs; }
# photos shared from another app, like a WhatsApp group: two into a new album, then one straight into the album waiting for it
IDS=$(adb shell content query --uri content://media/external/images/media --projection _id | grep -o '_id=[0-9]*' | cut -d= -f2 | head -3 | tr '\n' ' '); set -- $IDS; U=content://media/external/images/media
adb shell am start -W -n $P/.MainActivity --es uji "$U/$1,$U/$2" >/dev/null; sleep 3; pic 6v-wa; node .github/page.mjs wa1 2>&1 | tee -a $R; pic 6w-wa; node .github/page.mjs wa2; adb shell am start -W -a android.intent.action.SEND -t image/jpeg -n $P/.MainActivity --eu android.intent.extra.STREAM $U/$3 >/dev/null; sleep 2; node .github/page.mjs wa3 2>&1 | tee -a $R; adb logcat -d -s pmday:* | grep "shared photo" | tail -5 | tee -a $R
adb shell am start -W -n $P/.MainActivity --es uji "$U/$1,$U/$2,$U/$3" --es kumpulan "'WhatsApp Chat with Uji Group'" >/dev/null; sleep 4; pic 6x-wa; node .github/page.mjs wa4 2>&1 | tee -a $R
# the TV as a second screen (Miracast); an overlay display stands in for the TV
adb shell "run-as $P sh -c 'cat /data/local/tmp/lagu.mp3 > files/songs/tv'"
adb shell settings put secure immersive_mode_confirmations confirmed
node .github/page.mjs sc1 2>&1 | tee -a $R; sleep 3; say "scr opens: $(adb shell dumpsys activity activities | grep -m1 topResumedActivity | xargs)"; adb shell settings put global overlay_display_devices 1280x720/160; sleep 3; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 2; node .github/page.mjs sc2 2>&1 | tee -a $R; pic 6s-skrin
sleep 4; say "tv song: $(adb logcat -d -s pmday:I | grep -o 'lagu .*' | tail -4 | tr '\n' '|')"; adb shell dumpsys audio | grep -A30 "players:" | grep "u/pid:$(adb shell dumpsys package $P | grep -m1 -o 'userId=[0-9]*' | cut -d= -f2)" | tail -4 | tee /tmp/pl | tee -a $R; grep "AudioTrack" /tmp/pl | grep "USAGE_MEDIA" | grep -q "state:started" && ! adb logcat -d -s pmday:I | grep -q "lagu silap" && say "TVSONG OK"
adb shell settings put global overlay_display_devices none; sleep 2; node .github/page.mjs sc3 2>&1 | tee -a $R; sleep 2; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 2; pic 6t-skrin; node .github/page.mjs sc4 2>&1 | tee -a $R; pic 6u-skrin; adb shell input keyevent BACK; sleep 2; node .github/page.mjs sc5 2>&1 | tee -a $R
# "App Anda" as a small icon on the phone's own home screen: added by the button, an app opens from it
node .github/page.mjs box1 2>&1 | tee -a $R; sleep 4; pic 6o-box; tap "Add to home screen"; sleep 1; tap "Add automatically"; sleep 3; adb shell input keyevent HOME; sleep 4
seen() { adb shell rm -f /sdcard/u.xml; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -q "$1"; }
seen 'text="App Anda"' || { adb shell input swipe 900 1000 100 1000 200; sleep 2; }; pic 6p-box; tap "App Anda"; sleep 4; pic 6q-box; TOP=$(top1); say "box: $TOP"; tap "Sembang"; sleep 2; pic 6r-box; tap "Contacts"; sleep 4
adb logcat -d -s pmday | grep -o "box open.*" | tail -1 | tee -a $R | grep -q "box open" && echo "$TOP" | grep -q BoxActivity && say "BOX OK"; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 3; node .github/page.mjs box2 2>&1 | tee -a $R
# ProMyDay as the home screen: Home opens it, one copy only, and it can be given back
node .github/page.mjs hs1 2>&1 | tee -a $R; sleep 4; pic 6m-home; tap "ProMyDay"; sleep 1; tap "Set as default"; sleep 5; node .github/page.mjs hs2 2>&1 | tee -a $R
adb shell am start -W -a android.settings.SETTINGS >/dev/null; sleep 2; adb shell input keyevent HOME; sleep 6; H1=$(top1); pic 6n-home; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 5; H2=$(top1); HN=$(adb shell dumpsys activity activities | grep -E "Hist +#" | grep -c "$P/")
node .github/page.mjs hs3 2>&1 | tee -a $R; sleep 4; H3=$(top1); say "home: $H1 | $H2 | copies $HN | after: $H3"; echo "$H1$H2" | grep -q "$P.*$P" && [ "$HN" = 1 ] && ! echo "$H3" | grep -q "$P" && say "HOME OK"
adb logcat -d -s pmday:I | grep ' home ' | tail -6 | tee -a $R; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 5
node .github/page.mjs site 2>&1 | tee -a $R; sleep 14; pic 6k-site; TOP=$(adb shell dumpsys activity activities | grep -m1 topResumedActivity | xargs); SR=$(adb logcat -d -s pmday:I | grep -m1 'site ready procentralizeapp'); say "site: $TOP $SR"; echo "$TOP" | grep -q SiteActivity && [ -n "$SR" ] && say "SITE OK"; adb shell input keyevent BACK; sleep 2; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 2
node .github/page.mjs join 2>&1 | tee -a $R; pic 6h-join; adb shell input keyevent BACK; sleep 1; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 2; adb logcat -d -s pmday:I | grep 'wf ' | tail -12 | tee -a $R
# exercise tab: the video opens outside the app (YouTube or a browser)
node .github/page.mjs senam 2>&1 | tee -a $R; sleep 3; pic 6c-youtube; TOP=$(adb shell dumpsys activity activities | grep -m1 topResumedActivity | xargs); say "video opens in: $TOP"; echo "$TOP" | grep -q "$P" || say "VIDEO OK"; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 3
# new version: ask, download, check, hand over to Android's install screen
node .github/page.mjs update 2>&1 | tee -a $R; sleep 3; pic 6b-update; say "install screen: $(adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | xargs)"; adb shell input keyevent BACK; sleep 1; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 3
# photo of a thing, and a scanned shopping list
node .github/page.mjs lost 2>&1 | tee -a $R
# automatic backup into a file that is chosen once
node .github/page.mjs backup 2>&1 | tee -a $R; sleep 4; pic 7-place; tap "SAVE"; sleep 14
node .github/page.mjs backup2 2>&1 | tee -a $R; F=$(adb shell find /sdcard/ -name 'ProMyDay-backup*' 2>/dev/null | head -1 | tr -d '\r'); S1=$(adb shell md5sum "$F"); say "backup file: $F $(adb shell head -c 40 "$F")"
node .github/page.mjs change 2>&1 | tee -a $R; sleep 14; S2=$(adb shell md5sum "$F"); [ -n "$F" ] && [ "$S1" != "$S2" ] && adb shell head -c 40 "$F" | grep -q '"v":2' && say "BACKUP OK"
# fingerprint: enrol one on the emulator, then open the vault with it
adb shell locksettings set-pin 1111 >/dev/null; adb shell am start -a android.settings.FINGERPRINT_ENROLL >/dev/null; sleep 4; adb shell input text 1111; adb shell input keyevent ENTER; sleep 3
for i in 1 2 3 4; do pic 8-enrol$i; for t in "I agree" "More" "Next" "Start" "Continue"; do tap "$t" once; done; sleep 1; done
for i in $(seq 12); do adb emu finger touch 1; sleep 1; adb emu finger remove; sleep 1; done; pic 8-enrol5; tap "Done"; sleep 1
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 4; adb emu finger touch 1; sleep 1; adb emu finger remove; sleep 2; node .github/page.mjs bio 2>&1 | tee -a $R; sleep 2; pic 9-finger; adb emu finger touch 1; sleep 1; adb emu finger remove; sleep 3
node .github/page.mjs bio2 2>&1 | tee -a $R; sleep 2; adb emu finger touch 1; sleep 1; adb emu finger remove; sleep 4; node .github/page.mjs bio3 2>&1 | tee -a $R
# a locked photo album: the finger locks it, nothing is shown until the finger opens it
fin() { sleep 2; adb emu finger touch 1; sleep 1; adb emu finger remove; sleep 2; }
node .github/page.mjs kl1 2>&1 | tee -a $R; fin; node .github/page.mjs kl2 2>&1 | tee -a $R; pic 9-klock; fin; node .github/page.mjs kl3 2>&1 | tee -a $R
# app lock: a fresh start asks for the phone's lock; the finger opens it, and after a minute away the PIN does too
opened() { adb logcat -d -s pmday:I | grep -c "lock open"; }; on() { adb logcat -d -s pmday:I | grep -c "lock on"; }
N0=$(on); O0=$(opened); adb shell input keyevent HOME; sleep 2; adb shell am kill $P; sleep 2; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 6; pic 10-lock; O1=$(opened)
adb shell input keyevent BACK; sleep 3; pic 10-lock; tap "Buka"; sleep 3; adb emu finger touch 1; sleep 1; adb emu finger remove; sleep 3; O2=$(opened); pic 11-open
adb shell input keyevent HOME; sleep 66; adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 4; tap "Use PIN"; sleep 2; pic 12-pin; adb shell input text 1111; adb shell input keyevent ENTER; sleep 4; O3=$(opened); pic 13-open
say "lock: on $N0 -> $(on), open $O0 $O1 $O2 $O3"; [ "$O0" = "$O1" ] && [ "$O2" -gt "$O1" ] && [ "$O3" -gt "$O2" ] && say "LOCK OK"
adb shell locksettings clear --old 1111 >/dev/null
# the picture behind the alarm follows what the alarm is for: a medicine task before, a prayer time now
node .github/page.mjs test; adb shell input keyevent HOME; adb shell input keyevent SLEEP; sleep 15; pic 7-alarm-maghrib
adb logcat -d -s pmday:I | grep -oE "alarm picture .*" | xargs | tee -a $R; adb logcat -d -s pmday:I | grep -q "alarm picture sihat" && adb logcat -d -s pmday:I | grep -q "alarm picture maghrib" && say "SCENE OK"
tap "Tutup"; sleep 2; adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; sleep 1
# restart: the next alarm must be set again without opening the app
adb logcat -d -s pmday:* AndroidRuntime:E > shots/log.txt
adb reboot; adb wait-for-device; for i in $(seq 90); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 40
say "after restart: $(adb logcat -d -s pmday:I | grep -E 'boot|next2' | tail -2 | xargs)"
adb shell dumpsys alarm | grep -q "$P" && adb logcat -d -s pmday:I | grep -qE "next2 [0-9]{13}" && say "RESTART OK"
adb logcat -d -s pmday:* AndroidRuntime:E >> shots/log.txt
cat $R; for k in "FIRST OK" "PLACE OK" "PRAYER OK" "OCR OK" "ALARM OK" "SCENE OK" "SONG OK" "LONG OK" "CLOSE OK" "REMINDER OK" "DONE OK" "ITEM OK" "SCAN OK" "BACKUP OK" "QIBLA OK" "SHARE OK" "LIST OK" "POLIS OK" "PHOTO OK" "SIRAH OK" "SENAM OK" "MEMORY OK" "GALLERY OK" "PICKER OK" "SAME OK" "WSEND OK" "WHIDE OK" "TVWEB OK" "TVCAST OK" "PRICE OK" "CLOUD OK" "SITE OK" "ALBUMLOCK OK" "APPS OK" "BOX OK" "BOXUSE OK" "TVALBUM OK" "SHARED OK" "SHAREDTO OK" "CHATPICK OK" "DATES OK" "FIXDATE OK" "SCREEN OK" "TVSONG OK" "SCREENGONE OK" "SCREENFULL OK" "HOMESET OK" "HOME OK" "WGET OK" "VIDEO OK" "PDF OK" "FINGER OK" "LOCK OK" "RESTART OK"; do grep -q "$k" $R || { echo "::error::missing: $k"; BAD=1; }; done; exit ${BAD:-0}
