"""Reads the speed-test output: when the folders first appear in the screenshots, and how long each frame
took on the app's own thread versus drawing, from Android's frame stats."""
import sys, glob, statistics, re
from PIL import Image, ImageStat

def folders_visible(path):
    # Folders are big colourful shapes; the empty or loading screen is a flat light background.
    im = Image.open(path).convert("RGB")
    w, h = im.size
    top = im.crop((0, int(h * 0.05), w, int(h * 0.12)))
    box = im.crop((0, int(h * 0.2), w, int(h * 0.95)))
    light_header = sum(ImageStat.Stat(top).mean) / 3 > 200
    return light_header and sum(ImageStat.Stat(box).stddev) / 3 > 25

def frames(label):
    out = []
    for p in sorted(glob.glob(f"results/frames/{label}-run*-f*.png")):
        m = re.search(r"run(\d+)-f(\d+)-(-?\d+)ms", p)
        out.append((int(m.group(1)), int(m.group(3)), folders_visible(p)))
    for run in sorted({r for r, _, _ in out}):
        seq = [(t, v) for r, t, v in out if r == run]
        first = next((t for t, v in seq if v), None)
        last_blank = max((t for t, v in seq if not v and (first is None or t < first)), default=None)
        print(f"  open #{run}: folders first seen in the screenshot taken at {first} ms"
              f" (last screenshot without them: {last_blank} ms)")

def framestats(path):
    rows, head = [], None
    for line in open(path):
        line = line.strip()
        if line.startswith("Flags,"):
            head = line.rstrip(",").split(",")
            continue
        if head and re.match(r"^\d+,", line):
            v = line.rstrip(",").split(",")
            if len(v) >= len(head):
                d = dict(zip(head, map(int, v)))
                if d["Flags"] == 0:
                    rows.append(d)
    if not rows:
        return None
    ui = [(r["SyncQueued"] - r["IntendedVsync"]) / 1e6 for r in rows]
    rt = [(r["FrameCompleted"] - r["SyncStart"]) / 1e6 for r in rows]
    q = lambda a, p: sorted(a)[min(len(a) - 1, int(len(a) * p))]
    return len(rows), statistics.median(ui), q(ui, 0.9), statistics.median(rt), q(rt, 0.9)

label = sys.argv[1]
frames(label)
for f in sorted(glob.glob(f"results/{label}-framestats-*.txt")):
    r = framestats(f)
    if r:
        print(f"  {f.split('-')[-1][:-4]}: last {r[0]} frames: app thread median {r[1]:.1f} ms (90% under {r[2]:.1f} ms),"
              f" drawing median {r[3]:.1f} ms (90% under {r[4]:.1f} ms)")
