"""Makes a fake photo library for the speed test: 100 albums, big photos on top, many small ones behind,
plus two albums that are both called "WhatsApp Images" in different places."""
import os, shutil, sys, random
from PIL import Image, ImageDraw

out = sys.argv[1]
random.seed(7)

def make(path, w, h, seed):
    r = random.Random(seed)
    img = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(img)
    c1 = [r.randint(0, 255) for _ in range(3)]
    c2 = [r.randint(0, 255) for _ in range(3)]
    for y in range(0, h, 8):
        t = y / h
        d.rectangle([0, y, w, y + 8], fill=tuple(int(c1[i] * (1 - t) + c2[i] * t) for i in range(3)))
    for _ in range(14):
        x, y = r.randint(0, w), r.randint(0, h)
        s = r.randint(w // 20, w // 4)
        d.ellipse([x - s, y - s, x + s, y + s], fill=tuple(r.randint(0, 255) for _ in range(3)))
    img.save(path, "JPEG", quality=82)

os.makedirs(f"{out}/base", exist_ok=True)
bigs = []
for i in range(16):
    p = f"{out}/base/big{i}.jpg"; make(p, 3000, 2250, i); bigs.append(p)
smalls = []
for i in range(8):
    p = f"{out}/base/small{i}.jpg"; make(p, 160, 120, 100 + i); smalls.append(p)

def fill(folder, n_small, n_big, tag):
    os.makedirs(f"{out}/tiny/{folder}", exist_ok=True)
    os.makedirs(f"{out}/big/{folder}", exist_ok=True)
    for k in range(n_small):
        shutil.copy(smalls[k % len(smalls)], f"{out}/tiny/{folder}/s_{tag}_{k:03d}.jpg")
    for k in range(n_big):
        shutil.copy(bigs[(k + hash(tag)) % len(bigs)], f"{out}/big/{folder}/IMG_{tag}_{k:03d}.jpg")

fill("DCIM/Camera", 330, 16, "cam")
for a in range(1, 101):
    fill(f"Pictures/Album {a:03d}", 330, 16, f"a{a:03d}")
# Two albums with the same name, in two places (newest, so they sit near the top).
fill("late/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images", 20, 8, "wa1")
fill("late/WhatsApp/Media/WhatsApp Images", 10, 4, "wa2")
