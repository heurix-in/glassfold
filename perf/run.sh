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
# Phone-like screen: about 384 dp wide, so two folders to a row as on a real phone.
adb shell wm size 720x1560
adb shell wm density 300
sleep 2
SIZE=$(adb shell wm size | tr -d '\r' | awk '{print $3}' | tail -1)
W=${SIZE%x*}; H=${SIZE#*x}; X=$((W / 2))
log "Emulator: Android $(adb shell getprop ro.build.version.release | tr -d '\r'), screen $SIZE"

count_media() { adb shell content query --uri content://media/external/images/media --projection _id 2>/dev/null | grep -c '^Row' ; }
scan() {
  adb shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null 2>&1
  local want=$1 last=-1 n=0 i
  for i in $(seq 1 240); do
    n=$(count_media)
    [ "$n" -ge "$want" ] && break
    sleep 5
  done
  log "  photos Android knows about: $n"
}

log "Putting the test photos on the emulator"
push_tree() { # $1 = local folder holding DCIM/Pictures/...; copied as one tar file, unpacked on the phone
  (cd "$1" && tar -cf /tmp/p.tar .)
  adb push /tmp/p.tar /sdcard/p.tar >/dev/null
  adb shell "cd /sdcard && tar -xf p.tar && rm p.tar"
}
mkdir -p /tmp/t1 /tmp/t2
cp -r photos/tiny/DCIM photos/tiny/Pictures /tmp/t1/
push_tree /tmp/t1
scan 33000
sleep 2
cp -r photos/big/DCIM photos/big/Pictures /tmp/t2/
push_tree /tmp/t2
scan 34600
mkdir -p /tmp/t3/Android/media/com.whatsapp /tmp/t3/WhatsApp
cp -r photos/tiny/late/Android/media/com.whatsapp/WhatsApp photos/big/late/Android/media/com.whatsapp/WhatsApp /tmp/t3/Android/media/com.whatsapp/ 2>/dev/null
cp -r photos/tiny/late/WhatsApp/* photos/big/late/WhatsApp/* /tmp/t3/WhatsApp/ 2>/dev/null
push_tree /tmp/t3
scan 34688

header_text() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
  adb shell cat /sdcard/u.xml 2>/dev/null | grep -o 'text="[0-9,]* albums\? · [0-9,]* items"' | head -1
}

gfx_summary() {
  grep -E "Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile|Number Slow UI thread|Number Slow bitmap uploads|Number Frozen frames" "$1" | head -9 | sed 's/^/    /'
}

set_look() { # $1 = Smooth, Frosted or Full
  adb root >/dev/null 2>&1; sleep 2; adb wait-for-device
  local d=/data/data/$PKG/shared_prefs f=/data/data/$PKG/shared_prefs/library.xml
  adb shell "mkdir -p $d; if [ -f $f ]; then sed -i 's#</map>#<string name=\"look\">$1</string></map>#' $f; else echo '<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?><map><string name=\"look\">$1</string></map>' > $f; fi; chown -R \$(stat -c %u:%g /data/data/$PKG) $d; restorecon -R $d"
  adb shell cat $f | tee -a $R/summary.txt
}

measure() {
  local apk=$1 L=$2 glass=${3:-}
  log ""
  log "=== $L ==="
  adb uninstall $PKG >/dev/null 2>&1
  adb install -r -g "$apk" >/dev/null || { log "install failed"; return; }
  adb shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE $PKG/androidx.profileinstaller.ProfileInstallReceiver >/dev/null 2>&1
  sleep 3
  adb shell cmd package compile -f -m speed-profile $PKG >/dev/null 2>&1
  adb shell am force-stop $PKG

  # First ever open: reads all ~35,000 photos, then saves the album list.
  adb shell am start -n $ACT >/dev/null
  sleep 60
  adb exec-out screencap -p > $R/$L-0-first-open.png
  adb shell am force-stop $PKG
  [ -n "$glass" ] && set_look $glass
  sleep 2

  # Open again, as on any normal day.
  adb logcat -c
  adb shell am start -n $ACT >/dev/null
  sleep 8
  log "  open log:"
  adb logcat -d | grep -E "GalleryX|Displayed $PKG|Fully drawn $PKG" | sed -E 's/^.*(GalleryX|Displayed|Fully drawn)/\1/' | sed 's/^/    /' | tee -a $R/summary.txt
  adb exec-out screencap -p > $R/$L-1-opened.png

  # Scrolling the albums: fling down and back up, twice.
  sleep 10
  adb logcat -c
  for round in 1 2; do
    adb shell dumpsys gfxinfo $PKG reset >/dev/null
    for i in $(seq 1 12); do adb shell input swipe $X $((H * 78 / 100)) $X $((H * 28 / 100)) 120; sleep 0.45; done
    [ $round = 1 ] && adb exec-out screencap -p > $R/$L-2-scrolled.png
    for i in $(seq 1 12); do adb shell input swipe $X $((H * 28 / 100)) $X $((H * 78 / 100)) 120; sleep 0.45; done
    adb shell dumpsys gfxinfo $PKG framestats > $R/$L-framestats-round$round.txt
    adb shell dumpsys gfxinfo $PKG > $R/$L-gfx-$round.txt
    log "  scroll round $round ($([ $round = 1 ] && echo 'pictures loading for the first time' || echo 'second pass')):"
    gfx_summary $R/$L-gfx-$round.txt | tee -a $R/summary.txt
    python3 perf/slowpct.py $R/$L-gfx-$round.txt | tee -a $R/summary.txt
  done
  adb logcat -d > $R/$L-scroll-logcat.txt
  log "  photo rescans while scrolling: $(grep -c 'full scan' $R/$L-scroll-logcat.txt)"
  local P=$(adb shell pidof $PKG | tr -d '\r')
  log "  app memory clean-ups (GC) while scrolling: $(grep " $P " $R/$L-scroll-logcat.txt | grep -c 'GC freed')"
  python3 perf/analyze.py $L | grep "frames: app thread" | tee -a $R/summary.txt
  adb exec-out screencap -p > $R/$L-3-top.png
}

measure old.apk old-2.2
measure new.apk new-2.3-smooth
measure new.apk new-2.3-frosted Frosted
log ""
log "done"
