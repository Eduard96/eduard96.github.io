#!/bin/bash
set -x
P=am.hanis.feel; O=$PWD/shots; mkdir -p $O; A=$PWD/hanis-app-android/app/build/outputs/apk/debug/app-debug.apk
adb root; sleep 3; adb wait-for-device
adb shell wm size; adb shell wm density; adb shell settings put system screen_off_timeout 1800000
adb install -r -g $A || adb install -r -g --abi x86_64 $A
s(){ adb exec-out screencap -p > /tmp/s.png; python3 -c "
from PIL import Image;i=Image.open('/tmp/s.png').convert('RGB');i.thumbnail((610,1400));i.save('$O/$1.jpg',quality=88)"; }
g(){ adb shell am force-stop $P; adb shell am start -W -n $P/am.hanis.app.MainActivity ${2:+-e go "$2"}; sleep ${3:-4}; s $1; }
cat > /tmp/tap.py <<'PY'
import subprocess,re,sys,time
w=sys.argv[1]
for k in range(4):
    subprocess.run('adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1',shell=True)
    t=subprocess.run('adb exec-out cat /sdcard/u.xml',shell=True,capture_output=True).stdout.decode('utf8','ignore')
    for n in re.findall(r'<node [^>]*>',t):
        if (' text="'+w in n) or ('content-desc="'+w in n):
            a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups()))
            x,y=(a[0]+a[2])//2,(a[1]+a[3])//2
            subprocess.run(f'adb shell input tap {x} {y}',shell=True);print('TAP',w,x,y);sys.exit()
    time.sleep(1)
print('MISS',w)
PY
t(){ python3 /tmp/tap.py "$1"; }
adb logcat -c
g 01_feed "" 7; g 02_interest home:1; g 03_viewer viewer:ararat 5; g 04_analytics analytics:sunset; g 05_community screen:5; g 06_moods screen:4; g 07_near home:2; g 08_search screen:1
g 09_mood mood:1; g 10_feelsheet feel:book
adb emu geo fix 44.5155 40.1915
g 09b_map screen:6 10
t "Что я чувствую здесь"; sleep 3; s 09c_here; t "Спокойствие"; sleep 4; s 09d_sensed
adb shell settings put secure location_mode 0
adb shell am force-stop $P; adb shell am start -W -n $P/am.hanis.app.MainActivity; sleep 4
t "Снять момент"; sleep 6; s 19_noplace
adb shell settings put secure location_mode 3; sleep 1
adb shell am force-stop $P; adb shell am start -W -n $P/am.hanis.app.MainActivity; sleep 4
t "Снять момент"; sleep 5; adb emu geo fix 44.5156 40.1916; sleep 3; s 20_camera
t "Запись"; sleep 3; s 21_rec1; adb emu sensor set gyroscope 0:-0.6:0; sleep 1; adb emu sensor set gyroscope 0:0:0; sleep 2; s 21_rec2; sleep 5
t "Запись"; sleep 3; s 22_after; sleep 12; s 23_ready
C=/sdcard/Android/data/$P/files/captures; D=$(adb shell ls -t $C | head -1 | tr -d '\r')
if [ -n "$D" ]; then
adb shell ls -la $C/$D; adb shell cat $C/$D/proof.txt; adb shell cat $C/$D/parallax.json; adb shell cat $C/$D/capture.json
t "Вдохновение"; sleep 2; s 24_picked; t "Опубликовать"; sleep 6; s 25_published
adb shell cat $C/$D/post.json
adb pull $C/$D/video.c2pa.mp4 /tmp/v.mp4; strings -a /tmp/v.mp4 | grep -i -m5 "c2pa\|hanis"
adb shell "cp -r $C/$D $C/w2; sed -i 's/\"author\":\"[^\"]*\"/\"author\":\"Ани\"/' $C/w2/post.json"
g 26_realcard home:1; g 27_bell screen:2; t "Вы тоже это видели"; sleep 4; adb shell input swipe 500 1900 500 600 400; sleep 2; s 27b_post; t "Я свидетель"; sleep 3; s 27c_marked
g 28_map screen:6 8; g 29_profile screen:3; g 30_ana analytics:none
fi
adb logcat -d -s AndroidRuntime:E > $O/log.txt; adb logcat -d | grep -i "FATAL\|ANR in" | head -20 >> $O/log.txt
adb shell cat /sdcard/Android/data/$P/files/crash.txt >> $O/log.txt
exit 0
