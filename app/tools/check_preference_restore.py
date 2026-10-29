"""Verify production Room preferences across a real process restart on the dedicated offline AVD.

Never clears app data. Refuses other AVDs; UI tests and their injected stores cannot prove this check.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("--adb", required=True)
parser.add_argument("--device", required=True)
parser.add_argument("--output", type=Path, required=True)
parser.add_argument("--run-id", required=True)
args = parser.parse_args()
if not args.device.startswith("emulator-") or not re.fullmatch(r"[A-Za-z0-9_-]+", args.run_id):
    raise ValueError("Use an emulator and a unique safe run ID")
base = [args.adb, "-s", args.device]
package = "com.group26.aicooking"
project = Path(__file__).resolve().parents[1]
output = args.output / args.run_id


def adb(*parts, check=True):
    return subprocess.run(base + list(parts), capture_output=True, text=True, encoding="utf-8",
                          errors="replace", check=check).stdout.strip()


assert adb("shell", "getprop", "ro.boot.qemu.avd_name") == "Group26PreferencesStage1", "Dedicated AVD required"
assert adb("shell", "settings", "get", "global", "airplane_mode_on") == "1", "Enable airplane mode first"
assert adb("shell", "settings", "get", "global", "wifi_on") == "0", "Disable Wi-Fi first"
output.mkdir(parents=True, exist_ok=False)
dump = "/sdcard/" + args.run_id + ".xml"
record = {"runId": args.run_id, "device": args.device, "kind": "production-room-process-restart",
          "network": "airplane mode, Wi-Fi off", "result": "failed", "steps": [],
          "sourceHead": subprocess.check_output(["git", "-c", f"safe.directory={project.parent.as_posix()}",
                                                  "rev-parse", "HEAD"], cwd=project, text=True).strip()}
record["sourceSha256"] = {str(p.relative_to(project)): hashlib.sha256(p.read_bytes()).hexdigest()
                          for p in sorted((project / "app/src/main").rglob("*.kt"))}
apk = project / "app/build/outputs/apk/debug/app-debug.apk"
record["apkSha256"] = hashlib.sha256(apk.read_bytes()).hexdigest()
record["scriptSha256"] = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()


def hierarchy():
    adb("shell", "uiautomator", "dump", dump)
    return adb("exec-out", "cat", dump)


def matches(node, label):
    return label in (node.get("text"), node.get("content-desc"))


def find_nodes(xml, label):
    root = ET.fromstring(xml)
    parents = {child: parent for parent in root.iter() for child in parent}
    found = []
    for text in root.iter("node"):
        if not matches(text, label):
            continue
        node = text
        while node is not None:
            if node.get("clickable") == "true" or node.get("checkable") == "true":
                break
            node = parents.get(node)
        found.append(node if node is not None else text)
    return found


def screen_bounds(xml):
    root = ET.fromstring(xml)
    return list(map(int, re.findall(r"\d+", next(root.iter("node")).get("bounds"))))


def swipe(up, bounds):
    x = (bounds[0] + bounds[2]) // 2
    height = bounds[3] - bounds[1]
    start, end = ((.35, .82) if up else (.82, .35))
    adb("shell", "input", "swipe", str(x), str(int(bounds[1] + height * start)),
        str(x), str(int(bounds[1] + height * end)), "250")


def seek(label, scroll=False):
    for _ in range(10):
        xml = hierarchy()
        nodes = find_nodes(xml, label)
        if nodes:
            return nodes[0], xml
        if not scroll:
            time.sleep(.2)
            continue
        break
    if scroll:
        bounds = screen_bounds(xml)
        for _ in range(5):
            swipe(True, bounds)
        for _ in range(12):
            xml = hierarchy()
            nodes = find_nodes(xml, label)
            if nodes:
                return nodes[0], xml
            swipe(False, screen_bounds(xml))
    raise AssertionError("UI element not found: " + label)


def click(label, scroll=False):
    node, _ = seek(label, scroll)
    assert node.get("enabled") == "true", "Disabled: " + label
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))


def selected(label, expected):
    node, _ = seek(label, scroll=True)
    assert node.get("checkable") == "true", (label, node.attrib)
    assert (node.get("checked") == "true") == expected, (label, node.attrib)


def capture(name):
    xml = hierarchy()
    (output / (name + ".xml")).write_text(xml, encoding="utf-8")
    result = subprocess.run(base + ["exec-out", "screencap", "-p"], capture_output=True, check=True)
    (output / (name + ".png")).write_bytes(result.stdout)


def step(message):
    record["steps"].append(message)
    print(json.dumps({"step": message}), flush=True)


try:
    installed = adb("shell", "pm", "path", package).splitlines()[0].removeprefix("package:")
    assert adb("shell", "sha256sum", installed).split()[0] == record["apkSha256"], "Installed APK differs"
    adb("shell", "am", "force-stop", package)
    adb("shell", "am", "start", "-W", "-n", package + "/.MainActivity")
    click("Preferences")
    click("Clear selections", scroll=True)
    node, _ = seek("Save preferences", scroll=True)
    if node.get("enabled") == "true":
        click("Save preferences"); seek("Preferences saved.", scroll=True)
    for label in ["30–60 min", "Spicy", "Vegetarian", "Indian"]:
        click(label, scroll=True)
    click("Save preferences", scroll=True)
    seek("Preferences saved.", scroll=True)
    capture("saved")
    for label in ["30–60 min", "Spicy", "Vegetarian", "Indian"]:
        selected(label, True)
    step("Four preference groups saved using the production Room dependency")

    click("Under 10 min", scroll=True); click("Sweet", scroll=True)
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    click("Preferences")
    selected("Under 10 min", True); selected("Sweet", True)
    adb("shell", "settings", "put", "system", "user_rotation", "1")
    time.sleep(1)
    selected("Under 10 min", True); selected("Sweet", True)
    bounds = screen_bounds(hierarchy())
    assert bounds[2] - bounds[0] > bounds[3] - bounds[1], "Landscape rotation was not applied"
    capture("unsaved-after-rotation")
    step("Unsaved draft survived navigation and rotation")
    adb("shell", "settings", "put", "system", "user_rotation", "0")
    record["pidBefore"] = adb("shell", "pidof", package)
    assert record["pidBefore"], "App process missing before kill"
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(1)
    adb("shell", "am", "kill", package)
    for _ in range(30):
        if not adb("shell", "pidof", package, check=False):
            break
        time.sleep(.2)
    else:
        raise AssertionError("Background app process did not terminate")
    record["processAbsentAfterKill"] = True
    step("Home + am kill; pidof confirmed that the old process no longer exists")
    adb("shell", "am", "start", "-W", "-n", package + "/.MainActivity")
    record["pidAfter"] = adb("shell", "pidof", package)
    assert record["pidAfter"] and record["pidAfter"] != record["pidBefore"]
    xml = hierarchy()
    if any(matches(n, "Preferences") for n in ET.fromstring(xml).iter("node")):
        click("Preferences")
    for label in ["30–60 min", "Spicy", "Vegetarian", "Indian"]:
        selected(label, True)
    selected("Under 10 min", False); selected("Sweet", False)
    capture("restored-saved-only")
    step("New process restored saved choices in all four groups and discarded the unsaved draft")
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    seek("Selected cuisines: Indian", scroll=True)
    _, xml = seek("Checking: Time: 30–60 min; Dietary choices: Vegetarian; Flavor priority: Spicy", scroll=True)
    capture("restored-browse-conditions")
    click("Ingredients")
    _, xml = seek("Saved conditions: Cuisines: Indian; Time: 30–60 min; Dietary choices: Vegetarian; Flavor priority: Spicy", scroll=True)
    capture("restored-ingredient-conditions")
    step("Browse and Ingredients both display the restored conditions while the device remains offline")
    record["result"] = "passed"
except Exception as error:
    record["error"] = str(error)
    capture("failure")
    raise
finally:
    adb("shell", "settings", "put", "system", "user_rotation", "0", check=False)
    (output / "run.json").write_text(json.dumps(record, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
print(json.dumps({"result": record["result"], "runId": args.run_id}), flush=True)
