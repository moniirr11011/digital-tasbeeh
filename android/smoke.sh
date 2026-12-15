#!/usr/bin/env bash
# Installs the test build on an emulator, opens it, fires one adhan and one reminder, and saves what happened.
set +e
P=com.monirul.noor.dev
mkdir -p smoke-out
adb install -r ibadah360-test.apk
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell pm grant $P android.permission.ACCESS_FINE_LOCATION
adb shell appops set $P SCHEDULE_EXACT_ALARM allow
adb logcat -c
adb shell am start -n $P/com.monirul.noor.MainActivity
sleep 40
adb exec-out screencap -p > smoke-out/1-app.png
adb shell dumpsys alarm | grep -c "$P" > smoke-out/alarms-count.txt
adb shell dumpsys alarm | grep -B2 -A6 "$P" | head -80 > smoke-out/alarms.txt
T=$(( $(date +%s) * 1000 ))
EV="{\"id\":999001,\"t\":$T,\"k\":\"azan\",\"tag\":\"azan\",\"open\":\"namaz\",\"p\":\"maghrib\",\"mode\":\"full\",\"voice\":\"makkah-2\",\"lang\":\"en\",\"title\":\"Maghrib 5:11 PM\",\"body\":\"Adhan time\",\"fsTitle\":\"Maghrib 5:11 PM\",\"fsSub\":\"It is time to pray\"}"
# a real alarm 20 seconds ahead; then leave the app and switch the screen off — the real situation
T=$(( ($(date +%s) + 20) * 1000 ))
EV="{\"id\":999001,\"t\":$T,\"k\":\"azan\",\"tag\":\"azan\",\"open\":\"namaz\",\"p\":\"maghrib\",\"mode\":\"full\",\"voice\":\"makkah-2\",\"lang\":\"en\",\"title\":\"Maghrib 5:11 PM\",\"body\":\"Adhan time\",\"fsTitle\":\"Maghrib 5:11 PM\",\"fsSub\":\"It is time to pray\"}"
adb shell "am start -n $P/com.monirul.noor.MainActivity --ez later true --es selftest '$EV'" > smoke-out/start-azan.txt 2>&1
sleep 3
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell input keyevent KEYCODE_SLEEP
sleep 3
adb shell dumpsys power | grep -E "mWakefulness=" > smoke-out/power-before.txt
sleep 22
adb shell dumpsys power | grep -E "mWakefulness=" > smoke-out/power-after.txt
adb exec-out screencap -p > smoke-out/2-azan.png
adb shell dumpsys activity services $P | head -40 > smoke-out/services.txt
adb shell dumpsys activity activities | grep -E "AdhanActivity|ResumedActivity|topResumedActivity" | head > smoke-out/activities.txt
adb shell dumpsys audio | grep -iE "usage=USAGE_ALARM|state:started|AudioPlaybackConfiguration" | head -20 > smoke-out/audio.txt
adb shell dumpsys notification --noredact | grep -E "pkg=$P|android.title|channel=" | head -30 > smoke-out/notifications.txt
adb shell am startservice -n $P/com.monirul.noor.AdhanService -a com.monirul.noor.STOP_ADHAN >/dev/null 2>&1
adb shell input keyevent KEYCODE_WAKEUP; adb shell input keyevent 82
sleep 2
NOTE="{\"id\":999002,\"t\":$T,\"k\":\"note\",\"tag\":\"pre\",\"open\":\"namaz\",\"lang\":\"en\",\"title\":\"Isha in 10 minutes\",\"body\":\"Test reminder body\"}"
adb shell "am start -n $P/com.monirul.noor.MainActivity --es selftest '$NOTE'" >/dev/null 2>&1
sleep 4
adb shell cmd statusbar expand-notifications; sleep 2
adb exec-out screencap -p > smoke-out/3-note.png
adb shell cmd statusbar collapse
adb logcat -d -t 4000 > smoke-out/logcat-all.txt
grep -E "FATAL|AndroidRuntime|Ibadah360|com.monirul.noor|chromium.*(Uncaught|ERR_)" smoke-out/logcat-all.txt | tail -120 > smoke-out/logcat.txt
rm smoke-out/logcat-all.txt
echo done
