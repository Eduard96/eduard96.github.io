#!/bin/bash
set -x
P=am.hanis.feel; O=$PWD/shots; mkdir -p $O; A=$PWD/hanis-app-android/app/build/outputs/apk/debug/app-debug.apk
adb root; sleep 3; adb wait-for-device
adb shell wm size 1220x2712; adb shell wm density 480; adb shell settings put system screen_off_timeout 1800000
adb install -r -g $A || adb install -r -g --abi x86_64 $A
s(){ adb exec-out screencap -p > /tmp/s.png; python3 -c "
from PIL import Image;i=Image.open('/tmp/s.png').convert('RGB');i.thumbnail((610,1400));i.save('$O/$1.jpg',quality=88)"; }
g(){ adb shell am force-stop $P; adb shell am start -W -n $P/am.hanis.app.MainActivity ${2:+-e go "$2"}; sleep ${3:-4}; s $1; }
adb logcat -c
g 01_feed "" 7; g 02_interest home:1; g 03_viewer viewer:ararat 5; g 04_analytics analytics:sunset; g 05_community screen:5; g 06_moods screen:4; g 07_near home:2; g 08_search screen:1
g 09_mood mood:1; g 10_feelsheet feel:book; g 11_emotions tab:3; g 12_people tab:1; g 13_talk talk:sky; g 14_profile screen:3; g 15_bell screen:2
# касания: чувство, свайп ленты, лайк двойным касанием
adb shell am force-stop $P; adb shell am start -W -n $P/am.hanis.app.MainActivity; sleep 5
adb shell input tap 330 2370; sleep 2; s 16_felt
adb shell input swipe 600 1600 600 500 200; sleep 3; s 17_swiped
adb shell input tap 600 900; sleep 3; s 18_opened
# камера: снять, остановить, дождаться проверок, опубликовать
adb shell am force-stop $P; adb shell am start -W -n $P/am.hanis.app.MainActivity; sleep 4
adb shell input tap 610 2520; sleep 7; s 20_camera
adb shell input tap 610 2470; sleep 9; s 21_recording
adb shell input tap 610 2470; sleep 4; s 22_after; sleep 12; s 23_post
adb shell input swipe 600 2200 600 900 300; sleep 2; s 24_post2
adb shell find /sdcard/Android/data/$P/files -maxdepth 3 | head -40
D=$(adb shell ls -t /sdcard/Android/data/$P/files/captures | head -1 | tr -d '\r')
adb shell cat /sdcard/Android/data/$P/files/captures/$D/post.json
if [ -n "$D" ]; then adb shell "sed -i 's/\"published\":false/\"published\":true,\"caption\":\"Проверка\"/' /sdcard/Android/data/$P/files/captures/$D/post.json"; g 25_realfeed "" 6; g 26_realview viewer:none 5; g 27_realcard home:1; g 28_profile screen:3; g 29_realana analytics:none; fi
adb logcat -d -s AndroidRuntime:E am.hanis.feel:E > $O/log.txt; adb logcat -d | grep -i "FATAL\|hanis.*Exception\|ANR in" | head -40 >> $O/log.txt
adb shell cat /sdcard/Android/data/$P/files/crash.txt >> $O/log.txt
adb shell dumpsys gfxinfo $P | sed -n 1,25p > $O/gfx.txt
exit 0
