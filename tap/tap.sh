#!/usr/bin/env bash
# Tap test: taps every button, folder, photo and menu entry it can find, two screens deep, then random taps.
set -u
PKG=com.heurix.glassfold
ACT=$PKG/.MainActivity
R=results; mkdir -p $R/shots
log() { echo "$@" | tee -a $R/summary.txt; }
# adb must not read from the lists the loops below are reading.
adb() { command adb "$@" < /dev/null; }
adb wait-for-device
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent 82
log "Android $(adb shell getprop ro.build.version.release | tr -d '\r')"
(cd lib && tar -cf /tmp/l.tar .); adb push /tmp/l.tar /sdcard/l.tar >/dev/null; adb shell "cd /sdcard && tar -xf l.tar && rm l.tar"
adb shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null 2>&1
sleep 15
adb install -r -g new.apk >/dev/null || log "install failed"
adb shell appops set $PKG MANAGE_MEDIA allow >/dev/null 2>&1
adb logcat -c; adb logcat -b crash -c
crashes=0
check() { # $1 = what was just done
  sleep 1.2
  local c=$(adb logcat -b crash -d | grep -c "FATAL EXCEPTION")
  if [ "$c" -gt "$crashes" ]; then
    crashes=$c
    log "CRASH after: $1"
    adb logcat -b crash -d | awk '/FATAL EXCEPTION/{n++} n=='"$c"'' | head -60 | sed 's/^/    /' | tee -a $R/summary.txt
    adb shell am start -n $ACT >/dev/null; sleep 4
    return 1
  fi
  return 0
}
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > $1; }
home() { adb shell am force-stop $PKG; adb shell am start -n $ACT >/dev/null; sleep 5; }

home; check "opening the app"
if [ -f old.apk ] && [ "${OLD:-0}" = 1 ]; then
  log "=== Gallery X 2.3 (the version that crashed) ==="
  adb uninstall $PKG >/dev/null 2>&1; adb install -r -g old.apk >/dev/null; home
  bash tap/viewer.sh
  log "=== Gallery X 2.3.1 (fixed) ==="
  adb uninstall $PKG >/dev/null 2>&1; adb install -r -g new.apk >/dev/null; home
fi
bash tap/viewer.sh

dump /tmp/home.xml; python3 tap/crawl.py /tmp/home.xml > /tmp/home.txt
log "Home screen: $(wc -l < /tmp/home.txt) things to tap"
if [ "${CRAWL:-0}" = 1 ]; then
i=0
while read -r x y label; do
  i=$((i+1))
  home
  adb shell input tap $x $y; check "home > tap $label" || continue
  adb exec-out screencap -p > "$R/shots/h$i-$label.png"
  dump /tmp/s1.xml; python3 tap/crawl.py /tmp/s1.xml > /tmp/s1.txt
  j=0
  while read -r x2 y2 l2; do
    j=$((j+1)); [ $j -gt 16 ] && break
    home; adb shell input tap $x $y; sleep 1
    adb shell input tap $x2 $y2; check "home > $label > tap $l2" || continue
    # One screen deeper for the first folders and buttons: every option on the screen that opened.
    if [ $i -le 8 ] && [ $j -le 5 ]; then
      adb exec-out screencap -p > "$R/shots/h$i-$j-$l2.png"
      dump /tmp/s2.xml; python3 tap/crawl.py /tmp/s2.xml | head -18 > /tmp/s2.txt
      while read -r x3 y3 l3; do
        adb shell input tap $x3 $y3; check "home > $label > $l2 > tap $l3" || break
        adb shell input keyevent 4; sleep 0.6
        # if Back left the screen, step in again
        dump /tmp/s3.xml
        if ! grep -q "$(head -c 0 /dev/null)" /tmp/s3.xml; then :; fi
        if [ "$(python3 tap/crawl.py /tmp/s3.xml | wc -l)" -ne "$(wc -l < /tmp/s2.txt | tr -d ' ')" ] && ! python3 tap/crawl.py /tmp/s3.xml | grep -q " $l3$"; then
          home; adb shell input tap $x $y; sleep 1; adb shell input tap $x2 $y2; sleep 1.2
        fi
      done < /tmp/s2.txt
    fi
  done < /tmp/s1.txt
  home; adb shell input swipe $x $y $x $y 900; check "home > long press $label"
done < /tmp/home.txt
fi

# Settings sheet: tap each Look and sort entry
log "Random taps (monkey):"
for seed in 11 22 33; do
  home
  adb shell monkey -p $PKG -s $seed --pct-touch 60 --pct-motion 20 --pct-nav 0 --pct-majornav 5 --pct-syskeys 5 --pct-appswitch 0 --throttle 150 --ignore-crashes --ignore-timeouts -v 800 > $R/monkey-$seed.txt 2>&1
  check "monkey seed $seed" || true
done
log "Gallery X crashes in the whole test: $(adb logcat -b crash -d | grep -c "Process: $PKG")"
log "Crashes seen in total (any app): $(adb logcat -b crash -d | grep -c 'FATAL EXCEPTION')"
adb logcat -b crash -d > $R/crash-log.txt
log "done"
