#!/bin/bash
# CI: önce araba ekranı testi, sonra Play'e gidecek küçültülmüş sürüm açılıyor mu
set -x
# Harita kodu da denensin: anahtar yoksa sahte anahtarla (harita boş kalır ama çökmemeli)
MAPS_API_KEY="${MAPS_API_KEY:-deneme}" gradle -p speedo connectedDebugAndroidTest --no-daemon; RC=$?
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
# Telefonda tam ekran gösterge, sahte GPS ile (39 knot = 72 km/h)
adb root; sleep 3; adb wait-for-device
adb shell am start -W -n com.novay.speed/.DriveActivity
for i in 1 2 3 4 5 6; do adb emu geo fix 10.25$i 51.72 200 8 39; sleep 1; done
adb exec-out screencap -p > speedo/build/ekranlar/surum-gosterge.png
adb logcat -d -s AndroidRuntime:E NovayHiz | tail -30
adb shell pidof com.novay.speed || { echo "Gösterge açılınca kapandı"; exit 1; }
exit $RC
