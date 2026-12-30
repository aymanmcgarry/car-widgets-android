#!/bin/bash
# Opens the compressed store version on a simulated phone, picks a photo and lets it cut out the car.
set -uo pipefail
export ANDROID_AVD_HOME=$HOME/avd; mkdir -p "$ANDROID_AVD_HOME" out
tools=$ANDROID_HOME/cmdline-tools/latest/bin; image="system-images;android-34;google_apis;x86_64"
yes | $tools/sdkmanager "$image" "platform-tools" "emulator" > /dev/null 2>&1
echo no | "$tools"/avdmanager create avd -f -n phone -k "$image" -d pixel_6 > /dev/null
printf 'hw.ramSize=3072\nhw.keyboard=yes\ndisk.dataPartition.size=4G\n' >> "$ANDROID_AVD_HOME/phone.avd/config.ini"
$ANDROID_HOME/emulator/emulator -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect > out/emulator.log 2>&1 &
adb=$ANDROID_HOME/platform-tools/adb
timeout 300 $adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
$adb shell settings put global hide_error_dialogs 1
for i in $(seq 1 24); do sleep 5; load=$($adb shell cat /proc/loadavg | cut -d. -f1); [ "$load" -lt 4 ] && break; done
$adb shell settings put system screen_off_timeout 1800000; $adb shell input keyevent 82
$adb push "$1" /sdcard/Pictures/car.jpg; $adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/car.jpg; sleep 3
$adb install -r "$2"; $adb logcat -c
n=0
look() { sleep "$1"; n=$((n+1)); $adb exec-out screencap -p > "out/$n-$2.png"; for t in 1 2 3; do $adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; $adb pull /sdcard/ui.xml out/ui.xml > /dev/null 2>&1 && break; sleep 2; done; cp out/ui.xml "out/$n-$2.xml" || true; }
tap() { python3 - "$1" <<'P' > out/at.txt
import re,sys
s=open('out/ui.xml',encoding='utf8').read()
for m in re.finditer(r'<node [^>]*>',s):
    n=m.group(0)
    if re.search(r'(text|content-desc)="[^"]*'+sys.argv[1],n):
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
P
  echo "tap $1: $(cat out/at.txt)"; [ -s out/at.txt ] && $adb shell input tap $(cat out/at.txt); }
$adb shell am start -W -n com.carglance.app/.MainActivity; look 8 first
tap "Look around first"; look 4 home
tap "Settings"; look 3 settings
$adb shell input keyevent 4; look 3 home
tap "Add photo"; look 7 picker
tap "Photo taken|Pictures|car.jpg"; look 25 fit
tap "Save|Looks good|Done"; look 8 saved
$adb logcat -d > out/log.txt
grep -hA12 "FATAL EXCEPTION" out/log.txt | grep -B1 -A11 "com.carglance"; grep -c "FATAL EXCEPTION" out/log.txt
$adb emu kill || true
