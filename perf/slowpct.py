import re, sys
t = open(sys.argv[1]).read()
def n(k):
    m = re.search(k + r": (\d+)", t); return int(m.group(1)) if m else 0
tot = n("Total frames rendered")
if tot:
    ui = n("Number Slow UI thread"); up = n("Number Slow bitmap uploads"); dr = n("Number Slow issue draw commands")
    print(f"    app thread too slow in {100*ui/tot:.0f}% of frames ({ui} of {tot}); picture uploads slow in {up}; drawing too slow in {100*dr/tot:.0f}%")
