#!/usr/bin/env bash
set -u
adb() { timeout ${AT:-60} "$(type -P adb)" "$@" </dev/null; }
PKG=dev.anilbeesetti.nextplayer.mod69; mkdir -p out
for k in $(seq 60); do adb shell 'mkdir -p /sdcard/Movies/many /sdcard/Movies/cloud && touch /sdcard/Movies/ok' >/dev/null 2>&1 && break; sleep 3; done
for k in 1 2 3 4 5; do adb push s/small.mp4 /sdcard/Movies/many/v0000.mp4 && break; sleep 10; done
adb push s/small.mp4 /sdcard/Movies/many/v0000.mp4 >/dev/null
AT=600 adb shell 'cd /sdcard/Movies/many; i=1; while [ $i -lt 1500 ]; do cp v0000.mp4 v$(printf %04d $i).mp4; i=$((i+1)); done; ls | wc -l'
AT=600 adb shell 'for d in 1 2 3 4 5 6 7 8 9 10; do mkdir -p /sdcard/Movies/f$d; i=0; while [ $i -lt 50 ]; do cp /sdcard/Movies/many/v0000.mp4 /sdcard/Movies/f$d/a$i.mp4; i=$((i+1)); done; done'
adb push s/big.mp4 /sdcard/Movies/cloud/ >/dev/null; adb push s/big.mkv /sdcard/Movies/cloud/ >/dev/null
AT=300 adb shell "content call --method scan_volume --uri content://media --arg external_primary" >/dev/null 2>&1; sleep 60
adb shell "content query --uri content://media/external/video/media --projection _id" | wc -l
adb logcat -G 16M
ID=$(adb shell "content query --uri content://media/external/video/media --projection _id:_data" | grep many/v0700 | sed 's/.*_id=\([0-9]*\),.*/\1/')
P=$PKG/dev.anilbeesetti.nextplayer.feature.player.PlayerActivity
start() { adb shell am force-stop $PKG; sleep 3; adb logcat -c; adb shell "log -t Perf69 GO; am start -W $*" | grep -E "TotalTime|Error"; }
play() { n=$1; shift; echo "$V $n"; for i in 1 2 3; do start "$@"; sleep ${W:-12}; adb logcat -d -v epoch | grep -E "Perf69|Rendered first|FATAL|Player error|AndroidRuntime" | head -60 > out/$V-$n$R$i.txt; done; adb exec-out screencap -p > out/$V-$n.png; }
for R in 1 2; do for V in old new; do
 adb uninstall $PKG >/dev/null 2>&1; AT=200 adb install -g apks/apk-$V/*.apk; adb shell appops set $PKG MANAGE_EXTERNAL_STORAGE allow
 AT=300 adb shell cmd package compile -m speed-profile -f $PKG
 LA=$(adb shell cmd package resolve-activity --brief $PKG | tail -1); start -n $LA; sleep 25
 for i in 1 2 3 4 5; do echo "$V home $i"; start -n $LA; sleep 8; adb logcat -d -v epoch | grep -E "Perf69|Displayed.*nextplayer|ActivityTaskManager: START.*nextplayer" | head -20 > out/$V-home$R$i.txt; done; adb exec-out screencap -p > out/$V-home.png
 W=20 play local -a android.intent.action.VIEW -n $P -d content://media/external/video/media/$ID
 if [ $R = 1 ]; then play cloudmp4 -a android.intent.action.VIEW -n $P -d content://slow69.docs/document/big.mp4
 play cloudmkv -a android.intent.action.VIEW -n $P -d content://slow69.docs/document/big.mkv; fi
done; done
for V in old new; do
python3 - "$V" <<'PY'
import sys,glob,re,statistics as st
v=sys.argv[1]
def t(l): return float(re.search(r'(\d+\.\d+)',l).group(1))
for k,mark in (('home','home '),('local','Rendered first'),('cloudmp4','Rendered first'),('cloudmkv','Rendered first')):
    r=[]
    for f in sorted(glob.glob(f'out/{v}-{k}[0-9]*.txt')):
        L=open(f).read().splitlines(); go=[t(l) for l in L if ' GO' in l]
        m=[t(l) for l in L if mark in l and not ('home 0 0' in l)]
        r.append(round(m[0]-go[0],2) if go and m else None)
        if k.startswith('cloud'): r[-1]=(r[-1], sum('cloud open' in l and (not m or t(l)<m[0]) for l in L), sum('cloud jump' in l and (not m or t(l)<m[0]) for l in L))
    print('RESULT',v,k,r)
PY
done
grep -h "FATAL\|Player error" out/*.txt | head
exit 0
