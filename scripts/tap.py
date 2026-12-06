# Print "x y" centre of the first UI node whose text contains the given words.
import re, sys
xml = open(sys.argv[1], encoding="utf-8").read()
want = sys.argv[2]
for m in re.finditer(r'<node [^>]*?text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
    if want in m.group(1):
        x1, y1, x2, y2 = map(int, m.groups()[1:])
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
