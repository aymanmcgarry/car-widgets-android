#!/bin/bash
# Starts a simulated phone, runs the tests that need one, and keeps its pictures. Used by .github/workflows/check.yml.
set -euo pipefail
image=$1; name=$2
# Said out loud, because GitHub's machines keep simulated phones somewhere else.
export ANDROID_AVD_HOME=$HOME/avd
mkdir -p "$ANDROID_AVD_HOME"
tools=$ANDROID_HOME/cmdline-tools/latest/bin
yes | $tools/sdkmanager "$image" "platform-tools" "emulator" > /dev/null 2>&1 || true
echo no | "$tools"/avdmanager create avd -f -n phone -k "$image" -d pixel_6 > /dev/null
printf 'hw.ramSize=3072\nhw.keyboard=yes\ndisk.dataPartition.size=4G\n' >> "$ANDROID_AVD_HOME/phone.avd/config.ini"
$ANDROID_HOME/emulator/emulator -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect > emulator.log 2>&1 &
adb=$ANDROID_HOME/platform-tools/adb
timeout 300 $adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
# A fresh phone is busy with itself for a while, and its Home Screen can freeze then. That says nothing about the app.
$adb shell settings put global hide_error_dialogs 1
for i in $(seq 1 24); do sleep 5; load=$($adb shell cat /proc/loadavg | cut -d. -f1); [ "$load" -lt 4 ] && break; done; echo "Load after waiting: $load"
$adb shell settings put system screen_off_timeout 1800000
$adb shell input keyevent 82
for file in app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk; do $adb install -r "$file"; done
$adb logcat -c
result=0
$adb shell am instrument -w com.carglance.app.test/androidx.test.runner.AndroidJUnitRunner | tee result.txt || result=1
grep -q "^OK (" result.txt || result=1
mkdir -p "pictures/$name"
$adb pull /sdcard/Pictures/test/. "pictures/$name/" || true
$adb exec-out run-as com.carglance.app cat files/cut.png > "pictures/$name/cut.png" || true
$adb logcat -d > "pictures/$name/log.txt"
# The screens for the store page, on a Thursday at 6:09 PM with a tidy status bar. The widgets of the tests are still on the Home Screen.
if [ "$name" = android-14 ]; then
  $adb root; sleep 3; $adb wait-for-device
  $adb shell settings put global auto_time 0; $adb shell settings put global auto_time_zone 0; $adb shell settings put global sysui_demo_allowed 1
  $adb shell cmd alarm set-timezone America/Chicago; $adb shell date 011418092027.00; $adb shell am broadcast -a android.intent.action.TIME_SET || true
  # Android's own note that a computer is connected.
  $adb shell cmd notification list | tr -d '\r' | while read -r key; do $adb shell "cmd notification snooze --for 7200000 '$key'" < /dev/null || true; done
  $adb logcat -c
  $adb shell am instrument -w -e store yes -e class com.carglance.app.StoreScreens com.carglance.app.test/androidx.test.runner.AndroidJUnitRunner | tee store.txt; grep -q '^OK (' store.txt || result=1
  mkdir -p pictures/store; $adb pull /sdcard/Pictures/store/. pictures/store/ || true
  $adb logcat -d > pictures/store/log.txt
fi
# A widget that Android cannot draw takes the whole Home Screen down with it.
if grep -hA1 "FATAL EXCEPTION" "pictures/$name/log.txt" pictures/store/log.txt 2>/dev/null | grep -E "Process: com\.(carglance|google\.android\.apps\.nexuslauncher|android\.launcher)"; then echo "The app or the Home Screen crashed"; result=1; fi
$adb emu kill || true
exit $result
