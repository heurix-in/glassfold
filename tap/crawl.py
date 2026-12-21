"""Lists tappable things on the current screen from a uiautomator dump: one line 'x y label' each."""
import sys, re, xml.etree.ElementTree as ET
try:
    root = ET.parse(sys.argv[1]).getroot()
except Exception:
    sys.exit(0)
seen = set()
for n in root.iter("node"):
    if n.get("package") != "com.heurix.glassfold": continue
    if n.get("clickable") != "true" and n.get("long-clickable") != "true": continue
    m = re.findall(r"\d+", n.get("bounds", ""))
    if len(m) != 4: continue
    x1, y1, x2, y2 = map(int, m)
    if x2 - x1 < 8 or y2 - y1 < 8: continue
    x, y = (x1 + x2) // 2, (y1 + y2) // 2
    label = (n.get("content-desc") or n.get("text") or "").strip().replace(" ", "_")[:40] or "unnamed"
    # also look one level down for a label
    if label == "unnamed":
        for c in n.iter("node"):
            t = (c.get("content-desc") or c.get("text") or "").strip()
            if t: label = t.replace(" ", "_")[:40]; break
    key = (x // 20, y // 20)
    if key in seen: continue
    seen.add(key)
    print(x, y, label)
