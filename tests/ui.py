# Helpers over a uiautomator dump.
#   ui.py find <xml> <text>            -> "x y" centre of first node whose text/desc contains text
#   ui.py has  <xml> <text>            -> exit 0 if any node contains text
#   ui.py bounds <xml> <class-suffix>  -> "l t r b" of first node of that class
#   ui.py map <xml-rx> <tx-w> <tx-h> <x> <y> -> R tap point for phone point (x,y)
import re, sys
def nodes(path):
    xml = open(path, encoding="utf-8", errors="ignore").read()
    for m in re.finditer(r'<node ([^>]*)>', xml):
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', m.group(1)))
        b = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', a.get("bounds", ""))
        if b: a["_b"] = tuple(map(int, b.groups()))
        yield a
cmd = sys.argv[1]
if cmd == "find":
    for a in nodes(sys.argv[2]):
        if "_b" in a and (sys.argv[3] in a.get("text", "") or sys.argv[3] in a.get("content-desc", "")):
            l, t, r, b = a["_b"]; print((l + r) // 2, (t + b) // 2); break
elif cmd == "has":
    sys.exit(0 if any(sys.argv[3] in a.get("text", "") + a.get("content-desc", "") for a in nodes(sys.argv[2])) else 1)
elif cmd == "bounds":
    for a in nodes(sys.argv[2]):
        if (a.get("class", "").endswith(sys.argv[3]) or (sys.argv[3] == "SurfaceView" and a.get("content-desc") == "carlink-video")) and "_b" in a:
            print(*a["_b"]); break
elif cmd == "map":
    s = None
    for a in nodes(sys.argv[2]):
        if (a.get("class", "").endswith("SurfaceView") or a.get("content-desc") == "carlink-video") and "_b" in a: s = a["_b"]; break
    if s:
        tw, th, x, y = map(float, sys.argv[3:7]); l, t, r, b = s
        print(int(l + (r - l) * x / tw), int(t + (b - t) * y / th))
