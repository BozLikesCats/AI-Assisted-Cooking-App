"""Emulator-only check: kill a background app process, then verify honest recovery.

Uses real UI controls and Android task restoration; Activity.recreate is not a substitute.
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
parser.add_argument("--recipe-query", default="Arrabiata")
parser.add_argument("--recipe-title", default="Spicy Arrabiata Penne")
args = parser.parse_args()
if not args.device.startswith("emulator-") or not re.fullmatch(r"[A-Za-z0-9_-]+", args.run_id):
    raise ValueError("An emulator and a safe, unique run ID are required")
output = args.output / args.run_id
output.mkdir(parents=True, exist_ok=False)
base = [args.adb, "-s", args.device]
package = "com.group26.aicooking"
component = package + "/.MainActivity"
device_dir = "files/screenshots/" + args.run_id
dump_path = "/sdcard/" + args.run_id + ".xml"
project = Path(__file__).resolve().parents[1]

def adb(*parts):
    return subprocess.check_output(base + list(parts), text=True, encoding="utf-8", errors="replace").strip()

def hierarchy():
    adb("shell", "uiautomator", "dump", dump_path)
    return adb("exec-out", "cat", dump_path)

def seek(text, scroll=False, up=False):
    for attempt in range(18 if scroll else 6):
        xml = hierarchy()
        root = ET.fromstring(xml)
        nodes = list(root.iter("node"))
        exact = [node for node in nodes if node.get("text") == text]
        matches = exact or [node for node in nodes if text in node.get("text", "")]
        if matches:
            return matches[0], xml
        if scroll:
            bounds = list(map(int, re.findall(r"\d+", nodes[0].get("bounds"))))
            x = (bounds[0] + bounds[2]) // 2
            start, end = (.3, .8) if up else (.8, .3)
            adb("shell", "input", "swipe", str(x), str(int(bounds[3] * start)), str(x), str(int(bounds[3] * end)), "300")
        else:
            time.sleep(.2)
    raise AssertionError("UI text not reachable: " + text)

def click(text, scroll=True):
    node, _ = seek(text, scroll)
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    print(json.dumps({"action": "tap", "text": node.get("text"), "bounds": node.get("bounds")}), flush=True)
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
    time.sleep(.3)

def capture(name, xml):
    # Shell captures pixels; run-as writes only inside this debug app's run directory.
    adb("shell", "run-as", package, "mkdir", "-p", device_dir)
    path = device_dir + "/" + name + ".png"
    adb("shell", "screencap -p | run-as " + package + " sh -c 'cat > " + path + "'")
    with (output / (name + ".png")).open("xb") as target:
        subprocess.run(base + ["exec-out", "run-as", package, "cat", path], stdout=target, check=True)
    (output / (name + ".xml")).write_text(xml, encoding="utf-8")

def choose_recipe():
    # Normal launches use the online data source, not the old Garden soup fixture.
    click("Search recipes")
    adb("shell", "input", "text", args.recipe_query)
    adb("shell", "input", "keyevent", "KEYCODE_BACK")
    click(args.recipe_title)
    click("Review & start")
    click("Confirm & start demo")

original = {"font": adb("shell", "settings", "get", "system", "font_scale"),
            "size": adb("shell", "wm", "size"), "density": adb("shell", "wm", "density")}
record = {"runId": args.run_id, "kind": "process-loss", "originalSettings": original,
          "device": args.device, "api": adb("shell", "getprop", "ro.build.version.sdk"),
          "sourceHead": subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=project, text=True).strip(),
          "sourceSha256": {str(path.relative_to(project)): hashlib.sha256(path.read_bytes()).hexdigest()
                           for path in [project / "app/src/main/java/com/group26/aicooking/ui/CookingApp.kt",
                                        Path(__file__).resolve()]},
          "apkSha256": hashlib.sha256((project / "app/build/outputs/apk/debug/app-debug.apk").read_bytes()).hexdigest(),
          "result": "failed", "steps": []}
try:
    installed = adb("shell", "pm", "path", package).splitlines()[0].removeprefix("package:")
    assert adb("shell", "sha256sum", installed).split()[0] == record["apkSha256"], "Installed APK differs from build"
    density = int(re.findall(r"(?:Physical|Override) density: (\d+)", original["density"])[-1])
    adb("shell", "wm", "size", f"{round(360 * density / 160)}x{round(800 * density / 160)}")
    adb("shell", "settings", "put", "system", "font_scale", "1.0")
    record["actualSettings"] = {"size": adb("shell", "wm", "size"),
                                "font": adb("shell", "settings", "get", "system", "font_scale")}
    adb("shell", "am", "force-stop", package)  # Test setup, not the process-loss event.
    adb("shell", "am", "start", "-W", "-n", component)
    choose_recipe()
    click("Complete step")
    capture("step-confirmation", hierarchy())
    click("Confirm", scroll=False)
    _, xml = seek("Step 2 of 3", scroll=True, up=True)
    capture("before-process-loss", xml)
    record["pidBefore"] = adb("shell", "pidof", package)
    record["steps"].append("Real navigation accepted a recipe and advanced to step 2")
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    for _ in range(10):
        if not any(n.get("package") == package for n in ET.fromstring(hierarchy()).iter("node")):
            break
    else:
        raise AssertionError("App did not leave the foreground")
    adb("shell", "am", "kill", package)
    for _ in range(20):
        pid = subprocess.run(base + ["shell", "pidof", package], capture_output=True, text=True).stdout.strip()
        if not pid:
            break
        time.sleep(.2)
    else:
        raise AssertionError("Background process remained alive")
    record["processAbsentAfterKill"] = True
    record["steps"].append("Home, am kill, then pidof confirmed process absent")
    record["resumeOutput"] = adb("shell", "am", "start", "-W", "-n", component)
    record["pidAfter"] = adb("shell", "pidof", package)
    assert record["pidAfter"] != record["pidBefore"], "Process ID did not change"
    _, xml = seek("This demo is no longer available")
    capture("expired-after-process-loss", xml)
    assert "Step 2 of 3" not in xml
    record["steps"].append("Restored route displays expired snapshot, not invented progress")
    click("Choose a recipe again")
    _, xml = seek("Search recipes", scroll=True, up=True)
    capture("recovery-browse", xml)
    record["steps"].append("Recovery action reaches Browse")
    choose_recipe()
    _, xml = seek("Step 1 of 3", scroll=True, up=True)
    capture("new-demo-after-recovery", xml)
    record["steps"].append("Choosing and reviewing an online recipe again starts a new in-memory session at step 1")
    record["result"] = "passed"
except Exception as error:
    record["error"] = str(error)
    capture("failure-state", hierarchy())
    raise
finally:
    override = re.search(r"Override size: (\d+x\d+)", original["size"])
    restoration = []
    for command in [("shell", "wm", "size", override.group(1) if override else "reset"),
                    (("shell", "settings", "delete", "system", "font_scale") if original["font"] == "null" else
                     ("shell", "settings", "put", "system", "font_scale", original["font"]))]:
        try:
            adb(*command)
        except Exception as error:
            restoration.append(str(error))
    record["restorationErrors"] = restoration
    if restoration:
        record["result"] = "failed"
    (output / "run.json").write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    if restoration:
        raise RuntimeError("Settings restoration failed: " + "; ".join(restoration))
print(json.dumps({"runId": args.run_id, "result": record["result"], "steps": record["steps"]}))
