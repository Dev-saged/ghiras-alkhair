#!/usr/bin/env bash
# فحص على المحاكي: الاختبارات، الترقية من الإصدار المنشور، والتحديث الذاتي
set -uo pipefail
P=org.ghiras.app; OUT=device-out; mkdir -p $OUT; bad=0
say() { echo "== $*"; }
crash() { adb logcat -d -b crash 2>/dev/null | grep -A25 "Process: $P" | tee -a $OUT/crash.txt; [ -s $OUT/crash.txt ] && { say "انهيار: $1"; bad=1; }; }
shot() { adb exec-out screencap -p > "$OUT/$1.png" || true; }
APK=app/build/outputs/apk
adb logcat -c; adb uninstall $P >/dev/null 2>&1; adb uninstall $P.test >/dev/null 2>&1

say "اختبارات الجهاز"
adb install -r -t $APK/debug/app-debug.apk && adb install -r -t $APK/androidTest/debug/app-debug-androidTest.apk || bad=1
adb shell am instrument -w -e notClass "$P.DeviceTest#selfUpdate" $P.test/androidx.test.runner.AndroidJUnitRunner | tee $OUT/tests.txt
grep -q "^OK (" $OUT/tests.txt || bad=1

say "التحديث الذاتي"
adb reverse tcp:8099 tcp:8099; (cd next && python3 -m http.server 8099 --bind 127.0.0.1 >/dev/null 2>&1) & WEB=$!
adb shell appops set $P REQUEST_INSTALL_PACKAGES allow
adb shell am instrument -w -e class "$P.DeviceTest#selfUpdate" -e updateUrl http://127.0.0.1:8099/next.apk $P.test/androidx.test.runner.AndroidJUnitRunner > $OUT/self.txt 2>&1 & T=$!
for i in $(seq 1 45); do
  adb shell dumpsys package $P | grep -q "versionName=99.0.0" && break
  adb shell uiautomator dump /sdcard/w.xml >/dev/null 2>&1; B=$(adb shell cat /sdcard/w.xml 2>/dev/null | grep -oiE 'text="(update|install|ok)"[^>]*bounds="\[[0-9,]+\]\[[0-9,]+\]"' | tail -1 | grep -oE '[0-9]+' | tail -4 | tr '\n' ' ')
  set -- $B; [ $# -eq 4 ] && { shot install-dialog; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
  sleep 2
done
adb shell dumpsys package $P | grep -m1 versionName; adb shell dumpsys package $P | grep -q "versionName=99.0.0" || { say "لم يُثبَّت التحديث"; cat $OUT/self.txt; adb logcat -d | grep -iE "PackageInstaller|ghiras" | tail -40; bad=1; }
kill $T $WEB 2>/dev/null
adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 6; shot after-self-update
LEFT=$(adb shell "find /sdcard/Documents /sdcard/Android/media/$P -name '*.apk' 2>/dev/null"); [ -z "$LEFT" ] && say "حُذف ملف التثبيت" || { say "بقي: $LEFT"; bad=1; }
adb shell "find /sdcard/Documents /sdcard/Android/media/$P -maxdepth 3 2>/dev/null" | tee $OUT/folder.txt
crash "التحديث الذاتي"

if [ -f old.apk ] && ls $APK/release/*.apk >/dev/null 2>&1; then
  say "الترقية من الإصدار المنشور"
  adb uninstall $P >/dev/null 2>&1; adb install old.apk && adb shell am start -W -n $P/.MainActivity >/dev/null; sleep 5
  adb install -r $APK/release/*.apk || { say "تعذّرت الترقية"; bad=1; }
  adb shell am start -W -n $P/.MainActivity; sleep 8; shot release; adb shell pidof $P >/dev/null || { say "لا يعمل بعد الترقية"; bad=1; }
  adb shell settings put system font_scale 1.5; adb shell am start -n $P/.MainActivity >/dev/null; sleep 3; shot release-font; adb shell settings put system font_scale 1.0
  adb shell monkey -p $P --throttle 120 --pct-syskeys 0 -s 7 400 >/dev/null 2>&1; sleep 2; crash "نسخة الإصدار"
fi
exit $bad
