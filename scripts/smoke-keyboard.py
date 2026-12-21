"""Check swipe from an open keyboard on the disposable CI emulator only."""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

pkg = "com.imi.smartedge.sidebar.panel.gridtest"
ns = "com.imi.smartedge.sidebar.panel"


def shell(*args):
    return subprocess.check_output(["adb", "shell", *map(str, args)], text=True).strip()


def bounds(*ids):
    shell("uiautomator", "dump", "/data/local/tmp/ime.xml")
    root = ET.fromstring(shell("cat", "/data/local/tmp/ime.xml"))
    for node in root.iter("node"):
        if node.get("resource-id", "").split("/")[-1] in ids:
            return list(map(int, re.findall(r"\d+", node.get("bounds"))))
    return None


def keyboard():
    return "mInputShown=true" in shell("dumpsys", "input_method")


def panel_focused():
    focus = next((line for line in shell("dumpsys", "window").splitlines()
                  if "mCurrentFocus=" in line), "")
    print("Focused window:", focus)
    return "SmartEdgePanel" in focus


def test_swipe():
    shell("settings", "put", "secure", "show_ime_with_hard_keyboard", 1)
    shell("appops", "set", pkg, "SYSTEM_ALERT_WINDOW", "allow")
    shell("am", "start", "-W", "-n", f"{pkg}/{ns}.SettingsMainActivity")
    # UI Automator temporarily unbinds accessibility services. Locate the field first.
    box = bounds("etSettingsSearch", "searchCard", "tvSearchHint")
    assert box, "Settings search missing"
    shell("settings", "put", "secure", "enabled_accessibility_services",
          f"{pkg}/{ns}.PanelAccessibilityService")
    shell("settings", "put", "secure", "accessibility_enabled", 1)
    time.sleep(2)
    shell("am", "start-foreground-service", "-n", f"{pkg}/{ns}.FloatingPanelService",
          "-a", ns + ".TOGGLE", "--ez", "target_state", "true")
    time.sleep(2)
    x, y, right, bottom = box
    shell("input", "tap", (x + right) // 2, (y + bottom) // 2)
    time.sleep(2)
    assert keyboard(), "Keyboard did not open before swipe"
    print("Keyboard visible before swipe")
    width, height = map(int, re.findall(r"(\d+)x(\d+)", shell("wm", "size"))[-1])
    # The handle is centred by default, but moves up if it overlaps the IME.
    dump = shell("dumpsys", "window")
    frames = re.findall(r"(?:mFrame|frame)=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", dump)
    centre = height // 2
    for left, top, end, low in (map(int, frame) for frame in frames):
        if end == width and 0 < end - left < width // 6 and 0 < low - top < height // 4:
            centre = (top + low) // 2
            break
    print("Swipe at", width - 5, centre)
    shell("input", "swipe", width - 5, centre, width // 2, centre, 240)
    time.sleep(2)
    assert panel_focused(), "Pinned panel not visible"
    assert not keyboard(), "Keyboard reopened"
    print("Pinned panel stayed open and keyboard is hidden")
    shell("input", "keyevent", "BACK")
    time.sleep(1)
    assert not panel_focused(), "Back did not dismiss panel"
    print("Back dismissed the panel")


if __name__ == "__main__":
    if os.environ.get("GITHUB_ACTIONS") != "true" or shell("getprop", "ro.kernel.qemu") != "1":
        raise SystemExit("Requires a disposable GitHub Actions emulator")
    try:
        test_swipe()
    finally:
        print(shell("logcat", "-d", "-s", "FloatingPanelService", "AndroidRuntime:E")[-2000:])
