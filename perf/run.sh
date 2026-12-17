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

  # Opening again, like the user does every day: screenshots straight after the tap.
  adb shell am start -n $ACT >/dev/null
  local t0=$(now)
  sleep 0.3
  adb exec-out screencap -p > $R/$L-1-open-a.png; local a=$(( $(now) - t0 ))
  adb exec-out screencap -p > $R/$L-1-open-b.png; local b=$(( $(now) - t0 ))
  adb exec-out screencap -p > $R/$L-1-open-c.png; local c=$(( $(now) - t0 ))
  sleep 1
  adb exec-out screencap -p > $R/$L-1-open-d.png; local d=$(( $(now) - t0 ))
  log "  screenshots after opening taken at about ${a} ms, ${b} ms, ${c} ms, ${d} ms"

  # Opening again, timed by reading the screen until the album count shows.
  for run in 1 2 3; do
    adb shell am force-stop $PKG; sleep 2
    adb logcat -c
    adb shell am start -n $ACT >/dev/null
    local s=$(now) first="" shown="" seen_empty=no
    for i in $(seq 1 40); do
      local tx=$(header_text)
      [ -z "$first" ] && [ -n "$tx" ] && first="$tx"
      case "$tx" in *'"0 albums'*) seen_empty=yes ;; esac
      if echo "$tx" | grep -q 'text="[1-9]'; then shown=$(( $(now) - s )); break; fi
    done
    local fd=$(adb logcat -d | grep -o "Fully drawn $PKG[^ ]* *+[0-9a-z]*" | head -1)
    log "  open #$run: albums readable after ${shown:-?} ms (screen read every ~1 s) | showed \"0 albums\" first: $seen_empty | $first ${fd:+| $fd}"
  done

  # Scrolling: wait for the full scan, then fling down and up, twice.
  sleep 12
  for round in 1 2; do
    adb shell dumpsys gfxinfo $PKG reset >/dev/null
    for i in $(seq 1 12); do adb shell input swipe $X $((H * 78 / 100)) $X $((H * 28 / 100)) 120; sleep 0.45; done
    [ $round = 1 ] && adb exec-out screencap -p > $R/$L-2-scrolled.png
    for i in $(seq 1 12); do adb shell input swipe $X $((H * 28 / 100)) $X $((H * 78 / 100)) 120; sleep 0.45; done
    adb shell dumpsys gfxinfo $PKG > $R/$L-gfx-$round.txt
    log "  scroll round $round ($([ $round = 1 ] && echo 'pictures loading for the first time' || echo 'second pass')):"
    gfx_summary $R/$L-gfx-$round.txt | tee -a $R/summary.txt
  done
  adb exec-out screencap -p > $R/$L-3-top.png
}

measure old.apk old-2.1
measure new.apk new
log ""
log "done"
