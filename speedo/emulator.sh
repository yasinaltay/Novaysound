#!/bin/bash
# CI: önce araba ekranı testi, sonra Play'e gidecek küçültülmüş sürüm açılıyor mu
set -x
# Test sürerken sahte GPS: kuzeye 27 knot (50 km/h)
( i=0; while true; do adb emu geo fix 10.2530 $(awk "BEGIN{printf \"%.6f\", 51.7270+($i%60)*0.000125}") 200 8 27 >/dev/null; i=$((i+1)); sleep 1; done ) & GPS=$!
sleep 20 # açılış işleri bitsin
adb logcat -v time > /tmp/logcat.txt & LOG=$!
gradle -p speedo connectedDebugAndroidTest --no-daemon; RC=$?
kill $LOG
# Kare süreleri: çizim ağırlaşırsa buradan görülür
grep "app_time_stats\|NovayTest\|lowmemory\|Fatal signal" /tmp/logcat.txt | tail -90
grep "NovayTest" /tmp/logcat.txt | grep -a "yak\|hava\|adres"
free -m; sudo dmesg | grep -iE "oom|killed|segfault|traps" | tail -5 || true
kill $GPS
mkdir -p speedo/build/ekranlar
adb pull /data/local/tmp/hiz speedo/build/ekranlar/sanal || true
adb uninstall com.novay.speed
timeout 30 adb get-state || { echo "Sanal telefon kapandı"; tail -60 /tmp/logcat.txt; exit 1; }
adb logcat -c
adb install -g speedo/build/outputs/apk/release/*.apk || exit 1
adb shell am start -W -n com.novay.speed/.MainActivity
sleep 4
adb exec-out screencap -p > speedo/build/ekranlar/surum-telefon.png
adb logcat -d -s AndroidRuntime:E | tail -30
adb shell pidof com.novay.speed || { echo "Sürüm açılınca kapandı"; exit 1; }
# Telefonda tam ekran gösterge, sahte GPS ile (39 knot = 72 km/h)
adb root; sleep 3; adb wait-for-device
# Küçültülmüş sürümde 3 boyutlu harita da açılmalı
adb shell am force-stop com.novay.speed
P=/data/data/com.novay.speed/shared_prefs
adb shell "mkdir -p $P; echo '<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?><map><string name=\"design\">nav3b</string></map>' > $P/speedo.xml; chown -R \$(stat -c %u:%g /data/data/com.novay.speed) $P; restorecon -R $P"
adb shell am start -W -n com.novay.speed/.DriveActivity
for i in 1 2 3 4 5 6 7 8 9 1 2 3 4 5; do adb emu geo fix 10.25$i 51.72 200 8 39; sleep 1; done
adb exec-out screencap -p > speedo/build/ekranlar/surum-gosterge.png
adb logcat -d -s AndroidRuntime:E NovayHiz | tail -30
adb shell pidof com.novay.speed || { echo "Gösterge açılınca kapandı"; exit 1; }
exit $RC
