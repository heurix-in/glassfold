"""Small photo library for the tap test: 6 albums of 12 photos, one with two short videos."""
import os, sys, random, subprocess
from PIL import Image, ImageDraw
out = sys.argv[1]
def make(path, w, h, seed):
    r = random.Random(seed); img = Image.new("RGB", (w, h)); d = ImageDraw.Draw(img)
    c1 = [r.randint(0, 255) for _ in range(3)]; c2 = [r.randint(0, 255) for _ in range(3)]
    for y in range(0, h, 8):
        t = y / h; d.rectangle([0, y, w, y + 8], fill=tuple(int(c1[i] * (1 - t) + c2[i] * t) for i in range(3)))
    for _ in range(10):
        x, y = r.randint(0, w), r.randint(0, h); s = r.randint(w // 20, w // 4)
        d.ellipse([x - s, y - s, x + s, y + s], fill=tuple(r.randint(0, 255) for _ in range(3)))
    img.save(path, "JPEG", quality=85)
albums = ["DCIM/Camera", "Pictures/Screenshots", "Pictures/Family", "Pictures/Trips", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images", "WhatsApp/Media/WhatsApp Images"]
for a, name in enumerate(albums):
    os.makedirs(f"{out}/{name}", exist_ok=True)
    for k in range(12):
        make(f"{out}/{name}/IMG_{a}_{k:02d}.jpg", 1600, 1200, a * 100 + k)
for k in range(2):
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "lavfi", "-i", f"testsrc=duration=3:size=640x360:rate=24",
                    "-pix_fmt", "yuv420p", f"{out}/DCIM/Camera/VID_{k}.mp4"], check=True)
