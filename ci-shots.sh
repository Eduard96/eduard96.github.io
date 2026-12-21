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
g 09b_map screen:6 12
adb shell input tap 480 2560; sleep 2; s 09c_here
# касания
adb shell am force-stop $P; adb shell am start -W -n $P/am.hanis.app.MainActivity; sleep 5
adb shell input tap 190 2200; sleep 2; s 16_felt
adb shell input swipe 600 1700 600 500 700; sleep 4; s 17_swiped
# камера: место выключено, затем включено
adb emu geo fix 44.5155 40.1915
adb shell settings put secure location_mode 0
adb shell am force-stop $P; adb shell am start -W -n $P/am.hanis.app.MainActivity; sleep 4
adb shell input tap 610 2620; sleep 6; s 19_noplace
adb shell settings put secure location_mode 3; sleep 1
adb shell am force-stop $P; adb shell am start -W -n $P/am.hanis.app.MainActivity; sleep 4
adb shell input tap 610 2620; sleep 6; adb emu geo fix 44.5155 40.1915; sleep 3; s 20_camera
python3 - <<'PY'
import subprocess,re
subprocess.run('adb shell uiautomator dump /sdcard/u.xml',shell=True);t=subprocess.run('adb shell cat /sdcard/u.xml',shell=True,capture_output=True,text=True).stdout;print(t[:3000])
PY
rec(){ adb shell input tap 610 2505; }
rec; sleep 4; s 21_rec1; adb emu sensor set gyroscope 0:-0.6:0; sleep 1; adb emu sensor set gyroscope 0:0:0; sleep 3; s 21_rec2; sleep 6
rec; sleep 4; s 22_after; sleep 14; s 23_ready
D=$(adb shell ls -t /sdcard/Android/data/$P/files/captures | head -1 | tr -d '\r'); C=/sdcard/Android/data/$P/files/captures/$D
adb shell ls -la $C; adb shell cat $C/proof.txt; adb shell cat $C/parallax.json; adb shell cat $C/capture.json
adb shell input tap 165 1730; sleep 1; s 24_picked
adb shell input tap 610 2520; sleep 6; s 25_published
adb shell cat $C/post.json
# второй человек рядом: копия съёмки под другим именем
adb shell "cp -r $C ${C}b; sed -i 's/\"author\":\"[^\"]*\"/\"author\":\"Ани\"/' ${C}b/post.json"
g 26_realcard home:1; g 27_bell screen:2; g 28_map screen:6 8; g 29_profile screen:3; g 30_ana analytics:none
adb shell am force-stop $P; adb shell am start -W -n $P/am.hanis.app.MainActivity; sleep 5; adb shell input tap 180 500; sleep 5; s 31_post; adb shell input swipe 600 2300 600 700 400; sleep 2; s 32_post2
adb logcat -d -s AndroidRuntime:E > $O/log.txt; adb logcat -d | grep -i "FATAL\|ANR in" | head -20 >> $O/log.txt
adb shell cat /sdcard/Android/data/$P/files/crash.txt >> $O/log.txt
exit 0
