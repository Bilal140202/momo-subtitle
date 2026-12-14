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
TABS = ["Settings", "Models", "Home"]  # Settings first: its icon only exists on Home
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


def ui_xml(attempts=4):
    """The UI hierarchy, retried.

    After a screen-size override the first dumps can come back empty or
    half-written, which is why the Settings and Models shots were missing from
    the API 35 run. Try a few times before giving up.
    """
    last = ""
    for _ in range(attempts):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        last = adb("shell", "cat", "/sdcard/ui.xml").stdout
        try:
            root = ET.fromstring(last)
        except ET.ParseError:
            time.sleep(2)
            continue
        if any(True for _ in root.iter("node")):
            return last
        time.sleep(2)
    return last


def centre_of(xml, label, by_description=False):
    """Centre of the node carrying this label.

    Settings left the bottom bar for a header icon, so it is found by its
    content description rather than by a visible tab label.
    """
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return None
    for node in root.iter("node"):
        if by_description:
            text = (node.get("content-desc") or "").strip()
        else:
            text = (node.get("text") or "").strip()
        if text.lower() != label.lower():
            continue
        match = BOUNDS.match(node.get("bounds") or "")
        if not match:
            continue
        x1, y1, x2, y2 = (int(v) for v in match.groups())
        return (x1 + x2) // 2, (y1 + y2) // 2
    return None


