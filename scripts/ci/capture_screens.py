#!/usr/bin/env python3
"""Capture what Momo Subtitle actually looks like on a running emulator.

Dumps the UI hierarchy with uiautomator, finds each bottom-bar tab by its
visible label, taps its centre, and screenshots the result. Written for CI so
the run leaves pictures a human can look at instead of a green tick.

Usage: capture_screens.py [output-dir]
Exits 0 even when a screen cannot be found: the screenshots that did work are
still worth uploading.
"""

import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

OUT = sys.argv[1] if len(sys.argv) > 1 else "screenshots"
TABS = ["Models", "Settings", "Home"]
BOUNDS = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")


def adb(*args):
    return subprocess.run(["adb", *args], capture_output=True, text=True)


def screencap(name):
    path = os.path.join(OUT, name)
    with open(path, "wb") as handle:
        result = subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=handle)
    if result.returncode == 0 and os.path.getsize(path) > 0:
        print(f"captured {path} ({os.path.getsize(path)} bytes)")
    else:
        print(f"failed to capture {path}")


def ui_xml():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    return adb("shell", "cat", "/sdcard/ui.xml").stdout


def centre_of(xml, label):
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return None
    for node in root.iter("node"):
        text = (node.get("text") or "").strip()
        if text.lower() != label.lower():
            continue
        match = BOUNDS.match(node.get("bounds") or "")
        if not match:
            continue
        x1, y1, x2, y2 = (int(v) for v in match.groups())
        return (x1 + x2) // 2, (y1 + y2) // 2
    return None


def main():
    os.makedirs(OUT, exist_ok=True)
    time.sleep(2)
    screencap("01-home.png")

    xml = ui_xml()
    with open(os.path.join(OUT, "01-home-ui.xml"), "w", encoding="utf-8") as handle:
        handle.write(xml)

    for index, tab in enumerate(TABS, start=2):
        xml = ui_xml()
        point = centre_of(xml, tab)
        if point is None:
            print(f"tab '{tab}' not on screen, skipping")
            continue
        adb("shell", "input", "tap", str(point[0]), str(point[1]))
        time.sleep(2)
        screencap(f"{index:02d}-{tab.lower()}.png")


if __name__ == "__main__":
    main()
