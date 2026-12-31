mkdir -p shots; P=am.eduard.polka; D=/sdcard/Documents
adb root; sleep 5; adb wait-for-device
adb install -r polka-android/app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
adb shell am start -W -n $P/.MainActivity; sleep 4; adb exec-out screencap -p > shots/0ask.png
adb shell am force-stop $P
adb shell mkdir -p $D
for f in polka-android/test/*; do case $f in *.sh) ;; *) adb push $f $D/;; esac; done
adb shell appops set --uid $P MANAGE_EXTERNAL_STORAGE allow
adb shell am start -W -n $P/.MainActivity; sleep 5; adb exec-out screencap -p > shots/1home.png
for f in s.pdf cyrillic_simonovich_co2.djvu s.doc s.docx s.xlsx s.odt s.fb2 s.epub s.pptx s.mobi cp1251.txt; do adb shell am start -W -n $P/.ReaderActivity --es path $D/$f; sleep 9; adb exec-out screencap -p > shots/r-$f.png; adb shell input keyevent 4; sleep 1; done
adb shell am start -W -n $P/.BrowserActivity; sleep 15; adb exec-out screencap -p > shots/9browser.png
adb logcat -d | grep -E "AndroidRuntime|chromium|$P" | tail -150 > shots/log.txt
exit 0
