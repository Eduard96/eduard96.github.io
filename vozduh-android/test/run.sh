mkdir -p shots; A=am.eduard.vozduh
ls $ANDROID_HOME/emulator/resources/macros 2>/dev/null > shots/macros.txt
adb install -r -g ar.apk || true
adb install -r -g vozduh-android/app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global window_animation_scale 0
adb shell settings put global hide_error_dialogs 1
adb logcat -c
adb shell am start -W -n $A/.MainActivity; sleep 8
adb shell mkdir -p /sdcard/Android/data/$A/files; adb push hand.jpg /sdcard/Android/data/$A/files/hand.jpg
adb exec-out screencap -p > shots/0.png
adb shell am force-stop $A
adb shell am start -W -n $A/.MainActivity --ez demo true; sleep 6
adb exec-out screencap -p > shots/1.png
( adb emu automation play $ANDROID_HOME/emulator/resources/macros/Track_horizontal_plane ) >> shots/macros.txt 2>&1
for i in 2 3 4 5 6 7 8 9 a b c d e f; do sleep 5; adb exec-out screencap -p > shots/$i.png; done
adb shell input tap 540 2000; sleep 1
adb exec-out uiautomator dump /dev/tty > shots/ui.xml 2>/dev/null
adb logcat -d | grep -iE "Vozduh|AndroidRuntime|DEMO|mediapipe|tflite|ARCore|third_party/arcore" | grep -v "V WindowManagerShell" | tail -400 > shots/log.txt
PID=$(adb shell pidof $A); adb logcat -d --pid=$PID | tail -1500 > shots/full.txt
adb logcat -d -s Vozduh > shots/demo.txt
adb uninstall $A; adb logcat -c; adb install -g arm.apk && adb shell mkdir -p /sdcard/Android/data/$A/files && adb push hand.jpg /sdcard/Android/data/$A/files/hand.jpg
adb shell am start -W -n $A/.MainActivity; sleep 3; adb push hand.jpg /sdcard/Android/data/$A/files/hand.jpg; adb shell am force-stop $A; adb shell am start -W -n $A/.MainActivity --ez demo true; sleep 20
adb logcat -d | grep -E 'Vozduh|AndroidRuntime|DEBUG|tflite' | tail -80 > shots/arm.txt
exit 0