def open_drawer():
    """Go home and open the app drawer, where the icon is drawn at 48dp."""
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(3)
    size = adb("shell", "wm", "size").stdout.strip().split(":")[-1].strip()
    width, height = (int(value) for value in size.split("x"))
    adb(
        "shell", "input", "swipe",
        str(width // 2), str(int(height * 0.8)),
        str(width // 2), str(int(height * 0.2)), "400",
    )
    time.sleep(3)


def capture_launcher():
    """The launcher icon as the device draws it, at the size a person sees.

    This is the launcher's rendering of our resources, not our own UI, so it is
    best effort: a launcher that will not open its drawer just leaves the shot out.
    """
    try:
        open_drawer()
        screencap("00-launcher.png")
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
    except Exception as exc:  # noqa: BLE001 - never fail the run over a screenshot
        print(f"launcher capture skipped: {exc}")


def capture_themed_launcher():
    """The themed-icon rendering, where this image can produce one.

    Android 13+ recolors the monochrome layer from the wallpaper. That is a
    launcher feature, not an app one, so a leg that cannot do it leaves the frame
    out and says why in a file next to the others instead of failing quietly.
    """
    note = os.path.join(OUT, "00-launcher-themed.SKIPPED.txt")
    try:
        sdk = int(adb("shell", "getprop", "ro.build.version.sdk").stdout.strip() or 0)
        if sdk < 33:
            raise RuntimeError(f"API {sdk} predates themed icons, which need 33")
        package = None
        for line in adb("shell", "cmd", "overlay", "list").stdout.splitlines():
            lowered = line.lower()
            if "themed" in lowered and "icon" in lowered and "---" not in lowered:
                package = line.split(":")[0].strip().strip("[]").split()[-1]
                break
        if package is None:
            raise RuntimeError("this image has no themed-icon overlay to enable")
        adb("shell", "cmd", "overlay", "enable-exclusive", package)
        time.sleep(5)
        open_drawer()
        screencap("00-launcher-themed.png")
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        adb("shell", "cmd", "overlay", "disable-exclusive", package)
        print(f"themed icon captured with {package}")
    except Exception as exc:  # noqa: BLE001 - never fail the run over a screenshot
        with open(note, "w", encoding="utf-8") as handle:
            handle.write(f"themed icon capture skipped: {exc}\n")
        print(f"themed icon capture skipped: {exc}")


def labels(xml):
    """Every visible text and content description, for the log.

    A walk that stops on a screen nobody described is a walk that has to be run
    again to find out what happened; the labels are the description.
    """
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return []
    seen = []
    for node in root.iter("node"):
        for attr in ("text", "content-desc"):
            value = (node.get(attr) or "").strip()
            if value and value not in seen:
                seen.append(value)
    return seen


def tap_label(label, by_description=False, attempts=4):
    """Tap the node with this label, retrying while the screen settles."""
    for _ in range(attempts):
        point = centre_of(ui_xml(), label, by_description)
        if point is not None:
            adb("shell", "input", "tap", str(point[0]), str(point[1]))
            return True
        time.sleep(2)
    return False


def first_clickable_below(xml, top_fraction=0.25, bottom_fraction=0.85):
    """Centre of the first clickable node below the header.

    Used for the project list on Home, whose rows are cards rather than labels:
    the newest project is the first row, and its own name changes with the run.
    """
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return None
    screen = root.find(".")
    height = 0
    for node in root.iter("node"):
        match = BOUNDS.match(node.get("bounds") or "")
        if match:
            height = max(height, int(match.group(4)))
    for node in root.iter("node"):
        if node.get("clickable") != "true":
            continue
        match = BOUNDS.match(node.get("bounds") or "")
        if not match:
            continue
        x1, y1, x2, y2 = (int(value) for value in match.groups())
        if height and y1 < height * top_fraction:
            continue
        if height and y1 > height * bottom_fraction:
            continue
        if x2 - x1 < 200 or y2 - y1 < 40:
            continue
        return ((x1 + x2) // 2, (y1 + y2) // 2)
    return None


def demo_mode(command, **values):
    """A clean status bar for a store frame: fixed clock, full battery, no icons.

    A screenshot that sells the app should not show 1:24, 12% battery or a stray
    badge. SystemUI demo mode is the supported way to draw that, and it is exited
    again when the walk is done.
    """
    args = ["shell", "am", "broadcast", "-a", "com.android.systemui.demo",
            "-e", "command", command]
    for key, value in values.items():
        args += ["-e", key, str(value)]
    adb(*args)


def demo_mode_on():
    adb("shell", "settings", "put", "global", "sysui_demo_allowed", "1")
    demo_mode("enter")
    demo_mode("clock", hhmm="1130")
    demo_mode("battery", level="100", plugged="false")
    demo_mode("network", wifi="show", level="4")
    demo_mode("notifications", visible="false")
    # The badge in the corner was the input method indicator for the emulator's
    # physical keyboard. No frame types anything, so the keyboard goes away.
    adb("shell", "settings", "put", "secure", "show_ime_with_hard_keyboard", "0")
    for ime in adb("shell", "ime", "list", "-s").stdout.split():
        if ime.strip():
            adb("shell", "ime", "disable", ime.strip())


def demo_mode_off():
    demo_mode("exit")


def dismiss_notifications_containing(needle):
    """Swipe away a system notification that has no business in a store frame.

    The emulator posts "AT Translated Set 2 keyboard configured" the first time
    it sees a physical keyboard, and it sat under the app's own notification in
    the shade frame.
    """
    adb("shell", "cmd", "statusbar", "expand-notifications")
    time.sleep(2)
    for _ in range(3):
        point = centre_of_text_containing(ui_xml(), needle)
        if point is None:
            break
        adb("shell", "input", "swipe", str(point[0]), str(point[1]),
            str(max(10, point[0] - 500)), str(point[1]), "200")
        time.sleep(1)
    adb("shell", "cmd", "statusbar", "collapse")
    time.sleep(1)


def centre_of_text_containing(xml, needle):
    """Centre of the node whose text contains this fragment."""
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return None
    for node in root.iter("node"):
        if needle.lower() in (node.get("text") or "").lower():
            match = BOUNDS.match(node.get("bounds") or "")
            if match:
                x1, y1, x2, y2 = (int(value) for value in match.groups())
                return ((x1 + x2) // 2, (y1 + y2) // 2)
    return None


def media_uri_for(display_name):
    """The content:// URI MediaStore gave this file, or None.

    A file:// path is not something the app can read back, so the import has to
    come from the media store the way a gallery share does.
    """
    query = adb(
        "shell", "content", "query",
        "--uri", "content://media/external/video/media",
        "--projection", "_id:_display_name",
        "--where", f"_display_name='{display_name}'",
    ).stdout
    match = re.search(r"_id=(\d+)", query)
    return f"content://media/external/video/media/{match.group(1)}" if match else None


def dump_screen(name):
    """Keep the hierarchy of a step that may not behave, next to the frames."""
    path = os.path.join(OUT, f"{name}-ui.xml")
    with open(path, "w", encoding="utf-8") as handle:
        handle.write(ui_xml())
    return path


def capture_store_flow():
    """The states the Play listing promises, photographed from the real app.

    The walk imports the clip the way a person does - the file shared into the
    app - so every frame comes from a run the app started itself: English speech
    in, English captions out. CI empties the database and writes the caption
    setting (StoreSetupTest) before this runs, so the library holds exactly one
    project and it is the one on screen.

    Home is the last frame on purpose: the project exists only after the import,
    and the frames before it come from the run screen the import lands on. Best
    effort and logged: a step that cannot be driven leaves its reason in
    store-flow.log instead of a gap that looks like a pass.
    """
    log_path = os.path.join(OUT, "store-flow.log")
    steps = []

    def log(line):
        steps.append(line)
        print(line)
        with open(log_path, "w", encoding="utf-8") as handle:
            handle.write("\n".join(steps) + "\n")

    def step(name, ok, detail=""):
        log(f"{'ok  ' if ok else 'FAIL'} {name}{(' - ' + detail) if detail else ''}")
        return ok

    repo = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    clip = os.path.join(repo, "app", "src", "androidTest", "assets", "english-speech.mp4")

    def shoot_home():
        adb("shell", "am", "force-stop", "com.momosubtitle.app")
        adb("shell", "am", "start", "-W", "-n", "com.momosubtitle.app/.MainActivity")
        time.sleep(8)
        screencap("05-home-one-project.png")
        dump_screen("05-home")
        step("home", True)

    try:
        demo_mode_on()
        # adb cannot write into the app's own external files directory on this
        # image, so a push there left the import screen with no file at all: the
        # labels showed the empty "Choose audio or video" state. The clip goes to
        # Download, the media store gives it a content URI, and the app is handed
        # that URI with a read grant - the same shape a real share delivers.
        adb("push", clip, "/sdcard/Download/joan-avoids-a-cold.mp4")
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
            "-d", "file:///sdcard/Download/joan-avoids-a-cold.mp4")
        time.sleep(3)
        log("clip on device: " + adb("shell", "ls", "-l",
            "/sdcard/Download/joan-avoids-a-cold.mp4").stdout.strip())
        # The query goes through the shell, which splits a --where clause with
        # quotes in it, so ask for every video row and pick the clip here.
        def clip_row():
            rows = adb("shell", "content", "query", "--uri",
                       "content://media/external/video/media",
                       "--projection", "_id:_data").stdout
            for line in rows.splitlines():
                if "joan-avoids-a-cold.mp4" in line:
                    found = re.search(r"_id=(\d+)", line)
                    if found:
                        log("media store row: " + line.strip())
                        return found.group(1)
            log("media store: no row for the clip ("
                + str(len(rows.splitlines())) + " video rows)")
            return None

        row = clip_row()
        if row is None:
            adb("shell", "am", "broadcast", "-a",
                "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
                "-d", "file:///sdcard/Download/joan-avoids-a-cold.mp4")
            time.sleep(5)
            row = clip_row()
        if row is not None:
            shared = "content://media/external/video/media/" + row
        else:
            # The media store has no row for it, and the app cannot read a path in
            # Download under scoped storage. Its own external media directory is
            # readable by the app with no permission, and adb can write there.
            shared = "/sdcard/Android/media/com.momosubtitle.app/joan-avoids-a-cold.mp4"
            adb("shell", "mkdir", "-p", "/sdcard/Android/media/com.momosubtitle.app")
            adb("push", clip, shared)
            shared = "file://" + shared
        log("handing the app: " + shared)
        for permission in ("android.permission.POST_NOTIFICATIONS",
                           "android.permission.READ_MEDIA_VIDEO"):
            adb("shell", "pm", "grant", "com.momosubtitle.app", permission)
        adb("shell", "am", "force-stop", "com.momosubtitle.app")
        adb("shell", "am", "start", "-a", "android.intent.action.VIEW",
            "-t", "video/mp4", "-d", shared, "--grant-read-uri-permission",
            "-n", "com.momosubtitle.app/.MainActivity")

        time.sleep(25)
        deadline = time.time() + 20 * 60
        done = False
        nudged = False
        last_labels = None
        while time.time() < deadline:
            xml = ui_xml()
            if centre_of(xml, "Export a video with captions") is not None:
                done = True
                break
            shown = labels(xml)
            if shown != last_labels:
                last_labels = shown
                log("on screen: " + " | ".join(shown))
            if not nudged:
                # Either the app starts by itself or it is waiting for a tap: a
                # model it thinks is missing, or a file it has not started on.
                for label in ("Start transcription", "Download the 57 MB model and start"):
                    if centre_of(xml, label) is not None:
                        nudged = tap_label(label, attempts=2)
                        step("import", nudged, f"the app did not start by itself; tapped {label}")
                        break
                if nudged:
                    continue
            time.sleep(10)
        if not done:
            screencap("06-import-stuck.png")
            dump_screen("06-import-stuck")
        step("import and run", done, "the app transcribed the shared clip itself")
        if not done:
            return False
        time.sleep(3)
        screencap("06-run-finished.png")
        dump_screen("06-run")
        step("finished run", True)

        if not tap_label("Export a video with captions"):
            step("export screen", False, "no export action on the run screen")
            return False
        time.sleep(5)
        screencap("08-export-screen.png")
        step("export screen", True)

        if not tap_label("Export video with captions"):
            step("start export", False, "no start action on the export screen")
            return False
        # The export goes through the system save dialog, and nothing starts until
        # SAVE is tapped: an earlier attempt photographed that dialog and called
        # it the running export.
        if tap_label("SAVE", attempts=6):
            step("save dialog", True)
        else:
            step("save dialog", False, "the save dialog never offered SAVE")
        time.sleep(3)
        screencap("09-export-running.png")
        time.sleep(5)
        screencap("09b-export-running-late.png")
        step("export running", True)

        # The finished export is photographed while the app is still in front.
        # Backgrounding it and coming back landed on Home, so the frame named
        # "finished export" was Home again with the project card on it.
        deadline = time.time() + 240
        finished = False
        while time.time() < deadline:
            xml = ui_xml()
            low = xml.lower()
            if "saved" in low or "ready to play" in low or ">play<" in low:
                finished = True
                break
            time.sleep(4)
        screencap("11-export-finished.png")
        dump_screen("11-export-finished")
        step("finished export", finished, "the export screen said it was done")

        adb("shell", "input", "keyevent", "KEYCODE_HOME")
        time.sleep(3)
        demo_mode("notifications", visible="true")
        dismiss_notifications_containing("keyboard")
        adb("shell", "cmd", "statusbar", "expand-notifications")
        time.sleep(2)
        screencap("10-export-notification.png")
        adb("shell", "cmd", "statusbar", "collapse")
        # The status bar icons were turned on for the shade; the next frame is a
        # clean one again.
        demo_mode("notifications", visible="false")
        step("notification", True)
        return finished
    except Exception as exc:  # noqa: BLE001 - the log says why, the exit code says it failed
        log(f"store flow stopped: {exc}")
        return False
    finally:
        try:
            shoot_home()
        except Exception as exc:  # noqa: BLE001
            log(f"home frame stopped: {exc}")
        demo_mode_off()


def main():
    os.makedirs(OUT, exist_ok=True)
    # The runner's emulator boots at 320x640, which is too small to be a store
    # screenshot. Give it a phone-sized screen first; everything below is laid
    # out from wm size, so it follows.
    adb("shell", "wm", "size", "1080x1920")
    adb("shell", "wm", "density", "420")
    # Let the app relayout at the new size before anything is dumped or tapped.
    time.sleep(8)
    # Start from the app's own Home. The shell step before this one taps near the
    # bottom of the screen, which on some versions lands on Import, and then the
    # Settings icon and the bottom bar are simply not there to find.
    adb("shell", "am", "force-stop", "com.momosubtitle.app")
    adb("shell", "am", "start", "-W", "-n", "com.momosubtitle.app/.MainActivity")
    time.sleep(6)
    os.makedirs(OUT, exist_ok=True)
    time.sleep(2)
    screencap("01-home.png")

    xml = ui_xml()
    with open(os.path.join(OUT, "01-home-ui.xml"), "w", encoding="utf-8") as handle:
        handle.write(xml)

    for index, tab in enumerate(TABS, start=2):
        xml = ui_xml()
        # Settings is a header icon now, so it is tapped by description and the
        # capture goes back Home afterwards for the next tab.
        point = centre_of(xml, tab, by_description=(tab == "Settings"))
        for _ in range(3):
            if point is not None:
                break
            time.sleep(2)
            point = centre_of(ui_xml(), tab, by_description=(tab == "Settings"))
        if point is None:
            print(f"tab '{tab}' not on screen, skipping")
            continue
        adb("shell", "input", "tap", str(point[0]), str(point[1]))
        time.sleep(2)
        screencap(f"{index:02d}-{tab.lower()}.png")
        if tab == "Settings":
            back = centre_of(ui_xml(), "Home")
            if back is not None:
                adb("shell", "input", "tap", str(back[0]), str(back[1]))
                time.sleep(1)

    capture_launcher()
    capture_themed_launcher()


if __name__ == "__main__":
    # `--store-only` runs just the post-suite flow, which needs a project with
    # captions in the database and therefore cannot run before the suite.
    if "--store-only" in sys.argv:
        os.makedirs(OUT, exist_ok=True)
        # The frames are a deliverable, not decoration: a walk that did not take
        # them has to fail the step, or the run goes green with no store frames.
        sys.exit(0 if capture_store_flow() else 1)
    else:
        main()
