#!/usr/bin/env bash
# Scripted tap-through: open an album, open a photo and press every button in the photo viewer, choose photos
# and press every button there, open a video and its trimmer, and every row of the sort sheet.
PKG=com.heurix.glassfold
ACT=$PKG/.MainActivity
R=results; mkdir -p $R/v
log() { echo "$@" | tee -a $R/summary.txt; }
adb() { command adb "$@" < /dev/null; }
crashes=$(adb logcat -b crash -d | grep -c "Process: $PKG")
n=0
check() {
  sleep 1.5
  local c=$(adb logcat -b crash -d | grep -c "Process: $PKG")
  if [ "$c" -gt "$crashes" ]; then
    crashes=$c
    log "  CRASH after: $1"
    adb logcat -b crash -d | grep -A40 "Process: $PKG" | tail -42 | sed 's/^/      /' | tee -a $R/summary.txt
    return 1
  fi
  log "  ok: $1"; return 0
}
shot() { n=$((n+1)); adb exec-out screencap -p > "$R/v/$(printf %02d $n)-$1.png"; }
dump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > /tmp/v.xml; python3 tap/crawl.py /tmp/v.xml > /tmp/v.txt; }
# tap the first thing whose label is $1 (spaces as _); returns 1 if not on screen
tapl() {
  dump
  local line=$(grep -m1 " $1\$" /tmp/v.txt)
  if [ -z "$line" ]; then line=$(grep -m1 -i " .*$1" /tmp/v.txt); fi
  [ -z "$line" ] && { log "  (not on screen: $1)"; return 1; }
  set -- $line; adb shell input tap $1 $2; return 0
}
textxy() { # centre of the first node whose text is $1, clickable or not
  dump
  python3 - "$1" <<'PY'
import sys, re, xml.etree.ElementTree as ET
want = sys.argv[1]
for n in ET.parse("/tmp/v.xml").getroot().iter("node"):
    if (n.get("text") or n.get("content-desc") or "") == want:
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
        print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
}
dismiss() { # close Android's own confirm windows (delete, edit access) by pressing their No button
  for t in 1 2; do
    adb shell uiautomator dump /sdcard/d.xml >/dev/null 2>&1; adb exec-out cat /sdcard/d.xml > /tmp/d.xml
    xy=$(python3 - <<'PY'
import re, xml.etree.ElementTree as ET
try: root = ET.parse("/tmp/d.xml").getroot()
except Exception: raise SystemExit
for n in root.iter("node"):
    if n.get("package") == "com.heurix.glassfold": continue
    t = (n.get("text") or "").strip().lower()
    if t in ("deny", "cancel", "don't allow", "dont allow", "no", "not now"):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds"))); print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
)
    [ -z "$xy" ] && break
    adb shell input tap $xy; sleep 1
  done
}
home() { dismiss; adb shell input keyevent 4; adb shell input keyevent 3; adb shell am force-stop $PKG; adb shell am start -n $ACT >/dev/null; sleep 5; dismiss; }
open_album() { # $1 album name
  home
  local xy=$(textxy "$1"); [ -z "$xy" ] && { log "  (album $1 not found)"; return 1; }
  adb shell input tap $xy; sleep 1.2; check "tap folder $1 (fans out)"
  xy=$(textxy "$1"); [ -n "$xy" ] && adb shell input tap $xy; sleep 1.5; check "tap folder $1 again (opens album)"
  shot album-$1
}
open_first() { # open the first photo or video in the open album
  dump
  # grid tiles: unnamed clickable nodes below the header
  local line=$(awk '$2 > 400 && $3 == "unnamed"' /tmp/v.txt | head -1)
  [ -z "$line" ] && line=$(awk '$2 > 400' /tmp/v.txt | head -1)
  [ -z "$line" ] && { log "  (no photo tile found)"; return 1; }
  set -- $line; adb shell input tap $1 $2; sleep 1.5; check "open first item"; shot viewer
}

log ""
log "Scripted tap-through:"
# 1. Photo viewer buttons
for b in Favourite Share Edit More; do
  open_album Camera; open_first
  if tapl "$b"; then check "viewer > $b"; shot "viewer-$b"; adb shell input keyevent 4; sleep 0.8; fi
  if [ $b = More ]; then
    for m in Rotate Set_as_wallpaper Details; do
      open_album Camera; open_first; tapl More; sleep 1
      tapl "$m" && { check "viewer > More > $m"; shot "more-$m"; }
      adb shell input keyevent 4; sleep 0.5
    done
  fi
  adb shell input keyevent 4; sleep 0.5; adb shell input keyevent 4; sleep 0.5
done
# 2. Choosing photos in an album
open_album Camera
dump; line=$(awk '$2 > 400' /tmp/v.txt | head -1); set -- $line
adb shell input swipe $1 $2 $1 $2 900; check "long press a photo (choose)"; shot choose
for b in Select_all Share Favourite Move Stop_choosing; do
  open_album Camera; dump; line=$(awk '$2 > 400' /tmp/v.txt | head -1); [ -z "$line" ] && continue; set -- $line
  adb shell input swipe $1 $2 $1 $2 900; sleep 1
  tapl "$b" && { check "choose > $b"; shot "choose-$b"; }
  adb shell input keyevent 4; sleep 0.5; adb shell input keyevent 4; sleep 0.5
done
# 3. Video and trimmer: the videos are the newest, so they are the last tiles
open_album Camera; dump; line=$(awk '$2 > 400' /tmp/v.txt | tail -1); set -- $line
adb shell input tap $1 $2; sleep 1.5; check "open a video"
tapl Trim && { check "video > Trim"; shot trim; }
# 4. Album screen header buttons
for b in Add_photos Back_to_albums; do open_album Camera; tapl "$b" && check "album > $b"; done
# 5. Sort sheet rows
for r in Smooth Frosted Full Name,_A_to_Z Newest_first Largest_first Camera_first,_then_newest Smooth; do
  home; tapl Sort_and_hidden_albums; sleep 1
  tapl "$r" && { check "sort sheet > $r"; shot "sheet-$r"; }
  adb shell input keyevent 4; sleep 0.5
done
# 6. Long-press menu on a folder
for m in Open Pin_to_top Hide_album Lock_album; do
  home; xy=$(textxy Camera); adb shell input swipe $xy $xy 900; sleep 1
  tapl "$m" && check "folder menu > $m"
  adb shell input keyevent 4; sleep 0.5
done
# 7. Delete last: Android's own confirm window stays up afterwards
open_album Camera; dump; line=$(awk '$2 > 400' /tmp/v.txt | head -1)
if [ -n "$line" ]; then set -- $line; adb shell input swipe $1 $2 $1 $2 900; sleep 1; tapl Delete && { check "choose > Delete"; shot choose-Delete; }; fi
open_album Camera; open_first && tapl Delete && { check "viewer > Delete"; shot viewer-Delete; }
log "App crashes in the scripted tap-through: $(( $(adb logcat -b crash -d | grep -c "Process: $PKG") ))"
