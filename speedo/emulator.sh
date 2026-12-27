#!/bin/bash
# CI: önce araba ekranı testi, sonra Play'e gidecek küçültülmüş sürüm açılıyor mu
set -x
gradle -p speedo connectedDebugAndroidTest --no-daemon; RC=$?
mkdir -p speedo/build/ekranlar
adb pull /data/local/tmp/hiz speedo/build/ekranlar/sanal || true
adb uninstall com.novay.speed
adb logcat -c
adb install -g speedo/build/outputs/apk/release/*.apk || exit 1
adb shell am start -W -n com.novay.speed/.MainActivity
sleep 4
adb exec-out screencap -p > speedo/build/ekranlar/surum-telefon.png
adb logcat -d -s AndroidRuntime:E | tail -30
adb shell pidof com.novay.speed || { echo "Sürüm açılınca kapandı"; exit 1; }
exit $RC
