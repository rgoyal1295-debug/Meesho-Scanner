import re, subprocess, sys
xml = open(sys.argv[1]).read()
WORDS = {"No thanks", "No, thanks", "Got it", "Skip", "Wait", "Not now", "Maybe later"}
for m in re.finditer(r'<node [^>]*>', xml):
    t = m.group(0)
    txt = re.search(r'text="([^"]*)"', t)
    b = re.search(r'bounds="\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]"', t)
    if txt and b and txt.group(1) in WORDS:
        x1, y1, x2, y2 = map(int, b.groups())
        subprocess.run(["adb", "shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2)])
        print("tapped", txt.group(1)); sys.exit(0)
sys.exit(1)
