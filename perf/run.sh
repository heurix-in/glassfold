#!/usr/bin/env bash
# Speed test on the emulator: old Gallery X (2.1) against the new build, same fake photo library.
set -u
PKG=com.heurix.glassfold
ACT=$PKG/.MainActivity
R=results
mkdir -p $R
log() { echo "$@" | tee -a $R/summary.txt; }
now() { date +%s%3N; }

adb wait-for-device
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent 82
SIZE=$(adb shell wm size | tr -d '\r' | awk '{print $3}' | tail -1)
W=${SIZE%x*}; H=${SIZE#*x}; X=$((W / 2))
log "Emulator: Android $(adb shell getprop ro.build.version.release | tr -d '\r'), screen $SIZE"

count_media() { adb shell content query --uri content://media/external/images/media --projection _id 2>/dev/null | grep -c '^Row' ; }
scan() {
  adb shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null 2>&1
  local want=$1 last=-1 n=0 i
  for i in $(seq 1 90); do
    n=$(count_media)
    [ "$n" -ge "$want" ] && break
    sleep 4
  done
  log "  photos Android knows about: $n"
}

log "Putting the test photos on the emulator"
adb push photos/tiny/DCIM /sdcard/ >/dev/null
adb push photos/tiny/Pictures /sdcard/ >/dev/null
scan 6060
sleep 2
adb push photos/big/DCIM /sdcard/ >/dev/null
adb push photos/big/Pictures /sdcard/ >/dev/null
scan 7676
sleep 2
adb shell mkdir -p /sdcard/Android/media/com.whatsapp
adb push "photos/tiny/late/Android/media/com.whatsapp/WhatsApp" /sdcard/Android/media/com.whatsapp/ >/dev/null
adb push "photos/big/late/Android/media/com.whatsapp/WhatsApp" /sdcard/Android/media/com.whatsapp/ >/dev/null
adb push "photos/tiny/late/WhatsApp" /sdcard/ >/dev/null
adb push "photos/big/late/WhatsApp" /sdcard/ >/dev/null
scan 7718

header_text() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  adb shell cat /sdcard/u.xml 2>/dev/null | grep -o 'text="[0-9,]* albums\? · [0-9,]* items"' | head -1
}

gfx_summary() {
  grep -E "Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile|Number Slow UI thread|Number Slow bitmap uploads|Number Frozen frames" "$1" | head -9 | sed 's/^/    /'
}

measure() {
  local apk=$1 L=$2
  log ""
  log "=== $L ==="
  adb uninstall $PKG >/dev/null 2>&1
  adb install -r -g "$apk" >/dev/null || { log "install failed"; return; }
  adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE $PKG/androidx.profileinstaller.ProfileInstallReceiver >/dev/null 2>&1
  sleep 3
  adb shell cmd package compile -f -m speed-profile $PKG >/dev/null 2>&1
  adb shell am force-stop $PKG

  # First ever open: reads everything, then (new build) saves the album list.
  adb shell am start -n $ACT >/dev/null
  sleep 30
  adb exec-out screencap -p > $R/$L-0-first-open.png
  adb shell am force-stop $PKG
  sleep 2

  # Opening again, like the user does every day: a burst of screenshots straight after the tap, three times.
  mkdir -p $R/frames
  for run in 1 2 3; do
    adb shell am force-stop $PKG; sleep 3
    adb logcat -c
    if [ $run = 1 ] && [ "$L" = new ]; then
      # Where is the app's main thread during the first-frame stall? Dump its stack 0.6 s in.
      adb root >/dev/null 2>&1; sleep 2; adb wait-for-device
      adb shell rm -f /data/anr/trace_* 2>/dev/null
      adb shell am start -n $ACT >/dev/null
      sleep 0.6
      adb shell 'kill -3 $(pidof com.heurix.glassfold)'
      sleep 3
      adb shell 'cat $(ls -t /data/anr/trace_* | head -1)' > $R/stack-new.txt 2>&1
      log "  main thread 0.6 s after opening:"
      awk '/^"main"/{p=1} p&&/^$/{exit} p' $R/stack-new.txt | head -45 | sed 's/^/    /' | tee -a $R/summary.txt
      adb shell am force-stop $PKG; sleep 3; adb logcat -c
    fi
    adb shell am start -n $ACT >/dev/null
    local t0=$(now)
    for f in $(seq -w 1 14); do
      adb exec-out screencap -p > $R/frames/tmp.png
      mv $R/frames/tmp.png "$R/frames/$L-run$run-f$f-$(( $(now) - t0 ))ms.png"
    done
    sleep 4
    log "  open #$run log:"
    adb logcat -d | grep -E "GalleryX|Displayed $PKG|Fully drawn $PKG" | sed -E 's/^.*(GalleryX|Displayed|Fully drawn)/\1/' | sed 's/^/    /' | tee -a $R/summary.txt
  done
  python3 perf/analyze.py $L | tee -a $R/summary.txt

  # Scrolling: wait for the full scan, then fling down and up, twice.
  sleep 10
  for round in 1 2; do
    adb shell dumpsys gfxinfo $PKG reset >/dev/null
    for i in $(seq 1 12); do adb shell input swipe $X $((H * 78 / 100)) $X $((H * 28 / 100)) 120; sleep 0.45; done
    [ $round = 1 ] && adb exec-out screencap -p > $R/$L-2-scrolled.png
    for i in $(seq 1 12); do adb shell input swipe $X $((H * 28 / 100)) $X $((H * 78 / 100)) 120; sleep 0.45; done
    adb shell dumpsys gfxinfo $PKG framestats > $R/$L-framestats-round$round.txt
    adb shell dumpsys gfxinfo $PKG > $R/$L-gfx-$round.txt
    log "  scroll round $round ($([ $round = 1 ] && echo 'pictures loading for the first time' || echo 'second pass')):"
    gfx_summary $R/$L-gfx-$round.txt | tee -a $R/summary.txt
  done
  python3 perf/analyze.py $L | grep "frames: app thread" | tee -a $R/summary.txt
  adb exec-out screencap -p > $R/$L-3-top.png
}

measure old.apk old-2.1
measure new.apk new
log ""
log "done"
