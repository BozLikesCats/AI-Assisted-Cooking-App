"""Run selected emulator checks, isolate evidence and restore display/keyboard settings."""
import argparse
import json
import hashlib
from pathlib import Path
import re
import subprocess
import sys
import uuid
import zipfile

parser = argparse.ArgumentParser()
parser.add_argument("--adb", required=True)
parser.add_argument("--device", required=True)
parser.add_argument("--output", type=Path, required=True, help="Evidence parent; a new run-id directory is created")
parser.add_argument("--run-id", default="w6p06-" + uuid.uuid4().hex)
parser.add_argument("--font-scale", type=float, choices=[1.0, 1.3, 2.0])
parser.add_argument("--large-font", action="store_true", help="Compatibility alias for --font-scale 1.3")
parser.add_argument("--size-dp", help="Target window width x height, e.g. 360x800; actual page size is recorded separately")
parser.add_argument("--class", dest="test_class", default="com.group26.aicooking.PrototypeUiTest",
                    help="Instrumentation class or class#method")
parser.add_argument("--kind", choices=["behavior", "layout", "component"], default="behavior")
parser.add_argument("--expected-layout", choices=["single-column", "side-by-side"], help="Assert the actual Cooking layout branch")
args = parser.parse_args()
if not args.device.startswith("emulator-"):
    raise ValueError("Select an emulator; this helper changes display settings")
if not re.fullmatch(r"[A-Za-z0-9_-]+", args.run_id):
    raise ValueError("Invalid run ID")
if args.large_font and args.font_scale not in (None, 1.3):
    raise ValueError("--large-font conflicts with --font-scale")
font_scale = args.font_scale if args.font_scale is not None else (1.3 if args.large_font else 1.0)
size = None
if args.size_dp:
    match = re.fullmatch(r"(\d+)x(\d+)", args.size_dp)
    if not match or min(map(int, match.groups())) < 240:
        raise ValueError("size-dp must specify positive dimensions of at least 240dp")
    size = tuple(map(int, match.groups()))
project = Path(__file__).resolve().parents[1]
base = [args.adb, "-s", args.device]
output = args.output / args.run_id
output.mkdir(parents=True, exist_ok=False)

def adb(*parts):
    return subprocess.check_output(base + list(parts), text=True, encoding="utf-8", errors="replace").strip()

def restore_setting(namespace, key, original):
    if original == "null":
        adb("shell", "settings", "delete", namespace, key)
    else:
        adb("shell", "settings", "put", namespace, key, original)

print(adb("install", "-r", str(project / "app/build/outputs/apk/debug/app-debug.apk")), flush=True)
print(adb("install", "-r", str(project / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")), flush=True)
original = {
    "font": adb("shell", "settings", "get", "system", "font_scale"),
    "keyboard": adb("shell", "settings", "get", "secure", "show_ime_with_hard_keyboard"),
    "size": adb("shell", "wm", "size"),
    "density": adb("shell", "wm", "density"),
}
metadata = {"runId": args.run_id, "kind": args.kind, "testSelection": args.test_class,
            "device": args.device, "targetSizeDp": args.size_dp, "fontScale": font_scale, "originalSettings": original}
metadata["expectedLayout"] = args.expected_layout
metadata["sourceHead"] = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=project, text=True).strip()
metadata["workingTree"] = subprocess.check_output(["git", "status", "--short"], cwd=project, text=True).strip()
metadata["artifactSha256"] = {str(path.relative_to(project)): hashlib.sha256(path.read_bytes()).hexdigest()
    for path in [project / "app/build/outputs/apk/debug/app-debug.apk",
                 project / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"]}
metadata["sourceSha256"] = {str(path.relative_to(project)): hashlib.sha256(path.read_bytes()).hexdigest()
    for path in (project / "app/src").rglob("*") if path.is_file()}
# Preserve new, untracked source too: git diff alone cannot reconstruct these files later.
with zipfile.ZipFile(output / "source-snapshot.zip", "x", zipfile.ZIP_DEFLATED) as snapshot:
    for relative in metadata["sourceSha256"]:
        snapshot.write(project / relative, relative)
    for helper in (project / "tools").glob("*.py"):
        snapshot.write(helper, str(helper.relative_to(project)))
metadata["sourceSnapshotSha256"] = hashlib.sha256((output / "source-snapshot.zip").read_bytes()).hexdigest()
(output / "source.diff").write_bytes(subprocess.check_output(["git", "diff", "--", "app/src", "tools"], cwd=project))
(output / "run.json").write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")
restore_errors = []
try:
    adb("shell", "settings", "put", "secure", "show_ime_with_hard_keyboard", "1")
    adb("shell", "settings", "put", "system", "font_scale", str(font_scale))
    if size:
        density = int(re.findall(r"(?:Physical|Override) density: (\d+)", original["density"])[-1])
        pixels = "x".join(str(round(d * density / 160)) for d in size)
        adb("shell", "wm", "size", pixels)
    layout_args = ["-e", "expectedLayout", args.expected_layout] if args.expected_layout else []
    result = adb("shell", "am", "instrument", "-r", "-w", "-e", "runId", args.run_id, "-e", "class", args.test_class, *layout_args,
                 "com.group26.aicooking.test/com.group26.aicooking.IsolatedTestRunner")
    (output / "instrumentation.txt").write_text(result + "\n", encoding="utf-8")
    print(result, flush=True)
    codes = [int(value) for value in re.findall(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", result)]
    counts = {"passed": codes.count(0), "failed": codes.count(-2), "errors": codes.count(-1),
              "skipped": codes.count(-3) + codes.count(-4)}
    counts["executed"] = counts["passed"] + counts["failed"] + counts["errors"]
    metadata["counts"] = counts
    # Export available evidence even when assertions fail, but never claim that run passed.
    subprocess.run([sys.executable, str(project / "tools/export_screenshots.py"), "--adb", args.adb,
                    "--device", args.device, "--output", str(output), "--run-id", args.run_id], check=True)
    summary = re.search(r"OK \((\d+) tests?\)", result)
    if not summary or counts["executed"] == 0 or counts["failed"] or counts["errors"] or "FAILURES!!!" in result:
        raise RuntimeError("Instrumentation failed or no tests executed; see the run log")
    if int(summary.group(1)) != counts["passed"]:
        raise RuntimeError("Instrumentation count mismatch")
    metadata["result"] = "passed"
finally:
    # Independent attempts ensure one failed restoration does not prevent the others.
    override = re.search(r"Override size: (\d+x\d+)", original["size"])
    actions = [lambda: restore_setting("system", "font_scale", original["font"]),
               lambda: restore_setting("secure", "show_ime_with_hard_keyboard", original["keyboard"])]
    if size:
        actions.append(lambda: adb("shell", "wm", "size", override.group(1) if override else "reset"))
    for action in actions:
        try:
            action()
        except Exception as error:
            restore_errors.append(str(error))
    metadata["restorationErrors"] = restore_errors
    metadata.setdefault("result", "failed")
    (output / "run.json").write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")
    if restore_errors:
        raise RuntimeError("Display restoration needs attention: " + "; ".join(restore_errors))
