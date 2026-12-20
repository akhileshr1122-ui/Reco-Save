"""Prints the centre "x y" of a node in a uiautomator dump.

find.py dump.xml text            -> node whose text or content-desc equals text
find.py dump.xml --switch text   -> the switch on the same row as that text
"""
import re
import sys
import xml.etree.ElementTree as ET


def centre(b):
    x1, y1, x2, y2 = map(int, re.findall(r"\d+", b))
    return (x1 + x2) // 2, (y1 + y2) // 2


def main():
    args = sys.argv[1:]
    switch = args[1] == "--switch"
    want = args[2] if switch else args[1]
    nodes = list(ET.parse(args[0]).iter("node"))
    hits = [n for n in nodes if n.get("text") == want or n.get("content-desc") == want]
    if not hits:
        sys.exit(1)
    x, y = centre(hits[-1].get("bounds"))
    if switch:
        sws = [n for n in nodes if n.get("checkable") == "true"]
        best = min(sws, key=lambda n: abs(centre(n.get("bounds"))[1] - y), default=None)
        if best is None or abs(centre(best.get("bounds"))[1] - y) > 160:
            sys.exit(1)
        x, y = centre(best.get("bounds"))
    print(x, y)


main()
